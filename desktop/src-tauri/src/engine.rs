//! The engine bridge. Each command here is one method of the app's `Engine` contract, and every
//! engine event goes to the window as `nhako://event` with the same JSON the mock engine produces.
//!
//! Every command is `async`: Tauri runs plain commands on the main thread, outside the async
//! runtime, and many engine methods start background tasks that need it.

use crate::thumbs;
use nhako_core::sync::Locked;
use std::{
    collections::{HashMap, HashSet},
    path::{Path, PathBuf},
    sync::{
        Mutex,
        atomic::{AtomicU64, Ordering},
    },
    time::Duration,
};

use nhako_core::{
    Connection, Engine, EngineConfig, EngineEvent, FileItem, IncomingRequest, LinkShare, Network, Outgoing, OwnServer, PairingCode, RedeemResult, ServerCheck,
    Snapshot, Transfer, TransferDirection, TransferStatus, VisitorState, WhoCanSend, check_server as check, engine_limits, files,
    store::{self, Store},
    text,
    wire::Thumb,
};
use serde::Serialize;
use tauri::{AppHandle, Emitter, Manager, State, async_runtime::JoinHandle};
use tauri_plugin_clipboard_manager::ClipboardExt;
use tauri_plugin_dialog::DialogExt;
use tauri_plugin_opener::OpenerExt;
use tokio::sync::broadcast::error::RecvError;
use tracing::warn;

use crate::shell;

/// Every engine event, as JSON.
pub const EVENT: &str = "nhako://event";
/// The window should redraw from this snapshot (after the engine restarted, or the window fell behind).
pub const RESYNC: &str = "nhako://resync";

pub struct Host {
    config_dir: PathBuf,
    engine: Mutex<Option<Engine>>,
    forward: Mutex<Option<JoinHandle<()>>>,
    /// Starting, stopping and restarting happen one at a time.
    lifecycle: tokio::sync::Mutex<()>,
    /// Files the window picked or dropped: the app only sees ids, the engine needs paths (and,
    /// for a file inside a folder being sent, the folder it's in).
    files: Mutex<HashMap<String, (PathBuf, Option<String>)>>,
    /// Previews of staged photos, by the same ids, sent with the request.
    thumbs: Mutex<HashMap<String, Thumb>>,
    file_seq: AtomicU64,
    /// Paths you handed the app yourself for sending (file dialog, drop, "Send with Nhako Beam").
    /// Kept separate from `offered_save_dir` so save-folder choices can never authorize sending.
    offered: Mutex<HashSet<PathBuf>>,
    /// Save-directory paths chosen via `pick_save_dir`, accepted only by `set_save_dir`.
    offered_save_dir: Mutex<HashSet<PathBuf>>,
    /// Set by the real-app test (`NHAKO_TEST_ANY_PATH=1`), which can't drag real files in.
    any_path: bool,
    /// Last visibility state reported to the engine (updated on window events, no polling).
    on_screen: Mutex<Option<bool>>,
    /// Path and SHA-256 digest of the most recent SHA-256 + minisign verified update installer.
    verified_update: Mutex<Option<(PathBuf, [u8; 32])>>,
}

impl Host {
    pub fn new(config_dir: PathBuf) -> Self {
        Self {
            config_dir,
            engine: Mutex::new(None),
            forward: Mutex::new(None),
            lifecycle: tokio::sync::Mutex::new(()),
            files: Mutex::new(HashMap::new()),
            thumbs: Mutex::new(HashMap::new()),
            file_seq: AtomicU64::new(0),
            offered: Mutex::new(HashSet::new()),
            offered_save_dir: Mutex::new(HashSet::new()),
            any_path: std::env::var_os("NHAKO_TEST_ANY_PATH").is_some_and(|v| v == "1"),
            on_screen: Mutex::new(None),
            verified_update: Mutex::new(None),
        }
    }

    /// Tells the engine whether any app window is visible on screen, driven by window events.
    pub fn sync_foreground<R: tauri::Runtime>(&self, app: &AppHandle<R>) {
        let now = shell::on_screen(app);
        let changed = {
            let mut slot = self.on_screen.locked();
            if *slot == Some(now) {
                false
            } else {
                *slot = Some(now);
                true
            }
        };
        if changed && let Some(engine) = self.engine.locked().clone() {
            engine.set_foreground(now);
        }
    }

    /// Remembers paths you handed the app yourself (see `offered`).
    pub fn offer(&self, paths: impl IntoIterator<Item = PathBuf>) {
        let mut offered = self.offered.locked();
        // Drops that never get staged shouldn't pile up for ever.
        if offered.len() > 10_000 {
            offered.clear();
        }
        offered.extend(paths);
    }

    /// Remembers a save-folder path chosen via `pick_save_dir`.
    pub fn offer_save_dir(&self, dir: PathBuf) {
        let mut offered = self.offered_save_dir.locked();
        if offered.len() > 64 {
            offered.clear();
        }
        offered.insert(dir);
    }

    pub(crate) fn take_offered_save_dir(&self, dir: &Path) -> bool {
        if self.any_path {
            return true;
        }
        self.offered_save_dir.locked().remove(dir)
    }

    /// Takes `path` out of the offered set. A drop reaches the window through an event, so its
    /// paths may still be on their way here: wait a moment for them.
    pub(crate) async fn take_offered(&self, path: &Path) -> bool {
        if self.any_path {
            return true;
        }
        for _ in 0..20 {
            if self.offered.locked().remove(path) {
                return true;
            }
            tokio::time::sleep(Duration::from_millis(50)).await;
        }
        warn!("refused a path the window wasn't given: {}", path.display());
        false
    }

    /// Takes `path` out of the offered set, or accepts it if it is already staged in `Host::files`
    /// (e.g. Popover handing file-manager files to the main window via `hand_to_main`).
    pub(crate) async fn take_offered_or_staged(&self, path: &Path) -> bool {
        if self.any_path {
            return true;
        }
        if self.offered.locked().remove(path) {
            return true;
        }
        if self.files.locked().values().any(|(p, _)| p == path) {
            return true;
        }
        self.take_offered(path).await
    }

