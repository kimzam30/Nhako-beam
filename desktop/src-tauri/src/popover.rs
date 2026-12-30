//! The tray popover (360 x 520): a compact home next to the tray icon with your devices, what's
//! moving, and "Open Nhako Beam".
//!
//! Windows opens it with a left click on the tray icon. Linux panels (AppIndicator / SNI) open the
//! tray menu on left click, where "Quick view" opens the popover. "Send with Nhako Beam" in the
//! file manager opens it too while the main window is closed, to pick a device. It's the same
//! Svelte app (`index.html?view=popover`), on the same engine events as the main window.
//!
//! All WebView creation, show/hide, positioning, and destruction are strictly dispatched onto the
//! main thread via `app.run_on_main_thread(...)` so GTK/WebKitGTK and Win32/WebView2 never
//! deadlock or crash when triggered from tray callbacks or Tokio background tasks.

use std::{
    path::PathBuf,
    sync::{
        OnceLock,
        atomic::{AtomicBool, AtomicU64, AtomicUsize, Ordering},
    },
    time::{Duration, Instant},
};

use tauri::{AppHandle, Manager, PhysicalPosition, Runtime, WebviewUrl, WebviewWindowBuilder};
use tracing::warn;

use crate::shell;

pub const LABEL: &str = "popover";
pub const INCOMING_LABEL: &str = "incoming";
const WIDTH: f64 = 360.0;
const HEIGHT: f64 = 520.0;
const INCOMING_WIDTH: f64 = 380.0;
const INCOMING_HEIGHT: f64 = 360.0;
/// Space between the popover and the tray icon or the screen edge.
const GAP: i32 = 12;
/// Reclaim the hidden tray popover or incoming popup WebView after 60s of inactivity.
const POPOVER_IDLE_DESTROY_SECS: u64 = 60;
const INCOMING_IDLE_DESTROY_SECS: u64 = 60;
/// Ignore `Focused(false)` right after `show()` so Wayland/Win32 focus handoff doesn't hide it.
const SHOW_BLUR_GRACE_MS: u64 = 300;
/// Ignore a tray left-click right after blur so clicking the tray icon dismisses instead of reopening.
const BLUR_REOPEN_DEBOUNCE_MS: u64 = 250;

static EPOCH: OnceLock<Instant> = OnceLock::new();
static POPOVER_GEN: AtomicU64 = AtomicU64::new(0);
static INCOMING_GEN: AtomicU64 = AtomicU64::new(0);
static LAST_SHOW_MS: AtomicU64 = AtomicU64::new(0);
static LAST_BLUR_MS: AtomicU64 = AtomicU64::new(0);
static DIALOG_OPEN: AtomicUsize = AtomicUsize::new(0);
static INCOMING_OPENING: AtomicBool = AtomicBool::new(false);

fn now_ms() -> u64 {
    let start = EPOCH.get_or_init(Instant::now);
    start.elapsed().as_millis().min(u64::MAX as u128) as u64
}

/// RAII guard held while a native file/folder dialog is open over the tray popover.
/// Prevents blur-hide and idle destruction from killing the popover mid-picker.
pub struct DialogGuard;

impl Drop for DialogGuard {
    fn drop(&mut self) {
        DIALOG_OPEN.fetch_sub(1, Ordering::AcqRel);
    }
}

pub fn dialog_guard() -> DialogGuard {
    DIALOG_OPEN.fetch_add(1, Ordering::AcqRel);
    DialogGuard
}

fn within_ms(then: u64, now: u64, window: u64) -> bool {
    then > 0 && now.saturating_sub(then) < window
}

/// Called from `shell::on_window_event` when the popover loses focus.
pub fn on_blur<R: Runtime>(app: &AppHandle<R>) {
    if DIALOG_OPEN.load(Ordering::Acquire) > 0 {
        return;
    }
    let now = now_ms();
    if within_ms(LAST_SHOW_MS.load(Ordering::Acquire), now, SHOW_BLUR_GRACE_MS) {
        return;
    }
    LAST_BLUR_MS.store(now, Ordering::Release);
    if let Some(w) = app.get_webview_window(LABEL) {
        let _ = w.hide();
    }
    shell::set_popover_visible(false);
    app.state::<crate::engine::Host>().sync_foreground(app);
    schedule_popover_destroy(app.clone());
}

