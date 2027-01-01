//! Commandes Tauri exposées à l'interface (fenêtre principale + bulle).
//!
//! Contrat simple : l'interface pilote la dictée (un seul moteur, dans la
//! fenêtre principale), Rust fournit micro, transcription, insertion,
//! réglages et intégration système. Toutes les erreurs sont des messages
//! français affichables tels quels.

use crate::audio::{self, encode_wav, MicDevice};
use crate::dictation::{merge_segment, MergeResult};
use crate::insert::{self, InsertResult};
use crate::settings::Settings;
use crate::{hotkey, providers, store, system, AppState};
use base64::Engine;
use serde::Serialize;
use std::sync::atomic::Ordering;
use tauri::{Emitter, Manager, State};
use tauri_plugin_global_shortcut::GlobalShortcutExt;

// ── Infos application ──────────────────────────────────────────────────────

#[derive(Serialize)]
pub struct AppInfo {
    pub version: String,
    /// "windows" | "wayland" | "x11" | "linux"
    pub session: String,
    pub os: String,
    pub data_dir: String,
    pub hotkey_ok: bool,
    pub hotkey_display: String,
}

#[tauri::command]
pub fn app_info(state: State<AppState>) -> AppInfo {
    let settings = state.settings.lock().map(|s| s.clone()).unwrap_or_default();
    AppInfo {
        version: env!("CARGO_PKG_VERSION").to_string(),
        session: insert::session_type().to_string(),
        os: std::env::consts::OS.to_string(),
        data_dir: store::data_dir().display().to_string(),
        hotkey_ok: crate::HOTKEY_OK.load(Ordering::Relaxed),
        hotkey_display: hotkey::display(&settings.hotkey),
    }
}

// ── Réglages ───────────────────────────────────────────────────────────────

pub fn normalize(settings: &mut Settings) {
    let today = store::today();
    if settings.usage_day != today {
        settings.usage_day = today;
        settings.used_today = 0;
    }
    // Ancien champ synchronisé (retour arrière 3.0 sans casse).
    settings.auto_type = settings.insert_enabled && settings.insert_mode == "type";
}

#[tauri::command]
pub fn load_settings(state: State<AppState>) -> Settings {
    let mut s = state.settings.lock().map(|g| g.clone()).unwrap_or_default();
    normalize(&mut s);
    s
}

#[tauri::command]
pub fn save_settings(
    app: tauri::AppHandle,
    state: State<AppState>,
    settings: Settings,
) -> Result<Settings, String> {
    let mut s = settings;
    // Le compteur journalier fait foi côté Rust, pas dans le formulaire.
    if let Ok(guard) = state.settings.lock() {
        s.used_today = guard.used_today;
        s.usage_day = guard.usage_day.clone();
    }
    normalize(&mut s);
    store::save_settings(&s)?;
    if let Ok(mut guard) = state.settings.lock() {
        *guard = s.clone();
    }
    crate::set_bubble_visible(&app, s.bubble_enabled && s.onboarding_done);
    crate::shield_bubble(&app, s.hide_on_capture);
    crate::tray::sync(&app, &s);
    if let Some(main) = app.get_webview_window("main") {
        let _ = main.set_always_on_top(s.always_on_top);
        let _ = main.set_theme(crate::theme(&s.theme));
    }
    Ok(s)
}

#[tauri::command]
pub fn reset_usage(state: State<AppState>) -> Result<Settings, String> {
    let mut s = state.settings.lock().map(|g| g.clone()).unwrap_or_default();
    s.used_today = 0;
    s.usage_day = store::today();
    store::save_settings(&s)?;
    if let Ok(mut guard) = state.settings.lock() {
        *guard = s.clone();
    }
    Ok(s)
}

// ── Raccourci global ───────────────────────────────────────────────────────

