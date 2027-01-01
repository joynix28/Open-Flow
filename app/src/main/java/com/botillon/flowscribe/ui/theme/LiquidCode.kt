package com.botillon.flowscribe.ui.theme

// Écrit par tools/generate.py depuis tools/liquid.glsl
internal const val LIQUID_BODY = """
// Le liquide d'Open Flow, écrit une seule fois : generate.py le donne à Android (AGSL) et au web, ordinateur et iPhone (WebGL).
uniform float2 size;
uniform float time, level, energy, filled, kind, form, sway;
uniform float3 a, b, k;

// Le contour, de 0 à 1, pour chaque angle. Les mêmes formules sont dans Look.kt et liquid.js.
float outline(float t) {
    float c = cos(t), s = sin(t);
    if (form < 0.5) return 1.0;
    if (form < 1.5) return 0.8409 / pow(c * c * c * c + s * s * s * s, 0.25);
    if (form < 2.5) return (1.0 + 0.30 * pow(max(cos(t - 0.7854), 0.0), 7.0)) / 1.30;
    if (form < 3.5) { float q = mod(t + 0.5236, 1.0472) - 0.5236; return mix(0.8660 / cos(q), 1.0, 0.18); }
    if (form < 4.5) return (1.0 + 0.15 * cos(6.0 * t)) / 1.15;
    if (form < 5.5) return (1.0 + 0.045 * cos(12.0 * t)) / 1.045;
    if (form < 6.5) return 1.0 / pow(pow(abs(c), 1.45) + pow(abs(s), 1.45), 0.6897);
    return (1.0 + 0.08 * cos(2.0 * t + 0.6) + 0.06 * cos(3.0 * t - 0.9)) / 1.12;
}

// Ce qui bouge dedans : deux valeurs de 0 à 1, qui mélangent les trois couleurs.
float2 inner(float2 p, float t) {
    float r = length(p), an = atan(p.y, p.x + 0.00001);
    if (kind < 0.5) { // Encre
        float2 q = p * 1.35;
        q += 0.55 * float2(sin(q.y * 1.9 + t), cos(q.x * 1.7 - t * 0.8));
        q += 0.38 * float2(sin(q.y * 2.6 - t * 1.3 + 1.7), cos(q.x * 2.9 + t * 1.1));
        q += (0.22 + level * 0.22) * float2(sin(q.y * 4.1 + t * 1.9), cos(q.x * 3.7 - t * 1.6));
        return float2(0.5 + 0.5 * sin(q.x * 1.6 + q.y * 1.2), 0.5 + 0.5 * sin(q.x * 1.1 - q.y * 2.1 + 1.2));
    }
    if (kind < 1.5) { // Vagues : le niveau monte avec la voix
        float top = 0.16 - level * 0.55;
        float one = top + 0.09 * sin(p.x * 3.3 + t * 2.6) + 0.05 * sin(p.x * 6.3 - t * 3.4);
        float two = top + 0.26 + 0.08 * sin(p.x * 4.2 - t * 2.1 + 1.0);
        return float2(smoothstep(-0.02, 0.03, p.y - one) * 0.72 + 0.10, 0.50 * smoothstep(-0.02, 0.03, p.y - two) + 0.45 * smoothstep(0.05, 0.0, abs(p.y - one)));
    }
    if (kind < 2.5) { // Lave : des bulles qui se collent
        float sum = 0.0;
        for (int i = 0; i < 6; i++) {
            float n = float(i);
            float2 d = p - 0.62 * float2(sin(t * (0.55 + 0.13 * n) + n * 2.1), cos(t * (0.47 + 0.11 * n) + n * 1.3));
            sum += (0.045 + 0.035 * level) / (dot(d, d) + 0.02);
        }
        return float2(smoothstep(0.45, 0.95, sum), smoothstep(0.9, 2.6, sum));
    }
    if (kind < 3.5) { // Aurore : des rideaux
        float x = p.x + 0.24 * sin(p.y * 2.1 + t);
        return float2(0.5 + 0.5 * sin(x * 4.6 + t * 1.3 + 1.4 * sin(p.y * 1.5 - t * 0.7)), (0.5 + 0.5 * sin(x * 7.5 - t * 1.9 + 1.0)) * smoothstep(0.95, -0.5, p.y));
    }
    if (kind < 4.5) // Ondes : des cercles qui partent du centre
        return float2(0.5 + 0.42 * sin(r * 12.0 - t * 4.6 - level * 3.0), 0.5 + 0.5 * sin(r * 6.0 - t * 2.3));
    if (kind < 5.5) { // Spirale
        float calm = smoothstep(0.0, 0.3, r);
        return float2(0.5 + 0.5 * calm * sin(an * 3.0 + r * 6.0 - t * 2.6), 0.5 + 0.5 * calm * sin(an * 2.0 - r * 5.0 + t * 1.7));
    }
    if (kind < 6.5) { // Étincelles
        float2 q = p * 5.2 + float2(0.25 * sin(t * 0.7), t * 0.75), cell = floor(q);
        float seed = fract(sin(dot(cell, float2(12.9898, 78.233))) * 43758.5453);
        float2 off = 0.28 * float2(sin(seed * 40.0), cos(seed * 71.0));
        float star = smoothstep(0.24, 0.02, length(fract(q) - 0.5 - off)) * step(0.35, seed) * pow(0.5 + 0.5 * sin(t * 3.0 + seed * 40.0), 2.0);
        return float2(0.5 + 0.45 * p.y, 0.50 + 0.9 * star);
    }
    return float2(0.5 + 0.5 * dot(p, float2(0.6, 0.8)), 0.0); // Uni
}

// p : de -1 à 1, y vers le bas. px : l'épaisseur d'un point. Rend une couleur déjà multipliée par son opacité.
float4 scene(float2 p, float px) {
    float r = length(p), an = atan(p.y, p.x + 0.00001);
    float wave = sin(an * 3.0 + time * 1.3) + 0.6 * sin(an * 5.0 - time * 1.9) + 0.35 * sin(an * 8.0 + time * 2.7);
    float edge = mix((0.70 + level * 0.09) * outline(an) + sway * (0.012 + energy * 0.014 + level * 0.040) * wave, 1.5, filled);
    float d = r - edge, inside = smoothstep(px, -px, d);
    float2 m = clamp(inner(p * mix(1.0 / 0.8, 1.0, filled), time * 0.55), 0.0, 1.4);
    float3 c = mix(a, b, smoothstep(0.12, 0.88, m.x));
    c = mix(c, k, clamp(smoothstep(0.52, 1.0, m.y) * 0.75 + max(m.y - 1.0, 0.0), 0.0, 1.0));
    if (kind < 0.5) c += 0.10 * pow(max(1.0 - abs(m.x - m.y) * 2.4, 0.0), 3.0);
    // Le verre : bombé, plus sombre en bas, éclairé d'en haut à gauche.
    float body = clamp(r / mix(edge, 1.0, filled), 0.0, 1.0), z = sqrt(max(1.0 - body * body, 0.0));
    float facing = dot(normalize(float3(p / max(edge, 0.001), z) + 0.0001), normalize(float3(-0.45, -0.72, 0.55)));
    c *= 0.80 + 0.30 * clamp(facing, 0.0, 1.0);
    float2 s = (p - float2(-0.20, -0.36) * mix(1.0, 1.25, filled)) * float2(1.5, 2.6);
    c += 0.34 * exp(-dot(s, s) * 5.0);
    float2 way = normalize(p + 0.0001);
    c += smoothstep(0.80, 1.0, body) * (0.34 * pow(max(dot(way, normalize(float2(-0.5, -0.85))), 0.0), 2.0) + 0.20 * pow(max(dot(way, normalize(float2(0.5, 0.85))), 0.0), 3.0));
    // La lueur autour bat avec la voix et s'éteint avant le bord du cadre.
    float halo = exp(-max(d, 0.0) * (9.0 - level * 4.0)) * (0.16 + energy * 0.16 + level * 0.42) * smoothstep(0.99, 0.81, r) * (1.0 - filled);
    float alpha = max(inside, halo);
    return float4(mix(mix(a, k, clamp(m.x, 0.0, 1.0)), clamp(c, 0.0, 1.0), inside) * alpha, alpha);
}
"""