    /// True while any incoming request or non-final receive transfer is active.
    pub(crate) fn has_active_receive(&self) -> bool {
        let Some(engine) = self.running() else { return false };
        if !engine.requests().is_empty() {
            return true;
        }
        engine
            .transfers()
            .iter()
            .any(|t| t.direction == TransferDirection::Receive && !t.status.is_final())
    }

    fn running(&self) -> Option<Engine> {
        self.engine.locked().clone()
    }

    fn engine(&self) -> Result<Engine, String> {
        self.running().ok_or_else(|| "Beam is still starting. Try again in a moment.".to_string())
    }

    /// The saved settings, read straight from disk while the engine isn't running (during onboarding).
    /// Only call it with `lifecycle` held: the first open creates the device key, and two at once
    /// could read a half-written key or make two keys.
    fn store(&self) -> Result<Store, String> {
        Store::open(&self.config_dir, store::default_save_dir()).map_err(|e| format!("Couldn't read the settings: {e}"))
    }

    /// Uses the running engine, or the saved settings on disk when it isn't running. Holds
    /// `lifecycle`, so the engine can't start (and open the same files) halfway through.
    async fn settings<T>(&self, running: impl FnOnce(&Engine) -> T, stored: impl FnOnce(&mut Store) -> Result<T, String>) -> Result<T, String> {
        let _g = self.lifecycle.lock().await;
        match self.running() {
            Some(e) => Ok(running(&e)),
            None => stored(&mut self.store()?),
        }
    }

    async fn start(&self, app: &AppHandle) -> Result<Engine, String> {
        let engine = Engine::start(EngineConfig::new(&self.config_dir)).await.map_err(|e| e.to_string())?;
        let task = tauri::async_runtime::spawn(forward(app.clone(), engine.clone()));
        *self.forward.locked() = Some(task);
        *self.engine.locked() = Some(engine.clone());
        Ok(engine)
    }

    pub async fn stop(&self) {
        let _g = self.lifecycle.lock().await;
        self.stop_locked().await;
    }

    /// Saves a setting that only takes effect when the engine starts, then restarts it (refused
    /// while transfers are running). Without a running engine, it's written to disk for next time.
    async fn save_and_restart(
        &self,
        app: &AppHandle,
        running: impl FnOnce(&Engine) -> Result<(), String>,
        stored: impl FnOnce(&mut Store),
    ) -> Result<(), String> {
        let _g = self.lifecycle.lock().await;
        let Some(engine) = self.running() else {
            let mut s = self.store()?;
            stored(&mut s);
            return s.save().map_err(|e| e.to_string());
        };
        if engine.transfers().iter().any(|t| !t.status.is_final()) {
            return Err("Wait for the transfers in progress to finish (or cancel them), then save again.".into());
        }
        running(&engine)?;
        self.stop_locked().await;
        let engine = self.start(app).await?;
        let _ = app.emit(RESYNC, engine.snapshot());
        Ok(())
    }

    async fn stop_locked(&self) {
        if let Some(task) = self.forward.locked().take() {
            task.abort();
        }
        let engine = self.engine.locked().take();
        if let Some(e) = engine {
            let _ = tokio::time::timeout(Duration::from_secs(4), e.stop()).await;
        }
    }
}

/// Passes engine events to the window, and raises a notification when the window isn't looked at.
async fn forward(app: AppHandle, engine: Engine) {
    let mut events = engine.subscribe();
    let mut notified = HashSet::new();
    app.state::<Host>().sync_foreground(&app);
    loop {
        match events.recv().await {
            Ok(event) => {
                if let EngineEvent::UpdateReady { path, .. } = &event {
                    let p = PathBuf::from(path);
                    match nhako_core::update::hash_regular_file(&p) {
                        Ok(digest) => *app.state::<Host>().verified_update.locked() = Some((p, digest)),
                        Err(e) => warn!("couldn't hash verified update installer: {e}"),
                    }
                }
                if notified.len() > 500 {
                    notified.clear();
                }
                notify(&app, &engine, &event, &mut notified);
                let _ = app.emit(EVENT, &event);
            }
            Err(RecvError::Lagged(_)) => {
                let _ = app.emit(RESYNC, engine.snapshot());
            }
            Err(RecvError::Closed) => break,
        }
    }
}

