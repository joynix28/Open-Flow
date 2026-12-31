// Open Flow, fenêtre principale. La dictée vit ici ; la pastille et le raccourci envoient « toggle-dictation ».
const { invoke } = window.__TAURI__.core;
const { listen } = window.__TAURI__.event;
const $ = (id) => document.getElementById(id);

// ── Textes : la même source que l'application Android (tools/i18n) ─────────
let words = I18N.en;
const t = (key, ...values) => {
  let n = 0;
  return (words[key] ?? key).replace(/%(?:(\d)\$)?[sd]/g, (_, at) => values[at ? at - 1 : n++] ?? "");
};
/** Rust envoie « clé|détail » : on l'écrit dans la langue choisie. */
function explain(error) {
  const [key, ...rest] = String(error).split("|");
  return words[key] ? t(key, ...rest) : String(error);
}
function setLanguage(code) {
  const wanted = (code || navigator.language || "en").slice(0, 2);
  const lang = I18N[wanted] ? wanted : "en";
  words = I18N[lang];
  document.documentElement.lang = lang;
  document.documentElement.dir = lang === "ar" ? "rtl" : "ltr";
  document.querySelectorAll("[data-t]").forEach((e) => { e.textContent = t(e.dataset.t); });
}

// ── Petites pièces d'interface ─────────────────────────────────────────────
function el(tag, props = {}, ...children) {
  const e = Object.assign(document.createElement(tag), props);
  for (const [k, v] of Object.entries(props.attrs || {})) e.setAttribute(k, v);
  e.append(...children.filter((c) => c != null));
  return e;
}
const icon = (name) => { const s = document.createElementNS("http://www.w3.org/2000/svg", "svg"); s.innerHTML = `<use href="icons.svg#${name}"/>`; return s; };
const iconButton = (name, label, onclick, disabled = false) => el("button", { className: "btn icon", onclick, disabled, title: label, attrs: { "aria-label": label } }, icon(name));
const label = (title, note) => el("span", { className: "grow" }, el("b", { textContent: title }), note ? el("small", { textContent: note }) : null);
const line = (title, note, ...right) => el("div", { className: "line" }, label(title, note), ...right);
const card = (...children) => el("div", { className: "card list" }, ...children);
const head = (key) => el("h1", { textContent: t(key) });
const title = (key) => el("h2", { textContent: t(key) });
const toggle = (key, name, note) => el("label", { className: "line" }, label(t(name), note && t(note)), el("input", { type: "checkbox", className: "switch", checked: settings[key], onchange: (e) => set({ [key]: e.target.checked }) }));
const choice = (key, values, after) => el("div", { className: "row", attrs: { role: "group" } }, ...values.map(([value, text]) =>
  el("button", { className: "chip", textContent: text, attrs: { "aria-pressed": settings[key] === value }, onclick: () => set({ [key]: value }, true).then(after) })));

let toastTimer;
function toast(text) { $("toast").textContent = text; $("toast").hidden = false; clearTimeout(toastTimer); toastTimer = setTimeout(() => { $("toast").hidden = true; }, 4500); }

// ── Réglages ───────────────────────────────────────────────────────────────
let settings = {};
let info = {};
async function set(change, redraw = false) {
  settings = await invoke("save_settings", { settings: { ...settings, ...change } });
  dress();
  if (redraw) draw();
}
function dress() {
  const root = document.documentElement;
  root.dataset.theme = settings.theme;
  root.dataset.palette = settings.palette;
  root.toggleAttribute("data-glass", settings.glass);
  root.toggleAttribute("data-still", !settings.motion);
  setLanguage(settings.ui_language);
  if (dictation.phase === "idle" && !$("status").classList.contains("bad")) $("status").textContent = t("state_ready");
  $("hint").textContent = settings.hotkey_enabled ? hotkey() : "";
  $("orb").setAttribute("aria-label", t("quick_dictate"));
  requestAnimationFrame(() => paint(0));
}
const hotkey = () => settings.hotkey.replace("Super", info.os === "macos" ? "⌘" : "Win").split("+").join(" + ");

