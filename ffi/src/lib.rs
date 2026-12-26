//! The Nhako Beam engine for the Android app, through UniFFI.
//!
//! The call surface is typed (UniFFI generates the Kotlin), but the data that crosses is the same
//! JSON the desktop app reads (`desktop/src/lib/engine/types.ts`): events, the snapshot, codes,
//! server checks. One contract for every app, and Kotlin parses it with kotlinx.serialization.
//!
//! Calls block (the engine has its own runtime here), so Kotlin calls them off the main thread.
//! Events arrive on a thread of their own (`nhako-events`) through [`EventListener`].

use nhako_core::sync::Locked;
use std::{
    path::{Path, PathBuf},
    sync::{
        Arc, Mutex,
        atomic::{AtomicBool, Ordering},
    },
    time::Duration,
};

use nhako_core::{Connection, DeviceKind, Engine, EngineConfig, EngineEvent, Network, Outgoing, OwnServer, WhoCanSend, check_server, store};
use serde::Serialize;
use tokio::{runtime::Runtime, sync::broadcast::error::RecvError, task::JoinHandle};

uniffi::setup_scaffolding!();

/// A problem, in plain language, ready to show.
#[derive(Debug, thiserror::Error, uniffi::Error)]
pub enum NhakoError {
    /// `reason` (not `message`, which Kotlin exceptions already have) is plain language, ready to show.
    #[error("{reason}")]
    Failed { reason: String },
}

fn failed(reason: impl Into<String>) -> NhakoError {
    NhakoError::Failed { reason: reason.into() }
}

/// Gets every engine event as JSON (`{"type":"transfer","transfer":{...}}`), in order, on the
/// `nhako-events` thread. It may block, or call back into [`NhakoEngine`].
#[uniffi::export(foreign)]
pub trait EventListener: Send + Sync {
    fn on_event(&self, json: String);
}

/// A file to send. `path` can be `/proc/self/fd/N` for a file shared from another app, which must
/// stay open until the transfer is finished, or a `content://` address for a file in a folder
/// picked in the system picker, opened through [`FileOpener`] when it's needed. `name` is what the
/// other device sees; `folder` is the folder it's in, for a file inside a folder being sent.
#[derive(Debug, Clone, uniffi::Record)]
pub struct SendFile {
    pub path: String,
    pub name: String,
    pub folder: Option<String>,
    /// A small JPEG preview (photos and videos), sent with the request.
    pub thumb: Option<SendThumb>,
}

/// A JPEG of at most 160 px on its long side and 32 KiB; anything bigger is left out.
#[derive(Debug, Clone, uniffi::Record)]
pub struct SendThumb {
    pub jpeg: Vec<u8>,
    pub w: u16,
    pub h: u16,
}

/// Opens `content://` addresses for the engine, one file at a time as each is sent, so a folder
/// of thousands of files never holds thousands open.
#[uniffi::export(foreign)]
pub trait FileOpener: Send + Sync {
    /// Opens it for reading and hands over the descriptor (the engine closes it), or -1.
    fn open(&self, uri: String) -> i32;
}

#[derive(Serialize)]
#[serde(rename_all = "camelCase")]
struct SelfInfo {
    name: String,
    save_dir: String,
    fingerprint: Option<String>,
    version: String,
}

#[derive(uniffi::Object)]
pub struct NhakoEngine {
    rt: Runtime,
    config_dir: PathBuf,
    default_save_dir: PathBuf,
    listener: Arc<dyn EventListener>,
    engine: Mutex<Option<Engine>>,
    forward: Mutex<Option<JoinHandle<()>>>,
    /// Starting, stopping and restarting happen one at a time, and settings on disk are only
    /// touched under it (the first open creates the device key).
    lifecycle: Mutex<()>,
    /// The app is on screen. Kept here too, so an engine started later starts with it.
    foreground: AtomicBool,
    /// This build gets updates from a store (F-Droid): no update check.
    from_store: AtomicBool,
    /// Android ABI target key for matching release APK assets (e.g. `android-arm64-v8a`).
    update_target: Mutex<Option<String>>,
    tablet: AtomicBool,
}