fn notify(app: &AppHandle, engine: &Engine, event: &EngineEvent, notified: &mut HashSet<String>) {
    let name = |id: &str| {
        engine
            .devices()
            .into_iter()
            .find(|d| d.id == id)
            .map(|d| d.name)
            .unwrap_or_else(|| "A device".into())
    };
    match event {
        EngineEvent::Incoming { request } => {
            // Spawn window creation off the event-forwarding loop so GTK WebView creation never
            // stalls nhako://event delivery to the main window.
            let app_clone = app.clone();
            let id = request.id.clone();
            let title = incoming_title(&name(&request.device_id), request);
            let body = match &request.text {
                Some(t) => preview(t),
                None => "Accept to save it in your Beam folder.".into(),
            };
            tauri::async_runtime::spawn(async move {
                if crate::popover::show_incoming_async(&app_clone, true).await {
                    return;
                }
                shell::notify_with_actions(
                    &app_clone,
                    &title,
                    &body,
                    &[("accept", "Accept"), ("decline", "Decline")],
                    move |app, action| answer_from_notification(app, &id, action),
                );
            });
        }
        EngineEvent::Transfer { transfer }
            if transfer.direction == TransferDirection::Receive
                && matches!(transfer.status, TransferStatus::Connecting | TransferStatus::Transferring)
                && notified.insert(format!("popup-{}", transfer.id)) =>
        {
            let auto = engine.devices().iter().any(|d| d.id == transfer.device_id && d.auto_accept);
            if auto {
                let app_clone = app.clone();
                tauri::async_runtime::spawn(async move {
                    crate::popover::show_incoming_async(&app_clone, false).await;
                });
            }
        }
        // Text from your own devices with "Accept files automatically" on goes straight to the
        // clipboard; the window shows the same toast when it's open. Text you accepted on a card
        // is copied from there.
        EngineEvent::Transfer { transfer }
            if transfer.direction == TransferDirection::Receive
                && transfer.status == TransferStatus::Done
                && transfer.text.is_some()
                && notified.insert(transfer.id.clone()) =>
        {
            let auto = engine.devices().iter().any(|d| d.id == transfer.device_id && d.auto_accept);
            if !auto {
                return;
            }
            let body = transfer.text.clone().unwrap_or_default();
            if let Err(e) = app.clipboard().write_text(body.clone()) {
                warn!("couldn't copy received text: {e}");
                return;
            }
            let link = text::is_link(&body).then(|| body.trim().to_string());
            let actions: &[(&str, &str)] = if link.is_some() { &[("open", "Open link")] } else { &[] };
            shell::notify_with_actions(
                app,
                &format!("Copied {} from {}", text_phrase(transfer), name(&transfer.device_id)),
                &preview(&body),
                actions,
                move |app, action| match (action, &link) {
                    ("open", Some(url)) => {
                        let _ = app.opener().open_url(url, None::<&str>);
                    }
                    ("default", _) => shell::show_window(app),
                    _ => {}
                },
            );
        }
        // A browser opened a shared link: let it in from here, with the window hidden too.
        EngineEvent::LinkShare { share: Some(share) } => {
            for v in &share.visitors {
                if v.state != VisitorState::Asking || !notified.insert(format!("visitor {}", v.id)) {
                    continue;
                }
                let id = v.id.clone();
                shell::notify_with_actions(
                    app,
                    &format!("{} wants to download what you shared", v.label),
                    &format!("From {} on this network.", v.address),
                    &[("allow", "Let in"), ("deny", "No")],
                    move |app, action| match action {
                        "allow" | "deny" => {
                            if let Some(engine) = app.state::<Host>().running() {
                                engine.answer_visitor(&id, action == "allow");
                            }
                        }
                        "default" => shell::show_window(app),
                        _ => {}
                    },
                );
            }
        }
        EngineEvent::TrustAsk { request } => {
            shell::notify_with_actions(
                app,
                &format!("{} wants to add this computer to its devices", name(&request.device_id)),
                "Open Beam to check that both screens show the same code.",
                &[],
                |app, action| {
                    if action == "default" {
                        shell::show_window(app);
                    }
                },
            );
        }
        // Once per transfer: a finished transfer can be reported more than once.
        EngineEvent::Transfer { transfer }
            if transfer.direction == TransferDirection::Receive && transfer.status == TransferStatus::Done && notified.insert(transfer.id.clone()) =>
        {
            let what = match top_folder(&transfer.files) {
                Some(folder) => format!("the folder {folder}"),
                None => files_phrase(transfer.files.len(), transfer.files.first().map(|f| f.name.as_str())),
            };
            let id = transfer.id.clone();
            shell::notify_with_actions(
                app,
                &format!("Got {what} from {}", name(&transfer.device_id)),
                "Saved to your Beam folder.",
                &[("open", "Open"), ("reveal", "Show in folder")],
                move |app, action| match action {
                    "open" | "reveal" => {
                        if let Some(engine) = app.state::<Host>().running()
                            && let Err(e) = open_saved(app, &engine, &id, action == "reveal")
                        {
                            warn!("{e}");
                            shell::show_window(app);
                        }
                    }
                    "default" => shell::show_window(app),
                    _ => {}
                },
            );
        }
        _ => {}
    }
}

/// Accept or Decline on a request's notification. A request that was already answered, withdrawn
/// or timed out opens the window instead, so nothing happens silently.
fn answer_from_notification(app: &AppHandle, request_id: &str, action: &str) {
    let engine = app.state::<Host>().running();
    let pending = engine.as_ref().is_some_and(|e| e.requests().iter().any(|r| r.id == request_id));
    match (action, engine) {
        ("accept", Some(e)) if pending => {
            e.accept(request_id, false, false);
        }
        ("decline", Some(e)) if pending => e.decline(request_id),
        ("__closed", _) => {}
        _ => shell::show_window(app),
    }
}

fn incoming_title(device: &str, r: &IncomingRequest) -> String {
    let what = match &r.text {
        Some(t) if text::is_link(t) => "a link".to_string(),
        Some(_) => "some text".to_string(),
        None => match top_folder(&r.files) {
            Some(folder) => format!("the folder {folder}"),
            None => files_phrase(r.files.len(), r.files.first().map(|f| f.name.as_str())),
        },
    };
    format!("{device} wants to send you {what}")
}

fn text_phrase(t: &Transfer) -> &'static str {
    if t.text.as_deref().is_some_and(text::is_link) { "a link" } else { "text" }
}

/// The first line or so of a text, for a notification.
fn preview(t: &str) -> String {
    let line = t.trim().lines().next().unwrap_or_default();
    let short: String = line.chars().take(80).collect();
    if short.len() < t.trim().len() { format!("{short}…") } else { short }
}

/// The one folder every file is in, when a single folder was sent.
fn top_folder(files: &[FileItem]) -> Option<&str> {
    let first = files.first()?.folder.as_deref()?.split('/').next()?;
    files
        .iter()
        .all(|f| f.folder.as_deref().and_then(|d| d.split('/').next()) == Some(first))
        .then_some(first)
}

fn files_phrase(n: usize, first: Option<&str>) -> String {
    match (n, first) {
        (1, Some(name)) => name.to_string(),
        (n, _) => format!("{n} files"),
    }
}

// ---------- Starting ----------

/// What the window needs when it loads.
#[derive(Serialize)]
#[serde(rename_all = "camelCase")]
pub struct Started {
    snapshot: Snapshot,
    me: SelfInfo,
}

#[derive(Serialize)]
#[serde(rename_all = "camelCase")]
pub struct SelfInfo {
    name: String,
    save_dir: String,
    fingerprint: Option<String>,
    version: String,
}

/// Starts the engine (once). `name` is the name picked during onboarding, saved before the
/// network starts so other devices never see a default name.
#[tauri::command]
pub async fn engine_start(app: AppHandle, host: State<'_, Host>, name: Option<String>) -> Result<Started, String> {
    let _g = host.lifecycle.lock().await;
    if let Some(name) = name.map(|n| nhako_core::text::device_name(&n)).filter(|n| !n.is_empty())
        && host.running().is_none()
    {
        let mut s = host.store()?;
        s.state.name = name;
        s.save().map_err(|e| e.to_string())?;
    }
    let engine = match host.running() {
        Some(e) => e,
        None => host.start(&app).await?,
    };
    app.state::<shell::Shell>().mark_set_up(true);
    Ok(Started {
        snapshot: engine.snapshot(),
        me: self_info(&app, &engine),
    })
}

