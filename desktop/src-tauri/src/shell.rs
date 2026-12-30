//! The desktop part around the engine: the tray icon, keeping the app running when its window is
//! closed (so files can still arrive), and notifications while nobody is looking at the window.

use nhako_core::sync::Locked;
use std::{
    path::{Path, PathBuf},
    sync::{
        Mutex,
        atomic::{AtomicBool, AtomicUsize, Ordering},
    },
};

use serde::{Deserialize, Serialize};
use tauri::{
    AppHandle, Emitter, Manager, Runtime, State, Window, WindowEvent,
    menu::{Menu, MenuItem, PredefinedMenuItem},
    tray::{MouseButton, MouseButtonState, TrayIconBuilder, TrayIconEvent},
};
use tauri_plugin_notification::NotificationExt;
use tracing::warn;

use crate::{
    engine::Host,
    filemenu::{self, MenuState},
    popover,
};

/// Tells the window there are files from `--send` to pick up with `take_send_paths`.
pub const SEND_EVENT: &str = "nhako://send";

const SETTINGS_FILE: &str = "desktop.json";

/// The main window's label (tauri.conf.json).
pub const MAIN: &str = "main";

/// Lock-free window visibility/focus flags updated strictly on the main thread.
/// Read by `on_screen()` and `looking()` from any thread without blocking on GTK/Win32.
static MAIN_VISIBLE: AtomicBool = AtomicBool::new(false);
static MAIN_FOCUSED: AtomicBool = AtomicBool::new(false);
static POPOVER_VISIBLE: AtomicBool = AtomicBool::new(false);
static INCOMING_VISIBLE: AtomicBool = AtomicBool::new(false);

pub(crate) fn set_main_visible(on: bool) {
    MAIN_VISIBLE.store(on, Ordering::Release);
    if !on {
        MAIN_FOCUSED.store(false, Ordering::Release);
    }
}

pub(crate) fn set_main_focused(on: bool) {
    MAIN_FOCUSED.store(on, Ordering::Release);
}

pub(crate) fn set_popover_visible(on: bool) {
    POPOVER_VISIBLE.store(on, Ordering::Release);
}

pub(crate) fn set_incoming_visible(on: bool) {
    INCOMING_VISIBLE.store(on, Ordering::Release);
}

/// Desktop-only settings, saved next to the engine's `state.json`.
#[derive(Debug, Clone, Serialize, Deserialize)]
#[serde(rename_all = "camelCase", default)]
struct Saved {
    /// Closing the window keeps the app in the tray, so devices can still send files.
    keep_running: bool,
    /// The "still running in the tray" notification was shown once already.
    told_about_tray: bool,
    /// The file manager menu was added on first run (Windows), so a later "off" stays off.
    file_menu_offered: bool,
    /// Onboarding is done and the engine has run: it starts with the app, before any window.
    set_up: bool,
}

impl Default for Saved {
    fn default() -> Self {
        Self {
            keep_running: true,
            told_about_tray: false,
            file_menu_offered: false,
            set_up: false,
        }
    }
}

pub struct Shell {
    path: PathBuf,
    keep_running: AtomicBool,
    told_about_tray: AtomicBool,
    file_menu_offered: AtomicBool,
    set_up: AtomicBool,
    /// Files from `--send` the window hasn't picked up yet, and which window they're for.
    send_queue: Mutex<(Vec<PathBuf>, &'static str)>,
}

impl Shell {
    pub fn load(config_dir: PathBuf) -> Self {
        let path = config_dir.join(SETTINGS_FILE);
        let saved: Saved = std::fs::read(&path).ok().and_then(|b| serde_json::from_slice(&b).ok()).unwrap_or_default();
        Self {
            path,
            keep_running: AtomicBool::new(saved.keep_running),
            told_about_tray: AtomicBool::new(saved.told_about_tray),
            file_menu_offered: AtomicBool::new(saved.file_menu_offered),
            set_up: AtomicBool::new(saved.set_up),
            send_queue: Mutex::new((Vec::new(), MAIN)),
        }
    }

    /// Onboarding is done (the engine started once since). Nothing is shown before that but the window.
    pub fn set_up(&self) -> bool {
        self.set_up.load(Ordering::Relaxed)
    }

    pub fn mark_set_up(&self, on: bool) {
        if self.set_up.swap(on, Ordering::Relaxed) != on {
            self.save();
        }
    }