#[uniffi::export]
impl NhakoEngine {
    /// `config_dir`: the app's private files folder. `default_save_dir`: where received files go on
    /// a fresh install (Download/Nhako Beam).
    #[uniffi::constructor]
    pub fn new(config_dir: String, default_save_dir: String, listener: Arc<dyn EventListener>) -> Result<Arc<Self>, NhakoError> {
        init_logging(Path::new(&config_dir));
        let rt = tokio::runtime::Builder::new_multi_thread()
            .worker_threads(2)
            .thread_name("nhako")
            .enable_all()
            .build()
            .map_err(|e| failed(format!("Couldn't start: {e}")))?;
        Ok(Arc::new(Self {
            rt,
            config_dir: config_dir.into(),
            default_save_dir: default_save_dir.into(),
            listener,
            engine: Mutex::new(None),
            forward: Mutex::new(None),
            lifecycle: Mutex::new(()),
            foreground: AtomicBool::new(true),
            from_store: AtomicBool::new(false),
            update_target: Mutex::new(None),
            tablet: AtomicBool::new(false),
        }))
    }

    /// Starts the engine (once) and returns the snapshot JSON to draw from. `name` is the name
    /// picked during onboarding, saved before the network starts.
    pub fn start(&self, name: Option<String>) -> Result<String, NhakoError> {
        let _g = self.lifecycle.locked();
        if let Some(name) = name.map(|n| clean_name(&n)).filter(|n| !n.is_empty())
            && self.running().is_none()
        {
            let mut s = self.store()?;
            s.state.name = name;
            s.save().map_err(|e| failed(e.to_string()))?;
        }
        if self.running().is_none() {
            let kind = if self.tablet.load(Ordering::Relaxed) {
                DeviceKind::Tablet
            } else {
                DeviceKind::Phone
            };
            let mut s = self.store()?;
            if s.state.kind != kind {
                s.state.kind = kind;
                s.save().map_err(|e| failed(e.to_string()))?;
            }
        }
        let engine = match self.running() {
            Some(e) => e,
            None => self.start_locked()?,
        };
        json(&engine.snapshot())
    }

    /// Closes the network properly, so other devices see this one leave right away.
    pub fn stop(&self) {
        let _g = self.lifecycle.locked();
        self.stop_locked();
    }

    pub fn snapshot(&self) -> Result<String, NhakoError> {
        json(&self.engine()?.snapshot())
    }

    /// `{name, saveDir, fingerprint, version}`, also before the engine has started.
    pub fn get_self(&self) -> Result<String, NhakoError> {
        let version = env!("CARGO_PKG_VERSION").to_string();
        self.settings(
            |e| {
                let me = e.me();
                SelfInfo {
                    name: me.name,
                    save_dir: me.save_dir.to_string_lossy().into_owned(),
                    fingerprint: Some(me.fingerprint),
                    version: version.clone(),
                }
            },
            |s| {
                Ok(SelfInfo {
                    name: s.state.name.clone(),
                    save_dir: s.state.save_dir.to_string_lossy().into_owned(),
                    fingerprint: None,
                    version: version.clone(),
                })
            },
        )
        .and_then(|info| json(&info))
    }

    /// The app came on screen or went to the background: devices are checked less often there.
    pub fn set_foreground(&self, on: bool) -> Result<(), NhakoError> {
        self.foreground.store(on, Ordering::Relaxed);
        if let Some(e) = self.running() {
            self.in_rt(|| e.set_foreground(on));
        }
        Ok(())
    }

    pub fn rescan(&self) -> Result<(), NhakoError> {
        let e = self.engine()?;
        self.in_rt(|| e.rescan());
        Ok(())
    }

    /// Android saw the network change, or local network access was just allowed.
    pub fn network_changed(&self) -> Result<(), NhakoError> {
        let e = self.engine()?;
        self.in_rt(|| e.network_changed());
        Ok(())
    }

    /// Returns the transfer id.
    pub fn send(&self, device_id: String, files: Vec<SendFile>) -> Result<String, NhakoError> {
        let e = self.engine()?;
        let out: Vec<Outgoing> = files
            .into_iter()
            .map(|f| Outgoing {
                path: PathBuf::from(f.path),
                name: f.name,
                folder: f.folder,
                thumb: f.thumb.map(|t| nhako_core::wire::Thumb {
                    file: 0,
                    w: t.w,
                    h: t.h,
                    jpeg: t.jpeg,
                }),
            })
            .collect();
        self.in_rt(|| e.send_files(&device_id, &out)).map_err(send_error)
    }

