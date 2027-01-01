//! Cherche une nouvelle version sur GitHub, vérifie son empreinte et l'installe.

use crate::providers::client;
use futures_util::StreamExt;
use serde::{Deserialize, Serialize};
use sha2::{Digest, Sha256};
use std::io::Write;
use tauri::Emitter;

const RELEASES: &str = "https://api.github.com/repos/joynix28/Open-Flow/releases?per_page=20";

#[derive(Deserialize)]
struct Asset {
    name: String,
    browser_download_url: String,
    size: u64,
    digest: Option<String>,
}

#[derive(Deserialize)]
struct Release {
    tag_name: String,
    prerelease: bool,
    draft: bool,
    assets: Vec<Asset>,
}

#[derive(Serialize, Deserialize, Clone)]
pub struct Found {
    pub version: String,
    pub name: String,
    pub url: String,
    pub size: u64,
    pub digest: String,
}

/// 4.0.0-beta.2 vient après 4.0.0-beta.1 et avant 4.0.0.
fn rank(v: &str) -> (Vec<u32>, u32) {
    let v = v.trim_start_matches('v');
    let (main, pre) = v.split_once('-').map_or((v, None), |(a, b)| (a, Some(b)));
    let digits = |s: &str| s.chars().filter(char::is_ascii_digit).collect::<String>().parse().unwrap_or(0);
    (main.split('.').map(digits).collect(), pre.map_or(u32::MAX, digits))
}

/// Fin du nom de fichier qui convient à cet ordinateur.
fn suffix() -> String {
    let arch = match std::env::consts::ARCH { "x86_64" => "x64", "aarch64" => "arm64", _ => "x86" };
    match std::env::consts::OS {
        "windows" => format!("windows-{arch}.exe"),
        "macos" => "macos-universal.dmg".into(),
        _ if std::env::var_os("APPIMAGE").is_some() => format!("linux-{arch}.AppImage"),
        // Fedora, openSUSE et leurs cousins n'ont pas dpkg.
        _ if !std::path::Path::new("/usr/bin/dpkg").exists() => format!("linux-{arch}.rpm"),
        _ => format!("linux-{arch}.deb"),
    }
}

pub async fn check() -> Result<Option<Found>, String> {
    let current = env!("CARGO_PKG_VERSION");
    let list: Vec<Release> = client().get(RELEASES).header("Accept", "application/vnd.github+json").send().await.and_then(|r| r.error_for_status())
        .map_err(|_| "error_network|")?.json().await.map_err(|_| "error_network|")?;
    let end = suffix();
    Ok(list.into_iter()
        .filter(|r| !r.draft && (current.contains('-') || !r.prerelease) && rank(&r.tag_name) > rank(current))
        .filter_map(|r| {
            let a = r.assets.into_iter().find(|a| a.name.ends_with(&end))?;
            Some(Found { version: r.tag_name.trim_start_matches('v').into(), name: a.name, url: a.browser_download_url, size: a.size, digest: a.digest.unwrap_or_default() })
        })
        .max_by_key(|f| rank(&f.version)))
}

/// Notre dépôt, sous son nom d'aujourd'hui ou celui d'avant : GitHub peut donner l'un ou l'autre.
fn ours(url: &str) -> bool {
    url.strip_prefix("https://github.com/joynix28/")
        .and_then(|r| r.split_once('/'))
        .is_some_and(|(repo, rest)| (repo.eq_ignore_ascii_case("Open-Flow") || repo.eq_ignore_ascii_case("joynixscribe")) && rest.starts_with("releases/download/"))
}

pub async fn install(app: &tauri::AppHandle, found: Found) -> Result<(), String> {
    const FAILED: &str = "update_failed|";
    // La page transmet ce que check() a trouvé : on revérifie que cela vient bien de notre dépôt.
    if !ours(&found.url) || found.name.contains(['/', '\\']) {
        return Err(FAILED.into());
    }
    let path = std::env::temp_dir().join(&found.name);
    let response = client().get(&found.url).send().await.and_then(|r| r.error_for_status()).map_err(|_| "error_network|")?;
    let mut file = std::fs::File::create(&path).map_err(|_| FAILED)?;
    let (mut hash, mut got, mut stream) = (Sha256::new(), 0u64, response.bytes_stream());
    while let Some(chunk) = stream.next().await {
        let chunk = chunk.map_err(|_| "error_network|")?;
        hash.update(&chunk);
        file.write_all(&chunk).map_err(|_| FAILED)?;
        got += chunk.len() as u64;
        let _ = app.emit_to("main", "update-progress", got as f64 / found.size.max(1) as f64);
    }
    drop(file);
    let seen: String = hash.finalize().iter().map(|b| format!("{b:02x}")).collect();
    if let Some(want) = found.digest.strip_prefix("sha256:") {
        if !want.eq_ignore_ascii_case(&seen) {
            let _ = std::fs::remove_file(&path);
            return Err(FAILED.into());
        }
    }
    launch(&path).map_err(|_| FAILED.into())
}

#[cfg(target_os = "windows")]
fn launch(path: &std::path::Path) -> std::io::Result<()> {
    // /P : barre de progression sans question ; /R : relance l'application à la fin.
    std::process::Command::new(path).args(["/P", "/R"]).spawn().map(|_| ())
}

#[cfg(target_os = "macos")]
fn launch(path: &std::path::Path) -> std::io::Result<()> {
    std::process::Command::new("open").arg(path).spawn().map(|_| ())
}

#[cfg(target_os = "linux")]
fn launch(path: &std::path::Path) -> std::io::Result<()> {
    use std::os::unix::fs::PermissionsExt;
    if let Some(current) = std::env::var_os("APPIMAGE") {
        std::fs::set_permissions(path, std::fs::Permissions::from_mode(0o755))?;
        let next = std::path::PathBuf::from(&current).with_extension("new");
        std::fs::copy(path, &next)?;
        std::fs::rename(&next, &current)?;
        return std::process::Command::new(current).spawn().map(|_| ());
    }
    std::process::Command::new("xdg-open").arg(path).spawn().map(|_| ())
}

#[cfg(test)]
mod tests {
    use super::{ours, rank};

    #[test]
    fn le_depot_sous_ses_deux_noms_et_aucun_autre() {
        assert!(ours("https://github.com/joynix28/Open-Flow/releases/download/v4/a.exe"));
        assert!(ours("https://github.com/joynix28/joynixscribe/releases/download/v4/a.exe"));
        assert!(!ours("https://github.com/joynix28/autre/releases/download/v4/a.exe"));
        assert!(!ours("https://github.com.evil.com/joynix28/Open-Flow/releases/download/a.exe"));
    }

    #[test]
    fn ordre_des_versions() {
        assert!(rank("v4.0.0-beta.2") > rank("4.0.0-beta.1"));
        assert!(rank("4.0.0") > rank("4.0.0-beta.9"));
        assert!(rank("3.1.1") < rank("4.0.0-beta.1"));
    }
}
