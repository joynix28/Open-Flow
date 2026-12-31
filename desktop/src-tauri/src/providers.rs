//! Moteurs de transcription et relais entre eux.
//!
//! Chaque moteur ne diffère que par la forme de sa requête et l'endroit où se
//! trouve le texte : une table et une fonction suffisent. Les erreurs partent
//! sous la forme `clé|détail`, l'interface les écrit dans la langue choisie.

use crate::settings::{Settings, DEFAULT_CF_MODEL, DEFAULT_GEMINI_MODEL, DEFAULT_GROQ_MODEL};
use futures_util::stream::{FuturesUnordered, StreamExt};
use serde::Serialize;
use serde_json::{json, Value};
use std::future::Future;
use std::sync::OnceLock;
use std::time::{Duration, Instant};

#[derive(Serialize)]
pub struct Transcription {
    pub text: String,
    pub provider: String,
    pub model: String,
    pub latency_ms: u64,
    pub fallback: bool,
}

/// Un seul client : les connexions restent ouvertes d'une dictée à l'autre.
pub fn client() -> &'static reqwest::Client {
    static CLIENT: OnceLock<reqwest::Client> = OnceLock::new();
    CLIENT.get_or_init(|| {
        reqwest::Client::builder()
            .connect_timeout(Duration::from_secs(8))
            .pool_idle_timeout(Duration::from_secs(300))
            .user_agent(concat!("OpenFlow/", env!("CARGO_PKG_VERSION")))
            .build()
            .unwrap_or_default()
    })
}

pub fn label(engine: &str) -> &'static str {
    match engine {
        "groq" => "Groq",
        "gemini" => "Gemini",
        "mistral" => "Mistral",
        "cloudflare" => "Cloudflare",
        "deepgram" => "Deepgram",
        "elevenlabs" => "ElevenLabs",
        "openai" => "OpenAI",
        "azure" => "Azure",
        "huggingface" => "Hugging Face",
        "custom" => "Custom",
        _ => "Aperture",
    }
}

fn default_model(engine: &str) -> &'static str {
    match engine {
        "groq" => DEFAULT_GROQ_MODEL,
        "gemini" => DEFAULT_GEMINI_MODEL,
        "mistral" => "voxtral-mini-latest",
        "cloudflare" => DEFAULT_CF_MODEL,
        "deepgram" => "nova-3",
        "elevenlabs" => "scribe_v2",
        "openai" => "gpt-4o-mini-transcribe",
        "azure" => "conversation",
        "huggingface" => "whisper-large-v3",
        "custom" => "whisper-1",
        _ => "parakeet",
    }
}

/// Adresse des services qui parlent le protocole d'OpenAI.
fn openai_base(s: &Settings, engine: &str) -> Option<String> {
    match engine {
        "groq" => Some("https://api.groq.com/openai/v1".into()),
        "mistral" => Some("https://api.mistral.ai/v1".into()),
        "openai" => Some("https://api.openai.com/v1".into()),
        "custom" => Some(s.custom_url.trim().trim_end_matches('/').to_string()).filter(|u| !u.is_empty()),
        _ => None,
    }
}

fn key<'a>(s: &'a Settings, engine: &str) -> &'a str {
    s.keys.get(engine).map(|k| k.trim()).unwrap_or("")
}

/// Les moteurs utilisables maintenant, dans l'ordre choisi.
pub fn ready(s: &Settings) -> Vec<String> {
    s.order
        .iter()
        .filter(|e| !s.disabled.contains(e))
        .filter(|e| match e.as_str() {
            "aperture" | "huggingface" => true,
            "custom" => !s.custom_url.trim().is_empty(),
            other => !key(s, other).is_empty(),
        })
        .cloned()
        .collect()
}