/// (Ré)enregistre le raccourci depuis les réglages. En cas de conflit
/// (déjà pris par une autre application), l'ancien raccourci est restauré
/// et l'erreur explique quoi faire.
pub fn apply_hotkey(app: &tauri::AppHandle) -> Result<(), String> {
    let state = app.state::<AppState>();
    let settings = state.settings.lock().map(|s| s.clone()).unwrap_or_default();
    let manager = app.global_shortcut();

    let previous = state
        .current_hotkey
        .lock()
        .map(|g| *g)
        .unwrap_or(None);

    if !settings.hotkey_enabled {
        if let Some(old) = previous {
            let _ = manager.unregister(old);
        }
        if let Ok(mut guard) = state.current_hotkey.lock() {
            *guard = None;
        }
        crate::HOTKEY_OK.store(false, Ordering::Relaxed);
        return Ok(());
    }

    let shortcut = hotkey::parse(&settings.hotkey)?;
    if previous == Some(shortcut) && manager.is_registered(shortcut) {
        crate::HOTKEY_OK.store(true, Ordering::Relaxed);
        return Ok(());
    }
    if let Some(old) = previous {
        let _ = manager.unregister(old);
    }
    match manager.register(shortcut) {
        Ok(()) => {
            if let Ok(mut guard) = state.current_hotkey.lock() {
                *guard = Some(shortcut);
            }
            crate::HOTKEY_OK.store(true, Ordering::Relaxed);
            Ok(())
        }
        Err(e) => {
            // Restaurer l'ancien pour ne pas laisser l'utilisateur sans rien.
            if let Some(old) = previous {
                if manager.register(old).is_ok() {
                    crate::HOTKEY_OK.store(true, Ordering::Relaxed);
                }
            }
            eprintln!("[hotkey] {e}");
            Err(format!("error_hotkey|{}", hotkey::display(&settings.hotkey)))
        }
    }
}

/// Change le raccourci à chaud et le persiste.
#[tauri::command]
pub fn set_hotkey(
    app: tauri::AppHandle,
    state: State<AppState>,
    spec: String,
    enabled: bool,
) -> Result<String, String> {
    if enabled {
        hotkey::parse(&spec)?; // validation avant de toucher à l'existant
    }
    let old = state.settings.lock().map(|s| s.clone()).unwrap_or_default();
    let mut next = old.clone();
    next.hotkey = spec;
    next.hotkey_enabled = enabled;
    if let Ok(mut guard) = state.settings.lock() {
        *guard = next.clone();
    }
    if let Err(e) = apply_hotkey(&app) {
        if let Ok(mut guard) = state.settings.lock() {
            *guard = old;
        }
        return Err(e);
    }
    store::save_settings(&next)?;
    Ok(hotkey::display(&next.hotkey))
}

// ── Micro ──────────────────────────────────────────────────────────────────

#[tauri::command]
pub fn mic_list() -> Vec<MicDevice> {
    audio::list_devices()
}

/// Démarre le micro en mode test (jauge de niveau). C'est ce premier accès
/// qui déclenche la demande d'autorisation Windows.
#[tauri::command]
pub fn mic_test_start(state: State<AppState>, device: String) -> Result<(), String> {
    let mut capture = state.capture.lock().map_err(|e| e.to_string())?;
    capture.start(&device)
}

#[tauri::command]
pub fn mic_test_stop(state: State<AppState>) {
    if let Ok(mut capture) = state.capture.lock() {
        capture.cancel();
    }
}

// ── Enregistrement ─────────────────────────────────────────────────────────

#[derive(Serialize)]
pub struct RecordStatus {
    pub running: bool,
    pub level: f32,
    pub seconds: f32,
}

#[tauri::command]
pub fn record_start(state: State<AppState>) -> Result<(), String> {
    let mut settings = state.settings.lock().map(|s| s.clone()).unwrap_or_default();
    normalize(&mut settings);
    if settings.daily_limit > 0 && settings.used_today >= settings.daily_limit {
        return Err("error_daily|".into());
    }
    let mut capture = state.capture.lock().map_err(|e| e.to_string())?;
    capture.start(&settings.mic_device)
}

#[tauri::command]
pub fn record_status(state: State<AppState>) -> RecordStatus {
    match state.capture.lock() {
        Ok(c) => RecordStatus {
            running: c.is_running(),
            level: c.level(),
            seconds: c.duration_secs(),
        },
        Err(_) => RecordStatus {
            running: false,
            level: 0.0,
            seconds: 0.0,
        },
    }
}

#[derive(Serialize)]
pub struct Snapshot {
    pub wav_b64: String,
    pub rms: f32,
    pub seconds: f32,
    /// À passer à `record_commit` après transcription réussie.
    pub end: usize,
}