// ── Le cœur : une fleur qui enfle avec la voix ─────────────────────────────
const canvas = $("flower");
let angle = 0;
let shown = 0;
function paint(level) {
  const g = canvas.getContext("2d");
  const css = getComputedStyle(document.documentElement);
  const color = (name) => { const probe = el("i"); probe.style.color = `var(${name})`; document.body.append(probe); const c = getComputedStyle(probe).color; probe.remove(); return c; };
  if (!paint.colors || paint.key !== css.getPropertyValue("--h") + settings.theme + matchMedia("(prefers-color-scheme: dark)").matches) {
    paint.key = css.getPropertyValue("--h") + settings.theme + matchMedia("(prefers-color-scheme: dark)").matches;
    paint.colors = { main: color("--main"), third: color("--third") };
  }
  shown += (level - shown) * 0.35;
  const live = dictation.phase !== "idle";
  if (live && settings.motion) angle += 0.02;
  const w = canvas.width, r = w / 2;
  g.clearRect(0, 0, w, w);
  const flower = (radius, depth, petals, turn) => {
    g.beginPath();
    for (let d = 0; d <= 360; d += 2) { const a = d * Math.PI / 180, q = radius * (1 + depth * Math.cos(petals * a + turn)); g.lineTo(r + q * Math.cos(a), r + q * Math.sin(a)); }
    g.closePath(); g.fill();
  };
  g.globalAlpha = 0.22; g.fillStyle = paint.colors.main;
  flower(r * (0.82 + shown * 0.14), live ? 0.05 : 0.02, 9, angle * 2);
  g.globalAlpha = 1;
  const fill = g.createLinearGradient(w * 0.2, w * 0.15, w * 0.85, w * 0.9);
  fill.addColorStop(0, paint.colors.main); fill.addColorStop(1, paint.colors.third);
  g.fillStyle = fill;
  flower(r * (0.68 + shown * 0.12), live ? 0.06 : 0.02, 7, -angle * 3);
}
matchMedia("(prefers-color-scheme: dark)").addEventListener("change", () => paint(0));

// ── Dictée ─────────────────────────────────────────────────────────────────
const dictation = { phase: "idle" };
const clock = (s) => `${Math.floor(s / 60)}:${String(Math.floor(s % 60)).padStart(2, "0")}`;
function say(text, bad = false) { $("status").textContent = text; $("status").classList.toggle("bad", bad); }
function tellBubble(level = 0) {
  const seconds = dictation.phase === "idle" ? 0 : (Date.now() - dictation.at) / 1000;
  invoke("dictation_state", { payload: { phase: dictation.phase, level, seconds, words: { ready: t("quick_dictate"), writing: t("state_writing") }, palette: settings.palette, theme: settings.theme } }).catch(() => {});
}
function phase(next) {
  dictation.phase = next;
  $("orb-icon").setAttribute("href", `icons.svg#${next === "recording" ? "stop" : "mic"}`);
  if (next === "idle") { paint(0); shown = 0; paint(0); }
  tellBubble();
}

async function start(origin) {
  Object.assign(dictation, { origin, at: Date.now(), segmentAt: Date.now(), speechAt: Date.now(), heard: false, floor: 0.004, busy: false, text: "", provider: "", model: "" });
  try { await invoke("record_start"); } catch (e) {
    say(explain(e), true);
    if (origin === "external") { page("home"); window.__TAURI__.window.getCurrentWindow().show().catch(() => {}); }
    return;
  }
  $("transcript").value = ""; $("note").textContent = ""; $("result").hidden = true;
  phase("recording");
  say(t("state_listening"));
  dictation.timer = setInterval(poll, 80);
}

async function poll() {
  const s = await invoke("record_status").catch(() => null);
  if (!s || dictation.phase !== "recording") return;
  paint(Math.min(1, s.level * 3.4));
  say(`${t("state_listening")} · ${clock(s.seconds)}`);
  tellBubble(s.level);
  if (!settings.streaming) return;
  // Le seuil suit le bruit de la pièce : un ventilateur n'est pas une voix.
  const now = Date.now();
  const threshold = Math.max(0.012, dictation.floor * 2.4);
  if (s.level > threshold) { dictation.heard = true; dictation.speechAt = now; } else dictation.floor = dictation.floor * 0.92 + s.level * 0.08;
  const length = now - dictation.segmentAt;
  if (!dictation.busy && dictation.heard && length > 900 && (now - dictation.speechAt > 600 || length > 8000)) segment();
}