/// Reset onboarding: the engine stops, and doesn't start with the app until setup is done again.
#[tauri::command]
pub async fn engine_stop(app: AppHandle, host: State<'_, Host>) -> Result<(), String> {
    host.stop().await;
    app.state::<shell::Shell>().mark_set_up(false);
    Ok(())
}

/// Starts the engine as the app starts, without waiting for a window to ask (`engine_start` then
/// finds it running). Only once set up: before that, onboarding names the device first.
pub fn start_early(app: AppHandle) {
    tauri::async_runtime::spawn(async move {
        let host = app.state::<Host>();
        let _g = host.lifecycle.lock().await;
        if host.running().is_none()
            && let Err(e) = host.start(&app).await
        {
            warn!("couldn't start the engine: {e}");
        }
    });
}

fn self_info(app: &AppHandle, engine: &Engine) -> SelfInfo {
    let me = engine.me();
    SelfInfo {
        name: me.name,
        save_dir: me.save_dir.to_string_lossy().into_owned(),
        fingerprint: Some(me.fingerprint),
        version: app.package_info().version.to_string(),
    }
}

#[tauri::command]
pub async fn get_self(app: AppHandle, host: State<'_, Host>) -> Result<SelfInfo, String> {
    host.settings(
        |e| self_info(&app, e),
        |s| {
            Ok(SelfInfo {
                name: s.state.name.clone(),
                save_dir: s.state.save_dir.to_string_lossy().into_owned(),
                fingerprint: None,
                version: app.package_info().version.to_string(),
            })
        },
    )
    .await
}

// ---------- Files ----------

#[derive(Serialize)]
#[serde(rename_all = "camelCase")]
pub struct Picked {
    files: Vec<FileItem>,
    /// Things that couldn't be read, and empty folders.
    skipped: usize,
}

/// Turns dropped paths, or files from "Send with Nhako Beam", into the app's file items. Only
/// paths you handed the app yourself are taken (see `Host::offered`); others count as skipped.
#[tauri::command]
pub async fn files_from_paths(host: State<'_, Host>, paths: Vec<PathBuf>) -> Result<Picked, String> {
    let mut allowed = Vec::new();
    let mut refused = 0;
    for p in paths {
        if host.take_offered(&p).await {
            allowed.push(p);
        } else {
            refused += 1;
        }
    }
    let mut picked = stage(&host, allowed).await;
    picked.skipped += refused;
    Ok(picked)
}

/// The native "choose files" dialog, over the window that asked. `None` when cancelled.
#[tauri::command]
pub async fn pick_files(window: tauri::Window, host: State<'_, Host>) -> Result<Option<Picked>, String> {
    let _dialog_guard = (window.label() == crate::popover::LABEL).then(crate::popover::dialog_guard);
    let (tx, rx) = tokio::sync::oneshot::channel();
    window
        .dialog()
        .file()
        .set_parent(&window)
        .set_title("Choose files to send")
        .pick_files(move |p| {
            let _ = tx.send(p);
        });
    let paths: Vec<PathBuf> = rx
        .await
        .ok()
        .flatten()
        .unwrap_or_default()
        .into_iter()
        .filter_map(|p| p.into_path().ok())
        .collect();
    Ok(if paths.is_empty() { None } else { Some(stage(&host, paths).await) })
}

/// The native "choose folder" dialog for folders to send, over the window that asked. `None`
/// when cancelled.
#[tauri::command]
pub async fn pick_folders(window: tauri::Window, host: State<'_, Host>) -> Result<Option<Picked>, String> {
    let _dialog_guard = (window.label() == crate::popover::LABEL).then(crate::popover::dialog_guard);
    let (tx, rx) = tokio::sync::oneshot::channel();
    window
        .dialog()
        .file()
        .set_parent(&window)
        .set_title("Choose folders to send")
        .pick_folders(move |p| {
            let _ = tx.send(p);
        });
    let paths: Vec<PathBuf> = rx
        .await
        .ok()
        .flatten()
        .unwrap_or_default()
        .into_iter()
        .filter_map(|p| p.into_path().ok())
        .collect();
    Ok(if paths.is_empty() { None } else { Some(stage(&host, paths).await) })
}

/// The native "choose folder" dialog for where received files go, starting at `current`.
/// The chosen folder can then be saved with `set_save_dir`. `None` when cancelled.
#[tauri::command]
pub async fn pick_save_dir(window: tauri::Window, host: State<'_, Host>, current: Option<PathBuf>) -> Result<Option<PathBuf>, String> {
    let (tx, rx) = tokio::sync::oneshot::channel();
    let mut dialog = window.dialog().file().set_parent(&window).set_title("Where should received files go?");
    if let Some(dir) = current.filter(|d| d.is_dir()) {
        dialog = dialog.set_directory(dir);
    }
    dialog.pick_folder(move |p| {
        let _ = tx.send(p);
    });
    let dir = rx.await.ok().flatten().and_then(|p| p.into_path().ok());
    if let Some(dir) = &dir {
        host.offer_save_dir(dir.clone());
    }
    Ok(dir)
}

/// Reads what the paths are (files, or folders and everything inside), off the async threads:
/// a big folder takes a while. Then gives each file an id the page can send by.
async fn stage(host: &Host, paths: Vec<PathBuf>) -> Picked {
    // Previews of the first few photos too, while still off the async threads.
    let (found, skipped, previews) = tokio::task::spawn_blocking(move || {
        let (found, skipped) = scan(paths);
        let named: Vec<(String, String)> = found
            .iter()
            .map(|(p, _, _)| {
                let name = p.file_name().map(|n| n.to_string_lossy().into_owned()).unwrap_or_else(|| "file".into());
                let mime = files::mime_for(&name);
                (name, mime)
            })
            .collect();
        let list: Vec<(&std::path::Path, &str, u64)> = found
            .iter()
            .zip(&named)
            .map(|((p, size, _), (_, mime))| (p.as_path(), mime.as_str(), *size))
            .collect();
        let previews: HashMap<usize, Thumb> = thumbs::make(&list).into_iter().collect();
        (found.into_iter().zip(named).collect::<Vec<_>>(), skipped, previews)
    })
    .await
    .unwrap_or_default();
    let mut known = host.files.locked();
    let mut kept = host.thumbs.locked();
    // Bound abandoned staging caches in long-running tray instances.
    if known.len() + found.len() > 20_000 {
        known.clear();
    }
    if kept.len() + previews.len() > 256 {
        kept.clear();
    }
    let files = found
        .into_iter()
        .enumerate()
        .map(|(i, ((p, size, folder), (name, mime)))| {
            let id = format!("p{}", host.file_seq.fetch_add(1, Ordering::Relaxed));
            known.insert(id.clone(), (p, folder.clone()));
            let thumb = previews.get(&i).map(|t| {
                kept.insert(id.clone(), t.clone());
                thumbs::data_url(t)
            });
            FileItem {
                id,
                mime,
                name,
                size,
                folder,
                thumb,
            }
        })
        .collect();
    Picked { files, skipped }
}

