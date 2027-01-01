// La goutte d'Open Flow sur ordinateur, iPhone et web. Le dessin lui-même est dans tools/liquid.glsl, commun avec Android.
const MOTIFS = ["ink", "waves", "lava", "aurora", "ripples", "spiral", "sparks", "plain"];
const FORMS = ["circle", "squircle", "drop", "hexagon", "flower", "cookie", "diamond", "pebble"];
/** Le contour, de 0 à 1, comme outline() dans liquid.glsl. */
function outline(form, t) {
  const c = Math.cos(t), s = Math.sin(t);
  switch (form) {
    case "squircle": return 0.8409 / Math.pow(c ** 4 + s ** 4, 0.25);
    case "drop": return (1 + 0.30 * Math.pow(Math.max(Math.cos(t - Math.PI / 4), 0), 7)) / 1.30;
    case "hexagon": { const q = ((t + Math.PI / 6) % (Math.PI / 3) + Math.PI / 3) % (Math.PI / 3) - Math.PI / 6; return 0.82 * 0.8660 / Math.cos(q) + 0.18; }
    case "flower": return (1 + 0.15 * Math.cos(6 * t)) / 1.15;
    case "cookie": return (1 + 0.045 * Math.cos(12 * t)) / 1.045;
    case "diamond": return 1 / Math.pow(Math.abs(c) ** 1.45 + Math.abs(s) ** 1.45, 0.6897);
    case "pebble": return (1 + 0.08 * Math.cos(2 * t + 0.6) + 0.06 * Math.cos(3 * t - 0.9)) / 1.12;
    default: return 1;
  }
}
const clipOf = (form) => `polygon(${Array.from({ length: 72 }, (_, i) => { const t = i * Math.PI / 36, r = 50 * outline(form, t); return `${(50 + r * Math.cos(t)).toFixed(1)}% ${(50 + r * Math.sin(t)).toFixed(1)}%`; }).join()})`;
const rgb = (hex) => [1, 3, 5].map((i) => parseInt(hex.slice(i, i + 2), 16) / 255);
/**
 * @param filled remplit le cadre ; la forme est alors découpée par le style de la page.
 * Rend une fonction draw({ colors, motif, form, sway, time, level, energy, heard }).
 */
function Drop(canvas, filled = false) {
  // Certains Mac dessinent sans montrer : l'image y est calculée à part, puis recopiée sur la page.
  const face = canvas, apart = /Mac/.test(navigator.platform) && !navigator.maxTouchPoints;
  if (apart) canvas = Object.assign(document.createElement("canvas"), { width: face.width, height: face.height });
  const g = canvas.getContext("webgl", { premultipliedAlpha: true, antialias: false });
  const program = g && (() => {
    const made = (type, text) => { const x = g.createShader(type); g.shaderSource(x, text); g.compileShader(x); if (!g.getShaderParameter(x, g.COMPILE_STATUS)) console.error(g.getShaderInfoLog(x)); return x; };
    const p = g.createProgram();
    g.attachShader(p, made(g.VERTEX_SHADER, "attribute vec2 p; void main() { gl_Position = vec4(p, 0.0, 1.0); }"));
    g.attachShader(p, made(g.FRAGMENT_SHADER, `precision highp float;${window.LIQUID}
uniform float heard[30];
float at30(float i) { for (int n = 0; n < 30; n++) if (abs(float(n) - i) < 0.5) return heard[n]; return 0.0; }
void main() {
  float unit = min(size.x, size.y) * 0.5, px = 1.5 / unit; vec2 p = (gl_FragCoord.xy - size * 0.5) / unit; p.y = -p.y;
  vec4 c = scene(p, px);
  if (filled < 0.5) { // La voix, en couronne : soixante traits, chacun un instant.
    float r = length(p), turn = (atan(p.y, p.x + 0.00001) + 1.5708) / 6.28319, seat = fract(turn) * 60.0, v = at30(floor(min(floor(seat), 59.0 - floor(seat))));
    float side = abs(fract(seat) - 0.5) / 60.0 * 6.28319 * r, far = 0.862 + 0.11 * v;
    float ray = energy * smoothstep(0.011, 0.011 - px, side) * smoothstep(0.85 - px, 0.85, r) * smoothstep(far + px, far, r) * min(1.0, 0.35 + v);
    c = max(c, vec4(mix(a, b, 0.4) * ray, ray));
  }
  gl_FragColor = c;
}`));
    g.linkProgram(p);
    if (!g.getProgramParameter(p, g.LINK_STATUS)) return null;
    g.useProgram(p); g.bindBuffer(g.ARRAY_BUFFER, g.createBuffer()); g.bufferData(g.ARRAY_BUFFER, new Float32Array([-1, -1, 3, -1, -1, 3]), g.STATIC_DRAW);
    const l = g.getAttribLocation(p, "p"); g.enableVertexAttribArray(l); g.vertexAttribPointer(l, 2, g.FLOAT, false, 0, 0);
    return p;
  })();
  const why = (text) => { console.warn(text); window.__TAURI__?.core.invoke("trace", { text }).catch?.(() => {}); };
  // Une carte graphique peut accepter le dessin et ne rien montrer : la première image est vérifiée, et la peinture prend le relais.
  const painted = () => { let to = face; if (g && !apart) { to = canvas.cloneNode(); canvas.replaceWith(to); } draw.canvas = to; return Painted(to, filled); };
  let now, seen = false;
  const draw = (o) => {
    now ??= program ? gpu : painted();
    now(o);
    if (apart && now === gpu) { const c = face.getContext("2d"); c.clearRect(0, 0, face.width, face.height); c.drawImage(canvas, 0, 0); }
    if (now !== gpu || seen) return;
    const dot = new Uint8Array(4); g.readPixels(canvas.width >> 1, canvas.height >> 1, 1, 1, g.RGBA, g.UNSIGNED_BYTE, dot);
    if (dot[3] > 200) { seen = true; return; }
    why(`goutte peinte à la main : ${dot.join()} erreur ${g.getError()} perdu ${g.isContextLost()} ${g.getProgramInfoLog(program) || ""}`); now = painted(); now(o);
  };
  draw.canvas = face;
  if (!program) why(`goutte peinte à la main : ${g ? "programme refusé" : "pas de WebGL"}`);
  else canvas.addEventListener("webglcontextlost", () => { now = painted(); });
  const at = {}; if (program) for (const n of ["size", "time", "level", "energy", "filled", "kind", "form", "sway", "a", "b", "k", "heard"]) at[n] = g.getUniformLocation(program, n);
  const gpu = ({ colors: [a, b, k], motif = "ink", form = "circle", sway = 1, time, level = 0, energy = 0, heard = [] }) => {
    g.viewport(0, 0, canvas.width, canvas.height); g.clearColor(0, 0, 0, 0); g.clear(g.COLOR_BUFFER_BIT);
    g.uniform2f(at.size, canvas.width, canvas.height); g.uniform1f(at.time, time); g.uniform1f(at.level, level); g.uniform1f(at.energy, energy); g.uniform1f(at.filled, filled ? 1 : 0);
    g.uniform1f(at.kind, Math.max(0, MOTIFS.indexOf(motif))); g.uniform1f(at.form, Math.max(0, FORMS.indexOf(form))); g.uniform1f(at.sway, sway);
    g.uniform3fv(at.a, a); g.uniform3fv(at.b, b); g.uniform3fv(at.k, k); if (at.heard) g.uniform1fv(at.heard, Array.from({ length: 30 }, (_, i) => heard[i] || 0));
    g.drawArrays(g.TRIANGLES, 0, 3);
  };
  return draw;
}

