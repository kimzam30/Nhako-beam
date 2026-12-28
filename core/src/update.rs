//! "A new version is out": at most once a day, one request to GitHub's public list of Nhako Beam's
//! releases. Nothing about you or your devices is sent (GitHub sees the address it comes from, as
//! with any web page). When you choose Download, core fetches the platform installer, checks its
//! SHA-256 against `SHA256SUMS.txt` and verifies its minisign `.sig` before handing it to the app.
//!
//! Settings > About turns it off. Builds that get their updates from a store (F-Droid, Flathub)
//! don't check at all (`EngineConfig::update_url` is `None`).

use std::{
    path::{Path, PathBuf},
    time::Duration,
};

use iroh_relay::tls::{CaTlsConfig, default_provider};
use minisign_verify::{PublicKey, Signature};
use serde::Deserialize;
use sha2::{Digest, Sha256};
use tokio::io::AsyncWriteExt;
use url::Url;

use crate::types::UpdateInfo;

/// GitHub's list of releases, newest first. Pre-releases are in it (every 0.x release is one),
/// which the "latest release" address would leave out.
pub const RELEASES_URL: &str = "https://api.github.com/repos/kimzam30/Nhako-beam/releases?per_page=10";
/// The nightly pre-release (`.github/workflows/nightly.yml`). Not a version: never offered.
pub const NIGHTLY_TAG: &str = "latest";
/// How often to look.
pub const CHECK_EVERY: Duration = Duration::from_secs(24 * 60 * 60);
/// After a failed look (offline, GitHub busy), the next try.
pub const RETRY_AFTER: Duration = Duration::from_secs(60 * 60);
const TIMEOUT: Duration = Duration::from_secs(15);
const DOWNLOAD_TIMEOUT: Duration = Duration::from_secs(300);
/// Maximum installer download size (256 MiB) so a corrupt response cannot fill disk or RAM.
const MAX_DOWNLOAD_BYTES: u64 = 256 * 1024 * 1024;
/// Built-in minisign public key for official Nhako Beam releases (overrideable via `NHAKO_UPDATE_PUBKEY`).
pub const DEFAULT_PUBLIC_KEY: &str = "RWT3ePZt9ePU5DmUzVolaWDRhmsySjSRuvSf6c8sXIBzITlySe8QGA9T";

/// Computes the SHA-256 digest of a regular (non-symlink) file on disk.
/// Used to re-verify a downloaded installer immediately before privileged execution (TOCTOU guard).
pub fn hash_regular_file(path: &Path) -> std::io::Result<[u8; 32]> {
    let meta = std::fs::symlink_metadata(path)?;
    if meta.file_type().is_symlink() || !meta.is_file() {
        return Err(std::io::Error::new(std::io::ErrorKind::InvalidInput, "not a regular file"));
    }
    let mut f = std::fs::File::open(path)?;
    let mut h = Sha256::new();
    let mut buf = [0u8; 64 * 1024];
    loop {
        let n = std::io::Read::read(&mut f, &mut buf)?;
        if n == 0 {
            break;
        }
        h.update(&buf[..n]);
    }
    Ok(h.finalize().into())
}

/// Public key used to verify release `.sig` files. Set `NHAKO_UPDATE_PUBKEY` at build time to
/// override the built-in release key.
pub fn public_key() -> &'static str {
    option_env!("NHAKO_UPDATE_PUBKEY").unwrap_or(DEFAULT_PUBLIC_KEY)
}

/// The release list, unless this build gets updates elsewhere: `NHAKO_NO_UPDATE_CHECK` set when
/// it was built (the F-Droid build), or running as a Flatpak (Flathub updates it).
pub fn default_url() -> Option<Url> {
    if option_env!("NHAKO_NO_UPDATE_CHECK").is_some() || std::env::var_os("FLATPAK_ID").is_some() {
        return None;
    }
    Url::parse(RELEASES_URL).ok()
}