async function segment() {
  dictation.busy = true;
  try {
    const snap = await invoke("record_snapshot", { overlapSecs: 0.05 });
    if (snap.wav_b64) { await write(snap.wav_b64); await invoke("record_commit", { upTo: snap.end }); }
  } catch { /* Rien n'est validé : ce passage repart avec la suite. */ } finally {
    Object.assign(dictation, { busy: false, heard: false, segmentAt: Date.now(), speechAt: Date.now() });
  }
}

async function write(wavB64) {
  const r = await invoke("transcribe", { wavB64 });
  const m = await invoke("merge", { existing: dictation.text, segment: r.text });
  Object.assign(dictation, { text: m.merged, provider: r.provider, model: r.model, latency: r.latency_ms });
  $("result").hidden = false;
  $("transcript").value = dictation.text;
  if (m.delta && dictation.origin === "external" && settings.insert_enabled) await invoke("insert_text", { text: m.delta, mode: settings.insert_mode });
}

async function stop() {
  clearInterval(dictation.timer);
  phase("transcribing");
  say(t("state_writing"));
  try {
    while (dictation.busy) await new Promise((r) => setTimeout(r, 60));
    const s = await invoke("record_stop");
    if (s.wav_b64 && s.seconds > 0.35) await write(s.wav_b64).catch((e) => { if (!dictation.text) throw e; });
    if (!dictation.text.trim()) throw "error_silence|";
    history(await invoke("history_add", { text: dictation.text.trim(), provider: dictation.provider, model: dictation.model, durationSecs: s.total_seconds }));
    say(`${dictation.provider} · ${(dictation.latency / 1000).toFixed(1)} s`);
  } catch (e) { say(explain(e), true); } finally { phase("idle"); }
}

function cancel() { clearInterval(dictation.timer); invoke("record_cancel"); phase("idle"); say(t("state_ready")); }
function toggleDictation(origin) { if (dictation.phase === "recording") stop(); else if (dictation.phase === "idle") start(origin); }

function history({ history: all }) {
  $("history").replaceChildren(...(all.length ? all.slice(0, 40).map((h) => el("div", { className: "line" },
    el("span", { className: "grow" }, el("p", { textContent: h.text }), el("small", { textContent: `${new Date(h.created_at).toLocaleString(document.documentElement.lang)} · ${h.provider}` })),
    iconButton("copy", t("copy"), () => invoke("copy_text", { text: h.text }).then(() => toast(t("copied")))),
    iconButton("trash", t("delete"), async () => history(await invoke("history_delete", { id: h.id }))),
  )) : [el("div", { className: "line soft", textContent: t("history_empty") })]));
}

// ── Moteurs ────────────────────────────────────────────────────────────────
const ENGINES = {
  groq: ["Groq Whisper", "https://console.groq.com/keys", ["whisper-large-v3-turbo", "whisper-large-v3"], true],
  gemini: ["Google Gemini", "https://aistudio.google.com/app/apikey", ["gemini-3.5-flash-lite", "gemini-3.5-transcribe", "gemini-transcribe-1", "gemini-3.8-flash", "gemini-3.5-flash"], true],
  mistral: ["Mistral Voxtral", "https://console.mistral.ai/api-keys", []],
  cloudflare: ["Cloudflare Workers AI", "https://dash.cloudflare.com/profile/api-tokens", ["@cf/openai/whisper-large-v3-turbo", "@cf/openai/whisper", "@cf/deepgram/nova-3"], true],
  deepgram: ["Deepgram Nova", "https://console.deepgram.com/", ["nova-3", "nova-2"]],
  elevenlabs: ["ElevenLabs Scribe", "https://elevenlabs.io/app/settings/api-keys", ["scribe_v2", "scribe_v1"], true],
  openai: ["OpenAI", "https://platform.openai.com/api-keys", ["gpt-4o-mini-transcribe", "gpt-4o-transcribe", "whisper-1"]],
  azure: ["Microsoft Azure Speech", "https://portal.azure.com/#create/Microsoft.CognitiveServicesSpeechServices", [], true],
  huggingface: ["Hugging Face · Whisper", "https://huggingface.co/settings/tokens", [], true],
  custom: ["", "", [], true],
  aperture: ["Aperture Science", "", [], true],
};
const usable = (id) => !settings.disabled.includes(id) && (id === "aperture" || id === "huggingface" || (id === "custom" ? settings.custom_url : settings.keys[id]));
const opened = new Set();

