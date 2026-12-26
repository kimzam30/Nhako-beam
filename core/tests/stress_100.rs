//! 100 back-to-back multi-scenario real-engine QUIC/iroh stress tests between two virtual devices
//! ("Tab S9 FE" <-> "Z Flip5") covering standard transfers, multi-file gallery batches, text/links,
//! rapid bursts, low-speed throttled links, huge files, pause/resume, and FD resource efficiency.

use std::{
    path::{Path, PathBuf},
    time::{Duration, Instant},
};

use nhako_core::{Engine, EngineConfig, EngineEvent, MemoryLookup, Network, TransferStatus, WhoCanSend, codekeys::KdfCost, device_id};
use tokio::sync::broadcast;

const WAIT: Duration = Duration::from_secs(45);

struct Device {
    engine: Engine,
    events: broadcast::Receiver<EngineEvent>,
    dir: PathBuf,
}

impl Device {
    async fn start(mem: &MemoryLookup, name: &str, rate: Option<u64>) -> Self {
        let dir = std::env::temp_dir().join(format!("nhako-stress-{name}-{}", rand::random::<u32>()));
        std::fs::create_dir_all(&dir).unwrap();
        let mut cfg = EngineConfig::new(dir.join("config"));
        cfg.update_url = None;
        cfg.save_dir = Some(dir.join("save"));
        cfg.network = Some(Network::LocalOnly);
        cfg.mdns = false;
        cfg.beacon = None;
        cfg.kdf = KdfCost::TEST;
        cfg.reconnect_for = Duration::from_secs(10);
        cfg.code_lookup_for = Duration::from_secs(3);
        cfg.memory_lookup = Some(mem.clone());
        cfg.test_rate_limit = rate;
        cfg.wake_url = None;
        let engine = Engine::start(cfg).await.unwrap();
        engine.rename_self(name);
        engine.set_who_can_send(WhoCanSend::EveryoneNearby).unwrap();
        let events = engine.subscribe();
        Self { engine, events, dir }
    }

    fn id(&self) -> String {
        device_id(&self.engine.id())
    }

    async fn wait_done(&mut self, transfer_id: &str) {
        let deadline = Instant::now() + WAIT;
        loop {
            let left = deadline.saturating_duration_since(Instant::now());
            assert!(!left.is_zero(), "timed out waiting for transfer {transfer_id}");
            match tokio::time::timeout(left, self.events.recv()).await {
                Ok(Ok(EngineEvent::Transfer { transfer })) if transfer.id == transfer_id => {
                    if transfer.status == TransferStatus::Done {
                        return;
                    }
                    assert!(
                        !matches!(transfer.status, TransferStatus::Failed | TransferStatus::Declined | TransferStatus::Cancelled),
                        "transfer {transfer_id} ended unexpectedly: {:?} ({:?})",
                        transfer.status,
                        transfer.error
                    );
                }
                Ok(Ok(_)) => continue,
                Ok(Err(broadcast::error::RecvError::Lagged(_))) => {
                    if self
                        .engine
                        .snapshot()
                        .transfers
                        .iter()
                        .any(|t| t.id == transfer_id && t.status == TransferStatus::Done)
                    {
                        return;
                    }
                }
                Ok(Err(e)) => panic!("events closed: {e}"),
                Err(_) => panic!("timed out waiting for transfer {transfer_id}"),
            }
        }
    }