pub async fn transcribe(s: &Settings, wav: &[u8]) -> Result<Transcription, String> {
    let started = Instant::now();
    let chain = ready(s);
    let Some(first) = chain.first().cloned() else { return Err("error_no_provider|".into()) };
    let patience = match s.relay.as_str() {
        "relay" => None,
        "race" => Some(Duration::ZERO),
        _ => Some(Duration::from_millis(1_200)),
    };
    let (engine, text) = relay(chain, patience, |e| {
        let (s, wav) = (s.clone(), wav.to_vec());
        async move { call(&s, &e, wav).await }
    })
    .await?;
    if is_garbage(&text) {
        return Err("error_silence|".into());
    }
    Ok(Transcription {
        text: text.trim().trim_matches('"').trim().to_string(),
        provider: label(&engine).into(),
        model: model(s, &engine),
        latency_ms: started.elapsed().as_millis() as u64,
        fallback: engine != first,
    })
}

/// Le premier texte gagne. `patience` : délai avant de lancer aussi le suivant ;
/// `None` = seulement après un échec ; zéro = les deux premiers ensemble.
async fn relay<F, Fut>(chain: Vec<String>, patience: Option<Duration>, call: F) -> Result<(String, String), String>
where
    F: Fn(String) -> Fut,
    Fut: Future<Output = Result<String, String>>,
{
    let mut waiting = chain.into_iter();
    let mut running = FuturesUnordered::new();
    let start = |e: String| {
        let work = call(e.clone());
        async move { (e, work.await) }
    };
    running.extend(waiting.next().map(&start));
    if patience == Some(Duration::ZERO) {
        running.extend(waiting.next().map(&start));
    }
    let mut kept: Option<String> = None;
    loop {
        let next = match patience.filter(|p| !p.is_zero() && waiting.len() > 0) {
            Some(p) => match tokio::time::timeout(p, running.next()).await {
                Ok(done) => done,
                Err(_) => {
                    running.extend(waiting.next().map(&start));
                    continue;
                }
            },
            None => running.next().await,
        };
        match next {
            Some((engine, Ok(text))) => return Ok((engine, text)),
            Some((_, Err(e))) => {
                // L'erreur du moteur préféré est celle qui aide le plus.
                kept.get_or_insert(e);
                running.extend(waiting.next().map(&start));
            }
            None => return Err(kept.unwrap_or_else(|| "error_network|".into())),
        }
    }
}

fn model(s: &Settings, engine: &str) -> String {
    match s.models.get(engine).map(|m| m.trim()).unwrap_or("") {
        "" | "gemini-2.5-flash" | "gemini-2.5-pro" => default_model(engine).into(),
        m => m.into(),
    }
}

