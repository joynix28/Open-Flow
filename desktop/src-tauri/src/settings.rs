//! Réglages de l'application et migration douce depuis les versions 2.x/3.0.
//!
//! Compatibilité : même identifier Tauri (`com.joynix.joynixscribe`), même
//! fichier `settings.json`, mêmes noms de champs qu'avant. Les champs
//! nouveaux ont une valeur par défaut (`#[serde(default)]` sur la struct),
//! donc un ancien fichier se relit sans perdre les clés API.

use serde::{Deserialize, Serialize};
use std::collections::BTreeMap;

/// Modèle Gemini par défaut (doc AI Studio vérifiée le 2026-12-14) :
/// `gemini-2.5-flash` est déprécié et routé vers ce modèle lite.
pub const DEFAULT_GEMINI_MODEL: &str = "gemini-3.5-flash-lite";
pub const DEFAULT_GROQ_MODEL: &str = "whisper-large-v3-turbo";
pub const DEFAULT_CF_MODEL: &str = "@cf/openai/whisper-large-v3-turbo";
pub const DEFAULT_HOTKEY: &str = "Ctrl+Alt+Space";
pub const DEFAULT_PROMPT: &str = "Transcris fidèlement la dictée. Corrige la ponctuation et les \
                                  majuscules, ne résume pas, n'ajoute aucun commentaire.";

/// Du plus rapide des gratuits au secours sans clé.
pub const ENGINES: [&str; 17] =
    ["groq", "gemini", "mistral", "cloudflare", "deepgram", "elevenlabs", "openai", "azure", "speechmatics", "gladia", "assemblyai", "custom", "browser", "cohere", "qwen", "huggingface", "aperture"];

/// Un style écrit par l'utilisateur, ou un style d'origine qu'il a modifié.
#[derive(Clone, Default, Serialize, Deserialize)]
#[serde(default)]
pub struct Style {
    pub id: String,
    pub name: String,
    pub text: String,
}

/// Les styles d'origine, les mêmes que sur Android. « clean » suit le champ `prompt`.
pub const STYLES: [(&str, &str); 4] = [
    ("email", "Transforme la dictée en e-mail professionnel : formule d'appel si elle convient, corps concis en paragraphes, formule de politesse courte. Corrige l'oral et les répétitions. Ni objet ni signature."),
    ("notes", "Transforme la dictée en notes : des puces « • », une idée par ligne. Garde les chiffres, noms, dates et actions. Ni introduction ni conclusion."),
    ("message", "Transforme la dictée en message court et naturel pour une messagerie. Garde le ton de la personne. Pas de formule d'appel."),
    ("code", "Garde strictement les termes techniques, noms de variables, commandes, chemins et identifiants. Ne traduis pas les termes anglais. Rends la ponctuation de code dictée. Pas de bloc Markdown."),
];

#[derive(Clone, Serialize, Deserialize)]
#[serde(default)]
pub struct Settings {
    // ── Moteurs, dans l'ordre : le premier répond, les suivants relaient ──
    pub order: Vec<String>,
    pub disabled: Vec<String>,
    /// Une ou plusieurs clés par moteur, une par ligne. Une ancienne clé seule se relit telle quelle.
    pub keys: BTreeMap<String, String>,
    /// La voix du navigateur est voulue, et par lequel ("chrome" ou "edge").
    pub voice_on: bool,
    pub voice_browser: String,
    pub models: BTreeMap<String, String>,
    /// "relay" | "hedge" | "race"
    pub relay: String,
    pub custom_url: String,
    /// Noms propres et mots que l'IA écrit mal.
    pub vocabulary: Vec<String>,

    // ── Langues et mise en forme ─────────────────────────────────────────
    /// Les langues parlées ; vide = toutes. Une seule : elle est aussi dans `language`.
    pub languages: Vec<String>,
    /// Des mots d'une autre langue se glissent dans la phrase.
    pub mixed: bool,
    /// Répare grammaire et ponctuation, sans changer le sens.
    pub correct: bool,
    /// Langue du texte rendu ; vide = celle parlée.
    pub translate_to: String,
    pub style: String,
    pub styles: Vec<Style>,
    /// S'arrête seul après ce silence, en secondes ; 0 = jamais.
    pub auto_stop: u32,
    pub always_copy: bool,
    /// La pastille reste hors des captures et du partage d'écran.
    pub hide_on_capture: bool,