    /// Starts sharing files and or text with a link (Share via link). Returns the share as JSON.
    pub fn share_link(&self, files: Vec<SendFile>, text: Option<String>) -> Result<String, NhakoError> {
        let e = self.engine()?;
        let out: Vec<Outgoing> = files
            .into_iter()
            .map(|f| Outgoing {
                path: PathBuf::from(f.path),
                name: f.name,
                folder: f.folder,
                thumb: None,
            })
            .collect();
        let share = self.in_rt(|| e.share_link(&out, text.as_deref())).map_err(|err| match err {
            nhako_core::EngineError::NoLan => failed("Connect to Wi-Fi first. Share via link works on the same network."),
            other => send_error(other),
        })?;
        json(&share)
    }

    pub fn stop_link(&self) -> Result<(), NhakoError> {
        let e = self.engine()?;
        self.in_rt(|| e.stop_link());
        Ok(())
    }

    /// Lets a browser in, or turns it away.
    pub fn answer_visitor(&self, visitor_id: String, allow: bool) -> Result<(), NhakoError> {
        let e = self.engine()?;
        self.in_rt(|| e.answer_visitor(&visitor_id, allow));
        Ok(())
    }

    /// Call before `start` on a tablet, so other devices draw this one as a tablet, not a phone.
    pub fn set_tablet(&self, on: bool) {
        self.tablet.store(on, Ordering::Relaxed);
    }

    /// Call before `start` in builds that get updates from a store: no update check, no setting.
    pub fn set_from_store(&self, on: bool) {
        self.from_store.store(on, Ordering::Relaxed);
    }

    /// Call before `start` with this device's primary ABI (e.g. `arm64-v8a`) so update checks match
    /// the right APK asset.
    pub fn set_update_target(&self, target: String) {
        *self.update_target.locked() = nhako_core::update::current_target(Some(&target));
    }

    /// Check for new versions: `true` or `false`, or `null` in a build that doesn't check.
    pub fn get_update_check(&self) -> Result<Option<bool>, NhakoError> {
        if self.from_store.load(Ordering::Relaxed) {
            return Ok(None);
        }
        self.settings(|e| e.update_check(), |s| Ok(Some(s.state.update_check)))
    }

    pub fn set_update_check(&self, on: bool) -> Result<(), NhakoError> {
        self.settings(
            |e| self.in_rt(|| e.set_update_check(on)).map_err(|e| failed(e.to_string())),
            |s| {
                s.state.update_check = on;
                if !on {
                    s.state.update_found = None;
                }
                Ok(s.save().map_err(|e| failed(e.to_string())))
            },
        )?
    }

    /// Sends text (a note, a link, a clipboard). Returns the transfer id.
    pub fn send_text(&self, device_id: String, text: String) -> Result<String, NhakoError> {
        let e = self.engine()?;
        self.in_rt(|| e.send_text(&device_id, &text)).map_err(send_error)
    }

    /// Lets the engine open `content://` addresses (files in a picked folder). Set once.
    pub fn set_file_opener(&self, opener: Arc<dyn FileOpener>) {
        nhako_core::files::set_content_opener(Box::new(move |uri| {
            let fd = opener.open(uri.to_string());
            if fd < 0 {
                return Err(std::io::Error::other("couldn't open it"));
            }
            #[cfg(unix)]
            {
                use std::os::fd::FromRawFd;
                // SAFETY: the app detached this descriptor and handed it over; nothing else closes it.
                Ok(unsafe { std::fs::File::from_raw_fd(fd) })
            }
            #[cfg(not(unix))]
            Err(std::io::Error::other("not on this platform"))
        }));
    }

    /// Asks a nearby device to trust this one, and to be trusted back (see `Engine::ask_trust`).
    pub fn ask_trust(&self, device_id: String) -> Result<(), NhakoError> {
        let e = self.engine()?;
        self.in_rt(|| e.ask_trust(&device_id)).map_err(|err| match err {
            nhako_core::EngineError::NotNearby => failed("That device isn't nearby any more."),
            _ => failed("That device isn't known any more."),
        })
    }