async fn call(s: &Settings, engine: &str, wav: Vec<u8>) -> Result<String, String> {
    let c = client();
    let secret = key(s, engine);
    let model = model(s, engine);
    let language = Some(s.language.trim()).filter(|l| !l.is_empty() && *l != "auto");
    let form = |wav: Vec<u8>| {
        let part = reqwest::multipart::Part::bytes(wav).file_name("dictation.wav").mime_str("audio/wav").map_err(|e| e.to_string())?;
        Ok::<_, String>(reqwest::multipart::Form::new().part("file", part))
    };
    let request = match engine {
        "huggingface" => return space(c, secret, wav).await,
        "azure" => {
            // La clé porte sa région : « francecentral|clé ».
            let (region, k) = secret.split_once('|').unwrap_or(("francecentral", secret));
            let region: String = region.chars().filter(char::is_ascii_alphanumeric).collect();
            let tag = match language.unwrap_or("fr") {
                "en" => "en-US".to_string(),
                "zh" => "zh-CN".into(),
                "ar" => "ar-EG".into(),
                "hi" => "hi-IN".into(),
                l => format!("{l}-{}", l.to_uppercase()),
            };
            c.post(format!("https://{region}.stt.speech.microsoft.com/speech/recognition/conversation/cognitiveservices/v1"))
                .query(&[("language", tag.as_str()), ("format", "simple"), ("profanity", "raw")])
                .header("Ocp-Apim-Subscription-Key", k.trim())
                .header("Content-Type", "audio/wav; codecs=audio/pcm; samplerate=16000")
                .body(wav)
        }
        "gemini" => {
            use base64::Engine;
            let audio = base64::engine::general_purpose::STANDARD.encode(&wav);
            let mut generation = json!({"maxOutputTokens": 4096});
            if model.starts_with("gemini-2") {
                generation["temperature"] = json!(0.0);
            }
            c.post(format!("https://generativelanguage.googleapis.com/v1beta/models/{model}:generateContent"))
                .header("x-goog-api-key", secret)
                .json(&json!({
                    "contents": [{"role": "user", "parts": [{"inline_data": {"mime_type": "audio/wav", "data": audio}}, {"text": instruction(s)}]}],
                    "generationConfig": generation
                }))
        }
        "cloudflare" => {
            let (account, token) = secret.split_once('|').ok_or("key_cloudflare|")?;
            c.post(format!("https://api.cloudflare.com/client/v4/accounts/{}/ai/run/{model}", account.trim()))
                .bearer_auth(token.trim())
                .header("Content-Type", "audio/wav")
                .body(wav)
        }
        "deepgram" => {
            let tongue = language.map(|l| ("language", l)).unwrap_or(("detect_language", "true"));
            c.post("https://api.deepgram.com/v1/listen")
                .query(&[("model", model.as_str()), ("smart_format", "true"), tongue])
                .header("Authorization", format!("Token {secret}"))
                .header("Content-Type", "audio/wav")
                .body(wav)
        }
        "elevenlabs" => {
            let mut f = form(wav)?.text("model_id", model.clone()).text("tag_audio_events", "false");
            if let Some(l) = language {
                f = f.text("language_code", l.to_string());
            }
            c.post("https://api.elevenlabs.io/v1/speech-to-text").header("xi-api-key", secret).multipart(f)
        }
        "aperture" => {
            let mut f = form(wav)?;
            if let Some(l) = language {
                f = f.text("language", l.to_string());
            }
            c.post("https://aperture-sciences.com/api/audio/transcribe").multipart(f)
        }
        _ => {
            let base = openai_base(s, engine).ok_or("error_no_provider|")?;
            let mut f = form(wav)?.text("model", model.clone());
            if let Some(l) = language {
                f = f.text("language", l.to_string());
            }
            if engine == "mistral" {
                for w in s.vocabulary.iter().flat_map(|v| v.split_whitespace()).take(100) {
                    f = f.text("context_bias", w.to_string());
                }
            } else {
                f = f.text("response_format", "json").text("temperature", "0");
                if !s.vocabulary.is_empty() {
                    f = f.text("prompt", s.vocabulary.join(", ").chars().take(800).collect::<String>());
                }
            }
            let r = c.post(format!("{base}/audio/transcriptions")).multipart(f);
            if secret.is_empty() { r } else { r.bearer_auth(secret) }
        }
    };
    let response = request.timeout(Duration::from_secs(40)).send().await.map_err(|e| network(engine, &e))?;
    let status = response.status().as_u16();
    let raw = response.text().await.map_err(|e| network(engine, &e))?;
    if !(200..300).contains(&status) {
        return Err(refusal(engine, status, &raw));
    }
    let v: Value = serde_json::from_str(&raw).unwrap_or_default();
    let text = read(engine, &v);
    if text.trim().is_empty() { Err("error_silence|".into()) } else { Ok(text) }
}

