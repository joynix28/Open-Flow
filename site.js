// Le site d'Open Flow. La goutte est celle de l'application (liquid.js) ; les textes viennent de texts.txt et de l'application.
const $ = (id) => document.getElementById(id), all = (q) => [...document.querySelectorAll(q)];
const REPO = "https://github.com/joynix28/Open-Flow", still = matchMedia("(prefers-reduced-motion: reduce)").matches;
const el = (tag, props = {}, ...kids) => { const e = Object.assign(document.createElement(tag), props); e.append(...kids.filter((k) => k != null)); return e; };
let words = TEXTS.en, lang = "en";
const t = (k, v) => (words[k] ?? TEXTS.en[k] ?? k).replace(/%s/g, v ?? "");

// ── L'appareil ──
const you = { os: "", name: "", best: null };
async function detect() {
  const ua = navigator.userAgent, data = navigator.userAgentData, touchMac = /Mac/.test(navigator.platform) && navigator.maxTouchPoints > 1;
  const more = await data?.getHighEntropyValues?.(["architecture", "bitness", "platformVersion"]).catch(() => null) || {};
  const major = parseInt(more.platformVersion) || 0;
  if (/iPhone|iPod/.test(ua)) Object.assign(you, { os: "ios", name: "iPhone" });
  else if (/iPad/.test(ua) || touchMac) Object.assign(you, { os: "ios", name: "iPad" });
  else if (/Android/.test(ua)) {
    // Chrome écrit toujours « Android 10; K » : seule sa réponse détaillée dit vrai.
    const v = major || (/Android 10; K\)/.test(ua) ? 0 : parseInt(ua.match(/Android (\d+)/)?.[1]) || 0);
    Object.assign(you, { os: "android", version: v, name: v ? `Android ${v}` : "Android", best: !v ? "android-universal" : v >= 12 ? "android-12-17" : v >= 9 ? "android-9-11" : null });
  } else if (/CrOS/.test(ua)) Object.assign(you, { os: "web", name: "ChromeOS" });
  else if (/Windows/.test(ua)) {
    const arm = more.architecture === "arm", small = more.bitness ? more.bitness === "32" : !/Win64|x64|WOW64/.test(ua);
    Object.assign(you, { os: "windows", name: major >= 13 ? "Windows 11" : major ? "Windows 10" : "Windows", best: !more.architecture && !/Win64|x64|WOW64/.test(ua) ? "windows-universal" : arm ? "windows-arm64" : small ? "windows-x86" : "windows-x64" });
  } else if (/Mac/.test(ua)) {
    let card = ""; try { const g = document.createElement("canvas").getContext("webgl"); card = g.getParameter(g.getExtension("WEBGL_debug_renderer_info")?.UNMASKED_RENDERER_WEBGL ?? g.RENDERER); } catch { /* inconnu : la version universelle convient */ }
    const arm = more.architecture === "arm" || /Apple M\d/.test(card);
    Object.assign(you, { os: "macos", name: "Mac", best: arm ? "macos-apple-silicon" : more.architecture === "x86" ? "macos-intel" : "macos-universal" });
  } else if (/Linux|X11/.test(ua)) { const arm = more.architecture === "arm" || /aarch64|arm/i.test(ua); Object.assign(you, { os: "linux", name: "Linux", best: `linux-${arm ? "arm64" : "x64"}.AppImage` }); }
  document.documentElement.classList.toggle("windows", you.os === "windows");
}

