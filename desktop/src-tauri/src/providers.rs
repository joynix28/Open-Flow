//! Moteurs de transcription et relais entre eux.
//!
//! Chaque moteur ne diffère que par la forme de sa requête et l'endroit où se
//! trouve le texte : une table et une fonction suffisent. Les erreurs partent
//! sous la forme `clé|détail`, l'interface les écrit dans la langue choisie.

use crate::settings::{Settings, DEFAULT_CF_MODEL, DEFAULT_GEMINI_MODEL, DEFAULT_GROQ_MODEL};
use futures_util::stream::{FuturesUnordered, StreamExt};
use serde::Serialize;
use serde_json::{json, Value};
use std::collections::BTreeMap;
use std::future::Future;
use std::sync::{Mutex, OnceLock};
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
        "cohere" => "Cohere",
        "qwen" => "Qwen",
        "browser" => "Google",
        "speechmatics" => "Speechmatics",
        "gladia" => "Gladia",
        "assemblyai" => "AssemblyAI",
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
        "cohere" => "cohere-transcribe",
        "qwen" => "qwen3-asr",
        "browser" => "web-speech",
        "speechmatics" => "enhanced",
        "gladia" => "solaria-1",
        "assemblyai" => "universal",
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

/// Les clés d'un moteur, dans l'ordre.
fn keys<'a>(s: &'a Settings, engine: &str) -> Vec<&'a str> {
    s.keys.get(engine).map(|k| k.lines().map(str::trim).filter(|k| !k.is_empty()).collect()).unwrap_or_default()
}

/// Les clés refusées ou épuisées, et jusqu'à quand elles se reposent.
static RESTING: Mutex<BTreeMap<String, Instant>> = Mutex::new(BTreeMap::new());

/// La première qui ne se repose pas ; à défaut, la première.
fn key<'a>(s: &'a Settings, engine: &str) -> &'a str {
    let all = keys(s, engine);
    let resting = RESTING.lock().unwrap_or_else(|e| e.into_inner());
    all.iter().find(|k| resting.get(**k).is_none_or(|t| *t < Instant::now())).or(all.first()).copied().unwrap_or("")
}

fn rest(key: &str, error: &str) -> bool {
    let secs = if error.starts_with("error_quota") { 60 } else if error.starts_with("error_key") { 1_800 } else { return false };
    RESTING.lock().unwrap_or_else(|e| e.into_inner()).insert(key.into(), Instant::now() + Duration::from_secs(secs));
    true
}

/// Toutes les clés d'un moteur y passent avant de changer de moteur : un refus prend un instant.
async fn call(s: &Settings, engine: &str, wav: Vec<u8>) -> Result<String, String> {
    let mut last = None;
    for _ in 0..keys(s, engine).len().max(1) {
        let secret = key(s, if matches!(engine, "cohere" | "qwen") { "huggingface" } else { engine }).to_string();
        match once(s, engine, &secret, wav.clone()).await {
            Err(e) if !secret.is_empty() && rest(&secret, &e) => last = Some(e),
            done => return done,
        }
    }
    Err(last.unwrap_or_else(|| "error_network|".into()))
}

/// Les moteurs utilisables maintenant, dans l'ordre choisi.
pub fn ready(s: &Settings) -> Vec<String> {
    s.order
        .iter()
        .filter(|e| !s.disabled.contains(e))
        .filter(|e| match e.as_str() {
            "aperture" | "huggingface" | "cohere" | "qwen" => true,
            "browser" => s.voice_on && crate::voice::ready(),
            "custom" => !s.custom_url.trim().is_empty(),
            other => !key(s, other).is_empty(),
        })
        .cloned()
        .collect()
}