/// Opens the popover next to `at` (or the current pointer if `None`, queried on the main thread),
/// or hides it if it's showing. Dispatches onto the main thread so tray callbacks never build
/// WebViews or query GTK/Win32 cursor state re-entrantly.
pub fn toggle<R: Runtime>(app: &AppHandle<R>, at: Option<PhysicalPosition<f64>>) {
    let app2 = app.clone();
    let _ = app.run_on_main_thread(move || {
        let pos = at.unwrap_or_else(|| app2.cursor_position().unwrap_or_default());
        toggle_on_main(&app2, pos);
    });
}

fn toggle_on_main<R: Runtime>(app: &AppHandle<R>, at: PhysicalPosition<f64>) {
    if let Some(w) = app.get_webview_window(LABEL)
        && w.is_visible().unwrap_or(false)
    {
        hide_on_main(app);
        return;
    }
    if within_ms(LAST_BLUR_MS.load(Ordering::Acquire), now_ms(), BLUR_REOPEN_DEBOUNCE_MS) {
        return;
    }
    show_on_main(app, at);
}

/// Opens the popover next to `at`, or moves it there if it's open already. Must run on the main thread.
pub(crate) fn show_on_main<R: Runtime>(app: &AppHandle<R>, at: PhysicalPosition<f64>) {
    POPOVER_GEN.fetch_add(1, Ordering::AcqRel);
    let window = match app.get_webview_window(LABEL) {
        Some(w) => w,
        None => match WebviewWindowBuilder::new(app, LABEL, WebviewUrl::App("index.html?view=popover".into()))
            .title("Beam")
            .inner_size(WIDTH, HEIGHT)
            .resizable(false)
            .maximizable(false)
            .minimizable(false)
            .decorations(false)
            .skip_taskbar(true)
            .always_on_top(true)
            .visible(false)
            .build()
        {
            Ok(w) => w,
            Err(e) => {
                warn!("couldn't open the tray popover: {e}");
                shell::show_window_on_main(app);
                return;
            }
        },
    };
    let has_pointer = at.x != 0.0 || at.y != 0.0;
    let monitor = if has_pointer {
        app.monitor_from_point(at.x, at.y)
            .ok()
            .flatten()
            .or_else(|| app.primary_monitor().ok().flatten())
    } else {
        app.primary_monitor().ok().flatten()
    };
    if let Some(monitor) = monitor {
        let scale = monitor.scale_factor();
        let (w, h) = ((WIDTH * scale) as i32, (HEIGHT * scale) as i32);
        let area = monitor.work_area();
        let (left, top) = (area.position.x, area.position.y);
        let (right, bottom) = (left + area.size.width as i32, top + area.size.height as i32);
        let gap = (GAP as f64 * scale) as i32;
        let (x, y) = if has_pointer {
            place(at.x as i32, at.y as i32, (w, h), (left, top, right, bottom), gap)
        } else {
            // Wayland fallback where global cursor position is unavailable: top-right on Linux, bottom-right on Windows.
            let rx = (right - w - gap).max(left + gap);
            let ry = if cfg!(windows) { (bottom - h - gap).max(top + gap) } else { top + gap };
            (rx, ry)
        };
        let _ = window.set_position(PhysicalPosition::new(x, y));
    }
    LAST_SHOW_MS.store(now_ms(), Ordering::Release);
    let _ = window.show();
    let _ = window.set_focus();
    shell::set_popover_visible(true);
    app.state::<crate::engine::Host>().sync_foreground(app);
}

/// Where the popover's top-left corner goes: centred on the pointer, above it when the pointer is
/// in the lower half of the screen (a taskbar at the bottom), below it otherwise, and never off
/// the usable area.
fn place(px: i32, py: i32, (w, h): (i32, i32), (left, top, right, bottom): (i32, i32, i32, i32), gap: i32) -> (i32, i32) {
    let x = (px - w / 2).clamp(left + gap, (right - w - gap).max(left + gap));
    let below = py < (top + bottom) / 2;
    let y = if below { py + gap } else { py - h - gap };
    (x, y.clamp(top + gap, (bottom - h - gap).max(top + gap)))
}

pub fn hide<R: Runtime>(app: &AppHandle<R>) {
    let app2 = app.clone();
    let _ = app.run_on_main_thread(move || {
        hide_on_main(&app2);
    });
}

