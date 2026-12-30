//! The Nhako Beam desktop app: the Svelte UI in a Tauri window, running the real engine.
//!
//! - `engine.rs` holds the engine and turns the app's `Engine` contract
//!   (`desktop/src/lib/engine/types.ts`) into Tauri commands and events.
//! - `shell.rs` is the desktop part: tray icon, keep running in the background, notifications.
//! - `filemenu.rs` is "Send with Nhako Beam" in Explorer and Files, and the `--send` option.
//! - `popover.rs` is the small window next to the tray icon.
//! - `sound.rs` plays the app's sounds (design/sounds/).

mod engine;
mod filemenu;
mod popover;
mod shell;
mod sound;
mod thumbs;

use std::path::Path;

use tauri::Manager;

/// Started by "start at login": stay in the tray instead of opening the window.
pub const HIDDEN_ARG: &str = "--hidden";

const LOG_FILTER: &str = "info,iroh=warn,iroh_relay=warn,netwatch=warn,portmapper=warn,swarm_discovery=warn";

/// Logs to the terminal and to the log file in the config folder (the Windows app has no terminal,
/// so the file is the only record; Settings > About > Copy diagnostics includes it).
fn init_logging(config_dir: &Path) {
    use tracing_subscriber::{EnvFilter, fmt, prelude::*};
    let file = nhako_core::logfile::install(config_dir);
    let _ = tracing_subscriber::registry()
        .with(EnvFilter::try_from_default_env().unwrap_or_else(|_| LOG_FILTER.into()))
        .with(fmt::layer())
        .with(fmt::layer().with_ansi(false).with_writer(move || file.writer()))
        .try_init();
    install_panic_hook();
}

/// Writes any panic (payload, location, backtrace) to `nhako-beam.log` before aborting/unwinding,
/// so crashes on Windows GUI builds or Linux `.desktop` launches always leave a forensic trace.
fn install_panic_hook() {
    let prev = std::panic::take_hook();
    std::panic::set_hook(Box::new(move |info| {
        let payload = info
            .payload()
            .downcast_ref::<&str>()
            .copied()
            .or_else(|| info.payload().downcast_ref::<String>().map(String::as_str))
            .unwrap_or("unknown panic payload");
        let location = info
            .location()
            .map(|l| format!("{}:{}:{}", l.file(), l.line(), l.column()))
            .unwrap_or_else(|| "unknown location".into());
        let bt = std::backtrace::Backtrace::force_capture();
        tracing::error!(location = %location, payload = %payload, "desktop panic:\n{bt}");
        prev(info);
    }));
}

pub fn run() {
    tauri::Builder::default()
        // A second launch (from the menu or the .desktop file) shows the window that is already
        // running; "Send with Nhako Beam" hands over its files (shell::send_from_file_manager).
        .plugin(tauri_plugin_single_instance::init(|app, args, cwd| {
            let paths = filemenu::send_paths(&args, Path::new(&cwd));
            if paths.is_empty() {
                shell::show_window(app);
            } else {
                app.state::<shell::Shell>().send_from_file_manager(app, paths);
            }
        }))
        .plugin(tauri_plugin_autostart::init(
            tauri_plugin_autostart::MacosLauncher::LaunchAgent,
            Some(vec![HIDDEN_ARG]),
        ))
        .plugin(tauri_plugin_clipboard_manager::init())
        .plugin(tauri_plugin_dialog::init())
        .plugin(tauri_plugin_notification::init())
        .plugin(tauri_plugin_opener::init())
        .setup(|app| {
            app.manage(sound::Sounds::new());
            let config_dir = app.path().app_config_dir()?;
            init_logging(&config_dir);
            tracing::info!(version = %app.package_info().version, "Nhako Beam desktop starting");
            app.manage(engine::Host::new(config_dir.clone()));
            let shell = shell::Shell::load(config_dir);
            shell.setup_file_menu(&app.path().data_dir()?);
            let args: Vec<String> = std::env::args().collect();
            let cwd = std::env::current_dir().unwrap_or_default();
            let send = filemenu::send_paths(&args, &cwd);
            let set_up = shell.set_up();
            app.manage(shell);
            shell::build_tray(app.handle())?;
            // Set up already: receiving starts now, not when the window's page has loaded (at
            // login there's only the tray).
            if set_up {
                engine::start_early(app.handle().clone());
            }
            if !send.is_empty() {
                app.state::<shell::Shell>().send_from_file_manager(app.handle(), send);
            } else if !args.iter().any(|a| a == HIDDEN_ARG) {
                shell::show_window(app.handle());
            }
            Ok(())
        })
        .on_window_event(shell::on_window_event)
        .on_webview_event(shell::on_webview_event)
        .invoke_handler(tauri::generate_handler![
            engine::engine_start,
            engine::engine_stop,
            engine::rescan,
            engine::files_from_paths,
            engine::pick_files,
            engine::pick_folders,
            engine::send_text,
            engine::read_clipboard,
            engine::write_clipboard,
            engine::ask_trust,
            engine::cancel_trust,
            engine::answer_trust,
            engine::share_link,
            engine::stop_link,
            engine::answer_visitor,
            engine::get_update_check,
            engine::set_update_check,
            engine::check_update,
            engine::download_update,
            engine::install_update,
            engine::pick_save_dir,
            engine::send,
            engine::send_many,
            engine::accept,
            engine::decline,
            engine::pause,
            engine::resume,
            engine::cancel,
            engine::retry,
            engine::create_code,
            engine::cancel_code,
            engine::redeem_code,
            engine::set_trusted,
            engine::set_auto_accept,
            engine::revoke_device,
            engine::sync_circle,
            engine::get_auto_accept_max_bytes,
            engine::set_auto_accept_max_bytes,
            engine::rename_self,
            engine::get_self,
            engine::set_save_dir,
            engine::diagnostics,
            engine::get_connection,
            engine::set_connection,
            engine::check_server,
            engine::get_lan_discovery,
            engine::set_lan_discovery,
            engine::get_who_can_send,
            engine::set_who_can_send,
            engine::clear_history,
            shell::open_link,
            shell::firewall_status,
            shell::fix_firewall,
            popover::open_main,
            popover::hand_to_main,
            popover::close_incoming,
            engine::open_received,
            shell::take_send_paths,
            shell::get_file_menu,
            shell::set_file_menu,
            shell::get_background,
            shell::set_background,
            sound::play_sound,
        ])
        .build(tauri::generate_context!())
        .expect("error while building the app")
        .run(|app, event| {
            if let tauri::RunEvent::ExitRequested { api, code, .. } = event {
                // Closing the last window with "keep running" on is not a real exit.
                if code.is_none() && app.state::<shell::Shell>().keep_running() {
                    api.prevent_exit();
                }
            }
        });
}