    pub fn cancel_trust(&self, device_id: String) -> Result<(), NhakoError> {
        let e = self.engine()?;
        self.in_rt(|| e.cancel_trust(&device_id));
        Ok(())
    }

    pub fn answer_trust(&self, device_id: String, yes: bool, replace: bool) -> Result<(), NhakoError> {
        let e = self.engine()?;
        self.in_rt(|| e.answer_trust(&device_id, yes, replace));
        Ok(())
    }

    pub fn accept(&self, request_id: String, trust: bool, auto_accept: bool) -> Result<Option<String>, NhakoError> {
        let e = self.engine()?;
        Ok(self.in_rt(|| e.accept(&request_id, trust, auto_accept)))
    }

    pub fn decline(&self, request_id: String) -> Result<(), NhakoError> {
        let e = self.engine()?;
        self.in_rt(|| e.decline(&request_id));
        Ok(())
    }

    pub fn pause(&self, transfer_id: String) -> Result<(), NhakoError> {
        let e = self.engine()?;
        self.in_rt(|| e.pause(&transfer_id));
        Ok(())
    }

    pub fn resume(&self, transfer_id: String) -> Result<(), NhakoError> {
        let e = self.engine()?;
        self.in_rt(|| e.resume(&transfer_id));
        Ok(())
    }

    pub fn cancel(&self, transfer_id: String) -> Result<(), NhakoError> {
        let e = self.engine()?;
        self.in_rt(|| e.cancel(&transfer_id));
        Ok(())
    }

    pub fn retry(&self, transfer_id: String) -> Result<(), NhakoError> {
        let e = self.engine()?;
        self.in_rt(|| e.retry(&transfer_id));
        Ok(())
    }

    /// The new code as JSON (`{words, expiresAt, uri}`).
    pub fn create_code(&self) -> Result<String, NhakoError> {
        let e = self.engine()?;
        json(&self.in_rt(|| e.create_code()))
    }

    pub fn cancel_code(&self) -> Result<(), NhakoError> {
        let e = self.engine()?;
        self.in_rt(|| e.cancel_code());
        Ok(())
    }

    /// Blocks until the other device is found or the code is given up on (about 20 s). Returns the
    /// RedeemResult JSON.
    pub fn redeem_code(&self, words: Vec<String>) -> Result<String, NhakoError> {
        let e = self.engine()?;
        json(&self.rt.block_on(async move { e.redeem_code(&words).await }))
    }

    pub fn set_trusted(&self, device_id: String, trusted: bool) -> Result<(), NhakoError> {
        let e = self.engine()?;
        self.in_rt(|| e.set_trusted(&device_id, trusted));
        Ok(())
    }

    pub fn set_auto_accept(&self, device_id: String, on: bool) -> Result<(), NhakoError> {
        let e = self.engine()?;
        self.in_rt(|| e.set_auto_accept(&device_id, on));
        Ok(())
    }

    pub fn rename_self(&self, name: String) -> Result<(), NhakoError> {
        self.settings(
            |e| e.rename_self(&name),
            |s| {
                let name = clean_name(&name);
                if name.is_empty() {
                    return Ok(());
                }
                s.state.name = name;
                s.save().map_err(|e| failed(e.to_string()))
            },
        )
    }

    /// The saved Connection as JSON.
    pub fn get_connection(&self) -> Result<String, NhakoError> {
        self.settings(|e| e.connection(), |s| Ok(s.state.connection.clone())).and_then(|c| json(&c))
    }

    /// Saves the Connection (JSON) and, when the engine is running, restarts it on the new
    /// servers. The new snapshot arrives as a `snapshot` event.
    pub fn set_connection(&self, connection_json: String) -> Result<(), NhakoError> {
        let connection: Connection = serde_json::from_str(&connection_json).map_err(|e| failed(format!("Not a server setting: {e}")))?;
        Network::from_connection(&connection).map_err(|e| failed(e.to_string()))?;
        self.save_and_restart(
            |e| e.set_connection(connection.clone()).map_err(|e| failed(e.to_string())),
            |s| s.state.connection = connection.clone(),
        )
    }

    /// Checks your own server before saving it. Takes an OwnServer as JSON (`{relay, token?,
    /// lookup?}`) and returns the ServerCheck JSON. Never fails: problems are in the result.
    pub fn check_server(&self, server_json: String) -> Result<String, NhakoError> {
        let own: OwnServer = serde_json::from_str(&server_json).map_err(|e| failed(format!("Not a server: {e}")))?;
        json(&self.rt.block_on(check_server(&own)))
    }