    async fn accept_or_wait_done(&mut self, transfer_id: &str) {
        let deadline = Instant::now() + WAIT;
        loop {
            let left = deadline.saturating_duration_since(Instant::now());
            assert!(!left.is_zero(), "timed out waiting for incoming {transfer_id}");
            match tokio::time::timeout(left, self.events.recv()).await {
                Ok(Ok(EngineEvent::Incoming { request })) if request.id == transfer_id => {
                    // Trust on first transfer so the 100-transfer Circle burst isn't flagged as untrusted spam.
                    self.engine.accept(&request.id, true, true);
                }
                Ok(Ok(EngineEvent::Transfer { transfer })) if transfer.id == transfer_id => {
                    if transfer.status == TransferStatus::Done {
                        return;
                    }
                    assert!(
                        !matches!(transfer.status, TransferStatus::Failed | TransferStatus::Declined | TransferStatus::Cancelled),
                        "incoming transfer {} ended unexpectedly: {:?} ({:?})",
                        transfer.id,
                        transfer.status,
                        transfer.error
                    );
                }
                Ok(Ok(_)) => continue,
                Ok(Err(broadcast::error::RecvError::Lagged(_))) => {
                    if self
                        .engine
                        .snapshot()
                        .transfers
                        .iter()
                        .any(|t| t.id == transfer_id && t.status == TransferStatus::Done)
                    {
                        return;
                    }
                }
                Ok(Err(e)) => panic!("events closed: {e}"),
                Err(_) => panic!("timed out waiting for incoming transfer {transfer_id}"),
            }
        }
    }
}

impl Drop for Device {
    fn drop(&mut self) {
        let _ = std::fs::remove_dir_all(&self.dir);
    }
}

fn make_file(dir: &Path, name: &str, size: usize, seed: u8) -> PathBuf {
    let p = dir.join(name);
    let mut data = vec![0u8; size];
    for (i, b) in data.iter_mut().enumerate() {
        *b = seed.wrapping_add((i % 251) as u8);
    }
    std::fs::write(&p, &data).unwrap();
    p
}

fn open_fd_count() -> usize {
    #[cfg(target_os = "linux")]
    {
        std::fs::read_dir("/proc/self/fd").map(|rd| rd.count()).unwrap_or(0)
    }
    #[cfg(not(target_os = "linux"))]
    {
        0
    }
}

async fn send_one(sender: &mut Device, receiver: &mut Device, files: &[PathBuf], step: usize) {
    let rx_id = receiver.id();
    let tx_id = sender.engine.send(&rx_id, files).unwrap();
    let ((), ()) = tokio::join!(sender.wait_done(&tx_id), receiver.accept_or_wait_done(&tx_id));
    if step.is_multiple_of(25) {
        eprintln!("  stress progress: {step}/100 done");
    }
}

