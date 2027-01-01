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
/** Dans un navigateur ou sur iPhone : ni raccourci clavier, ni pastille, ni écriture ailleurs. */
const web = () => ["web", "ios"].includes(info.os);
const homed = () => navigator.standalone === true || matchMedia("(display-mode: standalone)").matches;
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
  root.toggleAttribute("data-ambient", settings.ambient);
  if (settings.palette === "custom") root.style.setProperty("--h", settings.hue); else root.style.removeProperty("--h");
  root.style.setProperty("--round", `${settings.round}px`);
  root.style.setProperty("--scale", settings.text_scale);
  setLanguage(settings.ui_language);
  if (dictation.phase === "idle" && !$("status").classList.contains("bad")) $("status").textContent = t("state_ready");
  $("hint").textContent = settings.hotkey_enabled ? hotkey() : "";
  $("orb").setAttribute("aria-label", t("quick_dictate"));
  requestAnimationFrame(() => paint(0));
}
const hotkey = () => settings.hotkey.replace("Super", info.os === "macos" ? "⌘" : "Win").split("+").join(" + ");

// ── Le cœur : une goutte de verre où la couleur coule, et votre voix en couronne ──
const canvas = $("flower");
const LIQUID = `precision highp float;
uniform vec2 size; uniform float time, level, energy, seed; uniform vec3 a, b, k; uniform float heard[30];
float at30(float i) { for (int n = 0; n < 30; n++) if (abs(float(n) - i) < 0.5) return heard[n]; return 0.0; }
void main() {
  float unit = min(size.x, size.y) * 0.5;
  vec2 p = (gl_FragCoord.xy - size * 0.5) / unit; p.y = -p.y;
  float r = length(p), an = atan(p.y, p.x + 0.00001);
  float wave = sin(an * 3.0 + time * 1.3) + 0.6 * sin(an * 5.0 - time * 1.9) + 0.35 * sin(an * 8.0 + time * 2.7);
  float edge = 0.68 + level * 0.09 + (0.012 + energy * 0.014 + level * 0.040) * wave;
  float d = r - edge, px = 1.5 / unit, inside = smoothstep(px, -px, d);
  vec2 q = p * 1.35; float t = time * 0.55;
  q += 0.55 * vec2(sin(q.y * 1.9 + t), cos(q.x * 1.7 - t * 0.8));
  q += 0.38 * vec2(sin(q.y * 2.6 - t * 1.3 + 1.7), cos(q.x * 2.9 + t * 1.1));
  q += (0.22 + level * 0.22) * vec2(sin(q.y * 4.1 + t * 1.9), cos(q.x * 3.7 - t * 1.6));
  float f = 0.5 + 0.5 * sin(q.x * 1.6 + q.y * 1.2), g = 0.5 + 0.5 * sin(q.x * 1.1 - q.y * 2.1 + 1.2);
  vec3 c = mix(a, b, smoothstep(0.12, 0.88, f));
  c = mix(c, k, smoothstep(0.52, 1.0, g) * 0.75) + 0.10 * pow(max(1.0 - abs(f - g) * 2.4, 0.0), 3.0);
  float body = clamp(r / edge, 0.0, 1.0), z = sqrt(max(1.0 - body * body, 0.0));
  float facing = dot(normalize(vec3(p / edge, z) + 0.0001), normalize(vec3(-0.45, -0.72, 0.55)));
  c *= 0.80 + 0.30 * clamp(facing, 0.0, 1.0);
  vec2 s = (p - vec2(-0.20, -0.36)) * vec2(1.5, 2.6);
  c += 0.34 * exp(-dot(s, s) * 5.0);
  vec2 way = normalize(p + 0.0001);
  c += smoothstep(0.80, 1.0, body) * (0.34 * pow(max(dot(way, normalize(vec2(-0.5, -0.85))), 0.0), 2.0) + 0.20 * pow(max(dot(way, normalize(vec2(0.5, 0.85))), 0.0), 3.0));
  float halo = exp(-max(d, 0.0) * (9.0 - level * 4.0)) * (0.16 + energy * 0.16 + level * 0.42) * smoothstep(0.98, 0.80, r);
  // La couronne : soixante traits, chacun un instant de la voix.
  float turn = (an + 1.5708) / 6.28319, seat = fract(turn) * 60.0, n = min(floor(seat), 59.0 - floor(seat));
  float v = at30(floor(n)), side = abs(fract(seat) - 0.5) / 60.0 * 6.28319 * r, far = 0.85 + 0.012 + 0.11 * v;
  float ray = energy * smoothstep(0.011, 0.011 - px, side) * smoothstep(0.85 - px, 0.85, r) * smoothstep(far + px, far, r) * min(1.0, 0.35 + v);
  float alpha = max(max(inside, halo), ray);
  gl_FragColor = vec4(mix(mix(a, k, f), clamp(c, 0.0, 1.0), inside) * alpha, alpha);
}`;
const gl = (() => {
  const g = canvas.getContext("webgl", { premultipliedAlpha: true, antialias: false });
  if (!g) return null;
  const made = (type, text) => { const x = g.createShader(type); g.shaderSource(x, text); g.compileShader(x); return x; };
  const program = g.createProgram();
  g.attachShader(program, made(g.VERTEX_SHADER, "attribute vec2 p; void main() { gl_Position = vec4(p, 0.0, 1.0); }")); g.attachShader(program, made(g.FRAGMENT_SHADER, LIQUID));
  g.linkProgram(program);
  if (!g.getProgramParameter(program, g.LINK_STATUS)) { console.warn(g.getProgramInfoLog(program)); return null; }
  g.useProgram(program);
  g.bindBuffer(g.ARRAY_BUFFER, g.createBuffer()); g.bufferData(g.ARRAY_BUFFER, new Float32Array([-1, -1, 3, -1, -1, 3]), g.STATIC_DRAW);
  g.enableVertexAttribArray(0); g.bindAttribLocation(program, 0, "p"); g.vertexAttribPointer(g.getAttribLocation(program, "p"), 2, g.FLOAT, false, 0, 0);
  return { g, at: (n) => g.getUniformLocation(program, n) };
})();
let flow = 3, shown = 0, aim = 0, energy = 0, heard = Array(30).fill(0), running = 0;
/** Les couleurs du thème, en nombres. */
function inks() {
  const key = [settings.palette, settings.hue, settings.theme, matchMedia("(prefers-color-scheme: dark)").matches, dictation.phase === "recording"].join();
  if (inks.key === key) return inks.now;
  const dot = el("canvas", { width: 1, height: 1 }).getContext("2d", { willReadFrequently: true });
  const read = (name) => { const probe = el("i"); probe.style.color = `var(${name})`; document.body.append(probe); dot.fillStyle = getComputedStyle(probe).color; probe.remove(); dot.fillRect(0, 0, 1, 1); return [...dot.getImageData(0, 0, 1, 1).data].slice(0, 3).map((v) => v / 255); };
  const main = read("--main"), third = read("--third");
  inks.key = key;
  return inks.now = dictation.phase === "recording" ? [[0.90, 0.19, 0.29], third, main] : [main, third, main.map((v) => Math.min(1, v * 0.55 + 0.45))];
}
function frame(now) {
  const live = dictation.phase !== "idle";
  const step = Math.min(0.08, (now - (frame.last || now)) / 1000); frame.last = now;
  flow += step * (live ? 1.5 : 0.45);
  shown += (aim - shown) * Math.min(1, step * 14); energy += ((live ? 1 : 0) - energy) * Math.min(1, step * 7);
  draws();
  // Au repos la goutte bouge lentement, et s'arrête dès qu'on ne la voit plus.
  running = settings.motion && !document.hidden && current === "home" ? (live ? requestAnimationFrame(frame) : setTimeout(() => requestAnimationFrame(frame), 24)) : 0;
}
function draws() {
  const [a, b, k] = inks();
  if (gl) {
    const { g, at } = gl;
    g.viewport(0, 0, canvas.width, canvas.height); g.clearColor(0, 0, 0, 0); g.clear(g.COLOR_BUFFER_BIT);
    g.uniform2f(at("size"), canvas.width, canvas.height); g.uniform1f(at("time"), flow); g.uniform1f(at("level"), shown); g.uniform1f(at("energy"), energy);
    g.uniform3fv(at("a"), a); g.uniform3fv(at("b"), b); g.uniform3fv(at("k"), k); g.uniform1fv(at("heard"), heard);
    g.drawArrays(g.TRIANGLES, 0, 3);
    return;
  }
  // Sans carte graphique : la même goutte, en aplat.
  const g = canvas.getContext("2d"), w = canvas.width, r = w / 2, css = (c) => `rgb(${c.map((v) => v * 255).join()})`;
  g.clearRect(0, 0, w, w);
  const fill = g.createLinearGradient(w * 0.2, w * 0.15, w * 0.85, w * 0.9); fill.addColorStop(0, css(a)); fill.addColorStop(1, css(b)); g.fillStyle = fill;
  g.beginPath();
  for (let d = 0; d <= 360; d += 2) { const x = d * Math.PI / 180, q = r * (0.68 + shown * 0.1) * (1 + 0.03 * Math.sin(3 * x + flow)); g.lineTo(r + q * Math.cos(x), r + q * Math.sin(x)); }
  g.closePath(); g.fill();
}
function paint(level) {
  aim = level;
  if (dictation.phase === "recording") { heard.unshift(level); heard.length = 30; } else heard.fill(0);
  if (!running) { frame.last = 0; if (settings.motion) running = requestAnimationFrame(frame); else { shown = level; draws(); } }
}
document.addEventListener("visibilitychange", () => { running = 0; if (!document.hidden) paint(aim); });
matchMedia("(prefers-color-scheme: dark)").addEventListener("change", () => paint(0));