    // ── Apparence ────────────────────────────────────────────────────────
    /// Langue de l'interface ; vide = celle du système.
    pub ui_language: String,
    pub palette: String,
    pub glass: bool,
    pub motion: bool,
    pub ambient: bool,
    /// Teinte de la palette « custom ».
    pub hue: f32,
    pub round: u32,
    pub text_scale: f32,
    /// L'allure de la goutte : animation, forme, vitesse, ondulation, et trois couleurs à soi (vide = celles du thème).
    pub motif: String,
    pub form: String,
    pub flow_speed: f32,
    pub flow_sway: f32,
    pub colors: Vec<String>,
    pub listen_color: String,
    /// Dernier guide vu : un guide plus récent se montre une fois.
    pub guide: u32,
    pub check_updates: bool,

    // ── Champs des versions 2 et 3, relus une fois puis repris ci-dessus ──
    pub provider: String,
    pub gemini_key: String,
    pub gemini_model: String,
    pub groq_key: String,
    pub groq_model: String,
    pub cf_key: String,
    pub cf_model: String,
    pub language: String,
    pub prompt: String,
    /// Streaming par segments (texte au fil de l'eau) ou dictée classique.
    pub streaming: bool,
    /// Secours Aperture (sans clé) si le fournisseur principal échoue.
    pub aperture_fallback: bool,

    // ── Insertion ────────────────────────────────────────────────────────
    /// Ancien champ 2.x/3.0 (« taper automatiquement »). Conservé pour la
    /// compatibilité et synchronisé avec `insert_enabled`/`insert_mode`.
    pub auto_type: bool,
    /// Insérer le texte dans l'application active après dictée externe
    /// (raccourci / bulle). Nouveau en 3.1.
    pub insert_enabled: bool,
    /// "type" (frappe synthétique) ou "clipboard" (presse-papiers + Ctrl+V).
    pub insert_mode: String,

    // ── Interface ────────────────────────────────────────────────────────
    /// Ancien champ (thème clair/sombre). La 3.1 assume un thème sombre
    /// unique ; le champ est conservé pour ne pas casser les anciens
    /// fichiers, mais il n'est plus utilisé.
    pub theme: String,
    pub always_on_top: bool,
    pub bubble_enabled: bool,
    pub autostart: bool,
    pub close_to_tray: bool,

    // ── Raccourci global ─────────────────────────────────────────────────
    pub hotkey: String,
    /// Nouveau en 3.1 : permet de désactiver complètement le raccourci.
    pub hotkey_enabled: bool,
    /// "auto" : maintenir ou appuyer ; "toggle" ; "hold".
    pub hotkey_mode: String,
    /// La pastille vient pendant la dictée, même si elle n'est pas à demeure.
    pub bubble_live: bool,
    pub notify: bool,

    // ── Micro ────────────────────────────────────────────────────────────
    /// Nom du périphérique d'entrée choisi ; vide = micro par défaut du
    /// système. Nouveau en 3.1.
    pub mic_device: String,

    // ── Assistant de premier lancement ───────────────────────────────────
    /// Nouveau en 3.1. Les utilisateurs déjà configurés (clé présente)
    /// sont marqués comme ayant terminé l'assistant par la migration.
    pub onboarding_done: bool,

    // ── Compteur journalier ──────────────────────────────────────────────
    pub daily_limit: u32,
    pub used_today: u32,
    pub usage_day: String,
}

