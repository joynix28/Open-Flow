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
  if (program) {
    const at = {}; for (const n of ["size", "time", "level", "energy", "filled", "kind", "form", "sway", "a", "b", "k", "heard"]) at[n] = g.getUniformLocation(program, n);
    return ({ colors: [a, b, k], motif = "ink", form = "circle", sway = 1, time, level = 0, energy = 0, heard = [] }) => {
      g.viewport(0, 0, canvas.width, canvas.height); g.clearColor(0, 0, 0, 0); g.clear(g.COLOR_BUFFER_BIT);
      g.uniform2f(at.size, canvas.width, canvas.height); g.uniform1f(at.time, time); g.uniform1f(at.level, level); g.uniform1f(at.energy, energy); g.uniform1f(at.filled, filled ? 1 : 0);
      g.uniform1f(at.kind, Math.max(0, MOTIFS.indexOf(motif))); g.uniform1f(at.form, Math.max(0, FORMS.indexOf(form))); g.uniform1f(at.sway, sway);
      g.uniform3fv(at.a, a); g.uniform3fv(at.b, b); g.uniform3fv(at.k, k); if (at.heard) g.uniform1fv(at.heard, Array.from({ length: 30 }, (_, i) => heard[i] || 0));
      g.drawArrays(g.TRIANGLES, 0, 3);
    };
  }
  // Sans carte graphique : la même forme, en dégradé.
  const c = canvas.getContext("2d");
  return ({ colors: [a, b], form = "circle", sway = 1, time, level = 0 }) => {
    if (!c) return;
    const w = canvas.width, r = w / 2, css = (x) => `rgb(${x.map((v) => v * 255).join()})`, fill = c.createLinearGradient(w * 0.2, w * 0.15, w * 0.85, w * 0.9);
    fill.addColorStop(0, css(a)); fill.addColorStop(1, css(b)); c.clearRect(0, 0, w, w); c.fillStyle = fill; c.beginPath();
    for (let d = 0; d <= 360; d += 2) { const x = d * Math.PI / 180, q = r * (filled ? 1.5 : (0.70 + level * 0.1) * outline(form, x) + sway * 0.02 * Math.sin(3 * x + time)); c.lineTo(r + q * Math.cos(x), r + q * Math.sin(x)); }
    c.closePath(); c.fill();
  };
}