// ── Dictée ─────────────────────────────────────────────────────────────────
const dictation = { phase: "idle" };
const clock = (s) => `${Math.floor(s / 60)}:${String(Math.floor(s % 60)).padStart(2, "0")}`;
function say(text, bad = false) { $("status").textContent = text; $("status").classList.toggle("bad", bad); }
function tellBubble(level = 0) {
  const seconds = dictation.phase === "idle" ? 0 : (Date.now() - dictation.at) / 1000;
  invoke("dictation_state", { payload: { phase: dictation.phase, level, seconds, words: { ready: t("quick_dictate"), writing: t("state_writing") }, palette: settings.palette, hue: settings.hue, theme: settings.theme } }).catch(() => {});
}
function phase(next) {
  dictation.phase = next;
  $("orb-icon").setAttribute("href", `icons.svg#${next === "recording" ? "stop" : "mic"}`);
  if (next === "idle") { paint(0); shown = 0; paint(0); }
  tellBubble();
}

async function start(origin) {
  // Une dictée demandée de l'extérieur passe avant le guide.
  if (web()) document.querySelector("dialog.guide")?.close();
  Object.assign(dictation, { origin, at: Date.now(), segmentAt: Date.now(), speechAt: Date.now(), heard: false, voiceAt: 0, floor: 0.004, busy: false, text: "", provider: "", model: "" });
  try { await invoke("record_start"); } catch (e) {
    say(explain(e), true);
    if (origin === "external") { page("home"); window.__TAURI__.window.getCurrentWindow().show().catch(() => {}); }
    return;
  }
  $("transcript").value = ""; $("note").textContent = ""; $("result").hidden = true;
  // La voix du navigateur écoute en même temps : gratuite, et le texte s'affiche au fil de la parole.
  const mine = settings.language !== "auto" ? settings.language : settings.languages[0] || (navigator.language || "en").slice(0, 2);
  dictation.voice = usable("browser") && await invoke("voice_start", { language: TAGS[mine] || mine }).catch(() => false);
  phase("recording");
  say(t("state_listening"));
  dictation.timer = setInterval(poll, 80);
}

async function poll() {
  const s = await invoke("record_status").catch(() => null);
  if (!s || dictation.phase !== "recording") return;
  paint(Math.min(1, s.level * 3.4));
  const said = dictation.voice ? await invoke("voice_partial").catch(() => "") : "";
  if (dictation.phase !== "recording") return;
  if (said) { $("result").hidden = false; $("transcript").value = said; }
  say(`${t("state_listening")} · ${clock(s.seconds)}`);
  tellBubble(s.level);
  // Le seuil suit le bruit de la pièce : un ventilateur n'est pas une voix.
  const now = Date.now();
  const threshold = Math.max(0.012, dictation.floor * 2.4);
  if (s.level > threshold) { dictation.heard = true; dictation.speechAt = now; } else dictation.floor = dictation.floor * 0.92 + s.level * 0.08;
  if (s.level > threshold) dictation.voiceAt = now;
  // La phrase est finie : on arrête, mais jamais avant le premier mot.
  if (settings.auto_stop && dictation.voiceAt && now - dictation.voiceAt > settings.auto_stop * 1000) return stop();
  // Un style, une correction ou une traduction ont besoin de la phrase entière.
  if (!settings.streaming || shaped() || dictation.voice) return;
  const length = now - dictation.segmentAt;
  if (!dictation.busy && dictation.heard && length > 900 && (now - dictation.speechAt > 600 || length > 8000)) segment();
}

const shaped = () => settings.style !== "clean" || settings.correct || !!settings.translate_to;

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
  if (dictation.voice) invoke("voice_stop");
  try {
    while (dictation.busy) await new Promise((r) => setTimeout(r, 60));
    const s = await invoke("record_stop");
    if (s.wav_b64 && s.seconds > 0.35) await write(s.wav_b64).catch((e) => { if (!dictation.text) throw e; });
    if (!dictation.text.trim()) throw "error_silence|";
    history(await invoke("history_add", { text: dictation.text.trim(), provider: dictation.provider, model: dictation.model, durationSecs: s.total_seconds, latencyMs: dictation.latency }));
    if (settings.always_copy) invoke("copy_text", { text: dictation.text.trim() }).catch(() => {});
    say(`${dictation.provider} · ${(dictation.latency / 1000).toFixed(1)} s`);
  } catch (e) { say(explain(e), true); } finally { phase("idle"); }
}

function cancel() { clearInterval(dictation.timer); invoke("record_cancel"); if (dictation.voice) invoke("voice_stop"); phase("idle"); say(t("state_ready")); }
function toggleDictation(origin) { if (dictation.phase === "recording") stop(); else if (dictation.phase === "idle") start(origin); }

let past = [];
const entry = (h) => el("div", { className: "line" },
  el("span", { className: "grow" }, el("p", { textContent: h.text }), el("small", { textContent: `${new Date(h.created_at).toLocaleString(document.documentElement.lang)} · ${h.provider}${h.latency_ms ? ` · ${(h.latency_ms / 1000).toFixed(1)} s` : ""}` })),
  iconButton("copy", t("copy"), () => invoke("copy_text", { text: h.text }).then(() => toast(t("copied")))),
  iconButton("trash", t("delete"), async () => history(await invoke("history_delete", { id: h.id }))),
);
const nothing = () => el("div", { className: "line soft", textContent: t("history_empty") });
function history({ history: all }) {
  past = all;
  $("recent").replaceChildren(...(all.length ? all.slice(0, 5).map(entry) : [nothing()]));
  if (all.length > 5) $("recent").append(el("div", { className: "row" }, el("button", { className: "btn", textContent: t("history_all", all.length), onclick: () => page("history") })));
  if (current === "history") draw();
}