/// `0.2.10` as numbers, from a version or a tag (`v0.2.10`). `None` for anything else.
fn parse(v: &str) -> Option<(u64, u64, u64)> {
    let mut parts = v.trim().trim_start_matches('v').split('.');
    let out = (parts.next()?.parse().ok()?, parts.next()?.parse().ok()?, parts.next()?.parse().ok()?);
    parts.next().is_none().then_some(out)
}

/// Whether `candidate` is a newer version than `current`.
pub fn newer(candidate: &str, current: &str) -> bool {
    matches!((parse(candidate), parse(current)), (Some(a), Some(b)) if a > b)
}

/// Expected installer filename for a release `version` and `target` (e.g. `linux-amd64`,
/// `windows-x64`, `android-arm64-v8a`).
pub fn asset_name(version: &str, target: &str) -> Option<String> {
    let v = version.trim().trim_start_matches('v');
    match target {
        "windows-x64" => Some(format!("nhako-beam-{v}-windows-x64-setup.exe")),
        "linux-amd64" => Some(format!("nhako-beam-{v}-linux-amd64.deb")),
        "android-arm64-v8a" | "android-armeabi-v7a" | "android-x86_64" => Some(format!("nhako-beam-{v}-{target}.apk")),
        _ => None,
    }
}

/// Current host target key, or `android_abi` when provided by the Android app.
pub fn current_target(android_abi: Option<&str>) -> Option<String> {
    if let Some(abi) = android_abi {
        let abi = abi.trim();
        if abi.starts_with("android-") {
            return Some(abi.to_string());
        }
        return Some(format!("android-{abi}"));
    }
    #[cfg(all(target_os = "windows", target_arch = "x86_64"))]
    {
        Some("windows-x64".to_string())
    }
    #[cfg(all(target_os = "linux", target_arch = "x86_64"))]
    {
        Some("linux-amd64".to_string())
    }
    #[cfg(not(any(all(target_os = "windows", target_arch = "x86_64"), all(target_os = "linux", target_arch = "x86_64"))))]
    {
        None
    }
}

fn allowed_download_url(url: &str) -> bool {
    let Ok(parsed) = Url::parse(url) else { return false };
    if cfg!(test) && parsed.scheme() == "http" && parsed.host_str() == Some("127.0.0.1") {
        return true;
    }
    parsed.scheme() == "https"
        && matches!(
            parsed.host_str(),
            Some("github.com" | "objects.githubusercontent.com" | "release-assets.githubusercontent.com" | "github-releases.githubusercontent.com")
        )
}

#[derive(Deserialize)]
struct ReleaseAsset {
    name: String,
    browser_download_url: String,
    #[serde(default)]
    size: u64,
}

#[derive(Deserialize)]
struct Release {
    tag_name: String,
    html_url: String,
    #[serde(default)]
    draft: bool,
    #[serde(default)]
    assets: Vec<ReleaseAsset>,
}

/// The newest release in GitHub's list that's newer than `current`, if any.
pub fn pick(json: &str, current: &str) -> Result<Option<UpdateInfo>, String> {
    let target = current_target(None);
    pick_for(json, current, target.as_deref())
}

/// The newest release in GitHub's list that's newer than `current`, matching installer assets for
/// `target` when present.
pub fn pick_for(json: &str, current: &str, target: Option<&str>) -> Result<Option<UpdateInfo>, String> {
    let list: Vec<Release> = serde_json::from_str(json).map_err(|e| format!("unexpected answer: {e}"))?;
    let best = list
        .into_iter()
        .filter(|r| !r.draft && r.tag_name != NIGHTLY_TAG && parse(&r.tag_name).is_some() && r.html_url.starts_with("https://github.com/"))
        .max_by_key(|r| parse(&r.tag_name));
    Ok(best.filter(|r| newer(&r.tag_name, current)).map(|r| {
        let version = r.tag_name.trim_start_matches('v').to_string();
        let wanted = target.and_then(|t| asset_name(&version, t));
        let asset = wanted
            .as_deref()
            .and_then(|name| r.assets.iter().find(|a| a.name == name && allowed_download_url(&a.browser_download_url)));
        let sig = wanted
            .as_deref()
            .map(|name| format!("{name}.sig"))
            .and_then(|sig_name| r.assets.iter().find(|a| a.name == sig_name && allowed_download_url(&a.browser_download_url)));
        let sums = r
            .assets
            .iter()
            .find(|a| a.name == "SHA256SUMS.txt" && allowed_download_url(&a.browser_download_url));
        UpdateInfo {
            version,
            url: r.html_url,
            asset_url: asset.map(|a| a.browser_download_url.clone()),
            asset_name: asset.map(|a| a.name.clone()),
            asset_size: asset.map(|a| a.size),
            sig_url: sig.map(|a| a.browser_download_url.clone()),
            sums_url: sums.map(|a| a.browser_download_url.clone()),
        }
    }))
}