/// Each file with its size and folder, and how many paths couldn't be read (or were empty folders).
fn scan(paths: Vec<PathBuf>) -> (Vec<(PathBuf, u64, Option<String>)>, usize) {
    let mut out = Vec::new();
    let mut skipped = 0;
    for p in paths {
        match std::fs::metadata(&p) {
            Ok(m) if m.is_file() => out.push((p, m.len(), None)),
            // A folder goes with everything inside it, keeping its shape.
            Ok(m) if m.is_dir() => match files::walk_folder(&p, engine_limits::FILES_MAX) {
                Ok(inside) if !inside.is_empty() => {
                    for (file, folder) in inside {
                        match std::fs::metadata(&file) {
                            Ok(m) => out.push((file, m.len(), Some(folder))),
                            Err(_) => skipped += 1,
                        }
                    }
                }
                _ => skipped += 1,
            },
            _ => skipped += 1,
        }
    }
    (out, skipped)
}

/// The staged files for these ids, or `None` when one isn't known (any more).
fn outgoing(host: &Host, ids: &[String]) -> Option<Vec<Outgoing>> {
    let known = host.files.locked();
    let thumbs = host.thumbs.locked();
    ids.iter()
        .map(|id| {
            known.get(id).cloned().map(|(path, folder)| Outgoing {
                name: path.file_name().map(|n| n.to_string_lossy().into_owned()).unwrap_or_else(|| "file".into()),
                path,
                folder,
                thumb: thumbs.get(id).cloned(),
            })
        })
        .collect()
}

/// Files the engine has taken (sent, or shared with a link) aren't staged any more: the page
/// lets go of them too, and a retry goes through the engine, which keeps its own paths.
fn forget(host: &Host, ids: &[String]) {
    let mut known = host.files.locked();
    let mut thumbs = host.thumbs.locked();
    for id in ids {
        known.remove(id);
        thumbs.remove(id);
    }
}

#[tauri::command]
pub async fn send(host: State<'_, Host>, device_id: String, file_ids: Vec<String>) -> Result<String, String> {
    let out = outgoing(&host, &file_ids).ok_or("Some of those files can't be found any more. Add them again.")?;
    let id = host.engine()?.send_files(&device_id, &out).map_err(|e| match e {
        nhako_core::EngineError::File { path, .. } => format!("Couldn't read {}. It may have been moved or deleted.", display_name(&path)),
        nhako_core::EngineError::UnknownDevice => "That device isn't known any more.".into(),
        other => other.to_string(),
    })?;
    forget(&host, &file_ids);
    Ok(id)
}

/// One device's part of a send to several: its transfer id, or why it didn't start.
#[derive(serde::Serialize)]
#[serde(rename_all = "camelCase")]
pub struct SentTo {
    device_id: String,
    #[serde(skip_serializing_if = "Option::is_none")]
    id: Option<String>,
    #[serde(skip_serializing_if = "Option::is_none")]
    error: Option<String>,
}

/// Sends the same staged files to several devices, side by side. One device failing to start
/// doesn't stop the others. The files stay staged until every device has been given them.
#[tauri::command]
pub async fn send_many(host: State<'_, Host>, device_ids: Vec<String>, file_ids: Vec<String>) -> Result<Vec<SentTo>, String> {
    let out = outgoing(&host, &file_ids).ok_or("Some of those files can't be found any more. Add them again.")?;
    let engine = host.engine()?;
    let sent: Vec<SentTo> = device_ids
        .into_iter()
        .map(|device_id| match engine.send_files(&device_id, &out) {
            Ok(id) => SentTo {
                device_id,
                id: Some(id),
                error: None,
            },
            Err(e) => SentTo {
                device_id,
                id: None,
                error: Some(match e {
                    nhako_core::EngineError::File { path, .. } => format!("Couldn't read {}. It may have been moved or deleted.", display_name(&path)),
                    nhako_core::EngineError::UnknownDevice => "That device isn't known any more.".into(),
                    other => other.to_string(),
                }),
            },
        })
        .collect();
    if sent.iter().any(|s| s.id.is_some()) {
        forget(&host, &file_ids);
    }
    Ok(sent)
}

/// Sends text: a note, a link, a clipboard. Returns the transfer id.
#[tauri::command]
pub async fn send_text(host: State<'_, Host>, device_id: String, text: String) -> Result<String, String> {
    host.engine()?.send_text(&device_id, &text).map_err(|e| match e {
        nhako_core::EngineError::TextTooLong => "That's too long to send as text. Save it in a file and send that.".into(),
        nhako_core::EngineError::NoFiles => "There's nothing to send.".into(),
        nhako_core::EngineError::UnknownDevice => "That device isn't known any more.".into(),
        other => other.to_string(),
    })
}

/// Shares the staged files (and or text) with a link, for a device without the app.
#[tauri::command]
pub async fn share_link(host: State<'_, Host>, file_ids: Vec<String>, text: Option<String>) -> Result<LinkShare, String> {
    let out = outgoing(&host, &file_ids).ok_or("Some of those files can't be found any more. Add them again.")?;
    let share = host.engine()?.share_link(&out, text.as_deref()).map_err(|e| match e {
        nhako_core::EngineError::NoLan => "Connect to Wi-Fi or a network cable first. Share via link works on the same network.".into(),
        nhako_core::EngineError::File { path, .. } => format!("Couldn't read {}. It may have been moved or deleted.", display_name(&path)),
        nhako_core::EngineError::TextTooLong => "That's too long to share as text. Save it in a file and share that.".into(),
        nhako_core::EngineError::NoFiles => "There's nothing to share.".into(),
        other => other.to_string(),
    })?;
    forget(&host, &file_ids);
    Ok(share)
}