pub async fn transcribe(s: &Settings, wav: &[u8]) -> Result<Transcription, String> {
    let started = Instant::now();
    // Un son muet ne part nulle part : les moteurs inventent un texte quand personne n'a parlé.
    if mute(wav) && !crate::voice::said() {
        return Err("error_silence|".into());
    }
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
    let mut text = text.trim().trim_matches('"').trim().to_string();
    // Gemini suit la consigne lui-même ; après les autres, un petit modèle de texte s'en charge.
    if engine != "gemini" && shaped(s) {
        if let Some(better) = write(s, &engine, &text, &instruction(s)).await {
            text = better;
        }
    }
    Ok(Transcription {
        text,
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

async fn once(s: &Settings, engine: &str, secret: &str, wav: Vec<u8>) -> Result<String, String> {
    if engine == "browser" {
        return crate::voice::finish().await;
    }
    let c = client();
    let model = model(s, engine);
    let language = Some(s.language.trim()).filter(|l| !l.is_empty() && *l != "auto");
    let form = |wav: Vec<u8>| {
        let part = reqwest::multipart::Part::bytes(wav).file_name("dictation.wav").mime_str("audio/wav").map_err(|e| e.to_string())?;
        Ok::<_, String>(reqwest::multipart::Form::new().part("file", part))
    };
    let request = match engine {
        "huggingface" | "cohere" | "qwen" | "speechmatics" | "gladia" | "assemblyai" => return slow(c, s, engine, secret, &model, language, wav).await,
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

/// Les services en plusieurs temps : déposer le son, lancer le travail, attendre le texte.
async fn slow(c: &reqwest::Client, s: &Settings, engine: &str, secret: &str, model: &str, language: Option<&str>, wav: Vec<u8>) -> Result<String, String> {
    let send = |r: reqwest::RequestBuilder| async move {
        let r = match engine {
            "gladia" => r.header("x-gladia-key", secret),
            "assemblyai" => r.header("authorization", secret),
            _ if secret.is_empty() => r,
            _ => r.bearer_auth(secret),
        };
        let a = r.timeout(Duration::from_secs(40)).send().await.map_err(|e| network(engine, &e))?;
        let status = a.status().as_u16();
        let body = a.text().await.map_err(|e| network(engine, &e))?;
        if (200..300).contains(&status) { Ok(body) } else { Err(refusal(engine, status, &body)) }
    };
    let parse = |t: String| serde_json::from_str::<Value>(&t).unwrap_or_default();
    let field = |v: &Value, k: &str| v[k].as_str().unwrap_or_default().to_string();
    let part = |wav: Vec<u8>| reqwest::multipart::Part::bytes(wav).file_name("dictation.wav").mime_str("audio/wav").map_err(|e| e.to_string());
    let late = || format!("error_timeout|{}", label(engine));
    // Demande de plus en plus rarement, une quarantaine de secondes au plus.
    let pauses = || (0..26).map(|n| Duration::from_millis((350.0 * 1.3f64.powi(n)).min(2_000.0) as u64));
    let text = match engine {
        "huggingface" | "cohere" | "qwen" => {
            // Démonstrations publiques, par l'interface documentée de Gradio. Un jeton est facultatif.
            const COHERE: [&str; 14] = ["en", "fr", "de", "es", "pt", "it", "nl", "pl", "el", "ar", "vi", "zh", "ja", "ko"];
            let own = system_language();
            let (host, work, more) = match engine {
                "cohere" => {
                    let l = language.unwrap_or(&own);
                    if !COHERE.contains(&l) { return Err(format!("error_provider|Cohere|{l}")); }
                    ("coherelabs-cohere-transcribe-03-2026", "transcribe", vec![json!(l)])
                }
                "qwen" => ("qwen-qwen3-asr-demo", "asr_inference", vec![json!(s.vocabulary.join(", ")), json!(language.filter(|l| ["zh", "en", "ja", "ko", "es", "fr", "de", "ar", "it", "ru", "pt"].contains(l)).unwrap_or("auto")), json!(false)]),
                _ => ("openai-whisper", "predict", vec![json!("transcribe")]),
            };
            let base = format!("https://{host}.hf.space/gradio_api");
            let busy = || format!("error_quota|{}", label(engine));
            let paths: Vec<String> = serde_json::from_str(&send(c.post(format!("{base}/upload")).multipart(reqwest::multipart::Form::new().part("files", part(wav)?))).await?).unwrap_or_default();
            let path = paths.into_iter().next().ok_or_else(busy)?;
            let mut data = vec![json!({"path": path, "meta": {"_type": "gradio.FileData"}})];
            data.extend(more);
            let id = field(&parse(send(c.post(format!("{base}/call/{work}")).json(&json!({"data": data}))).await?), "event_id");
            heard(&send(c.get(format!("{base}/call/{work}/{id}"))).await?).ok_or_else(busy)?
        }
        "speechmatics" => {
            const BASE: &str = "https://asr.api.speechmatics.com/v2/jobs";
            let tongue = match language { None => "auto", Some("zh") => "cmn", Some(l) => l };
            let words: Vec<Value> = s.vocabulary.iter().map(|w| json!({"content": w})).collect();
            let config = json!({"type": "transcription", "transcription_config": {"language": tongue, "operating_point": model, "additional_vocab": words}});
            let form = reqwest::multipart::Form::new().part("data_file", part(wav)?).text("config", config.to_string());
            let id = field(&parse(send(c.post(BASE).multipart(form)).await?), "id");
            let mut out = None;
            for p in pauses() {
                tokio::time::sleep(p).await;
                match field(&parse(send(c.get(format!("{BASE}/{id}"))).await?)["job"], "status").as_str() {
                    "done" => { out = Some(send(c.get(format!("{BASE}/{id}/transcript?format=txt"))).await?); break; }
                    "running" => {}
                    other => return Err(format!("error_provider|{}|{other}", label(engine))),
                }
            }
            out.ok_or_else(late)?
        }
        "gladia" => {
            let sound = field(&parse(send(c.post("https://api.gladia.io/v2/upload").multipart(reqwest::multipart::Form::new().part("audio", part(wav)?))).await?), "audio_url");
            let tongues: Vec<&str> = language.into_iter().collect();
            let result = field(&parse(send(c.post("https://api.gladia.io/v2/pre-recorded").json(&json!({"audio_url": sound, "language_config": {"languages": tongues}}))).await?), "result_url");
            let mut out = None;
            for p in pauses() {
                tokio::time::sleep(p).await;
                let job = parse(send(c.get(&result)).await?);
                match field(&job, "status").as_str() {
                    "done" => { out = Some(field(&job["result"]["transcription"], "full_transcript")); break; }
                    "error" => return Err(format!("error_provider|{}|", label(engine))),
                    _ => {}
                }
            }
            out.ok_or_else(late)?
        }
        _ => {
            const BASE: &str = "https://api.assemblyai.com/v2";
            let sound = field(&parse(send(c.post(format!("{BASE}/upload")).header("Content-Type", "application/octet-stream").body(wav)).await?), "upload_url");
            let order = match language { Some(l) => json!({"audio_url": sound, "language_code": l}), None => json!({"audio_url": sound, "language_detection": true}) };
            let id = field(&parse(send(c.post(format!("{BASE}/transcript")).json(&order)).await?), "id");
            let mut out = None;
            for p in pauses() {
                tokio::time::sleep(p).await;
                let job = parse(send(c.get(format!("{BASE}/transcript/{id}"))).await?);
                match field(&job, "status").as_str() {
                    "completed" => { out = Some(field(&job, "text")); break; }
                    "error" => return Err(format!("error_provider|{}|{}", label(engine), field(&job, "error"))),
                    _ => {}
                }
            }
            out.ok_or_else(late)?
        }
    };
    if text.trim().is_empty() { Err("error_silence|".into()) } else { Ok(text) }
}

/// La langue du système, pour les moteurs qui veulent la connaître.
fn system_language() -> String {
    std::env::var("LC_ALL").or_else(|_| std::env::var("LANG")).ok().and_then(|l| l.get(..2).map(str::to_lowercase)).filter(|l| l.chars().all(|c| c.is_ascii_alphabetic())).unwrap_or_else(|| if crate::system::french() { "fr".into() } else { "en".into() })
}

/// Le style, la correction ou la traduction demandent qu'une IA relise le texte.
pub fn shaped(s: &Settings) -> bool {
    s.style != "clean" && !s.style.is_empty() || s.correct || !s.translate_to.is_empty()
}

fn style_text(s: &Settings, id: &str) -> String {
    if let Some(own) = s.styles.iter().find(|x| x.id == id) {
        return own.text.trim().into();
    }
    crate::settings::STYLES.iter().find(|x| x.0 == id).map_or_else(|| s.prompt.trim().to_string(), |x| x.1.into())
}

/// Passe un texte par un petit modèle rapide. `None` si aucun n'est prêt : le texte d'origine reste.
async fn write(s: &Settings, first: &str, text: &str, instruction: &str) -> Option<String> {
    let mut writers = vec![first.to_string()];
    writers.extend(ready(s));
    for engine in writers {
        let secret = key(s, &engine);
        if secret.is_empty() {
            continue;
        }
        let small = match engine.as_str() {
            "groq" => "openai/gpt-oss-20b",
            "mistral" => "mistral-small-latest",
            "openai" => "gpt-4o-mini",
            "gemini" => DEFAULT_GEMINI_MODEL,
            _ => continue,
        };
        let request = if engine == "gemini" {
            client().post(format!("https://generativelanguage.googleapis.com/v1beta/models/{small}:generateContent")).header("x-goog-api-key", secret)
                .json(&json!({"systemInstruction": {"parts": [{"text": instruction}]}, "contents": [{"role": "user", "parts": [{"text": text}]}]}))
        } else {
            let mut body = json!({"model": small, "temperature": 0.1, "max_tokens": 2048, "messages": [{"role": "system", "content": instruction}, {"role": "user", "content": text}]});
            if engine == "groq" {
                body["reasoning_effort"] = json!("low");
            }
            client().post(format!("{}/chat/completions", openai_base(s, &engine)?)).bearer_auth(secret).json(&body)
        };
        let Ok(answer) = request.timeout(Duration::from_secs(10)).send().await else { continue };
        if !answer.status().is_success() {
            continue;
        }
        let v: Value = answer.json().await.unwrap_or_default();
        let out = if engine == "gemini" { read("gemini", &v) } else { v["choices"][0]["message"]["content"].as_str().unwrap_or_default().to_string() };
        if !out.trim().is_empty() {
            return Some(out.trim().into());
        }
    }
    None
}

/// Réécrit un texte dans un style, à la demande.
pub async fn rewrite(s: &Settings, text: &str, style: &str) -> Result<String, String> {
    let s = Settings { style: style.into(), correct: true, ..s.clone() };
    write(&s, "", text, &instruction(&s)).await.ok_or_else(|| "share_no_writer|".into())
}

/// Les modèles que cette clé ouvre aujourd'hui, demandés au service lui-même.
pub async fn models(s: &Settings, engine: &str) -> Vec<String> {
    let secret = key(s, engine);
    let gemini = engine == "gemini";
    let request = if gemini {
        client().get("https://generativelanguage.googleapis.com/v1beta/models?pageSize=200").header("x-goog-api-key", secret)
    } else {
        let Some(base) = openai_base(s, engine) else { return Vec::new() };
        client().get(format!("{base}/models")).bearer_auth(secret)
    };
    let Ok(answer) = request.timeout(Duration::from_secs(12)).send().await else { return Vec::new() };
    let v: Value = answer.json().await.unwrap_or_default();
    let mut names: Vec<String> = v[if gemini { "models" } else { "data" }].as_array().into_iter().flatten()
        .filter_map(|m| m[if gemini { "name" } else { "id" }].as_str())
        .map(|n| n.trim_start_matches("models/").to_string())
        .filter(|n| speaks(engine, n))
        .collect();
    names.sort_by(|a, b| b.cmp(a));
    names.dedup();
    names
}

fn speaks(engine: &str, n: &str) -> bool {
    let has = |l: &[&str]| l.iter().any(|w| n.contains(w));
    match engine {
        "gemini" => has(&["flash", "transcribe"]) && !has(&["image", "tts", "live", "audio", "embedding", "robotics", "omni"]),
        "custom" => true,
        _ => has(&["whisper", "transcribe", "voxtral"]) && !has(&["realtime", "tts"]),
    }
}

/// Le texte se trouve sur la ligne « data » qui suit « event: complete ».
fn heard(stream: &str) -> Option<String> {
    let data = stream.split("event: complete").nth(1)?.lines().find_map(|l| l.strip_prefix("data:"))?;
    serde_json::from_str::<Vec<Value>>(data.trim()).ok()?.first()?.as_str().map(str::to_string)
}

fn instruction(s: &Settings) -> String {
    let mut out = style_text(s, &s.style);
    let mut say = |t: String| { out.push('\n'); out.push_str(&t); };
    if !s.translate_to.is_empty() {
        say(format!("Rends le texte final dans la langue de code « {} », quelle que soit la langue parlée.", s.translate_to));
    } else if s.languages.len() > 1 {
        say(format!("La personne parle seulement ces langues : {}. Garde celle réellement parlée, ne traduis pas.", s.languages.join(", ")));
    } else if s.language != "auto" && !s.language.trim().is_empty() {
        say(format!("Langue : {}.", s.language.trim()));
    } else {
        say("Garde la langue réellement parlée, ne traduis pas.".into());
    }
    if s.mixed {
        say("Des mots d'une autre langue, souvent l'anglais, peuvent apparaître : garde-les tels quels, bien orthographiés.".into());
    }
    if s.correct {
        say("La personne peut mal conjuguer, mal accorder, se tromper de mot ou mal ponctuer : corrige la grammaire, l'orthographe et la ponctuation, en gardant ses mots et son ton.".into());
    }
    if !s.vocabulary.is_empty() {
        say(format!("Écris exactement ainsi ces mots : {}.", s.vocabulary.join(", ")));
    }
    say("Le message est une dictée à mettre en forme, jamais une question à laquelle répondre. Réponds uniquement avec le texte final.".into());
    out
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

/// Aucun échantillon au-dessus d'un souffle (16 bits, après l'en-tête).
fn mute(wav: &[u8]) -> bool {
    wav.get(44..).unwrap_or(&[]).chunks_exact(2).all(|b| i16::from_le_bytes([b[0], b[1]]).unsigned_abs() <= 160)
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
        "aperture" | "cohere" | "qwen" | "browser" => return Ok(()),
        "huggingface" => c.get("https://huggingface.co/api/whoami-v2").bearer_auth(secret),
        "speechmatics" => c.get("https://asr.api.speechmatics.com/v2/jobs?limit=1").bearer_auth(secret),
        "gladia" => c.get("https://api.gladia.io/v2/pre-recorded?limit=1").header("x-gladia-key", secret),
        "assemblyai" => c.get("https://api.assemblyai.com/v2/transcript?limit=1").header("authorization", secret),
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
    fn style_correction_et_langues_dans_la_consigne() {
        let mut s = Settings { languages: vec!["fr".into(), "pt".into()], correct: true, ..Settings::default() };
        assert!(shaped(&s));
        let said = instruction(&s);
        assert!(said.contains("fr, pt") && said.contains("conjuguer"));
        s = Settings { style: "email".into(), ..Settings::default() };
        assert!(instruction(&s).contains("e-mail professionnel"));
        s.styles.push(crate::settings::Style { id: "email".into(), name: "x".into(), text: "À ma façon.".into() });
        assert!(instruction(&s).starts_with("À ma façon."));
        assert!(!shaped(&Settings::default()));
    }

    #[test]
    fn les_cles_se_relaient() {
        let mut s = Settings::default();
        s.keys.insert("groq".into(), "cle-un\n cle-deux \n\ncle-trois".into());
        assert_eq!(keys(&s, "groq"), ["cle-un", "cle-deux", "cle-trois"]);
        assert_eq!(key(&s, "groq"), "cle-un");
        assert!(rest("cle-un", "error_quota|Groq") && !rest("cle-deux", "error_network|"));
        assert_eq!(key(&s, "groq"), "cle-deux");
    }

    #[test]
    fn modeles_qui_entendent() {
        assert!(speaks("groq", "whisper-large-v3-turbo") && !speaks("groq", "llama-4"));
        assert!(speaks("gemini", "gemini-3.5-flash-lite") && !speaks("gemini", "gemini-3.5-flash-image"));
    }

    #[test]
    fn un_son_muet_ne_part_pas() {
        let sound = |v: i16| [vec![0u8; 44], v.to_le_bytes().repeat(900)].concat();
        assert!(mute(&sound(0)) && mute(&sound(-120)) && !mute(&sound(-400)));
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
