//! La voix de Google ou de Microsoft, sans clé : celle que Chrome et Edge offrent à toute page web.
//!
//! Open Flow ouvre une petite page à lui dans le navigateur de l'utilisateur. La page écoute avec l'interface
//! publique du navigateur (Web Speech) et rend le texte au fil de la voix. Rien n'est contourné : le micro est
//! demandé par le navigateur, une seule fois. Le serveur n'écoute que sur cette machine et exige un mot secret.

use serde::{Deserialize, Serialize};
use std::hash::{BuildHasher, Hasher};
use std::io::{BufRead, BufReader, Read, Write};
use std::net::{TcpListener, TcpStream};
use std::path::PathBuf;
use std::process::Child;
use std::sync::{Mutex, OnceLock};
use std::time::{Duration, Instant};

/// Toujours la même porte : le navigateur retient ainsi l'accord donné pour le micro.
const PORT: u16 = 49_334;

#[derive(Default)]
struct Voice {
    line: Option<TcpStream>,
    child: Option<Child>,
    allowed: bool,
    live: bool,
    text: String,
    ended: bool,
    failed: bool,
}

static VOICE: Mutex<Voice> = Mutex::new(Voice { line: None, child: None, allowed: false, live: false, text: String::new(), ended: false, failed: false });
static PAGE: Mutex<String> = Mutex::new(String::new());

fn voice() -> std::sync::MutexGuard<'static, Voice> {
    VOICE.lock().unwrap_or_else(|e| e.into_inner())
}

fn secret() -> &'static str {
    static KEY: OnceLock<String> = OnceLock::new();
    KEY.get_or_init(|| (0..3).map(|_| format!("{:016x}", std::collections::hash_map::RandomState::new().build_hasher().finish())).collect())
}

#[derive(Serialize, Clone, PartialEq, Debug)]
pub struct Browser {
    pub id: &'static str,
    /// Celui dont la voix répond.
    pub voice: &'static str,
    #[serde(skip)]
    pub path: PathBuf,
}

/// Les navigateurs installés qui savent écouter.
pub fn browsers() -> Vec<Browser> {
    let found = |paths: Vec<PathBuf>| paths.into_iter().find(|p| p.exists());
    #[cfg(target_os = "windows")]
    let (chrome, edge) = {
        let roots: Vec<PathBuf> = ["ProgramFiles", "ProgramFiles(x86)", "LocalAppData"].iter().filter_map(|v| std::env::var_os(v)).map(PathBuf::from).collect();
        let all = |tail: &str| roots.iter().map(|r| r.join(tail)).collect::<Vec<_>>();
        (all("Google\\Chrome\\Application\\chrome.exe"), all("Microsoft\\Edge\\Application\\msedge.exe"))
    };
    #[cfg(target_os = "macos")]
    let (chrome, edge) = {
        let home = std::env::var_os("HOME").map(PathBuf::from).unwrap_or_default();
        let all = |tail: &str| vec![PathBuf::from("/Applications").join(tail), home.join("Applications").join(tail)];
        (all("Google Chrome.app/Contents/MacOS/Google Chrome"), all("Microsoft Edge.app/Contents/MacOS/Microsoft Edge"))
    };
    #[cfg(not(any(target_os = "windows", target_os = "macos")))]
    let (chrome, edge) = {
        let all = |names: &[&str]| std::env::var_os("PATH").map(|p| std::env::split_paths(&p).flat_map(|d| names.iter().map(move |n| d.join(n)).collect::<Vec<_>>()).collect::<Vec<_>>()).unwrap_or_default();
        (all(&["google-chrome-stable", "google-chrome"]), all(&["microsoft-edge-stable", "microsoft-edge"]))
    };
    [("chrome", "Google", found(chrome)), ("edge", "Microsoft", found(edge))].into_iter().filter_map(|(id, voice, p)| p.map(|path| Browser { id, voice, path })).collect()
}

pub fn chosen(wanted: &str) -> Option<Browser> {
    let all = browsers();
    all.iter().find(|b| b.id == wanted).or(all.first()).cloned()
}