// ── Historique et chiffres ─────────────────────────────────────────────────
let query = "";
const count = (text) => text.split(/\s+/).filter(Boolean).length;
function drawHistory() {
  const total = past.reduce((n, h) => n + count(h.text), 0);
  const day = (ms) => new Date(ms).toDateString();
  const week = [...Array(7)].map((_, i) => new Date(Date.now() - (6 - i) * 864e5));
  const counts = week.map((d) => past.filter((h) => day(h.created_at) === d.toDateString()).reduce((n, h) => n + count(h.text), 0));
  const top = Math.max(1, ...counts);
  const list = el("div", { className: "card list" });
  const fill = () => { const found = past.filter((h) => h.text.toLowerCase().includes(query.trim().toLowerCase())); list.replaceChildren(...(found.length ? found.map(entry) : [nothing()])); };
  fill();
  $("history").replaceChildren(head("widget_history"),
    // Taper prend environ 40 mots par minute, parler 130.
    el("div", { className: "figures" }, ...[[total, "stat_words"], [`${Math.floor(total / 40 - total / 130)} min`, "stat_saved"]].map(([n, k]) => el("div", { className: "card figure" }, el("b", { textContent: n }), el("small", { textContent: t(k) })))),
    title("stat_week"), el("div", { className: "card bars", attrs: { role: "img", "aria-label": counts.join(", ") } }, ...week.map((d, i) => { const bar = el("i"); bar.style.height = `${4 + 96 * counts[i] / top}px`; return el("span", {}, el("small", { textContent: counts[i] || "" }), bar, el("small", { textContent: d.toLocaleDateString(document.documentElement.lang, { weekday: "narrow" }) })); })),
    title("stat_engines"), el("div", { className: "card list" }, ...(Object.keys(speeds()).length ? Object.entries(speeds()).sort((a, b) => a[1] - b[1]).map(([name, ms]) => line(name, t("stat_engine", past.filter((h) => h.provider === name).length), el("b", { className: "accent", textContent: `${(ms / 1000).toFixed(1)} s` }))) : [nothing()])),
    title("search"), el("input", { type: "text", value: query, placeholder: t("search"), attrs: { "aria-label": t("search") }, oninput: (e) => { query = e.target.value; fill(); } }), list,
    el("div", { className: "row" }, el("button", { className: "btn", textContent: t("history_clear"), onclick: async () => history(await invoke("history_clear")) })));
}
/** Temps moyen de chaque moteur sur ses douze dernières dictées. */
function speeds() {
  const by = {};
  for (const h of past) if (h.latency_ms) (by[h.provider] ??= []).push(h.latency_ms);
  return Object.fromEntries(Object.entries(by).map(([k, v]) => [k, v.slice(0, 12).reduce((a, b) => a + b, 0) / Math.min(12, v.length)]));
}

// ── Un fichier son ou vidéo devient du texte ───────────────────────────────
async function readFile(file) {
  if (dictation.phase !== "idle") return;
  dictation.at = Date.now(); Object.assign(dictation, { origin: "internal", text: "" });
  page("home"); phase("transcribing"); say(t("state_writing")); $("transcript").value = "";
  try {
    const sound = await new AudioContext().decodeAudioData(await file.arrayBuffer()).catch(() => { throw "share_unreadable|"; });
    // Une minute à la fois, à 16 kHz et sur une voie : tous les moteurs l'acceptent.
    for (let at = 0; at < sound.duration; at += 55) {
      const seconds = Math.min(55, sound.duration - at);
      if (seconds < 0.4) break;
      const room = new OfflineAudioContext(1, Math.ceil(seconds * 16000), 16000);
      const source = room.createBufferSource(); source.buffer = sound; source.connect(room.destination); source.start(0, at, seconds);
      const r = await invoke("transcribe", { wavB64: wav((await room.startRendering()).getChannelData(0)) });
      Object.assign(dictation, { text: `${dictation.text} ${r.text}`.trim(), provider: r.provider, model: r.model, latency: r.latency_ms });
      $("result").hidden = false; $("transcript").value = dictation.text;
    }
    if (!dictation.text) throw "error_silence|";
    history(await invoke("history_add", { text: dictation.text, provider: dictation.provider, model: dictation.model, durationSecs: sound.duration, latencyMs: dictation.latency }));
    say(`${dictation.provider} · ${file.name}`);
  } catch (e) { say(explain(e), true); } finally { phase("idle"); }
}
function wav(samples) {
  const out = new DataView(new ArrayBuffer(44 + samples.length * 2));
  const text = (at, s) => [...s].forEach((c, i) => out.setUint8(at + i, c.charCodeAt(0)));
  text(0, "RIFF"); out.setUint32(4, 36 + samples.length * 2, true); text(8, "WAVEfmt "); out.setUint32(16, 16, true); out.setUint16(20, 1, true); out.setUint16(22, 1, true);
  out.setUint32(24, 16000, true); out.setUint32(28, 32000, true); out.setUint16(32, 2, true); out.setUint16(34, 16, true); text(36, "data"); out.setUint32(40, samples.length * 2, true);
  samples.forEach((v, i) => out.setInt16(44 + i * 2, Math.max(-1, Math.min(1, v)) * 32767, true));
  const bytes = new Uint8Array(out.buffer);
  let s = "";
  for (let i = 0; i < bytes.length; i += 32768) s += String.fromCharCode(...bytes.subarray(i, i + 32768));
  return btoa(s);
}

// ── Moteurs ────────────────────────────────────────────────────────────────
// nom, page de la clé, modèles, prix (free : pour toujours, credit : au départ), début des clés, exemple
const ENGINES = {
  groq: ["Groq Whisper", "https://console.groq.com/keys", ["whisper-large-v3-turbo", "whisper-large-v3"], "free", "gsk_"],
  gemini: ["Google Gemini", "https://aistudio.google.com/app/apikey", ["gemini-3.5-flash-lite", "gemini-3.5-transcribe", "gemini-transcribe-1", "gemini-3.8-flash", "gemini-3.5-flash"], "free", "AIza"],
  mistral: ["Mistral Voxtral", "https://console.mistral.ai/api-keys", ["voxtral-mini-latest"], "paid"],
  cloudflare: ["Cloudflare Workers AI", "https://dash.cloudflare.com/profile/api-tokens", ["@cf/openai/whisper-large-v3-turbo", "@cf/openai/whisper", "@cf/deepgram/nova-3"], "free", "", "accountId|token"],
  azure: ["Microsoft Azure Speech", "https://portal.azure.com/#create/Microsoft.CognitiveServicesSpeechServices", [], "free", "", "francecentral|…"],
  deepgram: ["Deepgram Nova", "https://console.deepgram.com/", ["nova-3", "nova-2"], "credit"],
  elevenlabs: ["ElevenLabs Scribe", "https://elevenlabs.io/app/settings/api-keys", ["scribe_v2", "scribe_v1"], "free", "sk_"],
  openai: ["OpenAI", "https://platform.openai.com/api-keys", ["gpt-4o-mini-transcribe", "gpt-4o-transcribe", "whisper-1"], "paid", "sk-"],
  speechmatics: ["Speechmatics", "https://portal.speechmatics.com/settings/api-keys", ["enhanced", "standard"], "free"],
  gladia: ["Gladia Solaria", "https://app.gladia.io/apikeys", [], "free"],
  assemblyai: ["AssemblyAI Universal", "https://www.assemblyai.com/app/api-keys", [], "credit"],
  huggingface: ["Hugging Face · Whisper", "https://huggingface.co/settings/tokens", [], "no_key", "hf_"],
  browser: ["Google · Microsoft", "", [], "no_key"],
  cohere: ["Cohere Transcribe", "", [], "no_key"],
  qwen: ["Qwen3 ASR", "", [], "no_key"],
  custom: ["", "", [], "no_key"],
  aperture: ["Aperture Science", "", [], "no_key"],
};
const ABOUT = { groq: "about_groq", gemini: "about_gemini", azure: "about_azure", cloudflare: "about_cloudflare", speechmatics: "about_slow", gladia: "about_slow", assemblyai: "about_slow", huggingface: "about_huggingface", browser: "about_browser", cohere: "about_cohere", qwen: "about_qwen", custom: "about_custom", aperture: "about_aperture" };
const TAGS = { fr: "fr-FR", en: "en-US", es: "es-ES", pt: "pt-PT", de: "de-DE", it: "it-IT", nl: "nl-NL", ru: "ru-RU", ar: "ar-EG", hi: "hi-IN", zh: "zh-CN", ja: "ja-JP", ko: "ko-KR", tr: "tr-TR", pl: "pl-PL", uk: "uk-UA" };
const MAX_KEYS = 9;
/** Les clés d'un moteur : une par ligne dans les réglages. */
const keysOf = (id) => (settings.keys[id] || "").split("\n").map((k) => k.trim()).filter(Boolean);
const nameOf = (id) => id === "browser" && web() && voice.browsers[0]?.voice || ENGINES[id][0] || t("provider_custom");
const short = (id) => nameOf(id).split(/ (?:·|Whisper|Voxtral|Workers|Speech|Nova|Scribe|Solaria|Universal|Transcribe|ASR)/)[0].replace(/^(Google|Microsoft) /, "");
let voice = { browsers: [], open: false, ready: false };
const FREE = ["aperture", "huggingface", "cohere", "qwen"];
const usable = (id) => !settings.disabled.includes(id) && (FREE.includes(id) || (id === "browser" ? settings.voice_on && voice.ready : false) || (id === "custom" ? settings.custom_url : settings.keys[id]));
const opened = new Set();
const probes = {};   // moteur → { key, ok, note }
const live = {};     // moteur → modèles demandés au service