/** Sans carte graphique : les mêmes animations, peintes à la main. Le pendant de paintDrop dans Look.kt. */
function Painted(canvas, filled) {
  const c = canvas.getContext("2d"); if (!c) return () => {};
  const css = (x, o = 1) => `rgb(${x.map((v) => Math.round(Math.min(1, v) * 255)).join(" ")} / ${o})`, mix = (x, y, n) => x.map((v, i) => v + (y[i] - v) * n);
  return ({ colors: [a, b, k], motif = "ink", form = "circle", sway = 1, time, level = 0, energy = 0, heard = [] }) => {
    const w = canvas.width, u = w / 2, r = u * (filled ? 1 : 0.8), t = time * 0.55, X = (x) => u + x * r, Y = (y) => u + y * r, wash = (g) => { c.fillStyle = g; c.fillRect(0, 0, w, w); };
    const round = (x, y, q, stops) => { const g = c.createRadialGradient(x, y, 0, x, y, q); stops.forEach(([at, col]) => g.addColorStop(at, col)); return g; };
    const line = (x0, y0, x1, y1, stops) => { const g = c.createLinearGradient(x0, y0, x1, y1); stops.forEach((col, i) => g.addColorStop(i / (stops.length - 1), col)); return g; };
    const blob = (col, x, y, q, o = 1) => wash(round(X(x), Y(y), q * r, [[0, css(col, o)], [0.45, css(col, o * 0.75)], [1, css(col, 0)]]));
    c.clearRect(0, 0, w, w);
    if (!filled) wash(round(u, u, u * (0.84 + level * 0.14), [[0.7, css(a, 0.16 + energy * 0.1 + level * 0.34)], [1, css(a, 0)]]));
    c.save(); c.beginPath();
    if (filled) c.rect(0, 0, w, w); else for (let d = 0; d < 360; d += 2) { const x = d * Math.PI / 180, n = Math.sin(x * 3 + time * 1.3) + 0.6 * Math.sin(x * 5 - time * 1.9) + 0.35 * Math.sin(x * 8 + time * 2.7), q = u * ((0.70 + level * 0.09) * outline(form, x) + sway * (0.012 + energy * 0.014 + level * 0.04) * n); c.lineTo(u + q * Math.cos(x), u + q * Math.sin(x)); }
    c.closePath(); c.clip();
    if (motif === "ink") { wash(line(X(-0.8), Y(-0.9), X(0.9), Y(0.9), [css(a), css(b)])); blob(b, 0.65 * Math.sin(t + 1), 0.55 * Math.cos(t * 0.8), 0.95); blob(a, 0.7 * Math.cos(t * 0.9 + 2), 0.6 * Math.sin(t * 1.1), 0.85); blob(k, 0.6 * Math.sin(t * 1.2 + 3.5), 0.65 * Math.cos(t * 0.7 + 1), 0.62 * (1 + level * 0.25), 0.85); blob(b, 0.5 * Math.cos(t * 1.3 + 5), 0.7 * Math.sin(t * 0.9 + 2), 0.5, 0.8); }
    else if (motif === "waves") { wash(css(a)); const top = 0.16 - level * 0.55, sea = (f, col) => { c.beginPath(); c.moveTo(X(-1.6), Y(1.6)); for (let x = -1.6; x <= 1.6; x += 0.08) c.lineTo(X(x), Y(f(x))); c.lineTo(X(1.6), Y(1.6)); c.fillStyle = col; c.fill(); }, one = (x) => top + 0.09 * Math.sin(x * 3.3 + t * 2.6) + 0.05 * Math.sin(x * 6.3 - t * 3.4); sea((x) => one(x) - 0.06, css(mix(a, k, 0.55))); sea(one, css(b)); sea((x) => top + 0.26 + 0.08 * Math.sin(x * 4.2 - t * 2.1 + 1), css(mix(b, k, 0.28), 0.8)); }
    else if (motif === "lava") { wash(css(b)); for (let i = 0; i < 6; i++) { const x = X(0.62 * Math.sin(t * (0.55 + 0.13 * i) + i * 2.1)), y = Y(0.62 * Math.cos(t * (0.47 + 0.11 * i) + i * 1.3)); wash(round(x, y, r * (0.30 + 0.05 * (i % 3) + level * 0.1), [[0, css(mix(a, k, 0.8))], [0.6, css(a)], [0.86, css(a, 0.8)], [1, css(a, 0)]])); } }
    else if (motif === "aurora") { wash(line(0, Y(-1), 0, Y(1), [css(mix(a, b, 0.3)), css(b)])); for (let i = 0; i < 4; i++) { const x = ((i * 0.75 + t * 0.35) % 3 + 3) % 3 - 1.5, lean = 0.28 * Math.sin(t + i), col = i % 2 ? a : k; wash(line(X(x - 0.34), Y(lean), X(x + 0.34), Y(-lean), [css(col, 0), css(col, 0.85), css(col, 0)])); } }
    else if (motif === "ripples") { wash(css(a)); const go = t * 0.38; for (let i = 5; i >= 0; i--) { const q = (i + go % 1) * 0.52 * r + 1, col = (i - Math.floor(go)) % 2 === 0 ? b : mix(a, k, 0.5); c.fillStyle = round(u, u, q, [[0, css(col)], [0.82, css(col)], [1, css(col, 0)]]); c.beginPath(); c.arc(u, u, q, 0, 7); c.fill(); } }
    else if (motif === "spiral" && c.createConicGradient) { const g = c.createConicGradient(t, u, u), m = mix(a, b, 0.5), turn = [a, m, b, m, k, a, m, b, m, k, a, m, b, m, a]; turn.forEach((col, i) => g.addColorStop(i / (turn.length - 1), css(col))); wash(g); }
    else { wash(line(X(-0.5), Y(-1), X(0.5), Y(1), [css(a), css(b)])); if (motif === "sparks") for (let i = 0; i < 26; i++) { const x = Math.sin(i * 12.9898) * 0.95 + 0.05 * Math.sin(t + i), y = (((Math.sin(i * 78.233) - t * (0.10 + 0.05 * (i % 3)) + 1) % 2) + 2) % 2 - 1; c.fillStyle = css(k, 0.25 + 0.75 * (0.5 + 0.5 * Math.sin(t * 3 + i * 2.4)) ** 2); c.beginPath(); c.arc(X(x), Y(y), r * (0.022 + 0.02 * (i % 3)), 0, 7); c.fill(); } }
    wash(round(X(-0.25), Y(-0.35), r * 1.5, [[0.55, "rgb(0 0 0 / 0)"], [1, "rgb(0 0 0 / 0.26)"]])); wash(round(X(-0.26), Y(-0.46), r * 0.55, [[0, "rgb(255 255 255 / 0.42)"], [1, "rgb(255 255 255 / 0)"]]));
    c.restore();
    if (!filled && energy > 0.01) { c.strokeStyle = css(mix(a, b, 0.4), energy); c.lineWidth = w * 0.006; c.lineCap = "round"; c.beginPath(); for (let i = 0; i < 60; i++) { const v = heard[Math.min(i, 59 - i)] || 0, x = i * Math.PI / 30 - Math.PI / 2, far = 0.862 + 0.11 * v; c.moveTo(u + u * 0.85 * Math.cos(x), u + u * 0.85 * Math.sin(x)); c.lineTo(u + u * far * Math.cos(x), u + u * far * Math.sin(x)); } c.stroke(); }
  };
}