/// L'espace public d'OpenAI chez Hugging Face, par l'interface documentée de Gradio. Sans clé ; un jeton est facultatif.
async fn space(c: &reqwest::Client, token: &str, wav: Vec<u8>) -> Result<String, String> {
    const BASE: &str = "https://openai-whisper.hf.space/gradio_api";
    const ME: &str = "huggingface";
    let send = |r: reqwest::RequestBuilder| async move {
        let r = if token.is_empty() { r } else { r.bearer_auth(token) };
        let a = r.timeout(Duration::from_secs(40)).send().await.map_err(|e| network(ME, &e))?;
        let status = a.status().as_u16();
        let body = a.text().await.map_err(|e| network(ME, &e))?;
        if (200..300).contains(&status) { Ok(body) } else { Err(refusal(ME, status, &body)) }
    };
    let part = reqwest::multipart::Part::bytes(wav).file_name("dictation.wav").mime_str("audio/wav").map_err(|e| e.to_string())?;
    let path: Vec<String> = serde_json::from_str(&send(c.post(format!("{BASE}/upload")).multipart(reqwest::multipart::Form::new().part("files", part))).await?).unwrap_or_default();
    let path = path.into_iter().next().ok_or("error_quota|Hugging Face")?;
    let order = json!({"data": [{"path": path, "meta": {"_type": "gradio.FileData"}}, "transcribe"]});
    let job: Value = serde_json::from_str(&send(c.post(format!("{BASE}/call/predict")).json(&order)).await?).unwrap_or_default();
    let id = job["event_id"].as_str().ok_or("error_quota|Hugging Face")?;
    let stream = send(c.get(format!("{BASE}/call/predict/{id}"))).await?;
    heard(&stream).filter(|t| !t.trim().is_empty()).ok_or_else(|| "error_quota|Hugging Face".into())
}

/// Le texte se trouve sur la ligne « data » qui suit « event: complete ».
fn heard(stream: &str) -> Option<String> {
    let data = stream.split("event: complete").nth(1)?.lines().find_map(|l| l.strip_prefix("data:"))?;
    serde_json::from_str::<Vec<Value>>(data.trim()).ok()?.first()?.as_str().map(str::to_string)
}

fn instruction(s: &Settings) -> String {
    let mut out = s.prompt.trim().to_string();
    if s.language != "auto" && !s.language.trim().is_empty() {
        out.push_str(&format!("\nLangue : {}.", s.language.trim()));
    }
    if !s.vocabulary.is_empty() {
        out.push_str(&format!("\nÉcris exactement ainsi ces mots : {}.", s.vocabulary.join(", ")));
    }
    out + "\nRéponds uniquement avec le texte dicté."
}

/// Où chaque service range le texte.
fn read(engine: &str, v: &Value) -> String {
    let found = match engine {
        "gemini" => {
            return v["candidates"][0]["content"]["parts"].as_array().map(|p| p.iter().filter_map(|p| p["text"].as_str()).collect::<Vec<_>>().join(" ")).unwrap_or_default();
        }
        "azure" => &v["DisplayText"],
        "deepgram" => &v["results"]["channels"][0]["alternatives"][0]["transcript"],
        "cloudflare" if v["result"]["text"].is_string() => &v["result"]["text"],
        "cloudflare" => &v["result"]["transcription"],
        "aperture" if !v["text"].is_string() => v.pointer("/result/text").or(v.pointer("/data/text")).unwrap_or(&v["transcription"]),
        _ => &v["text"],
    };
    found.as_str().unwrap_or_default().to_string()
}

fn network(engine: &str, e: &reqwest::Error) -> String {
    if e.is_timeout() { format!("error_timeout|{}", label(engine)) } else { "error_network|".into() }
}

fn refusal(engine: &str, status: u16, body: &str) -> String {
    let name = label(engine);
    match status {
        401 | 403 => format!("error_key|{name}"),
        429 => format!("error_quota|{name}"),
        _ => {
            let v: Value = serde_json::from_str(body).unwrap_or_default();
            let said = ["/error/message", "/errors/0/message", "/detail/message", "/message", "/err_msg"].iter().find_map(|p| v.pointer(p)?.as_str()).unwrap_or("");
            format!("error_provider|{name}|{status} {}", said.chars().take(160).collect::<String>())
        }
    }
}

/// Phrases que Whisper invente quand personne ne parle : des sous-titres de vidéos.
fn is_garbage(text: &str) -> bool {
    let t = text.trim().to_lowercase();
    const KNOWN: [&str; 7] = ["amara.org", "sous-titres réalisés par", "sous-titrage st'", "merci d'avoir regardé cette vidéo", "thanks for watching", "thank you for watching", "subtitles by the"];
    t.chars().filter(|c| c.is_alphanumeric()).count() < 2 || t.chars().count() < 90 && KNOWN.iter().any(|k| t.contains(k))
}