/// Ouvre la page d'écoute, ou ne fait rien si elle est déjà là.
pub fn open(wanted: &str, words: &str) -> Result<(), String> {
    *PAGE.lock().unwrap_or_else(|e| e.into_inner()) = include_str!("voice.html").replace("/*WORDS*/{}", &words.replace("</", "<\\/"));
    if connected() {
        return Ok(());
    }
    let browser = chosen(wanted).ok_or("voice_none|")?;
    serve()?;
    let mut v = voice();
    if let Some(mut old) = v.child.take() {
        let _ = old.kill();
    }
    let child = std::process::Command::new(&browser.path)
        .arg(format!("--app=http://127.0.0.1:{PORT}/?k={}", secret()))
        .arg(format!("--user-data-dir={}", crate::store::data_dir().join(format!("voice-{}", browser.id)).display()))
        .args(["--no-first-run", "--no-default-browser-check", "--window-size=400,440", "--disable-background-timer-throttling", "--disable-renderer-backgrounding", "--disable-backgrounding-occluded-windows"])
        .stdin(std::process::Stdio::null())
        .stdout(std::process::Stdio::null())
        .stderr(std::process::Stdio::null())
        .spawn()
        .map_err(|e| format!("error_provider|{}|{e}", browser.voice))?;
    v.child = Some(child);
    Ok(())
}

pub fn close() {
    let mut v = voice();
    v.line = None;
    v.allowed = false;
    if let Some(mut c) = v.child.take() {
        let _ = c.kill();
        let _ = c.wait();
    }
}

pub fn connected() -> bool {
    voice().line.is_some()
}

/// La page est ouverte et le micro est accordé.
pub fn ready() -> bool {
    let v = voice();
    v.line.is_some() && v.allowed
}

pub fn partial() -> String {
    voice().text.clone()
}

/// Le navigateur a entendu quelque chose, même si notre micro est resté muet.
pub fn said() -> bool {
    let v = voice();
    v.live && !v.text.trim().is_empty()
}

fn send(v: &mut Voice, message: &str) -> bool {
    let ok = v.line.as_mut().is_some_and(|l| l.write_all(format!("data: {message}\n\n").as_bytes()).and_then(|_| l.flush()).is_ok());
    if !ok {
        v.line = None;
    }
    ok
}

pub fn start(language: &str) -> bool {
    let tag: String = language.chars().filter(|c| c.is_ascii_alphanumeric() || *c == '-').take(12).collect();
    let mut v = voice();
    v.text.clear();
    v.ended = false;
    v.failed = false;
    v.live = send(&mut v, &format!("{{\"go\":true,\"lang\":\"{tag}\"}}"));
    v.live
}

pub fn stop() {
    let mut v = voice();
    if v.live {
        send(&mut v, "{\"go\":false}");
    }
}

/// Le texte de la dictée qui vient de finir. Une erreur tout de suite s'il n'y en a pas : le moteur suivant attend.
pub async fn finish() -> Result<String, String> {
    let limit = Instant::now() + Duration::from_millis(3_500);
    loop {
        {
            let mut v = voice();
            if !v.live {
                return Err("error_no_provider|".into());
            }
            if v.ended || v.failed || Instant::now() > limit || v.line.is_none() {
                v.live = false;
                let text = std::mem::take(&mut v.text);
                return if text.trim().is_empty() { Err("error_silence|".into()) } else { Ok(text) };
            }
        }
        tokio::time::sleep(Duration::from_millis(30)).await;
    }
}

#[derive(Deserialize, Default)]
#[serde(default)]
struct Said {
    allowed: Option<bool>,
    text: Option<String>,
    end: bool,
    error: Option<String>,
}

fn serve() -> Result<(), String> {
    static OPEN: Mutex<bool> = Mutex::new(false);
    let mut open = OPEN.lock().unwrap_or_else(|e| e.into_inner());
    if *open {
        return Ok(());
    }
    let door = TcpListener::bind(("127.0.0.1", PORT)).map_err(|e| format!("error_provider|Open Flow|{e}"))?;
    *open = true;
    std::thread::spawn(move || {
        for guest in door.incoming().flatten() {
            std::thread::spawn(move || {
                let _ = answer(guest);
            });
        }
    });
    Ok(())
}