async function probe(id, key) {
  probes[key] = { note: "…" };
  try { await invoke("test_key", { settings: { ...settings, keys: { ...settings.keys, [id]: key } }, engine: id }); probes[key] = { ok: true, note: t("key_works") }; } catch (e) { probes[key] = { bad: true, note: explain(e) }; }
  redrawKeys(); if (current === "engines") draw();
}
/** Range chaque clé chez le bon moteur, d'après son début, et la vérifie. Une par ligne, autant qu'on veut. */
async function takeKey(id, raw) {
  const all = raw.split(/[\s,;]+/).filter(Boolean);
  if (!all.length) return toast(t("key_empty"));
  const keys = { ...settings.keys }; let disabled = settings.disabled, moved = null; const fresh = [];
  for (let key of all) {
    if (key.length < 8) { toast(t("key_short")); continue; }
    const home = Object.keys(ENGINES).filter((e) => ENGINES[e][4] && key.startsWith(ENGINES[e][4])).sort((a, b) => ENGINES[b][4].length - ENGINES[a][4].length)[0] || id;
    if (home === "azure" && !key.includes("|")) key = `francecentral|${key}`;
    if (home === "cloudflare" && !key.includes("|")) { toast(t("key_cloudflare")); continue; }
    const had = (keys[home] || "").split("\n").filter(Boolean);
    if (had.includes(key)) { toast(t("key_known")); continue; }
    if (had.length >= MAX_KEYS) { toast(t("key_many")); continue; }
    keys[home] = [...had, key].join("\n"); disabled = disabled.filter((d) => d !== home); fresh.push([home, key]); delete live[home];
    if (home !== id) moved = home;
  }
  if (!fresh.length) return;
  adding.delete(id);
  await set({ keys, disabled });
  toast(moved ? t("key_moved", short(moved)) : t("key_added"));
  draw(); fresh.forEach(([home, key]) => probe(home, key));
}
const adding = new Set();
const masked = (k) => `${k.slice(0, 4)}…${k.slice(-4)}`;
/** Les clés d'un moteur : un point par place, l'état de chacune, et la place pour d'autres. */
function keyRing(id) {
  const mine = keysOf(id);
  mine.forEach((k) => { if (!probes[k]) probe(id, k); });
  const drop = (k) => { const keys = { ...settings.keys, [id]: mine.filter((x) => x !== k).join("\n") }; if (!keys[id]) delete keys[id]; set({ keys }, true); };
  return el("div", {},
    el("div", { className: "row ring" }, ...[...Array(MAX_KEYS)].map((_, i) => el("i", { className: !mine[i] ? "" : probes[mine[i]]?.bad ? "bad" : "on" })), el("span", { className: "grow soft", textContent: t("keys_slots", mine.length, MAX_KEYS) }),
      mine.length > 1 ? el("button", { className: "btn", textContent: t("keys_test_all"), onclick: () => mine.forEach((k) => probe(id, k)) }) : null),
    el("p", { className: "row soft", textContent: t("keys_how") }),
    ...mine.map((k) => line(masked(k), probes[k]?.note || "…", iconButton("trash", t("delete"), () => drop(k)))),
    !mine.length || adding.has(id) ? addKey(id) : mine.length < MAX_KEYS ? el("div", { className: "row" }, el("button", { className: "btn", textContent: `+ ${t("key_more")}`, onclick: () => { adding.add(id); draw(); } })) : null);
}
/** La voix de Google ou de Microsoft : Open Flow ouvre sa page dans Chrome ou Edge, et le micro s'autorise une fois. */
const VOICE_WORDS = ["voice_no", "voice_no_text", "voice_ready", "voice_keep", "voice_allow", "voice_allow_text"];
const openVoice = () => invoke("voice_open", { words: Object.fromEntries(VOICE_WORDS.map((k) => [k, t(k)])) });
async function watchVoice() {
  const was = JSON.stringify([voice.open, voice.ready, voice.browsers.length]);
  voice = await invoke("voice_state").catch(() => voice);
  if (was !== JSON.stringify([voice.open, voice.ready, voice.browsers.length])) { if (current === "engines") draw(); guide.show?.(); }
}
async function wantVoice(on, browser) {
  await set({ voice_on: on, voice_browser: browser || settings.voice_browser, disabled: settings.disabled.filter((d) => d !== "browser") });
  await invoke("voice_close");
  if (on) try { await openVoice(); } catch (e) { toast(explain(e)); await set({ voice_on: false }); }
  setTimeout(watchVoice, 300); draw();
}
function voiceBox() {
  if (web()) return el("p", { className: `row ${voice.ready ? "accent" : "soft"}`, textContent: t(voice.ready ? "voice_web" : "voice_web_no") });
  if (!voice.browsers.length) return el("p", { className: "row soft", textContent: t("voice_none") });
  const used = voice.browsers.find((b) => b.id === settings.voice_browser) || voice.browsers[0];
  return el("div", {}, el("div", { className: "row" }, ...voice.browsers.map((b) => el("button", { className: "chip", textContent: b.id === "chrome" ? "Chrome · Google" : "Edge · Microsoft", attrs: { "aria-pressed": !!settings.voice_on && b.id === used.id }, onclick: () => wantVoice(true, b.id) }))),
    el("p", { className: `row ${voice.ready ? "accent" : "soft"}`, textContent: t(!settings.voice_on ? "voice_off" : voice.ready ? "voice_on" : voice.open ? "voice_allow_text" : "voice_opening") }),
    settings.voice_on ? el("div", { className: "row" }, voice.open ? null : el("button", { className: "btn main", textContent: t("open"), onclick: () => openVoice().catch((e) => toast(explain(e))) }), el("button", { className: "btn", textContent: t("stop"), onclick: () => wantVoice(false) })) : null);
}
/** Obtenir, copier, coller : trois gestes, dans l'ordre où on les fait. */
function addKey(id) {
  const [, url, , , , hint] = ENGINES[id];
  const step = (n, text) => el("div", { className: "step" }, el("span", { className: "rank on", textContent: n }), el("span", { className: "grow", textContent: text }));
  const typed = el("input", { type: "password", placeholder: hint || t("key_paste"), autocomplete: "off", attrs: { "aria-label": t("key_paste") }, onkeydown: (e) => { if (e.key === "Enter") takeKey(id, typed.value); } });
  return el("div", { className: "steps" },
    url ? step(1, t("key_step1", short(id))) : null, url ? el("button", { className: "btn", onclick: () => invoke("open_url", { url }) }, icon("open"), t("key_get")) : null,
    url ? step(2, id === "cloudflare" ? t("key_cloudflare") : t("key_step2", hint || (ENGINES[id][4] ? `${ENGINES[id][4]}…` : "…"))) : null,
    el("button", { className: "btn main", onclick: async () => takeKey(id, await invoke("paste_text")) }, icon("copy"), t("key_paste_now")), typed);
}
/** Les clés déjà là, avec leur état : la première chose à voir. */
function myKeys() {
  const mine = Object.keys(ENGINES).flatMap((id) => keysOf(id).map((k) => [id, k]));
  const box = el("div", { className: "keys" });
  if (!mine.length) return box;
  box.append(el("h2", { textContent: t("key_mine", mine.length) }), card(...mine.map(([id, k]) => {
    if (!probes[k]) probe(id, k);
    const p = probes[k];
    return el("div", { className: "line" }, el("span", { className: `rank${p?.ok ? " on" : p?.bad ? " no" : ""}`, textContent: p?.ok ? "✓" : p?.bad ? "!" : "…" }), label(short(id), `${masked(k)} · ${p?.note || "…"}`));
  })));
  return box;
}
function redrawKeys() { document.querySelectorAll(".keys").forEach((b) => b.replaceWith(myKeys())); }