const MAX_META_BYTES: usize = 2 * 1024 * 1024;

fn cached_client(check_download_redirects: bool) -> Result<&'static reqwest::Client, String> {
    static API_CLIENT: std::sync::OnceLock<Result<reqwest::Client, String>> = std::sync::OnceLock::new();
    static DL_CLIENT: std::sync::OnceLock<Result<reqwest::Client, String>> = std::sync::OnceLock::new();
    let slot = if check_download_redirects { &DL_CLIENT } else { &API_CLIENT };
    let res = slot.get_or_init(|| {
        let tls = CaTlsConfig::default().client_config(default_provider()).map_err(|e| format!("TLS: {e}"))?;
        let mut builder = reqwest::Client::builder().use_preconfigured_tls(tls);
        if check_download_redirects {
            builder = builder.redirect(reqwest::redirect::Policy::custom(|attempt| {
                if attempt.previous().len() >= 10 {
                    attempt.error("too many redirects")
                } else if allowed_download_url(attempt.url().as_str()) {
                    attempt.follow()
                } else {
                    attempt.error("refused redirect to untrusted update URL")
                }
            }));
        }
        builder.build().map_err(|e| e.to_string())
    });
    res.as_ref().map_err(Clone::clone)
}

async fn read_text_capped(mut res: reqwest::Response, max_bytes: usize) -> Result<String, String> {
    if let Some(len) = res.content_length()
        && len > max_bytes as u64
    {
        return Err("update metadata response too large".into());
    }
    let mut out = Vec::new();
    while let Some(chunk) = res.chunk().await.map_err(|e| e.without_url().to_string())? {
        if out.len().saturating_add(chunk.len()) > max_bytes {
            return Err("update metadata response too large".into());
        }
        out.extend_from_slice(&chunk);
    }
    String::from_utf8(out).map_err(|e| format!("invalid utf8 metadata: {e}"))
}

/// Looks for a newer release than `current`.
pub async fn check(url: &Url, current: &str) -> Result<Option<UpdateInfo>, String> {
    check_for(url, current, current_target(None).as_deref()).await
}

/// Looks for a newer release than `current` and matches assets for `target`.
pub async fn check_for(url: &Url, current: &str, target: Option<&str>) -> Result<Option<UpdateInfo>, String> {
    let client = cached_client(false)?;
    let res = client
        .get(url.as_str())
        .timeout(TIMEOUT)
        .header("accept", "application/vnd.github+json")
        // GitHub wants one; the version is the only thing it says.
        .header("user-agent", format!("Beam/{current}"))
        .send()
        .await
        .map_err(|e| e.without_url().to_string())?;
    if !res.status().is_success() {
        return Err(format!("HTTP {}", res.status().as_u16()));
    }
    let body = read_text_capped(res, MAX_META_BYTES).await?;
    pick_for(&body, current, target)
}