// ── Les fichiers : la dernière version, lue chez GitHub ; sans réponse, celle connue à la construction du site ──
const FILES = { android: [["android-universal", "universal"], ["android-12-17", "Android 12 – 17"], ["android-9-11", "Android 9 – 11"]], windows: [["windows-universal", "universal"], ["windows-x64", "64 bits"], ["windows-arm64", "ARM"], ["windows-x86", "32 bits"]], macos: [["macos-universal", "universal"], ["macos-apple-silicon", "Apple Silicon"], ["macos-intel", "Intel"]],
  linux: [["linux-x64.AppImage", "AppImage"], ["linux-x64.deb", "Debian, Ubuntu"], ["linux-x64.rpm", "Fedora, openSUSE"], ["linux-arm64.AppImage", "AppImage ARM"], ["linux-arm64.deb", "Debian ARM"], ["linux-arm64.rpm", "Fedora ARM"]], ios: [["iphone", "IPA"]], web: [["web.html", "one_file"], ["web.zip", "ZIP"]] };
const NAMES = { android: "Android", windows: "Windows", macos: "Mac", linux: "Linux", ios: "iPhone, iPad", web: "Web" };
let release = { version: VERSION, files: null };
const asset = (key) => {
  if (!release.files) { const ext = key.startsWith("android") ? ".apk" : key.startsWith("windows") ? ".exe" : key.startsWith("macos") ? ".dmg" : key === "iphone" ? ".ipa" : ""; return { url: `${REPO}/releases/download/v${VERSION}/OpenFlow-${VERSION}-${key}${ext}`, size: 0 }; }
  const [name, ext] = key.split("."); const f = release.files.find((x) => x.name.includes(`-${name}`) && (!ext || x.name.endsWith(`.${ext}`)));
  return f && { url: f.browser_download_url, size: f.size };
};
const weight = (b) => b ? `${new Intl.NumberFormat(lang, { maximumFractionDigits: 0 }).format(b / 1048576)} ${lang === "fr" ? "Mo" : lang === "ru" ? "МБ" : "MB"}` : "";
const label = (x) => x === "universal" ? t("universal") : x === "one_file" ? t("one_file") : x;
const guideUrl = () => `${REPO}/blob/main/docs/iphone${lang === "fr" ? "" : ".en"}.md`;
function files() {
  const order = Object.keys(FILES).sort((a, b) => (b === you.os) - (a === you.os));
  $("list").replaceChildren(...order.map((os) => {
    const mine = os === you.os, list = FILES[os].map(([key, name]) => ({ key, name, a: asset(key) })).filter((x) => x.a).sort((a, b) => mine ? (b.key === you.best) - (a.key === you.best) : 0);
    return el("div", { className: `os${mine ? " you" : ""}` },
      el("h3", {}, NAMES[os], mine ? el("small", { textContent: t("for_you") }) : null),
      el("div", { className: "files" }, os === "web" ? el("a", { className: `file${mine ? " best" : ""}`, href: "app/" }, t("try")) : null, os === "ios" ? el("a", { className: `file${mine ? " best" : ""}`, href: guideUrl() }, t("guide")) : null,
        ...list.map(({ key, name, a }) => el("a", { className: `file${mine && key === you.best ? " best" : ""}`, href: a.url }, label(name), el("small", { textContent: [name === "universal" ? t("universal_why") : "", weight(a.size)].filter(Boolean).join(", ") })))));
  }));
  $("version").textContent = t("down_text", release.version);
}
function button() {
  const a = you.best && asset(you.best), b = $("get"), say = b.querySelector("span");
  if (you.os === "ios") { b.href = guideUrl(); say.textContent = t("get_guide", you.name); } else if (a) { b.href = a.url; say.textContent = t("get", you.name); } else { b.href = "#telecharger"; say.textContent = t("get_any"); }
  $("seen").replaceChildren(...(you.os === "android" && you.version && you.version < 9 ? [t("old_android")] : [you.name ? `${t("seen", you.name)}${a?.size ? ` (${weight(a.size)})` : ""}. ` : "", el("a", { href: "#telecharger", textContent: t("others") })]));
}