function drawEngines() {
  const ready = settings.order.filter(usable);
  const fast = speeds();
  const speed = (id) => Object.entries(fast).find(([name]) => name === (id === "browser" ? "Google" : short(id)))?.[1];
  const list = el("div", { className: "ranked" }, ...settings.order.filter((id) => ENGINES[id]).map((id) => {
    const [, , models, price] = ENGINES[id];
    const on = !!usable(id), name = nameOf(id);
    const state = [settings.disabled.includes(id) ? t("off") : on ? t("provider_ready") : t(id === "custom" || id === "browser" ? "provider_not_set" : "provider_needs_key"), t(price === "no_key" ? "provider_no_key" : price === "credit" ? "provider_credit" : price === "paid" ? "provider_paid" : "provider_free")].join(" · ");
    const offered = [...new Set([...models, ...(live[id] || [])])];
    const model = settings.models[id] || models[0];
    const detail = [offered.length > 1 && model?.split("/").pop(), speed(id) && `${(speed(id) / 1000).toFixed(1)} s`].filter(Boolean).join(" · ");
    const grip = el("span", { className: "grip", tabIndex: 0, title: t("order_handle"), attrs: { role: "button", "aria-label": `${t("order_handle")}, ${name}` } }, icon("grip"));
    const text = label(name, state);
    if (detail) text.append(el("small", { className: "accent", textContent: detail }));
    const box = el("details", { className: "card engine", open: opened.has(id), ontoggle: (e) => {
      if (!e.target.open) return opened.delete(id);
      opened.add(id);
      // La liste du jour, demandée au service quand on ouvre sa fiche.
      if (!live[id] && settings.keys[id] && ["groq", "gemini", "mistral", "openai"].includes(id)) { live[id] = []; invoke("list_models", { engine: id }).then((m) => { live[id] = m || []; if (live[id].length && current === "engines") draw(); }); }
    } },
      el("summary", { className: "line" }, el("span", { className: `rank${on ? " on" : ""}`, textContent: on ? ready.indexOf(id) + 1 : "–" }), text,
        el("input", { type: "checkbox", className: "switch", checked: !settings.disabled.includes(id), attrs: { "aria-label": name }, onclick: (e) => e.stopPropagation(), onchange: (e) => set({ disabled: e.target.checked ? settings.disabled.filter((d) => d !== id) : [...settings.disabled, id] }, true) }), grip));
    box.dataset.id = id;
    if (ABOUT[id]) box.append(el("p", { className: "row soft", textContent: t(id === "browser" && web() ? "voice_web_about" : ABOUT[id]) }));
    if (id === "custom") box.append(el("div", { className: "row" }, el("input", { type: "text", value: settings.custom_url, placeholder: "https://…/v1", attrs: { "aria-label": "URL" }, onchange: (e) => set({ custom_url: e.target.value.trim() }, true) })));
    if (offered.length > 1) box.append(el("p", { className: "row soft", textContent: live[id]?.length ? t("models_live") : t("model") }), el("div", { className: "row" }, ...offered.map((m) => el("button", { className: "chip", textContent: m.split("/").pop(), attrs: { "aria-pressed": model === m }, onclick: () => set({ models: { ...settings.models, [id]: m } }, true) }))));
    if (id === "browser") box.append(voiceBox());
    else if (!["aperture", "cohere", "qwen"].includes(id)) box.append(keyRing(id));
    sortable(grip, box);
    return box;
  }));
  $("engines").replaceChildren(head("tab_providers"), el("p", { className: "soft lead", textContent: t("providers_subtitle") }), myKeys(),
    title("relay"), el("div", { className: "card" }, choice("relay", [["relay", t("relay_relay")], ["hedge", t("relay_hedge")], ["race", t("relay_race")]]), el("p", { className: "row soft", textContent: t(`relay_${settings.relay}_hint`) })),
    title("order_title"), el("p", { className: "soft lead", textContent: t("order_how") }),
    Object.keys(fast).length > 1 ? el("button", { className: "btn", textContent: t("order_speed"), onclick: () => set({ order: [...settings.order].sort((a, b) => (speed(a) ?? 1e9) - (speed(b) ?? 1e9)) }, true) }) : "",
    list);
}

/** Tirer une ligne pour la ranger : elle suit la souris, les autres glissent. Flèches haut et bas au clavier. */
function sortable(grip, row) {
  const save = () => set({ order: [...row.parentElement.children].map((c) => c.dataset.id) }, true);
  grip.onclick = (e) => { e.preventDefault(); e.stopPropagation(); };
  grip.onkeydown = (e) => {
    const other = e.key === "ArrowUp" ? row.previousElementSibling : e.key === "ArrowDown" ? row.nextElementSibling : null;
    if (!other) return;
    e.preventDefault();
    if (e.key === "ArrowUp") other.before(row); else other.after(row);
    const id = row.dataset.id;
    save().then(() => document.querySelector(`[data-id="${id}"] .grip`)?.focus());
  };
  grip.onpointerdown = (e) => {
    if (e.button) return;
    e.preventDefault(); grip.setPointerCapture(e.pointerId);
    let from = e.clientY, y = e.clientY;
    const scroller = document.querySelector("main");
    row.open = false; row.classList.add("held");
    const place = () => { row.style.transform = `translateY(${y - from}px) scale(1.02)`; };
    const step = () => {
      const me = row.getBoundingClientRect(), middle = me.top + me.height / 2;
      for (const other of row.parentElement.children) {
        if (other === row) continue;
        const o = other.getBoundingClientRect(), after = other.compareDocumentPosition(row) & Node.DOCUMENT_POSITION_PRECEDING;
        if (after ? middle > o.top + o.height / 2 : middle < o.top + o.height / 2) {
          const before = row.offsetTop, was = o.top;
          if (after) other.after(row); else other.before(row);
          from += row.offsetTop - before; place();
          other.animate?.([{ transform: `translateY(${was - other.getBoundingClientRect().top}px)` }, { transform: "none" }], { duration: settings.motion ? 260 : 0, easing: "cubic-bezier(.2,1.3,.4,1)" });
          break;
        }
      }
    };
    const edge = setInterval(() => { const by = y < 90 ? -9 : y > innerHeight - 70 ? 9 : 0; if (by) { const was = scroller.scrollTop; scroller.scrollTop += by; from -= scroller.scrollTop - was; place(); step(); } }, 16);
    grip.onpointermove = (m) => { y = m.clientY; place(); step(); };
    grip.onpointerup = grip.onpointercancel = () => { clearInterval(edge); grip.onpointermove = grip.onpointerup = grip.onpointercancel = null; row.classList.remove("held"); row.style.transform = ""; save(); };
  };
}