/// Audio non encore transcrit (streaming). `overlap_secs` retient la fin
/// du segment : un mot peut être en cours d'articulation.
#[tauri::command]
pub fn record_snapshot(
    state: State<AppState>,
    overlap_secs: Option<f32>,
) -> Result<Snapshot, String> {
    let capture = state.capture.lock().map_err(|e| e.to_string())?;
    let rate = capture.sample_rate();
    let (samples, level, end) =
        capture.snapshot(overlap_secs.unwrap_or(0.15).clamp(0.0, 1.0));
    if samples.len() < (rate as usize / 2) {
        return Ok(Snapshot {
            wav_b64: String::new(),
            rms: level,
            seconds: 0.0,
            end,
        });
    }
    let seconds = samples.len() as f32 / rate as f32;
    let wav = encode_wav(&samples, rate);
    Ok(Snapshot {
        wav_b64: base64::engine::general_purpose::STANDARD.encode(&wav),
        rms: level,
        seconds,
        end,
    })
}

/// Marque un segment comme transcrit (après succès uniquement : en cas
/// d'échec, l'audio est réessayé puis inclus dans la queue finale).
#[tauri::command]
pub fn record_commit(state: State<AppState>, up_to: usize) {
    if let Ok(capture) = state.capture.lock() {
        capture.commit(up_to);
    }
}

#[derive(Serialize)]
pub struct Stopped {
    /// Queue non encore transcrite (tout l'audio en mode classique).
    pub wav_b64: String,
    pub seconds: f32,
    pub total_seconds: f32,
    pub committed: usize,
}

#[tauri::command]
pub fn record_stop(state: State<AppState>) -> Result<Stopped, String> {
    let mut capture = state.capture.lock().map_err(|e| e.to_string())?;
    let rate = capture.sample_rate();
    let committed = capture.committed();
    let samples = capture.stop();
    if committed == 0 && samples.len() < (rate as usize / 5) {
        return Err("error_short|".into());
    }
    let total_seconds = samples.len() as f32 / rate as f32;
    let tail = samples.get(committed.min(samples.len())..).unwrap_or(&[]);
    let wav = encode_wav(tail, rate);
    Ok(Stopped {
        wav_b64: base64::engine::general_purpose::STANDARD.encode(&wav),
        seconds: tail.len() as f32 / rate as f32,
        total_seconds,
        committed,
    })
}

#[tauri::command]
pub fn record_cancel(state: State<AppState>) {
    if let Ok(mut capture) = state.capture.lock() {
        capture.cancel();
    }
}

// ── Transcription ──────────────────────────────────────────────────────────

#[tauri::command]
pub async fn transcribe(
    state: State<'_, AppState>,
    wav_b64: String,
) -> Result<providers::Transcription, String> {
    if wav_b64.is_empty() {
        return Err("error_silence|".into());
    }
    let wav = base64::engine::general_purpose::STANDARD
        .decode(&wav_b64)
        .map_err(|e| format!("Audio illisible : {e}"))?;
    let mut settings = state.settings.lock().map(|s| s.clone()).unwrap_or_default();
    normalize(&mut settings);
    providers::transcribe(&settings, &wav).await
}

/// Teste une clé (brouillon de l'assistant/réglages) sans consommer de
/// transcription.
#[tauri::command]
pub async fn test_key(settings: Settings, engine: String) -> Result<(), String> {
    providers::test_key(&settings, &engine).await
}

/// Les modèles ouverts par la clé de ce moteur.
#[tauri::command]
pub async fn list_models(state: State<'_, AppState>, engine: String) -> Result<Vec<String>, String> {
    let settings = state.settings.lock().map(|s| s.clone()).unwrap_or_default();
    Ok(providers::models(&settings, &engine).await)
}

#[tauri::command]
pub async fn rewrite(state: State<'_, AppState>, text: String, style: String) -> Result<String, String> {
    let settings = state.settings.lock().map(|s| s.clone()).unwrap_or_default();
    providers::rewrite(&settings, &text, &style).await
}

#[tauri::command]
pub fn merge(existing: String, segment: String) -> MergeResult {
    merge_segment(&existing, &segment)
}

// ── La voix du navigateur ─────────────────────────────────────────────────