    pub fn get_lan_discovery(&self) -> Result<bool, NhakoError> {
        self.settings(|e| e.lan_discovery(), |s| Ok(s.state.lan_discovery))
    }

    /// Turns looking for nearby devices on or off. Like the server setting, a running engine
    /// restarts (refused while transfers are running) and the new snapshot arrives as an event.
    pub fn set_lan_discovery(&self, on: bool) -> Result<(), NhakoError> {
        self.save_and_restart(|e| e.set_lan_discovery(on).map_err(|e| failed(e.to_string())), |s| s.state.lan_discovery = on)
    }

    /// Who can send to me: `yourDevices` or `everyoneNearby`. Applies to the next request.
    pub fn get_who_can_send(&self) -> Result<String, NhakoError> {
        let who = self.settings(|e| e.who_can_send(), |s| Ok(s.state.who_can_send))?;
        Ok(serde_json::to_value(who).ok().and_then(|v| v.as_str().map(String::from)).unwrap_or_default())
    }

    pub fn set_who_can_send(&self, who: String) -> Result<(), NhakoError> {
        let who: WhoCanSend = serde_json::from_value(serde_json::Value::String(who)).map_err(|e| failed(format!("Not a setting: {e}")))?;
        self.settings(
            |e| e.set_who_can_send(who).map_err(|e| failed(e.to_string())),
            |s| {
                s.state.who_can_send = who;
                Ok(s.save().map_err(|e| failed(e.to_string())))
            },
        )?
    }

    /// This phone's wake token from Firebase, or none when push isn't set up. Saved also before the
    /// engine starts; trusted devices get it in the next hello.
    pub fn set_wake_token(&self, token: Option<String>) -> Result<(), NhakoError> {
        self.settings(
            |e| e.set_wake_token(token.clone()),
            |s| {
                s.state.wake_token = token.clone().filter(|t| nhako_core::wake::valid_token(t));
                s.save().map_err(|e| failed(e.to_string()))
            },
        )
    }

    pub fn clear_history(&self) -> Result<(), NhakoError> {
        self.engine()?.clear_history();
        Ok(())
    }

    /// Checks GitHub immediately for a newer version for `target` (e.g. `android-arm64-v8a`).
    /// Returns the JSON `UpdateInfo` if newer, or `None` if already up to date.
    pub fn check_update(&self, target: Option<String>) -> Result<Option<String>, NhakoError> {
        let e = self.engine()?;
        let found = self.rt.block_on(e.check_update(target.as_deref())).map_err(failed)?;
        found.map(|u| serde_json::to_string(&u).map_err(|err| failed(err.to_string()))).transpose()
    }

    /// Starts downloading and verifying the pending update for `target` (e.g. `android-arm64-v8a`).
    pub fn download_update(&self, target: Option<String>) -> Result<(), NhakoError> {
        let e = self.engine()?;
        self.in_rt(|| e.download_update(target)).map_err(failed)
    }

    /// Revokes `device_id` across the Beam Device Circle and removes it locally.
    pub fn revoke_device(&self, device_id: String) -> Result<(), NhakoError> {
        let e = self.engine()?;
        self.in_rt(|| e.revoke_device(&device_id));
        Ok(())
    }

    /// Triggers an immediate Circle sync across trusted peers.
    pub fn sync_circle(&self) -> Result<(), NhakoError> {
        let e = self.engine()?;
        self.in_rt(|| e.sync_circle());
        Ok(())
    }

    /// Returns JSON `CircleSummary` if this device belongs to a Beam Device Circle.
    pub fn circle_summary(&self) -> Result<Option<String>, NhakoError> {
        let e = self.engine()?;
        e.circle_summary()
            .map(|c| serde_json::to_string(&c).map_err(|err| failed(err.to_string())))
            .transpose()
    }

    /// Auto-accept size guardrail in bytes (`0` = unlimited).
    pub fn get_auto_accept_max_bytes(&self) -> Result<u64, NhakoError> {
        self.settings(|e| e.auto_accept_max_bytes(), |s| Ok(s.state.auto_accept_max_bytes))
    }