// ── Texte et réglages ──────────────────────────────────────────────────────
const tongue = (code) => { const n = new Intl.DisplayNames([code], { type: "language" }).of(code); return n[0].toUpperCase() + n.slice(1); };
const LANGUAGES = ["fr", "en", "es", "pt", "de", "it", "nl", "ru", "ar", "hi", "zh", "ja", "ko", "tr", "pl", "uk"];
const select = (key, values) => el("select", { onchange: (e) => set({ [key]: e.target.value }, key === "ui_language") }, ...values.map(([v, n]) => el("option", { value: v, textContent: n, selected: settings[key] === v })));

const range = (key, name, min, max, step, show) => {
  const out = el("b", { className: "accent", textContent: show(settings[key]) });
  return el("label", { className: "line" }, el("b", { className: "grow", textContent: t(name) }), out, el("input", { type: "range", min, max, step, value: settings[key], oninput: (e) => { out.textContent = show(+e.target.value); settings[key] = +e.target.value; dress(); }, onchange: (e) => set({ [key]: +e.target.value }) }));
};

const STYLES = ["clean", "email", "notes", "message", "code"];
const styleName = (id) => settings.styles.find((x) => x.id === id)?.name || t(`style_${id}`);
function drawText() {
  const word = el("input", { type: "text", placeholder: t("word_becomes"), className: "grow" });
  const add = () => { const v = word.value.trim(); if (v) set({ vocabulary: [...settings.vocabulary.filter((w) => w !== v), v] }, true); };
  word.onkeydown = (e) => { if (e.key === "Enter") add(); };
  const own = settings.styles.filter((x) => !STYLES.includes(x.id));
  const styles = [...STYLES.map((id) => [id, styleName(id), t(`style_${id}_text`)]), ...own.map((x) => [x.id, x.name, x.text.slice(0, 80)])];
  const mine = settings.languages.length ? settings.languages : settings.language === "auto" ? [] : [settings.language];
  const speak = (l) => set({ languages: l, language: l.length === 1 ? l[0] : "auto" }, true);
  const draft = el("textarea", { rows: 3, placeholder: t("share_rewrite"), attrs: { "aria-label": t("share_rewrite") } });
  const redo = el("button", { className: "btn main", textContent: t("share_rewrite"), onclick: async () => { if (!draft.value.trim()) return; redo.disabled = true; try { draft.value = await invoke("rewrite", { text: draft.value, style: settings.style }); } catch (e) { toast(explain(e)); } finally { redo.disabled = false; } } });
  $("text").replaceChildren(head("tab_styles"), el("p", { className: "soft lead", textContent: t("styles_subtitle") }),
    card(...styles.map(([id, name, about]) => el("div", { className: "line pick", attrs: { "aria-current": settings.style === id }, onclick: () => set({ style: id }, true) },
      el("button", { className: `rank${settings.style === id ? " on" : ""}`, textContent: settings.style === id ? "✓" : "", attrs: { "aria-pressed": settings.style === id, "aria-label": name } }), label(name, about),
      iconButton("edit", t("edit"), (e) => { e.stopPropagation(); editStyle(id, name); }),
      STYLES.includes(id) ? null : iconButton("trash", t("delete"), (e) => { e.stopPropagation(); set({ styles: settings.styles.filter((x) => x.id !== id), style: settings.style === id ? "clean" : settings.style }, true); })))),
    el("button", { className: "btn wide", textContent: `+ ${t("style_new")}`, onclick: () => editStyle(`own-${Date.now()}`, "") }),
    title("set_languages"), el("div", { className: "card" }, el("p", { className: "row soft", textContent: t("languages_why") }),
      el("div", { className: "row" }, el("button", { className: "chip", textContent: t("languages_all"), attrs: { "aria-pressed": !mine.length }, onclick: () => speak([]) }), ...LANGUAGES.map((l) => el("button", { className: "chip", textContent: tongue(l), attrs: { "aria-pressed": mine.includes(l) }, onclick: () => speak(mine.includes(l) ? mine.filter((x) => x !== l) : [...mine, l]) })))),
    card(toggle("mixed", "mixed", "mixed_why"), toggle("correct", "correct", "correct_why"), line(t("translate"), t("translate_why"), select("translate_to", [["", t("translate_none")], ...LANGUAGES.map((l) => [l, tongue(l)])]))),
    title("dictionary"), el("div", { className: "card" }, el("p", { className: "row soft", textContent: t("dictionary_why") }),
      el("div", { className: "row" }, ...settings.vocabulary.map((w) => el("button", { className: "chip", textContent: `${w} ×`, attrs: { "aria-label": `${t("delete")} ${w}` }, onclick: () => set({ vocabulary: settings.vocabulary.filter((x) => x !== w) }, true) }))),
      el("div", { className: "row" }, el("span", { className: "grow" }, word), el("button", { className: "btn main", textContent: t("add"), onclick: add }))),
    title("share_rewrite"), el("div", { className: "card" }, el("div", { className: "row" }, draft), el("div", { className: "row" }, redo, el("span", { className: "soft", textContent: styleName(settings.style) }))));
}
/** Le texte d'origine des styles vit dans Rust : un champ vide le garde. */
function editStyle(id, name) {
  const now = settings.styles.find((x) => x.id === id);
  const title_ = el("input", { type: "text", value: name, attrs: { "aria-label": t("name") }, placeholder: t("name") });
  const text = el("textarea", { rows: 7, value: id === "clean" ? settings.prompt : now?.text || "", placeholder: STYLES.includes(id) ? t(`style_${id}_text`) : t("instructions"), attrs: { "aria-label": t("instructions") } });
  sheet(t("edit"), [title_, text], t("save"), () => {
    if (id === "clean") return set({ prompt: text.value }, true);
    const rest = settings.styles.filter((x) => x.id !== id);
    if (!text.value.trim()) return set({ styles: rest }, true);
    return set({ styles: [...rest, { id, name: title_.value.trim() || t("style_new"), text: text.value.trim() }], style: id }, true);
  });
}
function sheet(name, parts, action, onDone) {
  const box = el("dialog", { className: "sheet", onclose: () => box.remove() }, el("h1", { textContent: name }), ...parts,
    el("div", { className: "row end" }, el("button", { className: "btn", textContent: t("cancel"), onclick: () => box.close() }), el("button", { className: "btn main", textContent: action, onclick: () => { onDone(); box.close(); } })));
  document.body.append(box); box.showModal();
}