// ── La goutte, partout la même ──
const look = { motif: "ink", form: "circle", colors: [[.95, .27, .18], [.56, .07, .42], [1, .62, .38]], pace: 1 }, listening = [.90, .19, .29];
const MIXES = ["f2452e 8f126b ff9e61", "7a52e0 d63e9c ffb3e1", "ff9a3d c02468 ffd29e", "2bc4c4 1b4fa0 b8f3ff", "18b26b 0b4b33 b8f55a", "ffc83d f0622b fff1b8", "ff5c8a 7a1fa2 ffd0e0", "4a8dff 1d3fae a6c6ff", "ff512f 2a0845 ffb347", "00b4db 3b1d73 a6f4ff", "d4af37 3a2a08 fff3c4", "2a2e3a 08090d 8b93a7"].map((m) => m.split(" ").map((c) => `#${c}`));
let mix = MIXES[0], flow = 3, level = 0, energy = 0, heard = Array(30).fill(0), held = false, last = 0;
const faces = [["#drop canvas", 0], ["#model", 0], ["#pill", 1], ["#pad", 0]].map(([q, full]) => { const c = document.querySelector(q), f = { draw: Drop(c, !!full), full, seen: q === "#drop canvas" }; new IntersectionObserver(([e]) => { f.seen = e.isIntersecting; if (f.seen) paint(f); }).observe(c.parentElement); return f; });
function paint(f) {
  const live = energy > 0.02, colors = live ? [look.colors[0].map((v, i) => v + (listening[i] - v) * energy * 0.8), look.colors[1], look.colors[2]] : look.colors;
  f.draw({ motif: look.motif, form: look.form, sway: 1, colors, time: flow, level, energy: f.full ? 1 : energy, heard }); if (f.full) f.draw.canvas.style.clipPath = clipOf(look.form);
}
function frame(now) {
  const step = Math.min(0.08, (now - (last || now)) / 1000); last = now;
  const on = held || speech.on; energy += ((on ? 1 : 0) - energy) * Math.min(1, step * 7);
  const voice = on ? Math.abs(Math.sin(now / 170) * Math.sin(now / 410 + 1)) * 0.8 + 0.1 : 0; level += (voice - level) * Math.min(1, step * 12);
  if (on && now - (frame.beat || 0) > 75) { frame.beat = now; heard = [voice, ...heard.slice(0, 29)]; } else if (!on) heard = heard.map((v) => v * 0.9);
  flow += step * (on ? 1.5 : 0.5) * look.pace;
  if (!document.hidden) faces.filter((f) => f.seen).forEach(paint);
  requestAnimationFrame(frame);
}

// ── La phrase : elle s'écrit quand la goutte écoute ──
const speech = { on: false, at: 0 };
function say(n) { const s = t("said"); $("said").textContent = s.slice(0, n); document.querySelector(".over p").textContent = s.slice(0, n); }
function speak() { clearInterval(speech.timer); speech.at = 0; speech.on = true; speech.timer = setInterval(() => { speech.at++; say(speech.at); if (speech.at >= t("said").length) hush(); }, 52); }
function hush() { clearInterval(speech.timer); speech.on = false; say(Infinity); icon(); }
const icon = () => $("drop-icon").setAttribute("href", `icons.svg#${held || speech.on ? "stop" : "mic"}`);
function down() { if (held) return; held = true; speak(); icon(); $("drop").classList.add("held"); $("keys").classList.add("held"); }
function up() { if (!held) return; held = false; hush(); $("drop").classList.remove("held"); $("keys").classList.remove("held"); }
for (const e of [$("drop"), $("keys")]) { e.onpointerdown = (x) => { x.preventDefault(); down(); }; e.oncontextmenu = (x) => x.preventDefault(); }
addEventListener("pointerup", up); addEventListener("pointercancel", up); addEventListener("blur", up);
const typing = () => document.activeElement?.matches?.("a, button:not(#drop), select, input, summary");
addEventListener("keydown", (e) => { if (e.code === "Space" && !typing()) { const r = $("keys").getBoundingClientRect(), d = $("drop").getBoundingClientRect(); if (r.top < innerHeight && r.bottom > 0 || d.bottom > 0) { e.preventDefault(); if (!e.repeat) down(); } } });
addEventListener("keyup", (e) => { if (e.code === "Space") up(); });
$("pill").onclick = () => (speech.on ? hush() : (speak(), icon()));