#[tauri::command]
pub async fn stop_link(host: State<'_, Host>) -> Result<(), String> {
    host.engine()?.stop_link();
    Ok(())
}

/// Lets a browser in to a shared link, or turns it away.
#[tauri::command]
pub async fn answer_visitor(host: State<'_, Host>, visitor_id: String, allow: bool) -> Result<(), String> {
    host.engine()?.answer_visitor(&visitor_id, allow);
    Ok(())
}

/// Settings > About > Check for new versions. `null` when this build doesn't check (Flatpak).
#[tauri::command]
pub async fn get_update_check(host: State<'_, Host>) -> Result<Option<bool>, String> {
    if nhako_core::update::default_url().is_none() {
        return Ok(None);
    }
    host.settings(|e| e.update_check(), |s| Ok(Some(s.state.update_check))).await
}

#[tauri::command]
pub async fn set_update_check(host: State<'_, Host>, on: bool) -> Result<(), String> {
    host.settings(
        |e| e.set_update_check(on).map_err(|e| e.to_string()),
        |s| {
            s.state.update_check = on;
            if !on {
                s.state.update_found = None;
            }
            Ok(s.save().map_err(|e| e.to_string()))
        },
    )
    .await?
}

/// What's on the clipboard as text, for "Send clipboard". Empty when there's none.
#[tauri::command]
pub async fn read_clipboard(app: AppHandle) -> Result<String, String> {
    Ok(app.clipboard().read_text().unwrap_or_default())
}

/// Puts text on the clipboard ("Copy" on text that arrived). Works with the window in the background too.
#[tauri::command]
pub async fn write_clipboard(app: AppHandle, text: String) -> Result<(), String> {
    app.clipboard().write_text(text).map_err(|e| {
        warn!("couldn't copy: {e}");
        "Couldn't copy it.".to_string()
    })
}

#[tauri::command]
pub async fn ask_trust(host: State<'_, Host>, device_id: String) -> Result<(), String> {
    host.engine()?.ask_trust(&device_id).map_err(|e| match e {
        nhako_core::EngineError::NotNearby => "That device isn't nearby any more.".into(),
        _ => "That device isn't known any more.".into(),
    })
}

#[tauri::command]
pub async fn cancel_trust(host: State<'_, Host>, device_id: String) -> Result<(), String> {
    host.engine()?.cancel_trust(&device_id);
    Ok(())
}

#[tauri::command]
pub async fn answer_trust(host: State<'_, Host>, device_id: String, yes: bool, replace: bool) -> Result<(), String> {
    host.engine()?.answer_trust(&device_id, yes, replace);
    Ok(())
}

fn display_name(p: &Path) -> String {
    p.file_name()
        .map(|n| n.to_string_lossy().into_owned())
        .unwrap_or_else(|| p.to_string_lossy().into_owned())
}

/// Opens what a received transfer saved: the file itself (or its folder when there are several),
/// or the folder with the file selected when `reveal` is set.
#[tauri::command]
pub async fn open_received(app: AppHandle, host: State<'_, Host>, transfer_id: String, reveal: bool) -> Result<(), String> {
    open_saved(&app, &host.engine()?, &transfer_id, reveal)
}

fn open_saved(app: &AppHandle, engine: &Engine, transfer_id: &str, reveal: bool) -> Result<(), String> {
    let saved: Vec<PathBuf> = engine.saved_files(transfer_id).into_iter().filter(|p| p.exists()).collect();
    let Some(first) = saved.first() else {
        return Err("The files aren't there any more. They may have been moved or deleted.".into());
    };
    // A folder that arrived: open it, or show it in the save folder.
    let save_dir = engine.me().save_dir;
    let shared = shared_folder(&saved, &save_dir);
    let opener = app.opener();
    let result = match (&shared, reveal) {
        (Some(folder), true) => opener.reveal_item_in_dir(folder),
        (Some(folder), false) => opener.open_path(folder.to_string_lossy(), None::<&str>),
        (None, true) => opener.reveal_item_in_dir(first),
        (None, false) if saved.len() == 1 => opener.open_path(first.to_string_lossy(), None::<&str>),
        (None, false) => {
            let dir = first.parent().unwrap_or(first);
            opener.open_path(dir.to_string_lossy(), None::<&str>)
        }
    };
    result.map_err(|e| {
        warn!("couldn't open {}: {e}", first.display());
        "Couldn't open it. There may be no app set up for this kind of file.".to_string()
    })
}

/// The folder inside `save_dir` that holds every saved file, when they arrived as one folder.
fn shared_folder(saved: &[PathBuf], save_dir: &Path) -> Option<PathBuf> {
    let top = |p: &PathBuf| -> Option<PathBuf> {
        let rest = p.strip_prefix(save_dir).ok()?;
        let mut parts = rest.components();
        let first = parts.next()?;
        // Only a file inside a folder there, not one saved straight in it.
        parts.next()?;
        Some(save_dir.join(first))
    };
    let first = top(saved.first()?)?;
    saved.iter().all(|p| top(p).as_ref() == Some(&first)).then_some(first)
}

#[tauri::command]
pub async fn set_save_dir(host: State<'_, Host>, dir: PathBuf) -> Result<(), String> {
    if !dir.is_absolute() || !host.take_offered_save_dir(&dir) {
        return Err("Pick a folder.".into());
    }
    std::fs::create_dir_all(&dir).map_err(|e| format!("Can't use that folder: {e}"))?;
    host.settings(
        |e| e.set_save_dir(&dir),
        |s| {
            s.state.save_dir = dir.clone();
            s.save().map_err(|e| e.to_string())
        },
    )
    .await
}

// ---------- Transfers ----------

#[tauri::command]
pub async fn rescan(host: State<'_, Host>) -> Result<(), String> {
    host.engine()?.rescan();
    Ok(())
}