#[derive(Serialize)]
pub struct VoiceState {
    pub browsers: Vec<crate::voice::Browser>,
    pub open: bool,
    pub ready: bool,
    pub text: String,
}

#[tauri::command]
pub fn voice_state() -> VoiceState {
    VoiceState { browsers: crate::voice::browsers(), open: crate::voice::connected(), ready: crate::voice::ready(), text: crate::voice::partial() }
}

#[tauri::command]
pub fn voice_open(state: State<AppState>, words: serde_json::Value) -> Result<(), String> {
    let wanted = state.settings.lock().map(|s| s.voice_browser.clone()).unwrap_or_default();
    crate::voice::open(&wanted, &words.to_string())
}

#[tauri::command]
pub fn voice_close() {
    crate::voice::close();
}

#[tauri::command]
pub fn voice_start(language: String) -> bool {
    crate::voice::ready() && crate::voice::start(&language)
}

#[tauri::command]
pub fn voice_stop() {
    crate::voice::stop();
}

#[tauri::command]
pub fn voice_partial() -> String {
    crate::voice::partial()
}

// ── Historique + compteur ──────────────────────────────────────────────────

#[derive(Serialize)]
pub struct HistoryResult {
    pub history: Vec<store::HistoryEntry>,
    pub used_today: u32,
    pub daily_limit: u32,
}

fn history_result(state: &State<AppState>, history: Vec<store::HistoryEntry>) -> HistoryResult {
    let s = state.settings.lock().map(|g| g.clone()).unwrap_or_default();
    HistoryResult {
        history,
        used_today: s.used_today,
        daily_limit: s.daily_limit,
    }
}

/// Une dictée terminée = 1 au compteur + 1 entrée d'historique, quel que
/// soit le nombre de segments.
#[tauri::command]
pub fn history_add(
    state: State<AppState>,
    text: String,
    provider: String,
    model: String,
    duration_secs: f32,
    latency_ms: Option<u64>,
) -> HistoryResult {
    let mut settings = state.settings.lock().map(|s| s.clone()).unwrap_or_default();
    normalize(&mut settings);
    settings.used_today = settings.used_today.saturating_add(1);
    let _ = store::save_settings(&settings);
    if let Ok(mut guard) = state.settings.lock() {
        *guard = settings;
    }
    let entry = store::HistoryEntry {
        id: store::now_millis().to_string(),
        text,
        provider,
        model,
        duration_secs,
        created_at: store::now_millis(),
        app_hint: String::new(),
        latency_ms: latency_ms.unwrap_or(0),
    };
    history_result(&state, store::add_history(entry))
}

#[tauri::command]
pub fn history_list(state: State<AppState>) -> HistoryResult {
    history_result(&state, store::load_history())
}

#[tauri::command]
pub fn history_delete(state: State<AppState>, id: String) -> HistoryResult {
    history_result(&state, store::delete_history(&id))
}

#[tauri::command]
pub fn history_clear(state: State<AppState>) -> HistoryResult {
    history_result(&state, store::clear_history())
}

// ── Insertion / presse-papiers ─────────────────────────────────────────────

#[tauri::command]
pub fn insert_text(text: String, mode: String) -> Result<InsertResult, String> {
    insert::insert_text(&text, &mode)
}

#[tauri::command]
pub fn copy_text(text: String) -> Result<(), String> {
    insert::copy_to_clipboard(&text)
}

/// Lu seulement quand l'utilisateur presse « Coller ma clé ».
#[tauri::command]
pub fn paste_text() -> String {
    insert::read_clipboard()
}

// ── Bulle flottante ────────────────────────────────────────────────────────

#[tauri::command]
pub fn set_bubble_enabled(app: tauri::AppHandle, enabled: bool) {
    crate::apply_bubble_enabled(&app, enabled);
}

/// Clic sur la bulle : la fenêtre principale démarre/arrête la dictée.
#[tauri::command]
pub fn bubble_toggle(app: tauri::AppHandle) {
    let _ = app.emit_to("main", "toggle-dictation", "bubble");
}

#[tauri::command]
pub fn bubble_open_main(app: tauri::AppHandle) {
    crate::show_main(&app);
}

#[tauri::command]
pub fn bubble_hide(app: tauri::AppHandle) {
    crate::apply_bubble_enabled(&app, false);
}