function drawEngines() {
  const ready = settings.order.filter(usable);
  const move = (i, by) => { const order = [...settings.order]; order.splice(i + by, 0, order.splice(i, 1)[0]); set({ order }, true); };
  $("engines").replaceChildren(head("tab_providers"), el("p", { className: "soft", textContent: t("providers_subtitle") }),
    title("relay"), el("div", { className: "card" }, choice("relay", [["relay", t("relay_relay")], ["hedge", t("relay_hedge")], ["race", t("relay_race")]]), el("p", { className: "row soft", textContent: t(`relay_${settings.relay}_hint`) })),
    ...settings.order.filter((id) => ENGINES[id]).map((id, i) => {
      const [name, url, models, free] = ENGINES[id];
      const on = !!usable(id);
      const state = [settings.disabled.includes(id) ? t("off") : on ? t("provider_ready") : t(id === "custom" ? "provider_not_set" : "provider_needs_key"), free && t("provider_free")].filter(Boolean).join(" · ");
      const box = el("details", { className: "card engine", open: opened.has(id), ontoggle: (e) => (e.target.open ? opened.add(id) : opened.delete(id)) },
        el("summary", { className: "line" }, el("span", { className: `rank${on ? " on" : ""}`, textContent: on ? ready.indexOf(id) + 1 : "–" }), label(name || t("provider_custom"), state),
          iconButton("up", t("up"), (e) => { e.preventDefault(); move(i, -1); }, i === 0), iconButton("down", t("down"), (e) => { e.preventDefault(); move(i, 1); }, i === settings.order.length - 1),
          el("input", { type: "checkbox", className: "switch", checked: !settings.disabled.includes(id), attrs: { "aria-label": name }, onclick: (e) => e.stopPropagation(), onchange: (e) => set({ disabled: e.target.checked ? settings.disabled.filter((d) => d !== id) : [...settings.disabled, id] }, true) })));
      if (["aperture", "custom", "azure", "huggingface", "groq", "gemini"].includes(id)) box.append(el("p", { className: "row soft", textContent: t(`about_${id}`) }));
      if (id === "custom") box.append(el("div", { className: "row" }, el("input", { type: "text", value: settings.custom_url, placeholder: "https://…/v1", attrs: { "aria-label": "URL" }, onchange: (e) => set({ custom_url: e.target.value.trim() }, true) })));
      if (models.length > 1) box.append(el("div", { className: "row" }, ...models.map((m) => el("button", { className: "chip", textContent: m.split("/").pop(), attrs: { "aria-pressed": (settings.models[id] || models[0]) === m }, onclick: () => set({ models: { ...settings.models, [id]: m } }, true) }))));
      if (id !== "aperture") {
        const note = el("span", { className: "soft", attrs: { role: "status" } });
        box.append(el("div", { className: "row" }, el("input", { type: "password", value: settings.keys[id] || "", placeholder: id === "cloudflare" ? "accountId|token" : id === "azure" ? "francecentral|…" : t("key_paste"), autocomplete: "off", attrs: { "aria-label": t("key_paste") }, onchange: (e) => set({ keys: { ...settings.keys, [id]: e.target.value.trim() } }, true) }),
          el("button", { className: "btn main", textContent: t("key_test"), onclick: async () => { note.className = "soft"; note.textContent = "…"; try { await invoke("test_key", { settings, engine: id }); note.textContent = t("key_works"); } catch (e) { note.className = "bad"; note.textContent = explain(e); } } }),
          url ? el("button", { className: "btn", textContent: t("key_get"), onclick: () => invoke("open_url", { url }) }) : null, note));
      }
      return box;
    }));
}