impl Default for Settings {
    fn default() -> Self {
        Self {
            order: ENGINES.iter().map(|e| e.to_string()).collect(),
            disabled: Vec::new(),
            keys: BTreeMap::new(),
            voice_on: false,
            voice_browser: String::new(),
            models: BTreeMap::new(),
            relay: "hedge".into(),
            custom_url: String::new(),
            vocabulary: Vec::new(),
            languages: Vec::new(),
            mixed: true,
            correct: false,
            translate_to: String::new(),
            style: "clean".into(),
            styles: Vec::new(),
            auto_stop: 0,
            always_copy: false,
            hide_on_capture: true,
            ui_language: String::new(),
            palette: "persimmon".into(),
            glass: true,
            motion: true,
            ambient: true,
            hue: 245.0,
            round: 24,
            text_scale: 1.0,
            motif: "ink".into(),
            form: "circle".into(),
            flow_speed: 1.0,
            flow_sway: 1.0,
            colors: vec![],
            listen_color: "#e6304a".into(),
            guide: 0,
            check_updates: true,
            provider: "Gemini".into(),
            gemini_key: String::new(),
            gemini_model: DEFAULT_GEMINI_MODEL.into(),
            groq_key: String::new(),
            groq_model: DEFAULT_GROQ_MODEL.into(),
            cf_key: String::new(),
            cf_model: DEFAULT_CF_MODEL.into(),
            language: "auto".into(),
            prompt: DEFAULT_PROMPT.into(),
            streaming: true,
            aperture_fallback: true,
            auto_type: true,
            insert_enabled: true,
            insert_mode: "type".into(),
            theme: "system".into(),
            always_on_top: false,
            bubble_enabled: true,
            autostart: false,
            close_to_tray: true,
            hotkey: DEFAULT_HOTKEY.into(),
            hotkey_enabled: true,
            hotkey_mode: "auto".into(),
            bubble_live: true,
            notify: true,
            mic_device: String::new(),
            onboarding_done: false,
            daily_limit: 0,
            used_today: 0,
            usage_day: String::new(),
        }
    }
}

impl Settings {
    /// Vrai si une clé (ou le fournisseur sans clé) est déjà configurée.
    pub fn is_configured(&self) -> bool {
        self.keys.values().any(|k| !k.trim().is_empty())
            || self.provider == "Aperture"
            || !self.gemini_key.trim().is_empty()
            || !self.groq_key.trim().is_empty()
            || !self.cf_key.trim().is_empty()
    }
}