#[tauri::command]
pub async fn accept(host: State<'_, Host>, request_id: String, trust: bool, auto_accept: bool) -> Result<Option<String>, String> {
    Ok(host.engine()?.accept(&request_id, trust, auto_accept))
}

#[tauri::command]
pub async fn decline(host: State<'_, Host>, request_id: String) -> Result<(), String> {
    host.engine()?.decline(&request_id);
    Ok(())
}

#[tauri::command]
pub async fn pause(host: State<'_, Host>, transfer_id: String) -> Result<(), String> {
    host.engine()?.pause(&transfer_id);
    Ok(())
}

#[tauri::command]
pub async fn resume(host: State<'_, Host>, transfer_id: String) -> Result<(), String> {
    host.engine()?.resume(&transfer_id);
    Ok(())
}

#[tauri::command]
pub async fn cancel(host: State<'_, Host>, transfer_id: String) -> Result<(), String> {
    host.engine()?.cancel(&transfer_id);
    Ok(())
}

#[tauri::command]
pub async fn retry(host: State<'_, Host>, transfer_id: String) -> Result<(), String> {
    host.engine()?.retry(&transfer_id);
    Ok(())
}

// ---------- Pairing and devices ----------

#[tauri::command]
pub async fn create_code(host: State<'_, Host>) -> Result<PairingCode, String> {
    Ok(host.engine()?.create_code())
}

#[tauri::command]
pub async fn cancel_code(host: State<'_, Host>) -> Result<(), String> {
    host.engine()?.cancel_code();
    Ok(())
}

#[tauri::command]
pub async fn redeem_code(host: State<'_, Host>, words: Vec<String>) -> Result<RedeemResult, String> {
    let engine = host.engine()?;
    Ok(engine.redeem_code(&words).await)
}

#[tauri::command]
pub async fn set_trusted(host: State<'_, Host>, device_id: String, trusted: bool) -> Result<(), String> {
    host.engine()?.set_trusted(&device_id, trusted);
    Ok(())
}

#[tauri::command]
pub async fn set_auto_accept(host: State<'_, Host>, device_id: String, on: bool) -> Result<(), String> {
    host.engine()?.set_auto_accept(&device_id, on);
    Ok(())
}

#[tauri::command]
pub async fn revoke_device(host: State<'_, Host>, device_id: String) -> Result<(), String> {
    host.engine()?.revoke_device(&device_id);
    Ok(())
}

#[tauri::command]
pub async fn sync_circle(host: State<'_, Host>) -> Result<(), String> {
    host.engine()?.sync_circle();
    Ok(())
}

#[tauri::command]
pub async fn get_auto_accept_max_bytes(host: State<'_, Host>) -> Result<u64, String> {
    host.settings(|e| e.auto_accept_max_bytes(), |s| Ok(s.state.auto_accept_max_bytes)).await
}

#[tauri::command]
pub async fn set_auto_accept_max_bytes(host: State<'_, Host>, bytes: u64) -> Result<(), String> {
    host.settings(
        |e| e.set_auto_accept_max_bytes(bytes),
        |s| {
            s.state.auto_accept_max_bytes = bytes;
            s.save().map_err(|e| e.to_string())
        },
    )
    .await
}

#[tauri::command]
pub async fn rename_self(host: State<'_, Host>, name: String) -> Result<(), String> {
    host.settings(
        |e| e.rename_self(&name),
        |s| {
            let name: String = nhako_core::text::device_name(&name);
            if name.is_empty() {
                return Ok(());
            }
            s.state.name = name;
            s.save().map_err(|e| e.to_string())
        },
    )
    .await
}

// ---------- Servers ----------

#[tauri::command]
pub async fn get_connection(host: State<'_, Host>) -> Result<Connection, String> {
    host.settings(|e| e.connection(), |s| Ok(s.state.connection.clone())).await
}

/// Saves the server setting and, when the engine is running, restarts it on the new servers.
#[tauri::command]
pub async fn set_connection(app: AppHandle, host: State<'_, Host>, connection: Connection) -> Result<(), String> {
    Network::from_connection(&connection).map_err(|e| e.to_string())?;
    host.save_and_restart(
        &app,
        |e| e.set_connection(connection.clone()).map_err(|e| e.to_string()),
        |s| s.state.connection = connection.clone(),
    )
    .await
}

#[tauri::command]
pub async fn get_lan_discovery(host: State<'_, Host>) -> Result<bool, String> {
    host.settings(|e| e.lan_discovery(), |s| Ok(s.state.lan_discovery)).await
}

/// Turns looking for nearby devices on or off. Like the server setting, the engine restarts.
#[tauri::command]
pub async fn set_lan_discovery(app: AppHandle, host: State<'_, Host>, on: bool) -> Result<(), String> {
    host.save_and_restart(&app, |e| e.set_lan_discovery(on).map_err(|e| e.to_string()), |s| s.state.lan_discovery = on)
        .await
}

/// Who can send to me. Applies to the next request, so no restart.
#[tauri::command]
pub async fn get_who_can_send(host: State<'_, Host>) -> Result<WhoCanSend, String> {
    host.settings(|e| e.who_can_send(), |s| Ok(s.state.who_can_send)).await
}

#[tauri::command]
pub async fn set_who_can_send(host: State<'_, Host>, who: WhoCanSend) -> Result<(), String> {
    host.settings(
        |e| e.set_who_can_send(who).map_err(|e| e.to_string()),
        |s| {
            s.state.who_can_send = who;
            Ok(s.save().map_err(|e| e.to_string()))
        },
    )
    .await?
}

#[tauri::command]
pub async fn clear_history(host: State<'_, Host>) -> Result<(), String> {
    host.engine()?.clear_history();
    Ok(())
}

/// Checks GitHub immediately for a newer version, bypassing the daily throttle.
#[tauri::command]
pub async fn check_update(host: State<'_, Host>) -> Result<Option<nhako_core::UpdateInfo>, String> {
    host.engine()?.check_update(None).await
}

/// Starts downloading and verifying the pending update (SHA-256 + minisign).
#[tauri::command]
pub async fn download_update(host: State<'_, Host>) -> Result<(), String> {
    host.engine()?.download_update(None)
}