fn answer(mut guest: TcpStream) -> std::io::Result<()> {
    guest.set_read_timeout(Some(Duration::from_secs(5)))?;
    let mut input = BufReader::new(guest.try_clone()?);
    let mut first = String::new();
    input.read_line(&mut first)?;
    let (mut length, mut host) = (0usize, String::new());
    loop {
        let mut l = String::new();
        if input.read_line(&mut l)? == 0 || l.trim().is_empty() {
            break;
        }
        let (name, value) = l.split_once(':').unwrap_or((&l, ""));
        match name.to_ascii_lowercase().as_str() {
            "content-length" => length = value.trim().parse().unwrap_or(0),
            "host" => host = value.trim().into(),
            _ => {}
        }
    }
    let path = first.split(' ').nth(1).unwrap_or("");
    let known = host == format!("127.0.0.1:{PORT}") && path.split_once("?k=").is_some_and(|(_, k)| k == secret());
    if !known {
        return guest.write_all(b"HTTP/1.1 403 Forbidden\r\nContent-Length: 0\r\nConnection: close\r\n\r\n");
    }
    if path.starts_with("/events") {
        guest.write_all(b"HTTP/1.1 200 OK\r\nContent-Type: text/event-stream\r\nCache-Control: no-store\r\n\r\n: bonjour\n\n")?;
        guest.set_write_timeout(Some(Duration::from_secs(2)))?;
        voice().line = Some(guest.try_clone()?);
        // La page fermée, la ligne se coupe : la lecture rend zéro.
        guest.set_read_timeout(None)?;
        let mut rest = [0u8; 16];
        while matches!(input.read(&mut rest), Ok(n) if n > 0) {}
        let mut v = voice();
        let mine = v.line.as_ref().and_then(|l| l.peer_addr().ok()) == guest.peer_addr().ok();
        if mine {
            v.line = None;
            v.allowed = false;
        }
        return Ok(());
    }
    if path.starts_with("/said") {
        let mut body = vec![0u8; length.min(200_000)];
        input.read_exact(&mut body)?;
        let said: Said = serde_json::from_slice(&body).unwrap_or_default();
        let mut v = voice();
        if let Some(a) = said.allowed {
            v.allowed = a;
        }
        if let Some(t) = said.text {
            v.text = t;
        }
        v.ended |= said.end;
        v.failed |= said.error.is_some();
        return guest.write_all(b"HTTP/1.1 204 No Content\r\nConnection: close\r\n\r\n");
    }
    let page = PAGE.lock().map(|p| p.clone()).unwrap_or_default();
    guest.write_all(format!("HTTP/1.1 200 OK\r\nContent-Type: text/html; charset=utf-8\r\nCache-Control: no-store\r\nReferrer-Policy: no-referrer\r\nContent-Length: {}\r\nConnection: close\r\n\r\n", page.len()).as_bytes())?;
    guest.write_all(page.as_bytes())
}

#[cfg(test)]
mod tests {
    use super::*;

    fn ask(path: &str, method: &str, body: &str) -> TcpStream {
        let mut c = TcpStream::connect(("127.0.0.1", PORT)).unwrap();
        c.write_all(format!("{method} {path} HTTP/1.1\r\nHost: 127.0.0.1:{PORT}\r\nContent-Length: {}\r\n\r\n{body}", body.len()).as_bytes()).unwrap();
        c
    }
    fn read(mut c: TcpStream) -> String {
        let mut s = String::new();
        let _ = c.read_to_string(&mut s);
        s
    }

    #[test]
    fn une_dictee_par_le_navigateur() {
        serve().unwrap();
        assert!(read(ask("/?k=faux", "GET", "")).starts_with("HTTP/1.1 403"), "sans le mot secret, rien");
        let k = secret();
        let line = ask(&format!("/events?k={k}"), "GET", "");
        std::thread::sleep(Duration::from_millis(150));
        read(ask(&format!("/said?k={k}"), "POST", "{\"allowed\":true}"));
        assert!(ready());
        assert!(start("fr-FR"));
        read(ask(&format!("/said?k={k}"), "POST", "{\"text\":\"bonjour\"}"));
        assert_eq!(partial(), "bonjour");
        stop();
        read(ask(&format!("/said?k={k}"), "POST", "{\"text\":\"Bonjour à tous\",\"end\":true}"));
        assert_eq!(tauri::async_runtime::block_on(finish()).unwrap(), "Bonjour à tous");
        assert!(tauri::async_runtime::block_on(finish()).is_err(), "une dictée ne sert qu'une fois");
        let mut lines = BufReader::new(line.try_clone().unwrap()).lines();
        assert!(lines.by_ref().map_while(Result::ok).any(|l| l.contains("\"go\":true,\"lang\":\"fr-FR\"")));
        line.shutdown(std::net::Shutdown::Both).unwrap();
        std::thread::sleep(Duration::from_millis(150));
        assert!(!connected(), "page fermée");
    }
}