// ── L'atelier : le site prend la teinte choisie ──
function hue([r, g, b]) {
  const f = (v) => v <= 0.04045 ? v / 12.92 : ((v + 0.055) / 1.055) ** 2.4; [r, g, b] = [f(r), f(g), f(b)];
  const l = Math.cbrt(0.4122 * r + 0.5363 * g + 0.0815 * b), m = Math.cbrt(0.2119 * r + 0.6807 * g + 0.1074 * b), s = Math.cbrt(0.0883 * r + 0.2817 * g + 0.6300 * b), x = 1.978 * l - 2.4286 * m + 0.4506 * s, y = 0.0259 * l + 0.7828 * m - 0.8087 * s;
  return [(Math.atan2(y, x) * 180 / Math.PI + 360) % 360, Math.hypot(x, y)];
}
const sample = el("canvas", { width: 132, height: 132 }), brush = Drop(sample, true);
function cell(more, text, on, pick) {
  const c = el("canvas", { width: 132, height: 132 }), o = { ...look, ...more }; brush({ ...o, sway: 1, time: 7.3, level: 0.3, energy: 1 }); c.getContext("2d").drawImage(brush.canvas, 0, 0); c.style.clipPath = clipOf(o.form);
  const b = el("button", { className: "cell", type: "button", onclick: pick }, c, text); b.setAttribute("aria-pressed", on); return b;
}
function bench() {
  $("motifs").replaceChildren(...MOTIFS.map((m) => cell({ motif: m }, t(`motif_${m}`), look.motif === m, () => wear({ motif: m }))));
  $("forms").replaceChildren(...FORMS.map((f) => cell({ form: f }, t(`shape_${f}`), look.form === f, () => wear({ form: f }))));
  $("mixes").replaceChildren(...MIXES.map((m) => { const i = el("i"); i.style.background = `linear-gradient(140deg, ${m[2]}, ${m[0]} 45%, ${m[1]})`; const b = el("button", { className: "cell", type: "button", title: m[0], onclick: () => wear({ mix: m }) }, i); b.setAttribute("aria-pressed", m === mix); b.setAttribute("aria-label", m.join(" ")); return b; }));
  $("pace-now").textContent = look.pace ? `× ${look.pace}` : t("flow_stop");
}
function wear({ mix: m, ...more }) {
  Object.assign(look, more);
  if (m) { mix = m; look.colors = m.map(rgb); const [h, c] = hue(look.colors[0]); document.documentElement.style.setProperty("--h", h.toFixed(0)); document.documentElement.style.setProperty("--c", Math.min(0.19, c).toFixed(3)); }
  bench(); faces.forEach(paint);
}
$("pace").oninput = (e) => { look.pace = +e.target.value; $("pace-now").textContent = look.pace ? `× ${look.pace}` : t("flow_stop"); };
const any = (l) => l[Math.floor(Math.random() * l.length)];
$("random").onclick = () => wear({ motif: any(MOTIFS), form: any(FORMS), mix: any(MIXES) });

