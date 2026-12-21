//! The tray popover (360 x 520): a compact home next to the tray icon with your devices, what's
//! moving, and "Open Nhako Beam".
//!
//! Windows opens it with a left click on the tray icon. Linux panels don't report tray clicks, so
//! it's the first item in the tray menu there, and it opens next to the pointer. "Send with Nhako
//! Beam" in the file manager opens it too while the main window is closed, to pick a device. It's the same
//! Svelte app (`index.html?view=popover`), on the same engine events as the main window.

use std::{
    path::PathBuf,
    sync::atomic::{AtomicU64, Ordering},
    time::Duration,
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
/// Reclaim the hidden tray popover WebView after 60s of inactivity.
const POPOVER_IDLE_DESTROY_SECS: u64 = 60;

static POPOVER_GEN: AtomicU64 = AtomicU64::new(0);

/// Opens the popover next to `at` (the pointer, in physical pixels), or hides it if it's showing.
pub fn toggle<R: Runtime>(app: &AppHandle<R>, at: PhysicalPosition<f64>) {
    if let Some(w) = app.get_webview_window(LABEL)
        && w.is_visible().unwrap_or(false)
    {
        hide(app);
        return;
    }
    show(app, at);
}

/// Opens the popover next to `at`, or moves it there if it's open already.
pub fn show<R: Runtime>(app: &AppHandle<R>, at: PhysicalPosition<f64>) {
    POPOVER_GEN.fetch_add(1, Ordering::Relaxed);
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
                shell::show_window(app);
                return;
            }
        },
    };
    if let Ok(Some(monitor)) = app.monitor_from_point(at.x, at.y) {
        let scale = monitor.scale_factor();
        let (w, h) = ((WIDTH * scale) as i32, (HEIGHT * scale) as i32);
        let area = monitor.work_area();
        let (left, top) = (area.position.x, area.position.y);
        let (right, bottom) = (left + area.size.width as i32, top + area.size.height as i32);
        let gap = (GAP as f64 * scale) as i32;
        let (x, y) = place(at.x as i32, at.y as i32, (w, h), (left, top, right, bottom), gap);
        let _ = window.set_position(PhysicalPosition::new(x, y));
    }
    let _ = window.show();
    let _ = window.set_focus();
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
    if let Some(w) = app.get_webview_window(LABEL) {
        let _ = w.hide();
        app.state::<crate::engine::Host>().sync_foreground(app);
        schedule_popover_destroy(app.clone());
    }
}

/// Schedules destruction of the hidden tray popover WebView after idle timeout to reclaim RAM.
pub fn schedule_popover_destroy<R: Runtime>(app: AppHandle<R>) {
    let epoch = POPOVER_GEN.fetch_add(1, Ordering::Relaxed) + 1;
    tauri::async_runtime::spawn(async move {
        tokio::time::sleep(Duration::from_secs(POPOVER_IDLE_DESTROY_SECS)).await;
        if POPOVER_GEN.load(Ordering::Relaxed) != epoch {
            return;
        }
        if let Some(w) = app.get_webview_window(LABEL)
            && !w.is_visible().unwrap_or(false)
        {
            let _ = w.destroy();
        }
    });
}

/// Shows the Blip-style auto-popup with preview and live progress at the bottom-right corner.
/// Never steals keyboard focus from the user's active app.
/// Returns `true` if the popup was shown, `false` if skipped (main window or tray popover visible) or failed.
pub fn show_incoming<R: Runtime>(app: &AppHandle<R>, _focus: bool) -> bool {
    if shell::looking(app) || app.get_webview_window(LABEL).is_some_and(|w| w.is_visible().unwrap_or(false)) {
        return false;
    }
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
    app.state::<crate::engine::Host>().sync_foreground(app);
    true
}

/// Closes and destroys the incoming auto-popup window so it holds zero RAM when idle.
/// Async + dispatched onto the main thread after returning so destroying the calling WebView
/// never deadlocks re-entrantly inside GTK/WebKitGTK IPC unwinding.
#[tauri::command]
pub async fn close_incoming(app: AppHandle) {
    let app2 = app.clone();
    let _ = app.run_on_main_thread(move || {
        if let Some(w) = app2.get_webview_window(INCOMING_LABEL) {
            let _ = w.destroy();
        }
        app2.state::<crate::engine::Host>().sync_foreground(&app2);
    });
}

/// "Open Beam" in the popover.
#[tauri::command]
pub async fn open_main(app: AppHandle) {
    let app2 = app.clone();
    let _ = app.run_on_main_thread(move || {
        hide(&app2);
        shell::show_window(&app2);
    });
}

/// Files dropped on the popover but not on a device: the main window asks where to send them.
/// Only paths previously offered by the OS drop/dialog event are accepted.
#[tauri::command]
pub async fn hand_to_main(app: AppHandle, paths: Vec<PathBuf>) {
    hide(&app);
    let host = app.state::<crate::engine::Host>();
    let mut allowed = Vec::new();
    for p in paths {
        if host.take_offered(&p).await {
            allowed.push(p);
        }
    }
    if !allowed.is_empty() {
        app.state::<shell::Shell>().queue_send(&app, allowed, shell::MAIN);
    }
    shell::show_window(&app);
}

#[cfg(test)]
mod tests {
    use super::place;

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
}