fn hide_on_main<R: Runtime>(app: &AppHandle<R>) {
    if let Some(w) = app.get_webview_window(LABEL) {
        let _ = w.hide();
        shell::set_popover_visible(false);
        app.state::<crate::engine::Host>().sync_foreground(app);
        schedule_popover_destroy(app.clone());
    }
}

/// Schedules destruction of the hidden tray popover WebView after idle timeout to reclaim RAM.
/// Runs the actual `destroy()` strictly on the main thread after re-checking generation & dialog lock.
pub fn schedule_popover_destroy<R: Runtime>(app: AppHandle<R>) {
    let epoch = POPOVER_GEN.fetch_add(1, Ordering::AcqRel) + 1;
    tauri::async_runtime::spawn(async move {
        tokio::time::sleep(Duration::from_secs(POPOVER_IDLE_DESTROY_SECS)).await;
        if POPOVER_GEN.load(Ordering::Acquire) != epoch || DIALOG_OPEN.load(Ordering::Acquire) > 0 {
            return;
        }
        let app2 = app.clone();
        let _ = app.run_on_main_thread(move || {
            if POPOVER_GEN.load(Ordering::Acquire) != epoch || DIALOG_OPEN.load(Ordering::Acquire) > 0 {
                return;
            }
            if let Some(w) = app2.get_webview_window(LABEL)
                && !w.is_visible().unwrap_or(false)
            {
                let _ = w.destroy();
            }
        });
    });
}

/// Shows the Blip-style auto-popup with preview and live progress at the bottom-right corner.
/// Never steals keyboard focus from the user's active app.
/// Strictly runs on the main thread and serializes concurrent incoming events.
pub async fn show_incoming_async<R: Runtime>(app: &AppHandle<R>, _focus: bool) -> bool {
    let (tx, rx) = tokio::sync::oneshot::channel();
    let app2 = app.clone();
    if app
        .run_on_main_thread(move || {
            let shown = show_incoming_on_main(&app2);
            let _ = tx.send(shown);
        })
        .is_err()
    {
        return false;
    }
    rx.await.unwrap_or(false)
}

fn show_incoming_on_main<R: Runtime>(app: &AppHandle<R>) -> bool {
    if shell::looking(app) || app.get_webview_window(LABEL).is_some_and(|w| w.is_visible().unwrap_or(false)) {
        return false;
    }
    if INCOMING_OPENING.swap(true, Ordering::AcqRel) {
        return app.get_webview_window(INCOMING_LABEL).is_some();
    }
    struct OpeningGuard;
    impl Drop for OpeningGuard {
        fn drop(&mut self) {
            INCOMING_OPENING.store(false, Ordering::Release);
        }
    }
    let _guard = OpeningGuard;
    INCOMING_GEN.fetch_add(1, Ordering::AcqRel);

    let window = match app.get_webview_window(INCOMING_LABEL) {
        Some(w) => w,
        None => match WebviewWindowBuilder::new(app, INCOMING_LABEL, WebviewUrl::App("index.html?view=incoming".into()))
            .title("Beam")
            .inner_size(INCOMING_WIDTH, INCOMING_HEIGHT)
            .resizable(false)
            .maximizable(false)
            .minimizable(false)
            .decorations(false)
            .skip_taskbar(true)
            .always_on_top(true)
            .focused(false)
            .visible(false)
            .build()
        {
            Ok(w) => w,
            Err(e) => {
                warn!("couldn't open the incoming popup: {e}");
                return false;
            }
        },
    };
    if let Ok(Some(monitor)) = app.primary_monitor() {
        let scale = monitor.scale_factor();
        let (w, h) = ((INCOMING_WIDTH * scale) as i32, (INCOMING_HEIGHT * scale) as i32);
        let area = monitor.work_area();
        let gap = (GAP as f64 * scale) as i32;
        let x = (area.position.x + area.size.width as i32 - w - gap).max(area.position.x + gap);
        let y = (area.position.y + area.size.height as i32 - h - gap).max(area.position.y + gap);
        let _ = window.set_position(PhysicalPosition::new(x, y));
    }
    let _ = window.show();
    shell::set_incoming_visible(true);
    app.state::<crate::engine::Host>().sync_foreground(app);
    true
}