// ── Les écrans ──
const VIEWS = ["tab_home", "tab_providers", "studio", "tab_settings"]; let view = 0;
function views(n = view) {
  view = n % VIEWS.length; const dir = `img/${lang === "fr" ? "fr" : "en"}`, night = matchMedia("(prefers-color-scheme: dark)").matches ? "-nuit" : "";
  document.querySelector(".pc img").src = `${dir}/pc-${view + 1}${night}.webp`; document.querySelector(".phone img").src = `${dir}/tel-${view + 1}${night}.webp`;
  document.querySelector(".pc img").alt = `${NAMES[you.os] === "Mac" ? "Mac" : "Windows"} : ${t(VIEWS[view])}`; document.querySelector(".phone img").alt = `Android : ${t(VIEWS[view])}`;
  $("views").replaceChildren(...VIEWS.map((v, i) => { const b = el("button", { className: "chip", type: "button", textContent: t(v), onclick: () => views(i) }); b.setAttribute("aria-pressed", i === view); return b; }));
}
const ABLE = [["correct", "correct_why"], ["translate", "translate_why"], ["mixed", "mixed_why"], ["share_audio", "share_audio_text"], ["share_rewrite", "share_rewrite_text"], ["gain_hop", "gain_hop_text"], ["bubble_capture", "bubble_capture_why"], ["app_styles", "app_styles_why"], ["dictionary", "dictionary_why"], ["hush", "hush_text"], ["send_after", "send_after_text"], ["set_widgets_text", "widgets_why"]];
all(".frames button").forEach((b) => { b.onclick = () => views(view + 1); });
matchMedia("(prefers-color-scheme: dark)").addEventListener("change", () => views());

// ── La langue : celle de l'appareil, ou celle choisie ──
function speakIn(code) {
  lang = TEXTS[code] ? code : "en"; words = TEXTS[lang];
  Object.assign(document.documentElement, { lang, dir: lang === "ar" ? "rtl" : "ltr" }); document.title = t("title"); document.querySelector("meta[name=description]").content = t("meta");
  all("[data-t]").forEach((e) => { e.textContent = t(e.dataset.t); }); $("lang").value = lang; $("lang").setAttribute("aria-label", t("language")); $("drop").setAttribute("aria-label", t("hold"));
  $("abilities").replaceChildren(...ABLE.map(([a, b]) => el("div", {}, el("dt", { textContent: t(a) }), el("dd", { textContent: t(b) })))); $("widgets").src = `img/${lang === "fr" ? "fr" : "en"}/widgets.webp`;
  hush(); files(); button(); bench(); views();
}
const wanted = () => { const asked = new URLSearchParams(location.search).get("lang") || (() => { try { return localStorage.getItem("openflow.site.lang"); } catch { return null; } })(); return [asked, ...(navigator.languages || [navigator.language])].filter(Boolean).map((l) => l.slice(0, 2).toLowerCase()).find((l) => TEXTS[l]) || "en"; };
$("lang").append(...Object.keys(TEXTS).map((l) => { const n = new Intl.DisplayNames([l], { type: "language" }).of(l); return el("option", { value: l, textContent: n[0].toLocaleUpperCase(l) + n.slice(1) }); }));
$("lang").onchange = (e) => { try { localStorage.setItem("openflow.site.lang", e.target.value); } catch { /* la page marche sans */ } speakIn(e.target.value); };
(async () => {
  await Promise.race([detect(), new Promise((r) => setTimeout(r, 400))]); speakIn(wanted());
  if (still) faces.forEach(paint); else { requestAnimationFrame(frame); setTimeout(() => { if (!held) { speak(); icon(); } }, 1200); }
  // Une version arrive plateforme par plateforme : chaque fichier est pris dans la plus récente qui l'a.
  fetch("https://api.github.com/repos/joynix28/Open-Flow/releases?per_page=6").then((a) => a.ok ? a.json() : null).then((all) => { const good = (all || []).filter((r) => !r.draft && !r.prerelease && r.assets.length); if (good.length) { release = { version: good[0].tag_name.replace(/^v/, ""), files: good.flatMap((r) => r.assets) }; files(); button(); } }).catch(() => {});
})();
// La dictée en ligne habitait à cette adresse : ce qui en reste dans le navigateur s'en va.
navigator.serviceWorker?.getRegistrations?.().then((all) => all.filter((r) => !r.scope.includes("/app/")).forEach((r) => r.unregister())).catch(() => {});