let found = null;
let sought = "";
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
  const group = (name, ...parts) => el("div", { className: "group" }, title(name), ...parts);
  const groups = [
    group("set_look", el("div", { className: "card" },
      choice("theme", [["system", t("theme_system")], ["dark", t("theme_dark")], ["light", t("theme_light")]]),
      choice("palette", ["persimmon", "violet", "ocean", "forest", "gold", "rose", "graphite", "custom"].map((p) => [p, t(`palette_${p}`)])),
      settings.palette === "custom" ? range("hue", "hue", 0, 359, 1, (v) => `${Math.round(v)}°`) : "",
      toggle("glass", "glass"), toggle("ambient", "ambient", "ambient_why"), toggle("motion", "motion"),
      range("round", "round", 6, 36, 1, (v) => `${v} px`), range("text_scale", "text_size", 0.85, 1.3, 0.05, (v) => `${Math.round(v * 100)} %`),
      line(t("app_language"), "", select("ui_language", [["", t("language_auto")], ...Object.keys(I18N).map((l) => [l, tongue(l)])])))),
    web() && !homed() && info.os === "web" ? group("web_install", el("div", { className: "card" }, installCard())) : "",
    web() ? "" : group("bubble", card(toggle("bubble_enabled", "bubble_visible", "bubble_why"),
      info.os === "linux" ? "" : toggle("hide_on_capture", "bubble_capture", "bubble_capture_why_pc"),
      line(t("hotkey"), "", keys, el("input", { type: "checkbox", className: "switch", checked: settings.hotkey_enabled, attrs: { "aria-label": t("hotkey") }, onchange: (e) => bind(settings.hotkey, e.target.checked) })))),
    group("set_voice", card(line(t("microphones"), t("microphones_why"), el("select", { onchange: (e) => set({ mic_device: e.target.value }) }, el("option", { value: "", textContent: t("theme_system") }), ...mics.map((m) => el("option", { value: m.name, textContent: m.title || m.name, selected: m.name === settings.mic_device })))),
      web() ? "" : toggle("streaming", "quick_live", "live_why"), range("auto_stop", "auto_stop", 0, 8, 1, (v) => (v ? `${v} s` : "–")))),
    web() ? group("insert", card(toggle("always_copy", "always_copy"))) : group("insert", card(toggle("insert_enabled", "bubble_direct"), toggle("always_copy", "always_copy")), el("div", { className: "card" }, choice("insert_mode", [["type", t("insert_field")], ["clipboard", t("insert_paste")]]))),
    web() ? "" : group("set_background", card(el("label", { className: "line" }, label(t("autostart")), el("input", { type: "checkbox", className: "switch", checked: settings.autostart, onchange: async (e) => { try { await invoke("set_autostart", { enabled: e.target.checked }); await set({ autostart: e.target.checked }); } catch (x) { toast(explain(x)); draw(); } } })), toggle("close_to_tray", "keep_alive"))),
    web() ? "" : group("set_updates", el("div", { className: "card" }, line(`Open Flow ${info.version}`, found ? t("update_found", found.version) : "", look), bar, toggle("check_updates", "update_auto"))),
    group("set_about", card(line(t("guide"), t("guide_text_pc"), el("button", { className: "btn", textContent: t("open"), onclick: () => guide() })), line(t("about_ai"), t("about_ai_text")), line(t("source_code"), "github.com/joynix28/Open-Flow", el("button", { className: "btn", textContent: t("open"), onclick: () => invoke("open_url", { url: "https://github.com/joynix28/Open-Flow" }) })), el("div", { className: "row" }, el("button", { className: "btn", textContent: t("quit"), onclick: () => invoke("quit_app") })))),
  ];
  const sift = () => groups.filter(Boolean).forEach((g) => { g.hidden = !g.textContent.toLowerCase().includes(sought.trim().toLowerCase()); });
  sift();
  $("settings").replaceChildren(head("tab_settings"), el("input", { type: "text", value: sought, placeholder: t("search_settings"), attrs: { "aria-label": t("search_settings") }, oninput: (e) => { sought = e.target.value; sift(); } }), ...groups);
}
/** Poser l'application sur l'écran d'accueil : un bouton là où le navigateur le permet, le geste ailleurs. */
let installer = null;
addEventListener("beforeinstallprompt", (e) => { e.preventDefault(); installer = e; if (current === "settings") draw(); guide.show?.(); });
function installCard() {
  const apple = /iPhone|iPad/.test(navigator.userAgent) || navigator.maxTouchPoints > 1 && /Mac/.test(navigator.platform);
  return el("div", {}, el("p", { className: "row soft", textContent: t(installer ? "web_install_text" : apple ? "web_install_apple" : "web_install_other") }),
    installer ? el("div", { className: "row" }, el("button", { className: "btn main", textContent: t("web_install"), onclick: async () => { await installer.prompt(); installer = null; draw(); guide.show?.(); } })) : null);
}

// ── Le guide ───────────────────────────────────────────────────────────────
const GUIDE = 2;
function guide() {
  let at = 0, engine = Object.keys(ENGINES).find((id) => settings.keys[id]) || "groq";
  const box = el("dialog", { className: "guide" });
  const finish = async () => { box.close(); await set({ guide: GUIDE, onboarding_done: true }, true); };
  const steps = [
    () => [el("img", { src: "icon.svg", width: 128, height: 128, alt: "" }), el("h1", { textContent: "Open Flow" }), el("p", { className: "soft", textContent: t(web() ? "on_hello_web" : "on_hello") })],
    () => [el("h1", { textContent: t("voice_title") }), el("p", { className: "soft", textContent: t(web() ? "voice_web_about" : "about_browser") }), voiceBox(), el("p", { className: "soft", textContent: t("voice_else") })],
    () => [el("h1", { textContent: t("on_key") }), el("p", { className: "soft", textContent: t("on_key_text") }), myKeys(),
      el("p", { className: "soft", textContent: t(Object.values(settings.keys).some(Boolean) ? "key_more" : "key_first") }),
      el("div", { className: "row" }, ...["groq", "gemini", "azure", "elevenlabs", "cloudflare", "speechmatics"].map((id) => el("button", { className: "chip", textContent: short(id) + (settings.keys[id] ? " ✓" : ""), attrs: { "aria-pressed": engine === id }, onclick: () => { engine = id; show(); } }))),
      settings.keys[engine] ? el("p", { className: "accent", textContent: t("key_has", short(engine)) }) : "", addKey(engine)],
    web() ? (info.os === "web" && !homed() ? () => [el("h1", { textContent: t("web_install") }), installCard()] : null) : () => { const k = el("button", { className: "btn main big", textContent: hotkey(), onclick: () => capture(k, show) }); return [el("h1", { textContent: t("on_hotkey") }), el("p", { className: "soft", textContent: t("on_hotkey_text") }), k, demo()]; },
    () => [el("h1", { textContent: t("on_look") }), el("p", { className: "soft", textContent: t("on_look_text") }), el("div", { className: "row" }, ...["persimmon", "violet", "ocean", "forest", "gold", "rose", "graphite"].map((p) => el("button", { className: "chip", textContent: t(`palette_${p}`), attrs: { "aria-pressed": settings.palette === p }, onclick: () => set({ palette: p }).then(show) }))), el("div", { className: "row" }, ...["system", "dark", "light"].map((p) => el("button", { className: "chip", textContent: t(`theme_${p}`), attrs: { "aria-pressed": settings.theme === p }, onclick: () => set({ theme: p }).then(show) })))],
    () => [el("h1", { textContent: t("on_more") }), card(line(t("share_audio"), t("drop_text")), line(t("share_rewrite"), t("rewrite_text")), line(t("correct"), t("correct_why")), line(t("translate"), t("translate_why")))],
  ].filter(Boolean);
  const show = () => {
    const moved = box.dataset.at !== String(at); box.dataset.at = at;
    const body = el("div", { className: `lesson${moved ? " arrive" : ""}` }, ...steps[at]());
    box.replaceChildren(el("div", { className: "row" }, el("progress", { max: steps.length, value: at + 1, className: "grow" }), el("button", { className: "btn", textContent: t("on_skip"), onclick: finish })), body,
      el("div", { className: "row end" }, at ? el("button", { className: "btn", textContent: t("back"), onclick: () => { at--; show(); } }) : null, el("button", { className: "btn main", textContent: t(at === steps.length - 1 ? "on_done" : "on_next"), onclick: () => (at === steps.length - 1 ? finish() : (at++, show())) })));
  };
  guide.show = () => box.open && show();
  box.oncancel = (e) => { e.preventDefault(); finish(); };
  box.onclose = () => { guide.show = null; box.remove(); };
  document.body.append(box); show(); box.showModal();
}
/** Le geste, joué en boucle : le raccourci, l'écoute, le texte. */
const demo = () => el("div", { className: "card demo", attrs: { "aria-hidden": "true" } }, el("span", { className: "pill" }, icon("mic"), ...[...Array(9)].map((_, i) => { const b = el("i"); b.style.animationDelay = `${i * 90}ms`; return b; })), el("span", { className: "typed", textContent: t("on_sample") }));

