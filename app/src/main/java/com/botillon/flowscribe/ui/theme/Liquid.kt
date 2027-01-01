package com.botillon.flowscribe.ui.theme

import android.graphics.Paint
import android.graphics.RuntimeShader
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.foundation.layout.Spacer
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import kotlinx.coroutines.delay

/** Ce téléphone sait-il dessiner un liquide (Android 13 et plus) ? */
val liquidPossible: Boolean by lazy { Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && runCatching { RuntimeShader(LIQUID) }.isSuccess }

/** Le temps du liquide : vif pendant la dictée, lent au repos, arrêté si les animations le sont. */
@Composable
fun rememberFlow(lively: Boolean, idle: Boolean): () -> Float {
    var time by remember { mutableFloatStateOf(3f) }
    val still = LocalMotion.current.still
    val saving = rememberPowerSaving()
    val speed by rememberUpdatedState(if (lively) 1.5f else 0.45f)
    LaunchedEffect(lively, idle, still, saving) {
        if (still || !lively && (!idle || saving)) return@LaunchedEffect
        var last = 0L
        while (true) {
            withFrameNanos { now -> if (last != 0L) time += (now - last).coerceAtMost(80_000_000L) / 1e9f * speed; last = now }
            // Au repos, trente images par seconde suffisent à un mouvement lent.
            if (!lively) delay(24)
        }
    }
    return { time }
}

/**
 * Une goutte de verre où la couleur coule. Elle ondule et s'étire avec la voix.
 * @param filled remplit tout le cadre : la forme est alors découpée par l'appelant.
 */
@Composable
fun Liquid(modifier: Modifier, colors: Triple<Color, Color, Color>, time: () -> Float, level: () -> Float, energy: () -> Float, filled: Boolean = false) {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return
    val brush = remember { Brush33() }
    Spacer(modifier.drawBehind {
        drawIntoCanvas { c -> brush.draw(c.nativeCanvas, size.width, size.height, colors, time(), level(), energy(), filled) }
    })
}

@RequiresApi(Build.VERSION_CODES.TIRAMISU)
private class Brush33 {
    private val shader = RuntimeShader(LIQUID)
    private val paint = Paint()
    fun draw(c: android.graphics.Canvas, w: Float, h: Float, colors: Triple<Color, Color, Color>, time: Float, level: Float, energy: Float, filled: Boolean) {
        fun put(name: String, k: Color) = shader.setFloatUniform(name, k.red, k.green, k.blue)
        shader.setFloatUniform("size", w, h)
        shader.setFloatUniform("time", time)
        shader.setFloatUniform("level", level)
        shader.setFloatUniform("energy", energy)
        shader.setFloatUniform("filled", if (filled) 1f else 0f)
        put("a", colors.first); put("b", colors.second); put("k", colors.third)
        paint.shader = shader
        c.drawRect(0f, 0f, w, h, paint)
    }
}

private const val LIQUID = """
    uniform float2 size;
    uniform float time;
    uniform float level;
    uniform float energy;
    uniform float filled;
    uniform float3 a;
    uniform float3 b;
    uniform float3 k;

    half4 main(float2 at) {
        float unit = min(size.x, size.y) * 0.5;
        float2 p = (at - size * 0.5) / unit;
        float r = length(p);
        float an = atan(p.y, p.x + 0.00001);

        // Le bord : trois ondes qui ne reviennent jamais ensemble, plus hautes quand la voix est forte.
        float wave = sin(an * 3.0 + time * 1.3) + 0.6 * sin(an * 5.0 - time * 1.9) + 0.35 * sin(an * 8.0 + time * 2.7);
        float edge = mix(0.70 + level * 0.09 + (0.012 + energy * 0.014 + level * 0.040) * wave, 1.5, filled);
        float d = r - edge;
        float px = 1.5 / unit;
        float inside = smoothstep(px, -px, d);

        // La couleur : un champ plié sur lui-même, comme de l'encre dans l'eau.
        float2 q = p * 1.35;
        float t = time * 0.55;
        q += 0.55 * float2(sin(q.y * 1.9 + t), cos(q.x * 1.7 - t * 0.8));
        q += 0.38 * float2(sin(q.y * 2.6 - t * 1.3 + 1.7), cos(q.x * 2.9 + t * 1.1));
        q += (0.22 + level * 0.22) * float2(sin(q.y * 4.1 + t * 1.9), cos(q.x * 3.7 - t * 1.6));
        float f = 0.5 + 0.5 * sin(q.x * 1.6 + q.y * 1.2);
        float g = 0.5 + 0.5 * sin(q.x * 1.1 - q.y * 2.1 + 1.2);
        float3 c = mix(a, b, smoothstep(0.12, 0.88, f));
        c = mix(c, k, smoothstep(0.52, 1.0, g) * 0.75);
        c += 0.10 * pow(max(1.0 - abs(f - g) * 2.4, 0.0), 3.0);

        // Le verre : bombé, plus sombre en bas, éclairé d'en haut à gauche.
        float body = clamp(r / mix(edge, 1.0, filled), 0.0, 1.0);
        float z = sqrt(max(1.0 - body * body, 0.0));
        float3 n = float3(p / max(edge, 0.001), z);
        float facing = dot(normalize(n + 0.0001), normalize(float3(-0.45, -0.72, 0.55)));
        c *= 0.80 + 0.30 * clamp(facing, 0.0, 1.0);
        float2 s = (p - float2(-0.20, -0.36) * mix(1.0, 1.25, filled)) * float2(1.5, 2.6);
        c += 0.34 * exp(-dot(s, s) * 5.0);
        float rim = smoothstep(0.80, 1.0, body);
        c += rim * (0.34 * pow(max(dot(normalize(p + 0.0001), normalize(float2(-0.5, -0.85))), 0.0), 2.0) + 0.20 * pow(max(dot(normalize(p + 0.0001), normalize(float2(0.5, 0.85))), 0.0), 3.0));

        // La lueur autour, qui bat avec la voix et s'éteint avant le bord du cadre.
        float halo = exp(-max(d, 0.0) * (9.0 - level * 4.0)) * (0.16 + energy * 0.16 + level * 0.42) * smoothstep(1.0, 0.82, r) * (1.0 - filled);
        float alpha = max(inside, halo);
        float3 outc = mix(mix(a, k, f), clamp(c, float3(0.0), float3(1.0)), inside);
        return half4(half3(outc * alpha), half(alpha));
    }
"""