    pub fn set_auto_accept_max_bytes(&self, bytes: u64) -> Result<(), NhakoError> {
        self.settings(
            |e| {
                e.set_auto_accept_max_bytes(bytes);
                Ok(())
            },
            |s| {
                s.state.auto_accept_max_bytes = bytes;
                Ok(s.save().map_err(|e| failed(e.to_string())))
            },
        )?
    }

    /// Settings > About > Copy diagnostics. `app` is the app's own line, for example
    /// "android 0.1.0 (Android 15)". Works while the engine is stopped too.
    pub fn diagnostics(&self, app: String) -> String {
        match self.running() {
            Some(e) => e.diagnostics(&app),
            None => nhako_core::diagnostics_without_engine(&app),
        }
    }

    /// Where a received transfer's files are on disk (only the ones that arrived and checked out).
    pub fn saved_files(&self, transfer_id: String) -> Result<Vec<String>, NhakoError> {
        Ok(self
            .engine()?
            .saved_files(&transfer_id)
            .into_iter()
            .map(|p| p.to_string_lossy().into_owned())
            .collect())
    }
}

impl NhakoEngine {
    fn running(&self) -> Option<Engine> {
        self.engine.locked().clone()
    }

    fn engine(&self) -> Result<Engine, NhakoError> {
        self.running().ok_or_else(|| failed("Nhako Beam is still starting. Try again in a moment."))
    }

    /// Engine methods that start background work must run inside the runtime.
    fn in_rt<T>(&self, f: impl FnOnce() -> T) -> T {
        let _enter = self.rt.enter();
        f()
    }

    /// Only with `lifecycle` held.
    fn store(&self) -> Result<store::Store, NhakoError> {
        store::Store::open(&self.config_dir, self.default_save_dir.clone()).map_err(|e| failed(format!("Couldn't read the settings: {e}")))
    }

    fn settings<T>(&self, running: impl FnOnce(&Engine) -> T, stored: impl FnOnce(&mut store::Store) -> Result<T, NhakoError>) -> Result<T, NhakoError> {
        let _g = self.lifecycle.locked();
        match self.running() {
            Some(e) => Ok(running(&e)),
            None => stored(&mut self.store()?),
        }
    }

    /// Saves a setting that only takes effect when the engine starts, then restarts it (refused
    /// while transfers are running). Without a running engine, it's written to disk for next time.
    fn save_and_restart(&self, running: impl FnOnce(&Engine) -> Result<(), NhakoError>, stored: impl FnOnce(&mut store::Store)) -> Result<(), NhakoError> {
        let snapshot = {
            let _g = self.lifecycle.locked();
            let Some(engine) = self.running() else {
                let mut s = self.store()?;
                stored(&mut s);
                return s.save().map_err(|e| failed(e.to_string()));
            };
            if engine.transfers().iter().any(|t| !t.status.is_final()) {
                return Err(failed("Wait for the transfers in progress to finish (or cancel them), then save again."));
            }
            running(&engine)?;
            self.stop_locked();
            let engine = self.start_locked()?;
            serde_json::json!({ "type": "snapshot", "snapshot": engine.snapshot() })
        };
        // Lifecycle lock is released before notifying Kotlin so callbacks can safely re-enter.
        self.listener.on_event(snapshot.to_string());
        Ok(())
    }