/// Runs the verified platform installer (Windows NSIS or Linux pkexec apt-get) and restarts.
#[tauri::command]
pub async fn install_update(app: AppHandle, host: State<'_, Host>, path: String) -> Result<(), String> {
    let wanted = PathBuf::from(&path);
    let Some((verified_path, expected_digest)) = host.verified_update.locked().take() else {
        return Err("Refused to run an unverified installer path.".into());
    };
    if verified_path != wanted {
        return Err("Refused to run an unverified installer path.".into());
    }
    // Re-verify regular-file status and SHA-256 right before privileged execution (TOCTOU guard).
    let check_path = wanted.clone();
    let actual_digest = tokio::task::spawn_blocking(move || nhako_core::update::hash_regular_file(&check_path))
        .await
        .map_err(|e| e.to_string())?
        .map_err(|_| "Refused to run a modified or non-regular installer file.".to_string())?;
    if actual_digest != expected_digest {
        return Err("Refused to run a modified installer file.".into());
    }
    #[cfg(windows)]
    {
        std::process::Command::new(&wanted)
            .args(["/P", "/R"])
            .spawn()
            .map_err(|e| format!("Couldn't start the installer: {e}"))?;
        shell::quit_app(app);
        Ok(())
    }
    #[cfg(target_os = "linux")]
    {
        if std::env::var_os("FLATPAK_ID").is_some() {
            return Err("Flatpak updates are managed by Flathub.".into());
        }
        // Capture the executable path before apt-get replaces the binary, because on Linux
        // `/proc/self/exe` gains a `" (deleted)"` suffix after replacement.
        let relaunch = std::env::current_exe().ok().map(|p| {
            let s = p.to_string_lossy();
            PathBuf::from(s.strip_suffix(" (deleted)").unwrap_or(&s))
        });
        let deb = wanted.to_string_lossy().into_owned();
        let status = tokio::task::spawn_blocking(move || std::process::Command::new("pkexec").args(["apt-get", "install", "-y", &deb]).status())
            .await
            .map_err(|e| e.to_string())?
            .map_err(|e| format!("Couldn't start pkexec: {e}"))?;
        if !status.success() {
            return Err("The installer was cancelled or failed.".into());
        }
        if let Some(exe) = relaunch {
            let _ = std::process::Command::new(exe).spawn();
        }
        shell::quit_app(app);
        Ok(())
    }
    #[cfg(not(any(windows, target_os = "linux")))]
    {
        let _ = (app, wanted);
        Err("One-click install is not supported on this platform.".into())
    }
}

/// Settings > About > Copy diagnostics: the network and nearby discovery report, with recent logs.
#[tauri::command]
pub async fn diagnostics(app: AppHandle, host: State<'_, Host>) -> Result<String, String> {
    let line = format!("desktop {}", app.package_info().version);
    Ok(match host.running() {
        Some(e) => e.diagnostics(&line),
        None => nhako_core::diagnostics_without_engine(&line),
    })
}

#[tauri::command]
pub async fn check_server(server: OwnServer) -> ServerCheck {
    check(&server).await
}

#[cfg(test)]
mod tests {
    use nhako_core::CheckResult;

    use super::*;

    #[test]
    fn notification_text_reads_naturally() {
        let r = IncomingRequest {
            id: "r".into(),
            device_id: "d".into(),
            files: vec![FileItem {
                id: "f0".into(),
                name: "holiday.mp4".into(),
                size: 1,
                mime: "video/mp4".into(),
                folder: None,
                thumb: None,
            }],
            total_bytes: 1,
            received_at: 0,
            text: None,
        };
        assert_eq!(incoming_title("Aisyah's phone", &r), "Aisyah's phone wants to send you holiday.mp4");
        assert_eq!(files_phrase(3, Some("a")), "3 files");
        let mut folder = r.clone();
        folder.files[0].folder = Some("Trip/day 2".into());
        assert_eq!(incoming_title("Aisyah's phone", &folder), "Aisyah's phone wants to send you the folder Trip");
        let mut link = r.clone();
        link.text = Some("https://example.com".into());
        assert_eq!(incoming_title("Aisyah's phone", &link), "Aisyah's phone wants to send you a link");
        assert_eq!(preview("first line\nsecond"), "first line…");
        assert_eq!(preview("  short  "), "short");
    }

    #[test]
    fn a_folder_that_arrived_opens_as_one() {
        let save = PathBuf::from("/home/k/Downloads/Nhako Beam");
        let inside = vec![save.join("Trip/a.jpg"), save.join("Trip/day 2/b.jpg")];
        assert_eq!(shared_folder(&inside, &save), Some(save.join("Trip")));
        assert_eq!(shared_folder(&[save.join("a.jpg")], &save), None, "a file on its own");
        assert_eq!(shared_folder(&[save.join("Trip/a.jpg"), save.join("b.jpg")], &save), None);
    }

    #[tokio::test(flavor = "multi_thread", worker_threads = 4)]
    async fn first_run_settings_open_one_at_a_time() {
        // The window asks for the name and the server setting at the same moment on first run.
        // Both open the settings, and the first open creates the device key: there must be one key.
        let dir = std::env::temp_dir().join(format!("nhako-host-{}-{}", std::process::id(), unique_suffix()));
        let host = std::sync::Arc::new(Host::new(dir.clone()));
        let opens = (0..8).map(|_| {
            let host = host.clone();
            tokio::spawn(async move { host.settings(|e| e.id().to_string(), |s| Ok(s.secret.public().to_string())).await })
        });
        let mut keys = std::collections::BTreeSet::new();
        for open in opens {
            keys.insert(open.await.unwrap().expect("settings open"));
        }
        assert_eq!(keys.len(), 1, "one device key, whatever the timing");
        let _ = std::fs::remove_dir_all(dir);
    }

    fn unique_suffix() -> u64 {
        std::time::SystemTime::now().duration_since(std::time::UNIX_EPOCH).unwrap().as_nanos() as u64
    }

    #[test]
    fn check_result_is_the_core_type() {
        // The window reads these straight from the core, so they must keep their contract shape.
        let v = serde_json::to_value(CheckResult::TokenRejected).unwrap();
        assert_eq!(v, serde_json::json!({ "status": "tokenRejected" }));
    }
}