async function bind(spec, enabled) {
  try { await invoke("set_hotkey", { spec, enabled }); settings = await invoke("load_settings"); } catch (e) { toast(explain(e)); }
  dress(); draw();
}
/** Attend une combinaison : une touche seule ne suffit pas, elle deviendrait inutilisable ailleurs. */
function capture(button, after = draw) {
  button.textContent = "…";
  const listenKey = (e) => {
    e.preventDefault(); e.stopPropagation();
    if (["Control", "Alt", "Shift", "Meta"].includes(e.key)) return;
    window.removeEventListener("keydown", listenKey, true);
    const mods = [e.ctrlKey && "Ctrl", e.altKey && "Alt", e.shiftKey && "Shift", e.metaKey && "Super"].filter(Boolean);
    const name = e.code.replace(/^Key|^Digit/, "");
    if (e.key === "Escape" || (!mods.length && !/^F\d+$/.test(name))) return after();
    bind([...mods, name].join("+"), true).then(after);
  };
  window.addEventListener("keydown", listenKey, true);
}

// ── Pages ──────────────────────────────────────────────────────────────────
let current = "home";
function draw() { ({ engines: drawEngines, text: drawText, history: drawHistory, settings: drawSettings })[current]?.(); guide.show?.(); }
function page(name) {
  current = name;
  document.querySelectorAll("main > section").forEach((s) => { s.hidden = s.id !== name; });
  document.querySelectorAll("nav button").forEach((b) => (b.dataset.page === name ? b.setAttribute("aria-current", "page") : b.removeAttribute("aria-current")));
  dropTo(document.querySelector("nav [aria-current]"));
  draw();
}

// ── La goutte : elle vient sous la souris tenue, la suit et s'étire ────────
const drop = $("drop");
const rail = [...document.querySelectorAll("nav button")];
let slid = false;
const wideNav = () => getComputedStyle($("nav")).flexDirection === "column";
function dropTo(b) { if (b) Object.assign(drop.style, { translate: `${b.offsetLeft}px ${b.offsetTop}px`, width: `${b.offsetWidth}px`, height: `${b.offsetHeight}px`, scale: "" }); }
$("nav").onpointerdown = (e) => {
  if (e.button || !e.target.closest("button")) return;
  slid = false;
  const nav = $("nav").getBoundingClientRect(), start = [e.clientX, e.clientY];
  let last = start, near = null;
  const follow = (m) => {
    if (!slid && Math.hypot(m.clientX - start[0], m.clientY - start[1]) < 6) return;
    slid = true; drop.classList.add("held");
    const tall = wideNav(), first = rail[0], end = rail[rail.length - 1];
    const x = tall ? first.offsetLeft : Math.max(first.offsetLeft, Math.min(end.offsetLeft, m.clientX - nav.left - first.offsetWidth / 2));
    const y = tall ? Math.max(first.offsetTop, Math.min(end.offsetTop, m.clientY - nav.top - first.offsetHeight / 2)) : first.offsetTop;
    const pull = Math.min(0.35, Math.hypot(m.clientX - last[0], m.clientY - last[1]) / 70);
    drop.style.translate = `${x}px ${y}px`;
    drop.style.scale = tall ? `${1.03 - pull * 0.2} ${1.08 + pull}` : `${1.06 + pull} ${1.06 - pull * 0.2}`;
    last = [m.clientX, m.clientY];
    near = rail.reduce((a, b) => { const c = (q) => { const o = q.getBoundingClientRect(); return tall ? Math.abs(o.top + o.height / 2 - m.clientY) : Math.abs(o.left + o.width / 2 - m.clientX); }; return c(b) < c(a) ? b : a; });
    rail.forEach((b) => b.classList.toggle("near", b === near));
  };
  const end = () => {
    window.removeEventListener("pointermove", follow); window.removeEventListener("pointerup", end);
    drop.classList.remove("held"); rail.forEach((b) => b.classList.remove("near"));
    if (slid && near) page(near.dataset.page);
  };
  window.addEventListener("pointermove", follow); window.addEventListener("pointerup", end);
};
addEventListener("resize", () => dropTo(document.querySelector("nav [aria-current]")));
rail.forEach((b) => { b.onclick = () => { if (!slid) page(b.dataset.page); slid = false; }; });
$("file").onclick = () => $("picker").click();
$("picker").onchange = (e) => { if (e.target.files[0]) readFile(e.target.files[0]); e.target.value = ""; };
addEventListener("dragover", (e) => { if ([...e.dataTransfer.types].includes("Files")) { e.preventDefault(); document.body.classList.add("dropping"); } });
addEventListener("dragleave", (e) => { if (!e.relatedTarget) document.body.classList.remove("dropping"); });
addEventListener("drop", (e) => { e.preventDefault(); document.body.classList.remove("dropping"); if (e.dataTransfer.files[0]) readFile(e.dataTransfer.files[0]); });
$("redo").onclick = async () => {
  $("redo").disabled = true;
  try { $("transcript").value = await invoke("rewrite", { text: $("transcript").value, style: settings.style }); } catch (e) { toast(explain(e)); } finally { $("redo").disabled = false; }
};
$("orb").onclick = () => toggleDictation("internal");
$("share").onclick = () => invoke("share_text", { text: $("transcript").value });
$("copy").onclick = async () => { await invoke("copy_text", { text: $("transcript").value }); $("note").textContent = t("copied"); };
document.addEventListener("keydown", (e) => { if (e.key === "Escape" && dictation.phase === "recording") cancel(); });
listen("toggle-dictation", () => toggleDictation("external"));
listen("bubble-enabled-changed", (e) => { settings.bubble_enabled = e.payload; if (current === "settings") draw(); });
listen("update-progress", (e) => { if (drawSettings.bar) drawSettings.bar.value = e.payload; });

(async () => {
  [settings, info] = await Promise.all([invoke("load_settings"), invoke("app_info")]);
  dress();
  document.documentElement.toggleAttribute("data-web", web());
  $("share").hidden = !(info.os === "ios" || web() && navigator.share);
  page("home");
  history(await invoke("history_list"));
  await watchVoice();
  if (settings.voice_on && !voice.open) openVoice().catch(() => {});
  setInterval(() => { if (settings.voice_on || current === "engines") watchVoice(); }, 1500);
  tellBubble();
  if (settings.guide < GUIDE) guide();
  if (settings.check_updates) { found = await invoke("update_check").catch(() => null); if (found) toast(t("update_found", found.version)); }
})();