/// Migration douce, idempotente. Renvoie `true` si quelque chose a changé
/// (l'appelant persiste alors le fichier).
///
/// `file_existed` distingue une vraie première installation d'un ancien
/// fichier relu : sans lui, impossible de savoir si `insert_enabled`
/// (absent des anciens fichiers, donc `true` par défaut serde… non :
/// `#[serde(default)]` au niveau struct remplit les champs manquants avec
/// `Settings::default()`, donc `true`) doit reprendre l'ancien `auto_type`.
pub fn migrate(settings: &mut Settings, file_existed: bool) -> bool {
    let mut changed = false;

    // Modèle Gemini déprécié → modèle actuel. Ne touche pas aux autres
    // modèles choisis explicitement.
    match settings.gemini_model.trim() {
        "" | "gemini-2.5-flash" | "gemini-2.5-pro" => {
            settings.gemini_model = DEFAULT_GEMINI_MODEL.into();
            changed = true;
        }
        _ => {}
    }
    // Version 4 : clés et modèles rangés par moteur, l'ancien principal passe en tête.
    if file_existed && settings.keys.is_empty() && settings.models.is_empty() {
        let old = [
            ("gemini", settings.gemini_key.clone(), settings.gemini_model.clone()),
            ("groq", settings.groq_key.clone(), settings.groq_model.clone()),
            ("cloudflare", settings.cf_key.clone(), settings.cf_model.clone()),
        ];
        for (id, key, model) in old {
            if !key.trim().is_empty() {
                settings.keys.insert(id.into(), key);
                settings.models.insert(id.into(), model);
                changed = true;
            }
        }
        if changed {
            let first = settings.provider.to_lowercase();
            settings.order.retain(|e| *e != first);
            settings.order.insert(0, first);
        }
    }
    // Un nouveau moteur se place avant le secours, sans déranger l'ordre choisi.
    for e in ENGINES {
        if !settings.order.iter().any(|o| o == e) {
            // Les moteurs sans clé restent ensemble, à la fin.
            let keyless = ["browser", "cohere", "qwen"].contains(&e).then(|| settings.order.iter().position(|o| o == "huggingface")).flatten();
            let at = keyless.unwrap_or(if settings.order.last().map(String::as_str) == Some("aperture") { settings.order.len() - 1 } else { settings.order.len() });
            settings.order.insert(at, e.into());
            changed = true;
        }
    }
    if settings.groq_model.trim().is_empty() {
        settings.groq_model = DEFAULT_GROQ_MODEL.into();
        changed = true;
    }
    if settings.cf_model.trim().is_empty() {
        settings.cf_model = DEFAULT_CF_MODEL.into();
        changed = true;
    }
    if settings.hotkey.trim().is_empty() {
        settings.hotkey = DEFAULT_HOTKEY.into();
        settings.hotkey_enabled = true;
        changed = true;
    }
    if settings.insert_mode != "type" && settings.insert_mode != "clipboard" {
        settings.insert_mode = "type".into();
        changed = true;
    }

    if file_existed && !settings.onboarding_done && settings.is_configured() {
        // Utilisateur existant déjà configuré : pas d'assistant imposé.
        // `insert_enabled` reprend l'ancien comportement `auto_type` :
        // les anciens fichiers n'ont pas ce champ, sa valeur relue est
        // donc le défaut (true), pas un choix de l'utilisateur.
        settings.onboarding_done = true;
        settings.insert_enabled = settings.auto_type;
        changed = true;
    }

    // Garder l'ancien champ cohérent pour un éventuel retour arrière.
    let legacy = settings.insert_enabled && settings.insert_mode == "type";
    if settings.auto_type != legacy {
        settings.auto_type = legacy;
        changed = true;
    }

    changed
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn nouveau_moteur_avant_le_secours() {
        let mut s = Settings { order: vec!["gemini".into(), "groq".into(), "aperture".into()], ..Settings::default() };
        assert!(migrate(&mut s, false));
        assert_eq!(s.order[..2], ["gemini".to_string(), "groq".to_string()]);
        assert_eq!(s.order.last().map(String::as_str), Some("aperture"));
        assert_eq!(s.order.len(), ENGINES.len());
    }

    #[test]
    fn ancien_fichier_2x_se_relit_sans_perte() {
        // Format 2.x : pas de bubble_enabled, pas de champs 3.1.
        let json = r#"{
            "provider": "Groq",
            "gemini_key": "cle-gemini",
            "gemini_model": "gemini-2.5-flash",
            "groq_key": "cle-groq",
            "groq_model": "whisper-large-v3-turbo",
            "cf_key": "",
            "cf_model": "@cf/openai/whisper-large-v3-turbo",
            "language": "fr",
            "prompt": "Transcris.",
            "streaming": false,
            "aperture_fallback": true,
            "auto_type": false,
            "theme": "light",
            "always_on_top": false,
            "autostart": false,
            "close_to_tray": false,
            "hotkey": "Ctrl+Alt+Space",
            "daily_limit": 0,
            "used_today": 3,
            "usage_day": "2026-12-14"
        }"#;
        let mut s: Settings = serde_json::from_str(json).expect("ancien format lisible");
        assert_eq!(s.groq_key, "cle-groq");
        assert!(s.bubble_enabled, "défaut 3.0 conservé");

        assert!(migrate(&mut s, true));
        assert_eq!(s.gemini_model, DEFAULT_GEMINI_MODEL, "modèle déprécié migré");
        assert!(s.onboarding_done, "utilisateur configuré : pas d'assistant");
        assert!(!s.insert_enabled, "reprend l'ancien auto_type=false");
        assert!(!s.streaming, "choix existant respecté");
        assert_eq!(s.used_today, 3);
        assert_eq!(s.order[0], "groq", "l'ancien principal reste le premier");
        assert_eq!(s.keys["gemini"], "cle-gemini");
        assert_eq!(s.keys["groq"], "cle-groq");
    }

    #[test]
    fn premiere_installation_garde_assistant_et_defauts() {
        let mut s = Settings::default();
        migrate(&mut s, false);
        assert!(!s.onboarding_done);
        assert!(s.insert_enabled);
        assert_eq!(s.insert_mode, "type");
        assert!(s.hotkey_enabled);
        assert_eq!(s.hotkey, DEFAULT_HOTKEY);
    }

    #[test]
    fn migration_idempotente() {
        let mut s = Settings::default();
        s.gemini_key = "x".into();
        migrate(&mut s, true);
        assert!(!migrate(&mut s, true), "deuxième passage sans changement");
    }

    #[test]
    fn modele_explicite_respecte() {
        let mut s = Settings::default();
        s.gemini_model = "gemini-3.5-flash".into();
        migrate(&mut s, false);
        assert_eq!(s.gemini_model, "gemini-3.5-flash");
    }
}
