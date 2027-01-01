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
import com.botillon.flowscribe.data.BubbleShape
import com.botillon.flowscribe.data.Motif
import kotlinx.coroutines.delay

/** Ce téléphone sait-il dessiner un liquide (Android 13 et plus) ? */
val liquidPossible: Boolean by lazy { Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && runCatching { RuntimeShader(liquidCode(Look(Motif.INK, BubbleShape.CIRCLE, 1f), false)) }.onFailure { android.util.Log.e("OpenFlowLiquid", "FATAL liquide : ${it.message}") }.isSuccess }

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
fun Liquid(modifier: Modifier, colors: Triple<Color, Color, Color>, time: () -> Float, level: () -> Float, energy: () -> Float, filled: Boolean = false, look: Look = LocalLook.current.let { Look(it.flow, it.orbShape, it.flowSway) }, posed: Boolean = false) {
    // Une image qui ne bouge pas se peint à la main : rien à préparer pour la carte graphique.
    if (posed || !liquidPossible || Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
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
    private var made = ""
    private lateinit var shader: RuntimeShader
    private val paint = Paint()
    fun draw(c: android.graphics.Canvas, w: Float, h: Float, colors: Triple<Color, Color, Color>, time: Float, level: Float, energy: Float, filled: Boolean, look: Look) {
        val code = liquidCode(look, filled)
        if (code !== made) { shader = RuntimeShader(code); made = code }
        fun put(name: String, k: Color) = shader.setFloatUniform(name, k.red, k.green, k.blue)
        shader.setFloatUniform("size", w, h)
        for ((name, v) in arrayOf("time" to time, "level" to level, "energy" to energy, "sway" to look.sway)) shader.setFloatUniform(name, v)
        put("a", colors.first); put("b", colors.second); put("k", colors.third)
        paint.shader = shader
        c.drawRect(0f, 0f, w, h, paint)
    }
}

private val codes = java.util.concurrent.ConcurrentHashMap<Int, String>()

/**
 * Le dessin d'une seule animation et d'une seule forme. Écrites en constantes, elles laissent le compilateur d'Android
 * retirer toutes les autres : il prépare un programme court, et l'écran s'ouvre sans attendre.
 */
private fun liquidCode(look: Look, filled: Boolean): String {
    // Remplie, la goutte est découpée par l'appelant : sa forme ne compte pas ici.
    val form = if (filled) 0 else look.form.ordinal
    return codes.getOrPut(look.motif.ordinal * 100 + form * 2 + if (filled) 1 else 0) {
        LIQUID_BODY.replace(CHOICES, "uniform float time, level, energy, sway;\nconst float filled = ${if (filled) 1 else 0}.0;\nconst float kind = ${look.motif.ordinal}.0;\nconst float form = $form.0;") + """
half4 main(float2 at) {
    float unit = min(size.x, size.y) * 0.5;
    return half4(scene((at - size * 0.5) / unit, 1.5 / unit));
}
"""
    }
}
private const val CHOICES = "uniform float time, level, energy, filled, kind, form, sway;"