/// Verifies `actual_hex` against the entry for `filename` in a `sha256sum` file.
pub fn verify_sha256(sums_text: &str, filename: &str, actual_hex: &str) -> Result<(), String> {
    let expected = sums_text
        .lines()
        .find_map(|line| {
            let mut parts = line.split_whitespace();
            let hash = parts.next()?;
            let name = parts.next()?.trim_start_matches('*');
            (name == filename).then_some(hash)
        })
        .ok_or_else(|| format!("{filename} not listed in SHA256SUMS.txt"))?;
    if !expected.eq_ignore_ascii_case(actual_hex) {
        return Err("SHA-256 mismatch".into());
    }
    Ok(())
}

fn decode_sig(sig_text: &str) -> Result<Signature, String> {
    let trimmed = sig_text.trim();
    let decoded_str;
    let raw_sig = if trimmed.starts_with("untrusted comment:") {
        trimmed
    } else {
        let bytes = data_encoding::BASE64
            .decode(trimmed.as_bytes())
            .map_err(|e| format!("bad base64 signature: {e}"))?;
        decoded_str = String::from_utf8(bytes).map_err(|e| format!("bad utf8 signature: {e}"))?;
        decoded_str.as_str()
    };
    Signature::decode(raw_sig).map_err(|e| format!("bad update signature format: {e}"))
}

/// Verifies `sig_text` (a raw 4-line minisign `.sig` or Tauri's base64-wrapped `.sig`) over `data`
/// against `public_key_b64`.
pub fn verify_minisign(public_key_b64: &str, data: &[u8], sig_text: &str) -> Result<(), String> {
    let pk = PublicKey::from_base64(public_key_b64).map_err(|e| format!("bad update public key: {e}"))?;
    let sig = decode_sig(sig_text)?;
    pk.verify(data, &sig, false).map_err(|e| format!("signature check failed: {e}"))
}

/// Streams `path` through minisign verification (64 KiB buffer) so large installers never spike RAM.
pub fn verify_minisign_file(public_key_b64: &str, path: &Path, sig_text: &str) -> Result<(), String> {
    let pk = PublicKey::from_base64(public_key_b64).map_err(|e| format!("bad update public key: {e}"))?;
    let sig = decode_sig(sig_text)?;
    let mut verifier = pk.verify_stream(&sig).map_err(|e| format!("signature check failed: {e}"))?;
    use std::io::Read;
    let mut f = std::fs::File::open(path).map_err(|e| e.to_string())?;
    let mut buf = vec![0u8; 64 * 1024];
    loop {
        match f.read(&mut buf) {
            Ok(0) => break,
            Ok(n) => verifier.update(&buf[..n]),
            Err(e) if e.kind() == std::io::ErrorKind::Interrupted => continue,
            Err(e) => return Err(e.to_string()),
        }
    }
    verifier.finalize().map_err(|e| format!("signature check failed: {e}"))
}

