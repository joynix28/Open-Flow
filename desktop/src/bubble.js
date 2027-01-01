// Pastille : clic = dicter, glisser = déplacer, clic droit = ouvrir. Elle ne prend jamais le focus.
const { invoke } = window.__TAURI__.core;
const { listen } = window.__TAURI__.event;
const $ = (id) => document.getElementById(id);
const levels = new Array(12).fill(0);
$("bars").append(...levels.map(() => document.createElement("i")));

// La même goutte que dans la fenêtre : elle coule pendant la dictée, puis se pose.
const drop = Drop($("ink"), true);
let look = null, flow = 3, last = 0, live = false, level = 0, turning = 0;
function frame(now) {
  turning = 0;
  const step = Math.min(0.08, (now - (last || now)) / 1000); last = now;
  flow += step * 1.5 * (look.speed ?? 1); level += ((live ? levels.at(-1) : 0) - level) * Math.min(1, step * 14);
  drop({ ...look, time: flow, level, energy: live ? 1 : 0 });
  if (live && look.motion) turning = requestAnimationFrame(frame);
}

listen("dictation-state", ({ payload: p }) => {
  document.documentElement.dataset.palette = p.palette;
  document.documentElement.dataset.theme = p.theme;
  if (p.palette === "custom") document.documentElement.style.setProperty("--h", p.hue); else document.documentElement.style.removeProperty("--h");
  live = p.phase === "recording" || p.phase === "transcribing";
  $("pill").classList.toggle("live", p.phase === "recording");
  $("glyph").setAttribute("href", `icons.svg#${p.phase === "recording" ? "stop" : "mic"}`);
  $("label").textContent = p.phase === "recording" ? `${Math.floor(p.seconds / 60)}:${String(Math.floor(p.seconds % 60)).padStart(2, "0")}` : p.phase === "transcribing" ? p.words.writing : p.words.ready;
  levels.push(p.phase === "recording" ? Math.min(1, p.level * 3.4) : 0);
  levels.shift();
  [...$("bars").children].forEach((bar, i) => { bar.style.height = `${4 + levels[i] * 24}px`; });
  if (p.look) { look = p.look; $("ink").style.clipPath = clipOf(look.form); if (!turning) { last = 0; turning = requestAnimationFrame(frame); } }
});

// Au-delà de 5 px, ce n'est plus un clic.
let down = null;
$("pill").onmousedown = (e) => { if (e.button === 0) down = { x: e.screenX, y: e.screenY }; };
window.onmousemove = (e) => {
  if (down && Math.hypot(e.screenX - down.x, e.screenY - down.y) > 5) { down = null; window.__TAURI__.window.getCurrentWindow().startDragging().catch(() => {}); }
};
$("pill").onmouseup = (e) => { if (down && e.button === 0) invoke("bubble_toggle"); down = null; };
window.oncontextmenu = (e) => { e.preventDefault(); invoke("bubble_open_main"); };
