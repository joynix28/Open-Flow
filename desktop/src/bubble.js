// Pastille : clic = dicter, glisser = déplacer, clic droit = ouvrir. Elle ne prend jamais le focus.
const { invoke } = window.__TAURI__.core;
const { listen } = window.__TAURI__.event;
const $ = (id) => document.getElementById(id);
const levels = new Array(12).fill(0);
$("bars").append(...levels.map(() => document.createElement("i")));

listen("dictation-state", ({ payload: p }) => {
  document.documentElement.dataset.palette = p.palette;
  document.documentElement.dataset.theme = p.theme;
  if (p.palette === "custom") document.documentElement.style.setProperty("--h", p.hue); else document.documentElement.style.removeProperty("--h");
  const live = p.phase === "recording";
  $("pill").classList.toggle("live", live);
  $("glyph").setAttribute("href", `icons.svg#${live ? "stop" : "mic"}`);
  $("label").textContent = live ? `${Math.floor(p.seconds / 60)}:${String(Math.floor(p.seconds % 60)).padStart(2, "0")}` : p.phase === "transcribing" ? p.words.writing : p.words.ready;
  levels.push(live ? Math.min(1, p.level * 3.4) : 0);
  levels.shift();
  [...$("bars").children].forEach((bar, i) => { bar.style.height = `${4 + levels[i] * 24}px`; });
});

// Au-delà de 5 px, ce n'est plus un clic.
let down = null;
$("pill").onmousedown = (e) => { if (e.button === 0) down = { x: e.screenX, y: e.screenY }; };
window.onmousemove = (e) => {
  if (down && Math.hypot(e.screenX - down.x, e.screenY - down.y) > 5) { down = null; window.__TAURI__.window.getCurrentWindow().startDragging().catch(() => {}); }
};
$("pill").onmouseup = (e) => { if (down && e.button === 0) invoke("bubble_toggle"); down = null; };
window.oncontextmenu = (e) => { e.preventDefault(); invoke("bubble_open_main"); };