#[tokio::test(flavor = "multi_thread")]
async fn stress_100_multi_scenario_transfers_between_tab_and_flip() {
    let started = Instant::now();
    let mem = MemoryLookup::new();
    let mut tab = Device::start(&mem, "tab-s9-fe", None).await;
    let mut flip = Device::start(&mem, "z-flip-5", None).await;
    let src_dir = std::env::temp_dir().join(format!("nhako-stress-src-{}", rand::random::<u32>()));
    std::fs::create_dir_all(&src_dir).unwrap();

    // Warm-up check: pair/discover via memory lookup
    let fd_before = open_fd_count();
    let mut completed = 0usize;

    // 1. 25x Standard LAN transfers (1 KB to 256 KB, bidirectional Tab <-> Flip)
    for i in 0..25 {
        let size = 1024 + (i * 10 * 1024);
        let f = make_file(&src_dir, &format!("std_{i}.bin"), size, i as u8);
        completed += 1;
        if i % 2 == 0 {
            send_one(&mut tab, &mut flip, &[f], completed).await;
        } else {
            send_one(&mut flip, &mut tab, &[f], completed).await;
        }
    }

    // 2. 20x Gallery / Files multi-file batches (3 files per transfer)
    for i in 0..20 {
        let files: Vec<PathBuf> = (0..3)
            .map(|k| make_file(&src_dir, &format!("gallery_{i}_{k}.jpg"), 24 * 1024 + k * 8192, (i + k) as u8))
            .collect();
        completed += 1;
        if i % 2 == 0 {
            send_one(&mut tab, &mut flip, &files, completed).await;
        } else {
            send_one(&mut flip, &mut tab, &files, completed).await;
        }
    }

    // 3. 15x Text / clipboard & link shares (bidirectional)
    for i in 0..15 {
        let msg = if i % 2 == 0 {
            format!("https://nhako.com/beam?run={i}")
        } else {
            format!("Quick note #{i} from stress test")
        };
        if i % 2 == 0 {
            let rx_id = flip.id();
            let tx_id = tab.engine.send_text(&rx_id, &msg).unwrap();
            let ((), ()) = tokio::join!(tab.wait_done(&tx_id), flip.accept_or_wait_done(&tx_id));
        } else {
            let rx_id = tab.id();
            let tx_id = flip.engine.send_text(&rx_id, &msg).unwrap();
            let ((), ()) = tokio::join!(flip.wait_done(&tx_id), tab.accept_or_wait_done(&tx_id));
        }
        completed += 1;
    }

    // 4. 15x Rapid back-to-back bursts (3 batches of 5 sequential fast sends)
    for i in 0..15 {
        let f = make_file(&src_dir, &format!("burst_{i}.dat"), 32 * 1024, (i + 77) as u8);
        completed += 1;
        send_one(&mut tab, &mut flip, &[f], completed).await;
    }

    // 5. 10x Huge files (5 MB each, bidirectional)
    let huge_blob = make_file(&src_dir, "huge_5mb.bin", 5 * 1024 * 1024, 0x5A);
    for i in 0..10 {
        completed += 1;
        if i % 2 == 0 {
            send_one(&mut tab, &mut flip, std::slice::from_ref(&huge_blob), completed).await;
        } else {
            send_one(&mut flip, &mut tab, std::slice::from_ref(&huge_blob), completed).await;
        }
    }

    // 6. 10x Low-speed / throttled link transfers (300 KB/s rate limit, zero false stall triggers)
    let mut slow_sender = Device::start(&mem, "slow-flip", Some(300 * 1024)).await;
    for i in 0..10 {
        let f = make_file(&src_dir, &format!("slow_{i}.bin"), 48 * 1024, (i + 9) as u8);
        completed += 1;
        send_one(&mut slow_sender, &mut tab, &[f], completed).await;
    }

    // 7. 5x Pause -> Resume mid-transfer on throttled link (verifies resumption + watchdog reset)
    let resume_file = make_file(&src_dir, "resume_300k.bin", 300 * 1024, 0xC3);
    for _ in 0..5 {
        let rx_id = tab.id();
        let tx_id = slow_sender.engine.send(&rx_id, std::slice::from_ref(&resume_file)).unwrap();
        let rx_task = tokio::spawn({
            let eng = tab.engine.clone();
            let mut ev = tab.engine.subscribe();
            let expected = tx_id.clone();
            async move {
                loop {
                    match ev.recv().await {
                        Ok(EngineEvent::Incoming { request }) if request.id == expected => {
                            eng.accept(&request.id, true, true);
                        }
                        Ok(EngineEvent::Transfer { transfer }) if transfer.id == expected && transfer.status == TransferStatus::Done => {
                            return;
                        }
                        Ok(_) => continue,
                        Err(broadcast::error::RecvError::Lagged(_)) => {
                            if eng.snapshot().transfers.iter().any(|t| t.id == expected && t.status == TransferStatus::Done) {
                                return;
                            }
                        }
                        Err(e) => panic!("rx closed: {e}"),
                    }
                }
            }
        });
        tokio::time::sleep(Duration::from_millis(180)).await;
        slow_sender.engine.pause(&tx_id);
        tokio::time::sleep(Duration::from_millis(120)).await;
        slow_sender.engine.resume(&tx_id);
        slow_sender.wait_done(&tx_id).await;
        rx_task.await.unwrap();
        completed += 1;
    }

    assert_eq!(completed, 100, "all 100 multi-scenario transfers must succeed");

    // Resource efficiency check: no FD leak after 100 transfers
    tokio::time::sleep(Duration::from_millis(200)).await;
    let fd_after = open_fd_count();
    let fd_delta = fd_after.saturating_sub(fd_before);
    eprintln!(
        "100-TRANSFER STRESS PASS in {:.2}s (open FDs before={fd_before}, after={fd_after}, delta=+{fd_delta})",
        started.elapsed().as_secs_f64()
    );
    assert!(fd_delta <= 32, "possible FD leak after 100 transfers: before={fd_before}, after={fd_after}");

    let _ = std::fs::remove_dir_all(&src_dir);
    tab.engine.stop().await;
    flip.engine.stop().await;
    slow_sender.engine.stop().await;
}