/// Downloads the release installer for `info` into `dest_dir`, verifies SHA-256 against
/// `SHA256SUMS.txt` and minisign `.sig` against `public_key_b64`, and returns the final path.
pub async fn download_and_verify(info: &UpdateInfo, dest_dir: &Path, public_key_b64: &str, on_progress: impl Fn(u64, u64)) -> Result<PathBuf, String> {
    let asset_url = info.asset_url.as_deref().ok_or("no installer for this platform")?;
    let asset_name = info.asset_name.as_deref().ok_or("missing installer name")?;
    let sig_url = info.sig_url.as_deref().ok_or("missing signature file")?;
    let sums_url = info.sums_url.as_deref().ok_or("missing SHA256SUMS.txt")?;
    if !allowed_download_url(asset_url) || !allowed_download_url(sig_url) || !allowed_download_url(sums_url) {
        return Err("refused untrusted update download URL".into());
    }
    let safe = crate::files::safe_name(asset_name);
    tokio::fs::create_dir_all(dest_dir).await.map_err(|e| e.to_string())?;
    let part_path = dest_dir.join(format!("{safe}.part"));
    let final_path = dest_dir.join(&safe);

    let client = cached_client(true)?;
    let ua = format!("Beam/{}", env!("CARGO_PKG_VERSION"));

    let res = client
        .get(asset_url)
        .timeout(DOWNLOAD_TIMEOUT)
        .header("user-agent", &ua)
        .send()
        .await
        .map_err(|e| e.without_url().to_string())?;
    if !res.status().is_success() {
        return Err(format!("download HTTP {}", res.status().as_u16()));
    }
    let total = res.content_length().or(info.asset_size).unwrap_or(0);
    if total > MAX_DOWNLOAD_BYTES {
        return Err("installer exceeds maximum allowed size".into());
    }

    let mut file = tokio::fs::File::create(&part_path).await.map_err(|e| e.to_string())?;
    let mut hasher = Sha256::new();
    let mut done: u64 = 0;
    let mut last_emit: u64 = 0;
    let mut res = res;

    while let Some(chunk) = res.chunk().await.map_err(|e| e.without_url().to_string())? {
        done = done.saturating_add(chunk.len() as u64);
        if done > MAX_DOWNLOAD_BYTES {
            drop(file);
            let _ = tokio::fs::remove_file(&part_path).await;
            return Err("installer exceeds maximum allowed size".into());
        }
        hasher.update(&chunk);
        if let Err(e) = file.write_all(&chunk).await {
            drop(file);
            let _ = tokio::fs::remove_file(&part_path).await;
            return Err(e.to_string());
        }
        if done.saturating_sub(last_emit) >= 256 * 1024 || (total > 0 && done >= total) {
            last_emit = done;
            on_progress(done, total.max(done));
        }
    }
    file.flush().await.map_err(|e| e.to_string())?;
    file.sync_all().await.map_err(|e| e.to_string())?;
    drop(file);

    let actual_hex = data_encoding::HEXLOWER.encode(&hasher.finalize());

    let verify_result: Result<(), String> = async {
        let sums_res = client
            .get(sums_url)
            .timeout(TIMEOUT)
            .header("user-agent", &ua)
            .send()
            .await
            .map_err(|e| e.without_url().to_string())?;
        if !sums_res.status().is_success() {
            return Err(format!("SHA256SUMS HTTP {}", sums_res.status().as_u16()));
        }
        let sums_text = read_text_capped(sums_res, MAX_META_BYTES).await?;
        verify_sha256(&sums_text, asset_name, &actual_hex)?;

        let sig_res = client
            .get(sig_url)
            .timeout(TIMEOUT)
            .header("user-agent", &ua)
            .send()
            .await
            .map_err(|e| e.without_url().to_string())?;
        if !sig_res.status().is_success() {
            return Err(format!("signature HTTP {}", sig_res.status().as_u16()));
        }
        let sig_text = read_text_capped(sig_res, MAX_META_BYTES).await?;
        let pk_owned = public_key_b64.to_string();
        let verify_path = part_path.clone();
        tokio::task::spawn_blocking(move || verify_minisign_file(&pk_owned, &verify_path, &sig_text))
            .await
            .map_err(|e| e.to_string())??;
        Ok(())
    }
    .await;

    if let Err(err) = verify_result {
        let _ = tokio::fs::remove_file(&part_path).await;
        return Err(err);
    }

    tokio::fs::rename(&part_path, &final_path).await.map_err(|e| e.to_string())?;
    // Clean up older installers left behind from previous update downloads.
    if let Ok(mut entries) = tokio::fs::read_dir(dest_dir).await {
        while let Ok(Some(entry)) = entries.next_entry().await {
            let p = entry.path();
            if p != final_path && p.is_file() {
                let _ = tokio::fs::remove_file(&p).await;
            }
        }
    }
    Ok(final_path)
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn versions() {
        assert!(newer("v0.2.0", "0.1.0"));
        assert!(newer("0.10.0", "0.9.9"));
        assert!(!newer("v0.1.0", "0.1.0"));
        assert!(!newer("v0.1.0", "0.2.0"));
        assert!(!newer("v1.0.0-rc1", "0.1.0"), "only plain versions");
        assert!(!newer("latest", "0.1.0"));
    }

    #[test]
    fn picks_the_newest_published_release() {
        let json = r#"[
            {"tag_name": "latest", "html_url": "https://github.com/kimzam30/Nhako-beam/releases/tag/latest", "prerelease": true},
            {"tag_name": "v0.4.0", "html_url": "https://github.com/kimzam30/Nhako-beam/releases/tag/v0.4.0", "draft": true},
            {"tag_name": "v0.2.0", "html_url": "https://github.com/kimzam30/Nhako-beam/releases/tag/v0.2.0", "prerelease": true},
            {"tag_name": "v0.3.0", "html_url": "https://github.com/kimzam30/Nhako-beam/releases/tag/v0.3.0", "prerelease": true},
            {"tag_name": "v0.9.0", "html_url": "https://evil.example/v0.9.0"}
        ]"#;
        let got = pick(json, "0.1.0").unwrap().unwrap();
        assert_eq!(got.version, "0.3.0");
        assert_eq!(got.url, "https://github.com/kimzam30/Nhako-beam/releases/tag/v0.3.0");
        assert_eq!(pick(json, "0.3.0").unwrap(), None);
        assert_eq!(pick("[]", "0.1.0").unwrap(), None);
        assert!(pick(r#"{"message": "API rate limit exceeded"}"#, "0.1.0").is_err());
    }

    #[test]
    fn picks_platform_and_abi_assets() {
        let json = r#"[{
            "tag_name": "v1.1.0",
            "html_url": "https://github.com/kimzam30/Nhako-beam/releases/tag/v1.1.0",
            "assets": [
                {"name": "nhako-beam-1.1.0-linux-amd64.deb", "browser_download_url": "https://github.com/kimzam30/Nhako-beam/releases/download/v1.1.0/nhako-beam-1.1.0-linux-amd64.deb", "size": 1000},
                {"name": "nhako-beam-1.1.0-linux-amd64.deb.sig", "browser_download_url": "https://github.com/kimzam30/Nhako-beam/releases/download/v1.1.0/nhako-beam-1.1.0-linux-amd64.deb.sig", "size": 150},
                {"name": "nhako-beam-1.1.0-windows-x64-setup.exe", "browser_download_url": "https://github.com/kimzam30/Nhako-beam/releases/download/v1.1.0/nhako-beam-1.1.0-windows-x64-setup.exe", "size": 2000},
                {"name": "nhako-beam-1.1.0-windows-x64-setup.exe.sig", "browser_download_url": "https://github.com/kimzam30/Nhako-beam/releases/download/v1.1.0/nhako-beam-1.1.0-windows-x64-setup.exe.sig", "size": 150},
                {"name": "nhako-beam-1.1.0-android-arm64-v8a.apk", "browser_download_url": "https://github.com/kimzam30/Nhako-beam/releases/download/v1.1.0/nhako-beam-1.1.0-android-arm64-v8a.apk", "size": 3000},
                {"name": "nhako-beam-1.1.0-android-arm64-v8a.apk.sig", "browser_download_url": "https://github.com/kimzam30/Nhako-beam/releases/download/v1.1.0/nhako-beam-1.1.0-android-arm64-v8a.apk.sig", "size": 150},
                {"name": "SHA256SUMS.txt", "browser_download_url": "https://github.com/kimzam30/Nhako-beam/releases/download/v1.1.0/SHA256SUMS.txt", "size": 200}
            ]
        }]"#;
        let linux = pick_for(json, "1.0.0", Some("linux-amd64")).unwrap().unwrap();
        assert_eq!(linux.asset_name.as_deref(), Some("nhako-beam-1.1.0-linux-amd64.deb"));
        assert!(linux.sig_url.is_some());
        assert!(linux.sums_url.is_some());

        let win = pick_for(json, "1.0.0", Some("windows-x64")).unwrap().unwrap();
        assert_eq!(win.asset_name.as_deref(), Some("nhako-beam-1.1.0-windows-x64-setup.exe"));

        let apk = pick_for(json, "1.0.0", Some("android-arm64-v8a")).unwrap().unwrap();
        assert_eq!(apk.asset_name.as_deref(), Some("nhako-beam-1.1.0-android-arm64-v8a.apk"));
    }

    #[test]
    fn checks_sha256_sums() {
        let sums = "deadbeef  nhako-beam-1.1.0-linux-amd64.deb\ncafebabe *nhako-beam-1.1.0-windows-x64-setup.exe\n";
        assert!(verify_sha256(sums, "nhako-beam-1.1.0-linux-amd64.deb", "deadbeef").is_ok());
        assert!(verify_sha256(sums, "nhako-beam-1.1.0-windows-x64-setup.exe", "CAFEBABE").is_ok());
        assert!(verify_sha256(sums, "nhako-beam-1.1.0-linux-amd64.deb", "00000000").is_err());
        assert!(verify_sha256(sums, "missing.apk", "deadbeef").is_err());
    }

    #[test]
    fn checks_minisign_signature() {
        // Real signature of b"nhako-beam-verify-test" produced by `@tauri-apps/cli signer sign`
        // with the release key corresponding to DEFAULT_PUBLIC_KEY.
        let tauri_b64_sig = "dW50cnVzdGVkIGNvbW1lbnQ6IHNpZ25hdHVyZSBmcm9tIHRhdXJpIHNlY3JldCBrZXkKUlVUM2VQWnQ5ZVBVNUJXQ2NGNlBaUEZkVzA0alpZUUtyQ09UWCtHNzBXS1lyTVlsMkgwbDRhL1ZNdDBsdTFUZUpGTktHeFRkUTBONGVNc24vcDZFSlhrQ2RHVmZoTFc4dFFzPQp0cnVzdGVkIGNvbW1lbnQ6IHRpbWVzdGFtcDoxNzk2MzA2Njk1CWZpbGU6dG1wLmpxM0J5NjhTS2oKZU9OODJHVXh6eHY2cGxURXNPd0pQUWw3cEpiU3NWeEZnVHRmU0JpOHhXVVQ5S2g5Ui9KY3RnNUFLMGwrdDhyK1JzS3lHT2ZiVFMxbjJJQ1RKdHkxQmc9PQo=";
        assert!(verify_minisign(DEFAULT_PUBLIC_KEY, b"nhako-beam-verify-test", tauri_b64_sig).is_ok());
        // Tampered payload or wrong key must fail.
        assert!(verify_minisign(DEFAULT_PUBLIC_KEY, b"tampered", tauri_b64_sig).is_err());
        assert!(verify_minisign("not-base64!!!", b"nhako-beam-verify-test", tauri_b64_sig).is_err());

        // Streaming file verification matches in-memory verification.
        let dir = crate::store::tests::tempdir("minisign_stream");
        let p = dir.join("payload.bin");
        std::fs::write(&p, b"nhako-beam-verify-test").unwrap();
        assert!(verify_minisign_file(DEFAULT_PUBLIC_KEY, &p, tauri_b64_sig).is_ok());
        std::fs::write(&p, b"tampered").unwrap();
        assert!(verify_minisign_file(DEFAULT_PUBLIC_KEY, &p, tauri_b64_sig).is_err());
    }

    #[test]
    fn allowed_download_urls_cover_github_redirects_only() {
        assert!(allowed_download_url("https://github.com/kimzam30/Nhako-beam/releases/download/v2.0.0/a.apk"));
        assert!(allowed_download_url(
            "https://objects.githubusercontent.com/github-production-release-asset/123"
        ));
        assert!(allowed_download_url(
            "https://release-assets.githubusercontent.com/github-production-release-asset/123"
        ));
        assert!(allowed_download_url("https://github-releases.githubusercontent.com/123"));
        assert!(!allowed_download_url("https://github.com.evil.com/a.apk"));
        assert!(!allowed_download_url("http://github.com/a.apk"));
        assert!(!allowed_download_url("https://evil.example/a.apk"));
    }
}