    /// Only with `lifecycle` held.
    fn start_locked(&self) -> Result<Engine, NhakoError> {
        // Kotlin hears events on a thread of its own, never a runtime thread: it may then call back
        // into the engine (which blocks on the runtime) or wait for its own side to catch up,
        // without stalling the engine. The thread ends when the task below does.
        let (tx, rx) = std::sync::mpsc::channel::<String>();
        let listener = self.listener.clone();
        std::thread::Builder::new()
            .name("nhako-events".into())
            .spawn(move || {
                for text in rx {
                    listener.on_event(text);
                }
            })
            .map_err(|e| failed(e.to_string()))?;
        let mut cfg = EngineConfig::new(&self.config_dir);
        cfg.default_save_dir = Some(self.default_save_dir.clone());
        if self.from_store.load(Ordering::Relaxed) {
            cfg.update_url = None;
        }
        if let Some(target) = self.update_target.locked().clone() {
            cfg.update_target = Some(target);
        }
        let engine = self.rt.block_on(Engine::start(cfg)).map_err(|e| failed(e.to_string()))?;
        self.in_rt(|| engine.set_foreground(self.foreground.load(Ordering::Relaxed)));
        let forwarded = engine.clone();
        let task = self.rt.spawn(async move {
            let mut events = forwarded.subscribe();
            loop {
                let text = match events.recv().await {
                    Ok(event) => match serde_json::to_string::<EngineEvent>(&event) {
                        Ok(text) => text,
                        Err(_) => continue,
                    },
                    Err(RecvError::Lagged(_)) => serde_json::json!({ "type": "snapshot", "snapshot": forwarded.snapshot() }).to_string(),
                    Err(RecvError::Closed) => break,
                };
                if tx.send(text).is_err() {
                    break;
                }
            }
        });
        *self.forward.locked() = Some(task);
        *self.engine.locked() = Some(engine.clone());
        Ok(engine)
    }

    /// Only with `lifecycle` held.
    fn stop_locked(&self) {
        if let Some(task) = self.forward.locked().take() {
            task.abort();
        }
        let engine = self.engine.locked().take();
        if let Some(e) = engine {
            self.rt.block_on(async {
                let _ = tokio::time::timeout(Duration::from_secs(4), e.stop()).await;
            });
        }
    }
}

fn send_error(err: nhako_core::EngineError) -> NhakoError {
    match err {
        nhako_core::EngineError::File { .. } => failed("Couldn't read that file. It may have been moved or deleted."),
        nhako_core::EngineError::UnknownDevice => failed("That device isn't known any more."),
        nhako_core::EngineError::TextTooLong => failed("That's too long to send as text. Save it in a file and send that."),
        nhako_core::EngineError::NoFiles => failed("There's nothing to send."),
        other => failed(other.to_string()),
    }
}

fn clean_name(name: &str) -> String {
    nhako_core::text::device_name(name)
}

fn json<T: Serialize>(value: &T) -> Result<String, NhakoError> {
    serde_json::to_string(value).map_err(|e| failed(e.to_string()))
}

/// Logs to logcat and to the log file in the app's files folder (for Copy diagnostics).
fn init_logging(config_dir: &Path) {
    use std::sync::Once;
    static ONCE: Once = Once::new();
    ONCE.call_once(|| {
        use tracing_subscriber::{EnvFilter, fmt, prelude::*};
        let filter = EnvFilter::new("info,iroh=warn,iroh_relay=warn,netwatch=warn,portmapper=warn,swarm_discovery=error");
        let file = nhako_core::logfile::install(config_dir);
        let to_file = fmt::layer().with_ansi(false).with_writer(move || file.writer());
        #[cfg(target_os = "android")]
        let _ = tracing_subscriber::registry()
            .with(filter)
            .with(tracing_android::layer("nhako").expect("logcat layer"))
            .with(to_file)
            .try_init();
        #[cfg(not(target_os = "android"))]
        let _ = tracing_subscriber::registry().with(filter).with(fmt::layer()).with(to_file).try_init();
    });
}

/// Initializes `ndk_context` with the Android `JavaVM` and `Application` context so `n0-dns-resolver`
/// and `netdev` can read Android's active network DNS servers and interfaces on Wi-Fi / cellular switches.
#[cfg(target_os = "android")]
#[unsafe(no_mangle)]
pub extern "system" fn Java_io_github_kimzam30_nhakobeam_engine_AndroidJni_initContext(
    env: jni::JNIEnv<'_>,
    _class: jni::objects::JClass<'_>,
    context: jni::objects::JObject<'_>,
) {
    use std::ffi::c_void;
    use std::sync::Once;
    static INIT: Once = Once::new();
    INIT.call_once(|| {
        if let (Ok(vm), Ok(global_ctx)) = (env.get_java_vm(), env.new_global_ref(context)) {
            let vm_ptr = vm.get_java_vm_pointer() as *mut c_void;
            let ctx_ptr = global_ctx.as_raw() as *mut c_void;
            // ndk_context requires the global reference to stay valid for the process lifetime.
            std::mem::forget(global_ctx);
            unsafe {
                ndk_context::initialize_android_context(vm_ptr, ctx_ptr);
            }
        }
    });
}