// ── Texte et réglages ──────────────────────────────────────────────────────
const tongue = (code) => { const n = new Intl.DisplayNames([code], { type: "language" }).of(code); return n[0].toUpperCase() + n.slice(1); };
const LANGUAGES = ["fr", "en", "es", "pt", "de", "it", "nl", "ru", "ar", "hi", "zh", "ja", "ko", "tr", "pl", "uk"];
const select = (key, values) => el("select", { onchange: (e) => set({ [key]: e.target.value }, key === "ui_language") }, ...values.map(([v, n]) => el("option", { value: v, textContent: n, selected: settings[key] === v })));

function drawText() {
  const word = el("input", { type: "text", placeholder: t("word_becomes"), className: "grow" });
  const add = () => { const v = word.value.trim(); if (v) set({ vocabulary: [...settings.vocabulary.filter((w) => w !== v), v] }, true); };
  word.onkeydown = (e) => { if (e.key === "Enter") add(); };
  $("text").replaceChildren(head("set_text"),
    el("div", { className: "card" }, line(t("language_spoken"), "", select("language", [["auto", t("language_auto")], ...LANGUAGES.map((l) => [l, tongue(l)])]))),
    title("instructions"), el("div", { className: "card" }, el("div", { className: "row" }, el("textarea", { rows: 4, value: settings.prompt, attrs: { "aria-label": t("instructions") }, onchange: (e) => set({ prompt: e.target.value }) }))),
    title("dictionary"), el("div", { className: "card" }, el("p", { className: "row soft", textContent: t("dictionary_why") }),
      el("div", { className: "row" }, ...settings.vocabulary.map((w) => el("button", { className: "chip", textContent: `${w} ×`, attrs: { "aria-label": `${t("delete")} ${w}` }, onclick: () => set({ vocabulary: settings.vocabulary.filter((x) => x !== w) }, true) }))),
      el("div", { className: "row" }, el("span", { className: "grow" }, word), el("button", { className: "btn main", textContent: t("add"), onclick: add }))),
    title("insert"), card(toggle("insert_enabled", "note_written"), toggle("streaming", "quick_live", "live_why")),
    el("div", { className: "card" }, choice("insert_mode", [["type", t("insert_field")], ["clipboard", t("insert_paste")]])));
}

let found = null;
async function drawSettings() {
  const mics = await invoke("mic_list").catch(() => []);
  const keys = el("button", { className: "btn", textContent: hotkey(), onclick: () => capture(keys) });
  const bar = el("progress", { max: 1, value: 0, hidden: true });
  drawSettings.bar = bar;
  const look = el("button", { className: "btn main", textContent: t(found ? "update_install" : "update_look"), onclick: async () => {
    look.disabled = true;
    try {
      if (found) { bar.hidden = false; await invoke("update_install", { found }); return; }
      found = await invoke("update_check");
      toast(found ? t("update_found", found.version) : t("update_latest"));
      draw();
    } catch (e) { toast(explain(e)); } finally { look.disabled = false; }
  } });
  $("settings").replaceChildren(head("tab_settings"),
    title("set_look"), el("div", { className: "card" },
      choice("theme", [["system", t("theme_system")], ["dark", t("theme_dark")], ["light", t("theme_light")]]),
      choice("palette", ["persimmon", "violet", "ocean", "forest", "gold", "graphite"].map((p) => [p, t(`palette_${p}`)])),
      toggle("glass", "glass"), toggle("motion", "motion"),
      line(t("app_language"), "", select("ui_language", [["", t("language_auto")], ...Object.keys(I18N).map((l) => [l, tongue(l)])]))),
    title("set_voice"), card(line(t("microphones"), t("microphones_why"), el("select", { onchange: (e) => set({ mic_device: e.target.value }) }, el("option", { value: "", textContent: t("theme_system") }), ...mics.map((m) => el("option", { value: m.name, textContent: m.name, selected: m.name === settings.mic_device }))))),
    title("bubble"), card(toggle("bubble_enabled", "bubble_visible"), line(t("quick_gesture"), "", keys, el("input", { type: "checkbox", className: "switch", checked: settings.hotkey_enabled, onchange: (e) => bind(settings.hotkey, e.target.checked) }))),
    title("set_background"), card(el("label", { className: "line" }, label(t("autostart")), el("input", { type: "checkbox", className: "switch", checked: settings.autostart, onchange: async (e) => { try { await invoke("set_autostart", { enabled: e.target.checked }); await set({ autostart: e.target.checked }); } catch (x) { toast(explain(x)); draw(); } } })), toggle("close_to_tray", "keep_alive")),
    title("set_updates"), el("div", { className: "card" }, line(`Open Flow ${info.version}`, found ? t("update_found", found.version) : "", look), bar, toggle("check_updates", "update_auto")),
    title("set_about"), card(line(t("about_ai"), t("about_ai_text")), line(t("source_code"), "github.com/joynix28/joynixscribe", el("button", { className: "btn", textContent: t("open"), onclick: () => invoke("open_url", { url: "https://github.com/joynix28/joynixscribe" }) })), el("div", { className: "row" }, el("button", { className: "btn", textContent: t("history_clear"), onclick: async () => history(await invoke("history_clear")) }), el("button", { className: "btn", textContent: t("stop"), onclick: () => invoke("quit_app") }))));
}