/// Vérifie une clé sans rien transcrire.
pub async fn test_key(s: &Settings, engine: &str) -> Result<(), String> {
    let c = client();
    let secret = key(s, engine);
    let request = match engine {
        "gemini" => c.get("https://generativelanguage.googleapis.com/v1beta/models").header("x-goog-api-key", secret),
        "cloudflare" => c.get("https://api.cloudflare.com/client/v4/user/tokens/verify").bearer_auth(secret.split_once('|').ok_or("key_cloudflare|")?.1.trim()),
        "deepgram" => c.get("https://api.deepgram.com/v1/projects").header("Authorization", format!("Token {secret}")),
        "elevenlabs" => c.get("https://api.elevenlabs.io/v1/models").header("xi-api-key", secret),
        "aperture" => return Ok(()),
        "huggingface" => c.get("https://huggingface.co/api/whoami-v2").bearer_auth(secret),
        "azure" => {
            let (region, k) = secret.split_once('|').unwrap_or(("francecentral", secret));
            let region: String = region.chars().filter(char::is_ascii_alphanumeric).collect();
            c.get(format!("https://{region}.api.cognitive.microsoft.com/speechtotext/v3.2/models/base?top=1")).header("Ocp-Apim-Subscription-Key", k.trim())
        }
        _ => c.get(format!("{}/models", openai_base(s, engine).ok_or("error_no_provider|")?)).bearer_auth(secret),
    };
    let r = request.timeout(Duration::from_secs(15)).send().await.map_err(|e| network(engine, &e))?;
    let status = r.status().as_u16();
    if (200..300).contains(&status) { Ok(()) } else { Err(refusal(engine, status, &r.text().await.unwrap_or_default())) }
}

#[cfg(test)]
mod tests {
    use super::*;

    fn run(patience: Option<Duration>, slow: &'static str, broken: &'static [&'static str]) -> Result<(String, String), String> {
        tauri::async_runtime::block_on(relay(vec!["a".into(), "b".into(), "c".into()], patience, move |e| async move {
            if e == slow { tokio::time::sleep(Duration::from_millis(400)).await; }
            if broken.contains(&e.as_str()) { Err(format!("error_key|{e}")) } else { Ok("bonjour".into()) }
        }))
    }

    #[test]
    fn flux_gradio() {
        assert_eq!(heard("event: heartbeat\ndata: null\n\nevent: complete\ndata: [\" Bonjour \\u00e0 9h\"]\n\n").as_deref(), Some(" Bonjour à 9h"));
        assert_eq!(heard("event: error\ndata: null\n"), None);
    }

    #[test]
    fn le_suivant_prend_le_relais() {
        assert_eq!(run(None, "", &["a", "b"]).unwrap().0, "c");
        assert_eq!(run(Some(Duration::from_secs(1)), "", &["a"]).unwrap().0, "b");
    }

    #[test]
    fn un_moteur_lent_est_double_sauf_chacun_son_tour() {
        assert_eq!(run(Some(Duration::from_millis(50)), "a", &[]).unwrap().0, "b");
        assert_eq!(run(Some(Duration::ZERO), "a", &[]).unwrap().0, "b");
        assert_eq!(run(None, "a", &[]).unwrap().0, "a");
    }

    #[test]
    fn tout_echoue_garde_la_premiere_erreur() {
        assert_eq!(run(None, "", &["a", "b", "c"]).unwrap_err(), "error_key|a");
    }

    #[test]
    fn filtre_anti_hallucination() {
        assert!(is_garbage("") && is_garbage("Sous-titres réalisés par la communauté d'Amara.org"));
        assert!(!is_garbage("Bonjour, ceci est une vraie dictée."));
    }

    #[test]
    fn lit_chaque_reponse() {
        assert_eq!(read("deepgram", &json!({"results":{"channels":[{"alternatives":[{"transcript":"oui"}]}]}})), "oui");
        assert_eq!(read("cloudflare", &json!({"result":{"text":"oui"}})), "oui");
        assert_eq!(read("groq", &json!({"text":"oui"})), "oui");
        assert_eq!(read("aperture", &json!({"data":{"text":"oui"}})), "oui");
    }
}