/// Schedules destruction of the hidden incoming popup WebView after idle timeout to reclaim RAM.
/// Runs the actual `destroy()` strictly on the main thread after re-checking generation and active receives.
fn schedule_incoming_destroy<R: Runtime>(app: AppHandle<R>) {
    let epoch = INCOMING_GEN.fetch_add(1, Ordering::AcqRel) + 1;
    tauri::async_runtime::spawn(async move {
        tokio::time::sleep(Duration::from_secs(INCOMING_IDLE_DESTROY_SECS)).await;
        if INCOMING_GEN.load(Ordering::Acquire) != epoch {
            return;
        }
        let app2 = app.clone();
        let _ = app.run_on_main_thread(move || {
            if INCOMING_GEN.load(Ordering::Acquire) != epoch || app2.state::<crate::engine::Host>().has_active_receive() {
                return;
            }
            if let Some(w) = app2.get_webview_window(INCOMING_LABEL)
                && !w.is_visible().unwrap_or(false)
            {
                let _ = w.destroy();
                shell::set_incoming_visible(false);
            }
        });
    });
}

/// Hides the incoming auto-popup when no incoming request or receive transfer is active, then
/// schedules idle destruction after 60s so rapid back-to-back rounds reuse the WebView cleanly
/// without destroy/recreate races while still holding 0 RAM when idle.
#[tauri::command]
pub async fn close_incoming(app: AppHandle) {
    let app2 = app.clone();
    let _ = app.run_on_main_thread(move || {
        if app2.state::<crate::engine::Host>().has_active_receive() {
            return;
        }
        if let Some(w) = app2.get_webview_window(INCOMING_LABEL) {
            let _ = w.hide();
        }
        shell::set_incoming_visible(false);
        app2.state::<crate::engine::Host>().sync_foreground(&app2);
        schedule_incoming_destroy(app2.clone());
    });
}

/// "Open Beam" in the popover.
#[tauri::command]
pub async fn open_main(app: AppHandle) {
    let app2 = app.clone();
    let _ = app.run_on_main_thread(move || {
        hide_on_main(&app2);
        shell::show_window_on_main(&app2);
    });
}

/// Files dropped on the popover but not on a device: the main window asks where to send them.
/// Only paths previously offered by the OS drop/dialog event are accepted.
#[tauri::command]
pub async fn hand_to_main(app: AppHandle, paths: Vec<PathBuf>) {
    let host = app.state::<crate::engine::Host>();
    let mut allowed = Vec::new();
    for p in paths {
        if host.take_offered_or_staged(&p).await {
            allowed.push(p);
        }
    }
    if !allowed.is_empty() {
        app.state::<shell::Shell>().queue_send(&app, allowed, shell::MAIN);
    }
    let app2 = app.clone();
    let _ = app.run_on_main_thread(move || {
        hide_on_main(&app2);
        shell::show_window_on_main(&app2);
    });
}

#[cfg(test)]
mod tests {
    use super::{BLUR_REOPEN_DEBOUNCE_MS, SHOW_BLUR_GRACE_MS, place, within_ms};

    #[test]
    fn sits_next_to_the_pointer_and_stays_on_screen() {
        let screen = (0, 0, 1920, 1040); // a 40 px taskbar at the bottom
        let size = (360, 520);
        // Taskbar at the bottom right: above the pointer, pulled in from the right edge.
        assert_eq!(place(1880, 1060, size, screen, 12), (1548, 508));
        // A panel at the top (GNOME, KDE at the top): below the pointer.
        assert_eq!(place(960, 10, size, screen, 12), (780, 22));
        // Near the left edge.
        assert_eq!(place(5, 1000, size, screen, 12), (12, 468));
    }

    #[test]
    fn blur_and_show_debounce_windows_behave_accurately() {
        assert!(!within_ms(0, 100, BLUR_REOPEN_DEBOUNCE_MS));
        assert!(within_ms(1000, 1150, BLUR_REOPEN_DEBOUNCE_MS));
        assert!(!within_ms(1000, 1250, BLUR_REOPEN_DEBOUNCE_MS));
        assert!(within_ms(500, 750, SHOW_BLUR_GRACE_MS));
        assert!(!within_ms(500, 800, SHOW_BLUR_GRACE_MS));
    }
}