async function bind(spec, enabled) {
  try { await invoke("set_hotkey", { spec, enabled }); settings = await invoke("load_settings"); } catch (e) { toast(explain(e)); }
  dress(); draw();
}
/** Attend une combinaison : une touche seule ne suffit pas, elle deviendrait inutilisable ailleurs. */
function capture(button) {
  button.textContent = "…";
  const listenKey = (e) => {
    e.preventDefault(); e.stopPropagation();
    if (["Control", "Alt", "Shift", "Meta"].includes(e.key)) return;
    window.removeEventListener("keydown", listenKey, true);
    const mods = [e.ctrlKey && "Ctrl", e.altKey && "Alt", e.shiftKey && "Shift", e.metaKey && "Super"].filter(Boolean);
    const name = e.code.replace(/^Key|^Digit/, "");
    if (e.key === "Escape" || (!mods.length && !/^F\d+$/.test(name))) return draw();
    bind([...mods, name].join("+"), true);
  };
  window.addEventListener("keydown", listenKey, true);
}

// ── Pages ──────────────────────────────────────────────────────────────────
let current = "home";
function draw() { ({ engines: drawEngines, text: drawText, settings: drawSettings })[current]?.(); }
function page(name) {
  current = name;
  document.querySelectorAll("main > section").forEach((s) => { s.hidden = s.id !== name; });
  document.querySelectorAll("nav button").forEach((b) => (b.dataset.page === name ? b.setAttribute("aria-current", "page") : b.removeAttribute("aria-current")));
  draw();
}
document.querySelectorAll("nav button").forEach((b) => { b.onclick = () => page(b.dataset.page); });
$("orb").onclick = () => toggleDictation("internal");
$("copy").onclick = async () => { await invoke("copy_text", { text: $("transcript").value }); $("note").textContent = t("copied"); };
document.addEventListener("keydown", (e) => { if (e.key === "Escape" && dictation.phase === "recording") cancel(); });
listen("toggle-dictation", () => toggleDictation("external"));
listen("bubble-enabled-changed", (e) => { settings.bubble_enabled = e.payload; if (current === "settings") draw(); });
listen("update-progress", (e) => { if (drawSettings.bar) drawSettings.bar.value = e.payload; });

(async () => {
  [settings, info] = await Promise.all([invoke("load_settings"), invoke("app_info")]);
  if (!settings.onboarding_done) await set({ onboarding_done: true });
  dress();
  history(await invoke("history_list"));
  tellBubble();
  if (!Object.values(settings.keys).some(Boolean)) { opened.add("groq"); page("engines"); toast(t("no_key")); }
  if (settings.check_updates) { found = await invoke("update_check").catch(() => null); if (found) toast(t("update_found", found.version)); }
})();