    pub fn keep_running(&self) -> bool {
        self.keep_running.load(Ordering::Relaxed)
    }

    fn save(&self) {
        let saved = Saved {
            keep_running: self.keep_running(),
            told_about_tray: self.told_about_tray.load(Ordering::Relaxed),
            file_menu_offered: self.file_menu_offered.load(Ordering::Relaxed),
            set_up: self.set_up(),
        };
        let write = || -> std::io::Result<()> {
            if let Some(dir) = self.path.parent() {
                std::fs::create_dir_all(dir)?;
            }
            std::fs::write(&self.path, serde_json::to_vec_pretty(&saved)?)
        };
        if let Err(e) = write() {
            warn!("couldn't save the desktop settings: {e}");
        }
    }
}

pub fn show_window<R: Runtime>(app: &AppHandle<R>) {
    let app2 = app.clone();
    let _ = app.run_on_main_thread(move || {
        show_window_on_main(&app2);
    });
}

pub fn show_window_on_main<R: Runtime>(app: &AppHandle<R>) {
    if let Some(w) = app.get_webview_window(MAIN) {
        let _ = w.unminimize();
        let _ = w.show();
        keep_on_screen(&w);
        let _ = w.set_focus();
        set_main_visible(true);
        set_main_focused(true);
        app.state::<Host>().sync_foreground(app);
    }
}

/// A window can come back partly off screen after the displays change. Moves it fully back in.
fn keep_on_screen<R: Runtime>(w: &tauri::WebviewWindow<R>) {
    let (Ok(at), Ok(size), Ok(Some(monitor))) = (w.outer_position(), w.outer_size(), w.current_monitor()) else {
        return;
    };
    let area = monitor.work_area();
    let (left, top) = (area.position.x, area.position.y);
    let x = pull_in(at.x, size.width as i32, left, left + area.size.width as i32);
    let y = pull_in(at.y, size.height as i32, top, top + area.size.height as i32);
    if (x, y) != (at.x, at.y) {
        let _ = w.set_position(tauri::PhysicalPosition::new(x, y));
    }
}

/// Where a window of `len` starting at `at` should start so it ends by `end`, never before `start`.
fn pull_in(at: i32, len: i32, start: i32, end: i32) -> i32 {
    at.min(end - len).max(start)
}

pub fn build_tray<R: Runtime>(app: &AppHandle<R>) -> tauri::Result<()> {
    let open = MenuItem::with_id(app, "open", "Open Beam", true, None::<&str>)?;
    let quit = MenuItem::with_id(app, "quit", "Quit", true, None::<&str>)?;
    let menu = if cfg!(windows) {
        Menu::with_items(app, &[&open, &PredefinedMenuItem::separator(app)?, &quit])?
    } else {
        // Linux panels don't report clicks on the icon, so the popover is in the menu.
        let quick = MenuItem::with_id(app, "quick", "Quick view", true, None::<&str>)?;
        Menu::with_items(app, &[&quick, &open, &PredefinedMenuItem::separator(app)?, &quit])?
    };
    let mut tray = TrayIconBuilder::with_id("main")
        .tooltip("Beam")
        .menu(&menu)
        // Linux SNI/AppIndicator panels do not fire TrayIconEvent::Click, so left-click must open the menu.
        .show_menu_on_left_click(cfg!(not(windows)))
        .on_menu_event(|app, event| match event.id.as_ref() {
            "quick" => popover::toggle(app, None),
            "open" => show_window(app),
            "quit" => quit_app(app.clone()),
            _ => {}
        })
        .on_tray_icon_event(|tray, event| match event {
            // Windows: a click toggles the popover next to the icon, a double click opens the main window.
            TrayIconEvent::Click {
                button: MouseButton::Left,
                button_state: MouseButtonState::Up,
                position,
                ..
            } => popover::toggle(tray.app_handle(), Some(position)),
            TrayIconEvent::DoubleClick { button: MouseButton::Left, .. } => {
                popover::hide(tray.app_handle());
                show_window(tray.app_handle());
            }
            _ => {}
        });
    if let Some(icon) = app.default_window_icon() {
        tray = tray.icon(icon.clone());
    }
    tray.build(app)?;
    Ok(())
}

/// Files dropped on a window: the window may now stage them (see `Host::offered`).
pub fn on_webview_event<R: Runtime>(webview: &tauri::Webview<R>, event: &tauri::WebviewEvent) {
    if let tauri::WebviewEvent::DragDrop(tauri::DragDropEvent::Drop { paths, .. }) = event {
        webview.state::<Host>().offer(paths.iter().cloned());
    }
}

pub fn on_window_event<R: Runtime>(window: &Window<R>, event: &WindowEvent) {
    if let WindowEvent::DragDrop(tauri::DragDropEvent::Drop { paths, .. }) = event {
        window.state::<Host>().offer(paths.iter().cloned());
    }
    if window.label() == popover::LABEL {
        // Like any tray popover: it goes away when you click elsewhere, respecting show-grace and active dialogs.
        match event {
            WindowEvent::Focused(false) => popover::on_blur(window.app_handle()),
            WindowEvent::Focused(true) => {
                set_popover_visible(true);
                window.state::<Host>().sync_foreground(window.app_handle());
            }
            WindowEvent::Destroyed => {
                set_popover_visible(false);
                window.state::<Host>().sync_foreground(window.app_handle());
            }
            _ => {}
        }
        return;
    }
    if window.label() == popover::INCOMING_LABEL {
        // Incoming auto-popup stays visible while active (does not hide on blur).
        if matches!(event, WindowEvent::Destroyed) {
            set_incoming_visible(false);
            window.state::<Host>().sync_foreground(window.app_handle());
        }
        return;
    }
    if window.label() == MAIN {
        match event {
            WindowEvent::Focused(focused) => {
                set_main_focused(*focused);
                if *focused {
                    set_main_visible(true);
                }
                window.state::<Host>().sync_foreground(window.app_handle());
            }
            WindowEvent::Resized(_) => {
                let visible = window.is_visible().unwrap_or(false) && !window.is_minimized().unwrap_or(false);
                set_main_visible(visible);
                window.state::<Host>().sync_foreground(window.app_handle());
            }
            WindowEvent::Destroyed => {
                set_main_visible(false);
                window.state::<Host>().sync_foreground(window.app_handle());
            }
            _ => {}
        }
    }
    let WindowEvent::CloseRequested { api, .. } = event else { return };
    if window.label() != "main" {
        return;
    }
    api.prevent_close();
    let app = window.app_handle();
    let shell = app.state::<Shell>();
    if !shell.keep_running() {
        quit_app(app.clone());
        return;
    }
    let _ = window.hide();
    set_main_visible(false);
    window.state::<Host>().sync_foreground(app);
    if !shell.told_about_tray.swap(true, Ordering::Relaxed) {
        shell.save();
        notify(
            app,
            "Beam is still running",
            "Devices can still send you files. To quit, use Quit in the tray menu.",
        );
    }
}

/// Closes the network properly (so other devices see us leave right away), then exits.
pub fn quit_app<R: Runtime>(app: AppHandle<R>) {
    tauri::async_runtime::spawn(async move {
        if let Some(w) = app.get_webview_window("main") {
            let _ = w.hide();
        }
        app.state::<Host>().stop().await;
        app.exit(0);
    });
}

/// The main window, tray popover, or incoming popup is open (not hidden or minimized).
/// Lock-free and safe to call from any thread (including Tokio workers).
pub fn on_screen<R: Runtime>(_app: &AppHandle<R>) -> bool {
    MAIN_VISIBLE.load(Ordering::Acquire) || POPOVER_VISIBLE.load(Ordering::Acquire) || INCOMING_VISIBLE.load(Ordering::Acquire)
}

pub(crate) fn looking<R: Runtime>(_app: &AppHandle<R>) -> bool {
    MAIN_VISIBLE.load(Ordering::Acquire) && MAIN_FOCUSED.load(Ordering::Acquire)
}

/// Cap concurrent OS notification waiter threads so bursts cannot exhaust OS threads.
const MAX_NOTIFY_THREADS: usize = 8;
static ACTIVE_NOTIFY_THREADS: AtomicUsize = AtomicUsize::new(0);

/// A notification with buttons, unless the window is open and focused. `on_action` gets the
/// button's id, or `default` when the notification itself is clicked (Linux). It waits on its own
/// thread until the notification is answered or closed.
pub fn notify_with_actions<R: Runtime>(
    app: &AppHandle<R>,
    title: &str,
    body: &str,
    actions: &[(&str, &str)],
    on_action: impl FnOnce(&AppHandle<R>, &str) + Send + 'static,
) {
    if looking(app) {
        return;
    }
    #[cfg(any(windows, target_os = "linux"))]
    {
        let mut n = notify_rust::Notification::new();
        n.appname("Beam").summary(title).body(body).auto_icon();
        // The window plays Beam's own sound for it (sound.rs), so the desktop stays quiet.
        // Windows toasts are already silent without a sound name.
        #[cfg(target_os = "linux")]
        n.hint(notify_rust::Hint::SuppressSound(true));
        for (id, label) in actions {
            n.action(id, label);
        }
        // Clicking the notification itself (Linux; Windows has no separate event for it).
        n.action("default", "Open Beam");
        #[cfg(windows)]
        if installed() {
            n.app_id(&app.config().identifier);
        }
        if ACTIVE_NOTIFY_THREADS.fetch_add(1, Ordering::AcqRel) >= MAX_NOTIFY_THREADS {
            ACTIVE_NOTIFY_THREADS.fetch_sub(1, Ordering::AcqRel);
            notify(app, title, body);
            return;
        }
        let app = app.clone();
        std::thread::spawn(move || {
            struct Guard;
            impl Drop for Guard {
                fn drop(&mut self) {
                    ACTIVE_NOTIFY_THREADS.fetch_sub(1, Ordering::AcqRel);
                }
            }
            let _guard = Guard;
            match n.show() {
                Ok(handle) => handle.wait_for_action(|action| on_action(&app, action)),
                Err(e) => warn!("couldn't show a notification: {e}"),
            }
        });
    }
    #[cfg(not(any(windows, target_os = "linux")))]
    {
        let _ = (actions, on_action);
        notify(app, title, body);
    }
}

/// Windows only shows toasts under the app's own name once it's installed (not from target/).
#[cfg(windows)]
fn installed() -> bool {
    let Ok(exe) = tauri::utils::platform::current_exe() else { return false };
    let dir = exe.parent().map(|d| d.display().to_string()).unwrap_or_default();
    !(dir.ends_with("\\target\\debug") || dir.ends_with("\\target\\release"))
}

fn notify<R: Runtime>(app: &AppHandle<R>, title: &str, body: &str) {
    if let Err(e) = app.notification().builder().title(title).body(body).show() {
        warn!("couldn't show a notification: {e}");
    }
}

impl Shell {
    /// Queues files from `--send` (first launch, or a later launch handed over to us) for the
    /// window `label`, and tells it.
    pub fn queue_send<R: Runtime>(&self, app: &AppHandle<R>, paths: Vec<PathBuf>, label: &'static str) {
        if paths.is_empty() {
            return;
        }
        {
            let mut q = self.send_queue.locked();
            if q.1 != label {
                q.0.clear();
            }
            for p in paths {
                if !q.0.contains(&p) {
                    q.0.push(p);
                }
            }
            q.1 = label;
        }
        let _ = app.emit_to(label, SEND_EVENT, ());
    }