/// État de dictée diffusé par la fenêtre principale vers la bulle.
#[tauri::command]
pub fn dictation_state(app: tauri::AppHandle, payload: serde_json::Value) {
    static LAST: std::sync::Mutex<String> = std::sync::Mutex::new(String::new());
    let phase = payload["phase"].as_str().unwrap_or("idle").to_string();
    let changed = LAST.lock().map(|mut l| std::mem::replace(&mut *l, phase.clone()) != phase).unwrap_or(false);
    if changed {
        crate::tray::listening(&app, phase == "recording");
        let (always, live) = app.state::<AppState>().settings.lock().map(|s| (s.bubble_enabled, s.bubble_live)).unwrap_or((false, false));
        // Sans pastille à demeure, elle vient le temps de la dictée, sauf si la fenêtre est déjà devant.
        if !always && live {
            let front = app.get_webview_window("main").map(|w| w.is_focused().unwrap_or(false)).unwrap_or(false);
            crate::set_bubble_visible(&app, phase != "idle" && !front);
        }
    }
    let _ = app.emit_to("bubble", "dictation-state", payload);
}

/// Un détail technique de la page, dans la sortie du programme.
#[tauri::command]
pub fn trace(text: String) {
    eprintln!("[page] {}", text.chars().take(600).collect::<String>());
}

/// Les mots du menu près de l'horloge, dans la langue de l'interface.
#[tauri::command]
pub fn tray_words(app: tauri::AppHandle, words: std::collections::HashMap<String, String>) {
    crate::tray::words(&app, &words);
}

#[tauri::command]
pub fn notify(app: tauri::AppHandle, title: String, body: String) {
    use tauri_plugin_notification::NotificationExt;
    let _ = app.notification().builder().title(title).body(body).show();
}

#[derive(Serialize)]
pub struct Access {
    /// Écrire dans les autres logiciels : macOS le demande, les autres non.
    pub typing: bool,
    /// Ce qu'un raccourci du bureau doit lancer.
    pub command: String,
}

#[cfg(target_os = "macos")]
#[link(name = "ApplicationServices", kind = "framework")]
extern "C" {
    fn AXIsProcessTrusted() -> bool;
}

#[tauri::command]
pub fn access() -> Access {
    #[cfg(target_os = "macos")]
    let typing = unsafe { AXIsProcessTrusted() };
    #[cfg(not(target_os = "macos"))]
    let typing = true;
    let exe = std::env::var("APPIMAGE").ok().or_else(|| std::env::current_exe().ok().map(|p| p.display().to_string())).unwrap_or_else(|| "open-flow".into());
    Access { typing, command: format!("\"{exe}\" --dictate") }
}

/// Fait poser la question par macOS, puis ouvre la bonne page de ses réglages.
#[tauri::command]
pub fn ask_typing() {
    #[cfg(target_os = "macos")]
    {
        let _ = enigo::Enigo::new(&enigo::Settings::default());
        let _ = system::open_url("x-apple.systempreferences:com.apple.preference.security?Privacy_Accessibility");
    }
}

// ── Mises à jour ───────────────────────────────────────────────────────────

#[tauri::command]
pub async fn update_check() -> Result<Option<crate::updates::Found>, String> {
    crate::updates::check().await
}

#[tauri::command]
pub async fn update_install(app: tauri::AppHandle, found: crate::updates::Found) -> Result<(), String> {
    crate::updates::install(&app, found).await?;
    app.exit(0);
    Ok(())
}

// ── Système ────────────────────────────────────────────────────────────────

#[tauri::command]
pub fn open_url(url: String) -> Result<(), String> {
    system::open_url(&url)
}

#[tauri::command]
pub fn open_mic_settings() -> Result<(), String> {
    system::open_mic_settings()
}

#[tauri::command]
pub fn open_data_folder() -> Result<(), String> {
    system::open_data_folder()
}

#[tauri::command]
pub fn set_autostart(enabled: bool) -> Result<(), String> {
    system::set_autostart(enabled)
}

#[tauri::command]
pub fn hide_main(window: tauri::WebviewWindow) -> Result<(), String> {
    window.hide().map_err(|e| e.to_string())
}

#[tauri::command]
pub fn quit_app(app: tauri::AppHandle) {
    crate::voice::close();
    app.exit(0);
}
