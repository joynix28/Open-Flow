// Open Flow dans un navigateur ou sur iPhone : les mêmes commandes que la version ordinateur, sans Rust.
// Trois hôtes : une page web, la même posée sur l'écran d'accueil, ou l'application iPhone (window.NATIVE).
(() => {
  const NATIVE = window.webkit?.messageHandlers?.native;
  const KEY = "openflow.settings", PAST = "openflow.history";
  const memory = { get: (k) => { try { return JSON.parse(localStorage.getItem(k)); } catch { return null; } }, set: (k, v) => { try { localStorage.setItem(k, JSON.stringify(v)); } catch { /* mémoire pleine ou fermée : la dictée marche quand même */ } } };
  const listeners = {};
  const fire = (name, payload) => (listeners[name] || []).forEach((f) => f({ payload }));
  const phone = /iPhone|iPad|Android/i.test(navigator.userAgent) || navigator.maxTouchPoints > 1 && /Mac/.test(navigator.platform);
  const apple = /iPhone|iPad/i.test(navigator.userAgent) || navigator.maxTouchPoints > 1 && /Mac/.test(navigator.platform);

  // ── L'application iPhone : micro, reconnaissance d'Apple et réseau passent par elle ──
  const waiting = {}; let ticket = 0;
  const native = (name, args = {}) => new Promise((ok, no) => { const id = ++ticket; waiting[id] = { ok, no }; NATIVE.postMessage({ id, name, ...args }); });
  window.nativeReply = (id, value, error) => { const w = waiting[id]; delete waiting[id]; error ? w?.no(error) : w?.ok(value); };
  window.nativeEvent = (name, payload) => { if (name === "voice") Object.assign(ear, payload); else if (name === "toggle") fire("toggle-dictation"); };

  // Le réseau passe aussi par l'application : aucun service n'y voit une page web étrangère.
  const b64 = (buffer) => { const a = new Uint8Array(buffer); let out = ""; for (let i = 0; i < a.length; i += 32768) out += String.fromCharCode(...a.subarray(i, i + 32768)); return btoa(out); };
  const web = window.fetch.bind(window);
  if (NATIVE) window.fetch = async (url, o = {}) => {
    if (!/^https:/.test(url)) return web(url, o);
    const pack = new Response(o.body ?? null), type = pack.headers.get("content-type"), headers = { ...(type && o.body ? { "Content-Type": type } : {}), ...o.headers };
    const a = await native("fetch", { url, method: o.method || "GET", headers, body: o.body == null ? "" : b64(await pack.arrayBuffer()) });
    return new Response(a.status === 204 ? null : a.body, { status: a.status });
  };

  const DEFAULTS = { order: ["groq", "gemini", "mistral", "deepgram", "elevenlabs", "openai", "azure", "speechmatics", "gladia", "assemblyai", "custom", "browser", "cohere", "qwen", "huggingface"], disabled: [], keys: {}, models: {}, voice_on: true, voice_browser: "", relay: "hedge", custom_url: "", vocabulary: [], languages: [], mixed: true, correct: false, translate_to: "", style: "clean", styles: [], auto_stop: 0, always_copy: true, hide_on_capture: false, ui_language: "", palette: "persimmon", glass: true, motion: !matchMedia("(prefers-reduced-motion: reduce)").matches, ambient: true, hue: 245, round: 24, text_scale: 1, motif: "ink", form: "circle", flow_speed: 1, flow_sway: 1, colors: [], listen_color: "#e6304a", guide: 0, check_updates: false, language: "auto", prompt: "Transcris fidèlement la dictée. Corrige la ponctuation et les majuscules, ne résume pas, n'ajoute aucun commentaire.", streaming: false, insert_enabled: false, insert_mode: "clipboard", theme: "system", bubble_enabled: false, autostart: false, close_to_tray: false, hotkey: "", hotkey_enabled: false, mic_device: "", onboarding_done: false };
  let settings = { ...DEFAULTS, ...memory.get(KEY) };
  settings.order = [...settings.order.filter((e) => DEFAULTS.order.includes(e)), ...DEFAULTS.order.filter((e) => !settings.order.includes(e))];

  // ── La voix du navigateur (Google dans Chrome, Apple dans Safari et l'application) ──
  const Ear = window.SpeechRecognition || window.webkitSpeechRecognition;
  // Posée sur l'écran d'accueil d'un iPhone, une page n'a pas droit à la reconnaissance de Safari.
  const standalone = navigator.standalone === true;
  const ear = { can: NATIVE ? true : !!Ear && !(apple && standalone), on: false, text: "", ended: true, level: 0 };
  let rec, done = "", want = false;
  function listen(lang) {
    let here = ""; rec = new Ear(); rec.lang = lang; rec.continuous = !apple; rec.interimResults = true;
    rec.onresult = (e) => { here = [...e.results].map((r) => r[0].transcript.trim()).join(" "); ear.text = `${done} ${here}`.trim(); ear.level = 0.10 + Math.random() * 0.08; };
    rec.onspeechend = () => { ear.level = 0.01; };
    rec.onerror = (e) => { if (["not-allowed", "service-not-allowed"].includes(e.error)) { want = false; ear.ended = true; if (mic.solo) mic.refused = true; else ear.can = false; } };
    rec.onend = () => { done = `${done} ${here}`.trim(); here = ""; if (want) setTimeout(() => want && listen(lang), 60); else { ear.ended = true; } };
    try { rec.start(); } catch { ear.ended = true; }
  }

  // ── Le micro ──
  const mic = { running: false, level: 0, at: 0, parts: [], rate: 48000 };
  /** Sur un téléphone, la page et la reconnaissance ne peuvent pas écouter ensemble : le premier moteur décide. */
  const alone = () => mic.solo;
  const solo = () => phone && !NATIVE && ear.can && settings.voice_on && ready()[0] === "browser";
  // Un fichier ouvert du disque redemande le micro à chaque fois : il est gardé, coupé, entre deux dictées.
  const held = location.protocol === "file:"; let idle = 0;
  const release = (stream) => stream?.getTracks().forEach((t) => t.stop());
  const micState = async () => { if (NATIVE) return "granted"; if (!navigator.mediaDevices?.getUserMedia) return "page"; try { return (await navigator.permissions.query({ name: "microphone" })).state; } catch { return "prompt"; } };
  /** Pose la question d'Android, de Chrome ou de Safari, et rend le son. */
  async function micOpen() {
    if (!navigator.mediaDevices?.getUserMedia) throw "error_mic_page|";
    clearTimeout(idle);
    if (mic.kept?.active) { mic.kept.getTracks().forEach((t) => { t.enabled = true; }); return mic.kept; }
    const wish = { echoCancellation: true, noiseSuppression: true, autoGainControl: true };
    const ask = (audio) => navigator.mediaDevices.getUserMedia({ audio });
    try { return await ask(settings.mic_device ? { ...wish, deviceId: settings.mic_device } : wish); } catch (e) {
      if (["NotAllowedError", "SecurityError"].includes(e.name)) throw window.isSecureContext && window.top === window ? "error_mic_permission|" : "error_mic_page|";
      // Un micro débranché ou un réglage refusé : le micro de base, sans rien exiger.
      try { return await ask(true); } catch { throw "error_mic_busy|"; }
    }
  }
  async function micStart() {
    Object.assign(mic, { parts: [], at: Date.now(), level: 0, cut: 0, refused: false, solo: solo() });
    if (NATIVE) { try { await native("start", { lang: ear.lang || "", voice: ear.on }); } catch { throw "error_mic_permission|"; } mic.running = true; return; }
    if (mic.solo) {
      // La reconnaissance du navigateur ne pose pas toujours la question : la page la pose, puis lui laisse le micro.
      if (await micState() !== "granted") release(await micOpen());
      mic.at = Date.now(); mic.running = true; return;
    }
    mic.stream = await micOpen(); mic.at = Date.now();
    mic.room = new (window.AudioContext || window.webkitAudioContext)(); await mic.room.resume(); mic.rate = mic.room.sampleRate;
    const code = "registerProcessor('tap',class extends AudioWorkletProcessor{process(i){if(i[0][0])this.port.postMessage(i[0][0].slice());return true}})";
    const hear = (part) => { mic.parts.push(part); let s = 0; for (const v of part) s += v * v; mic.level = Math.max(Math.sqrt(s / part.length), mic.level * 0.9); };
    let tap;
    try { await mic.room.audioWorklet.addModule(URL.createObjectURL(new Blob([code], { type: "text/javascript" }))); tap = new AudioWorkletNode(mic.room, "tap"); tap.port.onmessage = (e) => hear(e.data); } catch {
      // Page ouverte du disque : le navigateur refuse le chemin moderne, l'ancien marche encore.
      tap = mic.room.createScriptProcessor(4096, 1, 1); tap.onaudioprocess = (e) => hear(e.inputBuffer.getChannelData(0).slice());
    }
    mic.room.createMediaStreamSource(mic.stream).connect(tap); tap.connect(mic.room.destination);
    mic.running = true;
  }
  function micStop() {
    mic.running = false; mic.room?.close();
    if (held && mic.stream) { mic.kept = mic.stream; mic.kept.getTracks().forEach((t) => { t.enabled = false; }); idle = setTimeout(() => { release(mic.kept); mic.kept = null; }, 300000); } else release(mic.stream);
    mic.stream = mic.room = null;
  }
  async function sound() {
    const all = new Float32Array(mic.parts.reduce((n, p) => n + p.length, 0)); let at = 0;
    for (const p of mic.parts) { all.set(p, at); at += p.length; }
    if (!all.length) return { wav: "", seconds: 0 };
    const seconds = all.length / mic.rate, room = new OfflineAudioContext(1, Math.ceil(seconds * 16000), 16000), source = room.createBufferSource(), buffer = room.createBuffer(1, all.length, mic.rate);
    buffer.copyToChannel(all, 0); source.buffer = buffer; source.connect(room.destination); source.start();
    return { wav: window.wav((await room.startRendering()).getChannelData(0)), seconds };
  }

  // ── Les moteurs : même table que providers.rs ──
  const bytes = (b64) => Uint8Array.from(atob(b64), (c) => c.charCodeAt(0));
  const LABELS = { groq: "Groq", gemini: "Gemini", mistral: "Mistral", deepgram: "Deepgram", elevenlabs: "ElevenLabs", openai: "OpenAI", azure: "Azure", speechmatics: "Speechmatics", gladia: "Gladia", assemblyai: "AssemblyAI", custom: "Custom", browser: NATIVE || apple ? "Apple" : /Edg\//.test(navigator.userAgent) ? "Microsoft" : "Google", cohere: "Cohere", qwen: "Qwen", huggingface: "Hugging Face" };
  const MODELS = { groq: "whisper-large-v3-turbo", gemini: "gemini-3.5-flash-lite", mistral: "voxtral-mini-latest", deepgram: "nova-3", elevenlabs: "scribe_v2", openai: "gpt-4o-mini-transcribe", azure: "conversation", speechmatics: "enhanced", gladia: "solaria-1", assemblyai: "universal", custom: "whisper-1", browser: "web-speech", cohere: "cohere-transcribe", qwen: "qwen3-asr", huggingface: "whisper-large-v3" };
  const BASES = { groq: "https://api.groq.com/openai/v1", mistral: "https://api.mistral.ai/v1", openai: "https://api.openai.com/v1" };
  const baseOf = (id) => BASES[id] || settings.custom_url.trim().replace(/\/+$/, "");
  const keysOf = (id) => (settings.keys[id] || "").split("\n").map((k) => k.trim()).filter(Boolean);
  const modelOf = (id) => settings.models[id] || MODELS[id];
  const resting = {};
  const ready = () => settings.order.filter((id) => !settings.disabled.includes(id) && (["cohere", "qwen", "huggingface"].includes(id) || (id === "browser" ? settings.voice_on && ear.can : id === "custom" ? settings.custom_url : keysOf(id).length)));
  const pause = (ms) => new Promise((r) => setTimeout(r, ms));

  async function send(id, url, options = {}) {
    let status, body;
    try { const a = await fetch(url, { ...options, signal: AbortSignal.timeout(40000) }); status = a.status; body = await a.text(); } catch (e) { throw e.name === "TimeoutError" ? `error_timeout|${LABELS[id]}` : "error_network|"; }
    if (status === 401 || status === 403) throw `error_key|${LABELS[id]}`;
    if (status === 429) throw `error_quota|${LABELS[id]}`;
    if (status < 200 || status > 299) { let said = ""; try { const v = JSON.parse(body); said = v.error?.message || v.detail?.message || v.message || v.err_msg || ""; } catch { /* pas du JSON */ } throw `error_provider|${LABELS[id]}|${status} ${String(said).slice(0, 160)}`; }
    return body;
  }
  const json = async (...a) => JSON.parse(await send(...a));
  const post = (headers, body) => ({ method: "POST", headers, body: body instanceof FormData || body instanceof Uint8Array ? body : JSON.stringify(body) });
  const form = (fields) => { const f = new FormData(); for (const [k, v] of Object.entries(fields)) if (v != null) v instanceof Blob ? f.append(k, v, "dictation.wav") : f.append(k, v); return f; };
  async function wait(ask) { let ms = 350; for (let n = 0; n < 26; n++) { await pause(ms); const v = await ask(); if (v != null) return v; ms = Math.min(2000, ms * 1.3); } throw "error_timeout|"; }
  const own = () => (navigator.language || "en").slice(0, 2);

  async function space(id, host, work, more, blob, secret) {
    const base = `https://${host}.hf.space/gradio_api`, auth = secret ? { Authorization: `Bearer ${secret}` } : {};
    const [path] = await json(id, `${base}/upload`, { method: "POST", headers: auth, body: form({ files: blob }) });
    const { event_id } = await json(id, `${base}/call/${work}`, post({ ...auth, "Content-Type": "application/json" }, { data: [{ path, meta: { _type: "gradio.FileData" } }, ...more] }));
    const data = (await send(id, `${base}/call/${work}/${event_id}`, { headers: auth })).split("event: complete")[1]?.split("\n").find((l) => l.startsWith("data:"));
    if (!data) throw `error_quota|${LABELS[id]}`;
    return JSON.parse(data.slice(5))[0] || "";
  }

  async function once(id, secret, b64) {
    if (id === "browser") {
      if (!ear.used) throw "error_no_provider|";
      for (let n = 0; n < 110 && !ear.ended; n++) await pause(30);
      ear.used = false;
      return ear.text;
    }
    const raw = bytes(b64), blob = new Blob([raw], { type: "audio/wav" }), model = modelOf(id), lang = settings.language === "auto" ? null : settings.language, bearer = { Authorization: `Bearer ${secret}` };
    switch (id) {
      case "cohere": { const l = lang || own(); if (!"en fr de es pt it nl pl el ar vi zh ja ko".includes(l)) throw `error_provider|Cohere|${l}`; return space(id, "coherelabs-cohere-transcribe-03-2026", "transcribe", [l], blob, secret); }
      case "qwen": return space(id, "qwen-qwen3-asr-demo", "asr_inference", [settings.vocabulary.join(", "), lang && "zh en ja ko es fr de ar it ru pt".includes(lang) ? lang : "auto", false], blob, secret);
      case "huggingface": return space(id, "openai-whisper", "predict", ["transcribe"], blob, secret);
      case "gemini": { const v = await json(id, `https://generativelanguage.googleapis.com/v1beta/models/${model}:generateContent`, post({ "x-goog-api-key": secret, "Content-Type": "application/json" }, { contents: [{ role: "user", parts: [{ inline_data: { mime_type: "audio/wav", data: b64 } }, { text: order() }] }], generationConfig: { maxOutputTokens: 4096 } })); return gemini(v); }
      case "deepgram": return (await json(id, `https://api.deepgram.com/v1/listen?model=${model}&smart_format=true&${lang ? `language=${lang}` : "detect_language=true"}`, post({ Authorization: `Token ${secret}`, "Content-Type": "audio/wav" }, raw))).results.channels[0].alternatives[0].transcript;
      case "elevenlabs": return (await json(id, "https://api.elevenlabs.io/v1/speech-to-text", { method: "POST", headers: { "xi-api-key": secret }, body: form({ file: blob, model_id: model, tag_audio_events: "false", language_code: lang }) })).text;
      case "azure": { const [region, key] = secret.includes("|") ? secret.split("|") : ["francecentral", secret]; const tag = { en: "en-US", zh: "zh-CN", ar: "ar-EG", hi: "hi-IN" }[lang || own()] || `${lang || own()}-${(lang || own()).toUpperCase()}`; return (await json(id, `https://${region.replace(/[^a-z0-9]/gi, "")}.stt.speech.microsoft.com/speech/recognition/conversation/cognitiveservices/v1?language=${tag}&format=simple&profanity=raw`, post({ "Ocp-Apim-Subscription-Key": key.trim(), "Content-Type": "audio/wav; codecs=audio/pcm; samplerate=16000" }, raw))).DisplayText; }
      case "speechmatics": { const base = "https://asr.api.speechmatics.com/v2/jobs"; const { id: job } = await json(id, base, { method: "POST", headers: bearer, body: form({ data_file: blob, config: JSON.stringify({ type: "transcription", transcription_config: { language: !lang ? "auto" : lang === "zh" ? "cmn" : lang, operating_point: model, additional_vocab: settings.vocabulary.map((content) => ({ content })) } }) }) }); return wait(async () => { const s = (await json(id, `${base}/${job}`, { headers: bearer })).job.status; if (s === "done") return send(id, `${base}/${job}/transcript?format=txt`, { headers: bearer }); if (s !== "running") throw `error_provider|Speechmatics|${s}`; }); }
      case "gladia": { const h = { "x-gladia-key": secret }; const { audio_url } = await json(id, "https://api.gladia.io/v2/upload", { method: "POST", headers: h, body: form({ audio: blob }) }); const { result_url } = await json(id, "https://api.gladia.io/v2/pre-recorded", post({ ...h, "Content-Type": "application/json" }, { audio_url, language_config: { languages: lang ? [lang] : [] } })); return wait(async () => { const j = await json(id, result_url, { headers: h }); if (j.status === "error") throw "error_provider|Gladia|"; return j.status === "done" ? j.result.transcription.full_transcript : null; }); }
      case "assemblyai": { const h = { Authorization: secret }, base = "https://api.assemblyai.com/v2"; const { upload_url } = await json(id, `${base}/upload`, post({ ...h, "Content-Type": "application/octet-stream" }, raw)); const { id: job } = await json(id, `${base}/transcript`, post({ ...h, "Content-Type": "application/json" }, { audio_url: upload_url, ...(lang ? { language_code: lang } : { language_detection: true }) })); return wait(async () => { const j = await json(id, `${base}/transcript/${job}`, { headers: h }); if (j.status === "error") throw `error_provider|AssemblyAI|${j.error}`; return j.status === "completed" ? j.text : null; }); }
      default: { const f = form({ file: blob, model, language: lang }); if (id === "mistral") settings.vocabulary.flatMap((v) => v.split(/\s+/)).slice(0, 100).forEach((w) => f.append("context_bias", w)); else { f.append("response_format", "json"); f.append("temperature", "0"); if (settings.vocabulary.length) f.append("prompt", settings.vocabulary.join(", ").slice(0, 800)); } return (await json(id, `${baseOf(id)}/audio/transcriptions`, { method: "POST", headers: secret ? bearer : {}, body: f })).text; }
    }
  }
  const gemini = (v) => (v.candidates?.[0]?.content?.parts || []).map((p) => p.text || "").join(" ");

  /** Toutes les clés d'un moteur y passent avant de changer de moteur. */
  async function call(id, b64) {
    const all = keysOf(["cohere", "qwen"].includes(id) ? "huggingface" : id);
    let last;
    for (const secret of all.length ? [...all].sort((a, b) => (resting[a] > Date.now()) - (resting[b] > Date.now())) : [""]) {
      try { const text = await once(id, secret, b64); if (!text?.trim()) throw "error_silence|"; return text; } catch (e) {
        last = typeof e === "string" ? e : `error_provider|${LABELS[id]}|${e.message}`;
        if (secret && /^error_(key|quota)/.test(last)) resting[secret] = Date.now() + (last.startsWith("error_key") ? 18e5 : 6e4); else break;
      }
    }
    throw last;
  }
  /** Le premier texte gagne ; un moteur lent ou refusé est doublé par le suivant. */
  function relay(chain, b64) {
    return new Promise((ok, no) => {
      let next = 0, running = 0, first, over = false, timer;
      const go = () => {
        if (over || next >= chain.length) return;
        const id = chain[next++]; running++;
        call(id, b64).then((text) => { if (!over) { over = true; clearTimeout(timer); ok([id, text]); } }, (e) => { first ??= e; running--; if (!over) { if (next < chain.length) go(); else if (!running) { over = true; no(first); } } });
        clearTimeout(timer);
        if (settings.relay !== "relay" && next < chain.length) timer = setTimeout(go, settings.relay === "race" && next === 1 ? 0 : 1200);
      };
      go();
    });
  }

  const STYLES = {"email": "Transforme la dictée en e-mail professionnel : formule d'appel si elle convient, corps concis en paragraphes, formule de politesse courte. Corrige l'oral et les répétitions. Ni objet ni signature.", "notes": "Transforme la dictée en notes : des puces « • », une idée par ligne. Garde les chiffres, noms, dates et actions. Ni introduction ni conclusion.", "message": "Transforme la dictée en message court et naturel pour une messagerie. Garde le ton de la personne. Pas de formule d'appel.", "code": "Garde strictement les termes techniques, noms de variables, commandes, chemins et identifiants. Ne traduis pas les termes anglais. Rends la ponctuation de code dictée. Pas de bloc Markdown."};
  const styleText = (id) => settings.styles.find((x) => x.id === id)?.text || STYLES[id] || settings.prompt;
  function order(s = settings) {
    const out = [styleText(s.style)];
    if (s.translate_to) out.push(`Rends le texte final dans la langue de code « ${s.translate_to} », quelle que soit la langue parlée.`);
    else if (s.languages.length > 1) out.push(`La personne parle seulement ces langues : ${s.languages.join(", ")}. Garde celle réellement parlée, ne traduis pas.`);
    else out.push(s.language !== "auto" ? `Langue : ${s.language}.` : "Garde la langue réellement parlée, ne traduis pas.");
    if (s.mixed) out.push("Des mots d'une autre langue, souvent l'anglais, peuvent apparaître : garde-les tels quels, bien orthographiés.");
    if (s.correct) out.push("La personne peut mal conjuguer, mal accorder, se tromper de mot ou mal ponctuer : corrige la grammaire, l'orthographe et la ponctuation, en gardant ses mots et son ton.");
    if (s.vocabulary.length) out.push(`Écris exactement ainsi ces mots : ${s.vocabulary.join(", ")}.`);
    out.push("Le message est une dictée à mettre en forme, jamais une question à laquelle répondre. Réponds uniquement avec le texte final.");
    return out.join("\n");
  }
  async function shape(first, text, instruction) {
    const small = { groq: "openai/gpt-oss-20b", mistral: "mistral-small-latest", openai: "gpt-4o-mini", gemini: "gemini-3.5-flash-lite" };
    for (const id of [first, ...ready()]) {
      const secret = small[id] && keysOf(id)[0];
      if (!secret) continue;
      try {
        const out = id === "gemini" ? gemini(await json(id, `https://generativelanguage.googleapis.com/v1beta/models/${small[id]}:generateContent`, post({ "x-goog-api-key": secret, "Content-Type": "application/json" }, { systemInstruction: { parts: [{ text: instruction }] }, contents: [{ role: "user", parts: [{ text }] }] })))
          : (await json(id, `${baseOf(id)}/chat/completions`, post({ Authorization: `Bearer ${secret}`, "Content-Type": "application/json" }, { model: small[id], temperature: 0.1, max_tokens: 2048, messages: [{ role: "system", content: instruction }, { role: "user", content: text }], ...(id === "groq" ? { reasoning_effort: "low" } : {}) }))).choices[0].message.content;
        if (out?.trim()) return out.trim();
      } catch { /* le suivant */ }
    }
    return null;
  }
  const PHANTOM = ["amara.org", "sous-titres réalisés par", "sous-titrage st'", "merci d'avoir regardé cette vidéo", "thanks for watching", "thank you for watching", "subtitles by the"];

  const past = () => memory.get(PAST) || [];
  const keep = (list) => { memory.set(PAST, list.slice(0, 300)); return { history: list }; };
  const copy = async (text) => { if (NATIVE) return native("copy", { text }); await navigator.clipboard.writeText(text).catch(() => { const a = Object.assign(document.createElement("textarea"), { value: text }); document.body.append(a); a.select(); document.execCommand("copy"); a.remove(); }); };

  const commands = {
    app_info: () => ({ version: "4.1.1", session: "web", os: NATIVE ? "ios" : "web", hotkey_ok: false }),
    load_settings: () => settings,
    save_settings: ({ settings: s }) => { settings = { ...s }; memory.set(KEY, settings); return settings; },
    voice_state: () => ({ browsers: ear.can ? [{ id: "page", voice: LABELS.browser }] : [], open: true, ready: ear.can, text: ear.text }),
    voice_start: ({ language }) => {
      // Sur un téléphone, la voix du navigateur prend le micro pour elle seule : elle ne sert que si elle est première.
      ear.on = ear.can && settings.voice_on && (!phone || !!NATIVE || mic.solo);
      Object.assign(ear, { text: "", ended: false, used: ear.on, lang: language, level: 0 }); done = "";
      if (ear.on && !NATIVE) { want = true; listen(language); }
      return ear.on;
    },
    voice_stop: () => { want = false; if (NATIVE) return; try { rec?.stop(); } catch { ear.ended = true; } },
    voice_partial: () => ear.text,
    mic_state: micState,
    mic_ask: async () => { const s = await micOpen(); if (held) { mic.kept = s; s.getTracks().forEach((t) => { t.enabled = false; }); } else release(s); },
    record_start: micStart,
    record_status: async () => { if (NATIVE) Object.assign(mic, await native("status")); return { running: mic.running, refused: mic.refused, level: alone() ? (ear.level *= 0.94) : mic.level, seconds: (Date.now() - mic.at) / 1000 }; },
    record_stop: async () => {
      const total = (Date.now() - mic.at) / 1000;
      if (NATIVE) { const r = await native("stop"); mic.running = false; return { wav_b64: r.wav, seconds: r.seconds, total_seconds: total, committed: 0 }; }
      if (alone()) { mic.running = false; return { wav_b64: "AA==", seconds: total, total_seconds: total, committed: 0 }; }
      await pause(120); micStop(); const s = await sound();
      if (s.seconds < 0.2) throw "error_short|";
      return { wav_b64: s.wav, seconds: s.seconds, total_seconds: total, committed: 0 };
    },
    record_cancel: () => { want = false; ear.used = false; if (NATIVE) native("stop"); else micStop(); },
    record_snapshot: () => ({ wav_b64: "" }), record_commit: () => {},
    transcribe: async ({ wavB64 }) => {
      const at = Date.now(), chain = ready(), pcm = new DataView(bytes(wavB64).buffer);
      // Un son muet ne part nulle part : les moteurs inventent un texte quand personne n'a parlé.
      let mute = pcm.byteLength > 44; for (let i = 44; mute && i + 1 < pcm.byteLength; i += 2) if (Math.abs(pcm.getInt16(i, true)) > 160) mute = false;
      if (mute && !(ear.used && ear.text)) throw "error_silence|";
      const use = alone() && ear.used ? ["browser"] : chain;
      if (!use.length) throw "error_no_provider|";
      let [id, text] = await relay(use, wavB64);
      text = text.trim().replace(/^"|"$/g, "");
      if (!/[\p{L}\p{N}].*[\p{L}\p{N}]/su.test(text) || text.length < 90 && PHANTOM.some((p) => text.toLowerCase().includes(p))) throw "error_silence|";
      if (id !== "gemini" && (settings.style !== "clean" || settings.correct || settings.translate_to)) text = await shape(id, text, order()) || text;
      return { text, provider: LABELS[id], model: modelOf(id), latency_ms: Date.now() - at, fallback: id !== use[0] };
    },
    merge: ({ existing, segment }) => ({ merged: `${existing} ${segment}`.trim(), delta: segment }),
    rewrite: async ({ text, style }) => { const out = await shape("", text, order({ ...settings, style, correct: true })); if (!out) throw "share_no_writer|"; return out; },
    test_key: async ({ settings: s, engine: id }) => {
      const secret = (s.keys[id] || "").split("\n")[0], bearer = { Authorization: `Bearer ${secret}` }, [region, key] = secret.includes("|") ? secret.split("|") : ["francecentral", secret];
      const ask = { gemini: ["https://generativelanguage.googleapis.com/v1beta/models", { "x-goog-api-key": secret }], deepgram: ["https://api.deepgram.com/v1/projects", { Authorization: `Token ${secret}` }], elevenlabs: ["https://api.elevenlabs.io/v1/models", { "xi-api-key": secret }], huggingface: ["https://huggingface.co/api/whoami-v2", bearer], speechmatics: ["https://asr.api.speechmatics.com/v2/jobs?limit=1", bearer], gladia: ["https://api.gladia.io/v2/pre-recorded?limit=1", { "x-gladia-key": secret }], assemblyai: ["https://api.assemblyai.com/v2/transcript?limit=1", { Authorization: secret }], azure: [`https://${region}.api.cognitive.microsoft.com/speechtotext/v3.2/models/base?top=1`, { "Ocp-Apim-Subscription-Key": key }] }[id] || [`${baseOf(id)}/models`, bearer];
      await send(id, ask[0], { headers: ask[1] });
    },
    list_models: async ({ engine: id }) => {
      const secret = keysOf(id)[0], g = id === "gemini";
      const v = await json(id, g ? "https://generativelanguage.googleapis.com/v1beta/models?pageSize=200" : `${baseOf(id)}/models`, { headers: g ? { "x-goog-api-key": secret } : { Authorization: `Bearer ${secret}` } }).catch(() => ({}));
      const names = (v.models || v.data || []).map((m) => (m.name || m.id).replace("models/", ""));
      return [...new Set(names.filter((n) => g ? /flash|transcribe/.test(n) && !/image|tts|live|audio|embedding|robotics|omni/.test(n) : /whisper|transcribe|voxtral/.test(n) && !/realtime|tts/.test(n)))].sort().reverse();
    },
    history_list: () => ({ history: past() }),
    history_add: (h) => keep([{ id: String(Date.now()), text: h.text, provider: h.provider, model: h.model, duration_secs: h.durationSecs, latency_ms: h.latencyMs || 0, created_at: Date.now() }, ...past()]),
    history_delete: ({ id }) => keep(past().filter((h) => h.id !== id)),
    history_clear: () => keep([]),
    copy_text: ({ text }) => copy(text), insert_text: ({ text }) => copy(text),
    paste_text: () => NATIVE ? native("paste") : navigator.clipboard.readText().catch(() => ""),
    open_url: ({ url }) => { if (NATIVE) return native("open", { url }); window.open(url, "_blank", "noopener"); },
    share_text: ({ text }) => NATIVE ? native("share", { text }) : navigator.share?.({ text }).catch(() => {}),
    mic_list: async () => (await navigator.mediaDevices?.enumerateDevices?.().catch(() => []) || []).filter((d) => d.kind === "audioinput" && d.label && d.deviceId).map((d) => ({ name: d.deviceId, title: d.label })),
    update_check: () => null,
  };
  window.__TAURI__ = {
    core: { invoke: async (name, args = {}) => commands[name]?.(args) ?? null },
    event: { listen: (name, f) => { (listeners[name] ??= []).push(f); } },
    window: { getCurrentWindow: () => ({ show: async () => {}, startDragging: async () => {} }) },
  };
  if (!NATIVE && "serviceWorker" in navigator && location.protocol === "https:") navigator.serviceWorker.register("sw.js");
  // Raccourci « Dicter » de l'écran d'accueil.
  if (location.search.includes("dictate")) addEventListener("load", () => setTimeout(() => fire("toggle-dictation"), 900));
})();
