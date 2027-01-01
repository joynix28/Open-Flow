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
val liquidPossible: Boolean by lazy { Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && runCatching { RuntimeShader(LIQUID) }.onFailure { android.util.Log.e("OpenFlowLiquid", "FATAL liquide : ${it.message}") }.isSuccess }

/** Le temps du liquide : vif pendant la dictée, lent au repos, arrêté si les animations le sont. */
@Composable
fun rememberFlow(lively: Boolean, idle: Boolean, pace: Float = LocalLook.current.flowSpeed): () -> Float {
    var time by remember { mutableFloatStateOf(3f) }
    val still = LocalMotion.current.still
    val saving = rememberPowerSaving()
    val speed by rememberUpdatedState((if (lively) 1.5f else 0.45f) * pace)
    LaunchedEffect(lively, idle, still, saving, pace > 0.01f) {
        // Peinte à la main (Android 9 à 12), elle se pose au repos : l'écran ne coûte alors rien.
        if (still || pace <= 0.01f || !lively && (!idle || saving || !liquidPossible)) return@LaunchedEffect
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
fun Liquid(modifier: Modifier, colors: Triple<Color, Color, Color>, time: () -> Float, level: () -> Float, energy: () -> Float, filled: Boolean = false, look: Look = LocalLook.current.let { Look(it.flow, it.orbShape, it.flowSway) }) {
    if (!liquidPossible || Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
        Spacer(modifier.drawBehind { paintDrop(look, colors, time(), level(), energy(), filled) })
        return
    }
    val brush = remember { Brush33() }
    Spacer(modifier.drawBehind {
        drawIntoCanvas { c -> brush.draw(c.nativeCanvas, size.width, size.height, colors, time(), level(), energy(), filled, look) }
    })
}

@RequiresApi(Build.VERSION_CODES.TIRAMISU)
private class Brush33 {
    private val shader = RuntimeShader(LIQUID)
    private val paint = Paint()
    fun draw(c: android.graphics.Canvas, w: Float, h: Float, colors: Triple<Color, Color, Color>, time: Float, level: Float, energy: Float, filled: Boolean, look: Look) {
        fun put(name: String, k: Color) = shader.setFloatUniform(name, k.red, k.green, k.blue)
        shader.setFloatUniform("size", w, h)
        for ((name, v) in arrayOf("time" to time, "level" to level, "energy" to energy, "filled" to if (filled) 1f else 0f, "kind" to look.motif.ordinal.toFloat(), "form" to look.form.ordinal.toFloat(), "sway" to look.sway)) shader.setFloatUniform(name, v)
        put("a", colors.first); put("b", colors.second); put("k", colors.third)
        paint.shader = shader
        c.drawRect(0f, 0f, w, h, paint)
    }
}

private const val LIQUID = LIQUID_BODY + """
half4 main(float2 at) {
    float unit = min(size.x, size.y) * 0.5;
    return half4(scene((at - size * 0.5) / unit, 1.5 / unit));
}
"""