    /// "Send with Nhako Beam" in the file manager. With the window open, it asks there where to
    /// send them. Otherwise the tray popover opens next to the pointer with your devices, so the
    /// files go without the whole window (before setup is done, the window shows the setup).
    /// Dispatches all window and cursor queries onto the main thread so `single_instance` IPC
    /// callbacks never touch GTK/Win32 off the main thread.
    pub fn send_from_file_manager<R: Runtime>(&self, app: &AppHandle<R>, paths: Vec<PathBuf>) {
        if paths.is_empty() {
            return;
        }
        let app2 = app.clone();
        let _ = app.run_on_main_thread(move || {
            let shell = app2.state::<Shell>();
            let window_open = app2
                .get_webview_window(MAIN)
                .is_some_and(|w| w.is_visible().unwrap_or(false) && !w.is_minimized().unwrap_or(false));
            if window_open || !shell.set_up() {
                shell.queue_send(&app2, paths, MAIN);
                show_window_on_main(&app2);
            } else {
                let at = app2.cursor_position().unwrap_or_default();
                shell.queue_send(&app2, paths, popover::LABEL);
                popover::show_on_main(&app2, at);
            }
        });
    }

    /// First run on Windows: add "Send with Nhako Beam" to Explorer, as an installed app would.
    /// Linux leaves it to the switch in Settings (an app shouldn't add scripts to Files unasked).
    /// Either way an existing entry is pointed at this copy of the app.
    pub fn setup_file_menu(&self, data_dir: &Path) {
        if cfg!(windows) && !self.file_menu_offered.swap(true, Ordering::Relaxed) {
            if let Err(e) = filemenu::set(data_dir, true) {
                warn!("couldn't add the Explorer menu: {e}");
            }
            self.save();
        }
        filemenu::refresh(data_dir);
    }
}

/// Files from `--send` the window hasn't shown yet, for the window asking (the main window or the
/// popover, whichever they were sent to). Each file is handed out once.
#[tauri::command]
pub fn take_send_paths(window: tauri::WebviewWindow, shell: State<'_, Shell>, host: State<'_, Host>) -> Vec<PathBuf> {
    let paths = {
        let mut q = shell.send_queue.locked();
        if q.1 != window.label() {
            return Vec::new();
        }
        std::mem::take(&mut q.0)
    };
    host.offer(paths.iter().cloned());
    paths
}

#[tauri::command]
pub async fn get_file_menu(app: AppHandle) -> Result<MenuState, String> {
    let dir = app.path().data_dir().map_err(|e| e.to_string())?;
    tauri::async_runtime::spawn_blocking(move || filemenu::state(&dir))
        .await
        .map_err(|e| e.to_string())
}

#[tauri::command]
pub async fn set_file_menu(app: AppHandle, on: bool) -> Result<MenuState, String> {
    let dir = app.path().data_dir().map_err(|e| e.to_string())?;
    tauri::async_runtime::spawn_blocking(move || {
        filemenu::set(&dir, on).map_err(|e| format!("Couldn't change the menu: {e}"))?;
        Ok(filemenu::state(&dir))
    })
    .await
    .map_err(|e| e.to_string())?
}

#[tauri::command]
pub fn get_background(shell: State<'_, Shell>) -> bool {
    shell.keep_running()
}

#[tauri::command]
pub async fn set_background(app: AppHandle, on: bool) {
    let shell = app.state::<Shell>();
    shell.keep_running.store(on, Ordering::Relaxed);
    let _ = tauri::async_runtime::spawn_blocking(move || {
        app.state::<Shell>().save();
    })
    .await;
}

/// Opens a web page in the default browser (the licenses screen links to each project).
#[tauri::command]
pub async fn open_link(app: AppHandle, url: String) -> Result<(), String> {
    use tauri_plugin_opener::OpenerExt;
    if !(url.starts_with("https://") || url.starts_with("http://")) {
        return Err("Only web links can be opened.".into());
    }
    tauri::async_runtime::spawn_blocking(move || app.opener().open_url(url, None::<&str>).map_err(|e| e.to_string()))
        .await
        .map_err(|e| e.to_string())?
}

/// Whether nearby devices can reach this PC through Windows Firewall: false without Nhako Beam's
/// rule, null off Windows (core/src/firewall.rs).
#[tauri::command]
pub async fn firewall_status() -> Option<bool> {
    tauri::async_runtime::spawn_blocking(nhako_core::firewall::rule_present).await.ok().flatten()
}

/// The Home banner's Fix it: one Windows admin prompt that adds the rule. True once it's there.
#[tauri::command]
pub async fn fix_firewall() -> Result<bool, String> {
    let exe = std::env::current_exe().map_err(|e| e.to_string())?;
    tauri::async_runtime::spawn_blocking(move || nhako_core::firewall::allow(&exe))
        .await
        .map_err(|e| e.to_string())?
        .map_err(|e| e.to_string())
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn a_window_past_the_screen_edge_comes_back_in() {
        // KIMA5's main window: 967 tall at y 960 on a 1920 tall screen.
        assert_eq!(pull_in(960, 967, 0, 1920), 953);
        assert_eq!(pull_in(100, 500, 0, 1920), 100, "already on screen");
        assert_eq!(pull_in(-40, 500, 0, 1920), 0);
        assert_eq!(pull_in(2553, 1094, 2560, 3640), 2560, "starts on this screen when it can't fit");
    }

    #[test]
    fn keeps_running_by_default_and_remembers_the_choice() {
        let dir = std::env::temp_dir().join(format!("nhako-shell-{}", std::process::id()));
        let shell = Shell::load(dir.clone());
        assert!(shell.keep_running(), "on by default, so files can arrive with the window closed");
        shell.keep_running.store(false, Ordering::Relaxed);
        shell.save();
        assert!(!Shell::load(dir.clone()).keep_running());
        let _ = std::fs::remove_dir_all(dir);
    }
}
