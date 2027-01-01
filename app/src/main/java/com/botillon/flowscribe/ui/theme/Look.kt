package com.botillon.flowscribe.ui.theme

import android.graphics.BitmapFactory
import android.graphics.Paint
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import com.botillon.flowscribe.data.AppSettings
import com.botillon.flowscribe.data.BubbleShape
import com.botillon.flowscribe.data.Figure
import com.botillon.flowscribe.data.FigureKind
import com.botillon.flowscribe.data.Motif
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin

// ── Couleurs ──

/** « #7a52e0 », avec ou sans dièse ; rien d'autre n'est accepté. */
fun hexOrNull(text: String): Color? = text.trim().removePrefix("#").takeIf { it.length == 6 && it.all { c -> c.isDigit() || c.lowercaseChar() in 'a'..'f' } }?.let { Color(0xFF000000 or it.toLong(16)) }
fun hex(c: Color): String = "#%02x%02x%02x".format((c.red * 255 + 0.5f).toInt(), (c.green * 255 + 0.5f).toInt(), (c.blue * 255 + 0.5f).toInt())

/** Les trois couleurs de la pastille : celles de l'utilisateur, sinon celles du nuancier. */
fun AppSettings.bubbleInks(): Triple<Color, Color, Color> {
    val own = bubbleColors.mapNotNull(::hexOrNull)
    return if (own.size == 3) Triple(own[0], own[1], own[2]) else Triple(Color(bubbleAccent.glow), Color(bubbleAccent.deep), Color(bubbleAccent.base))
}

// ── Formes ──

/** Le contour, de 0 à 1, comme outline() dans tools/liquid.glsl. */
fun outline(form: BubbleShape, t: Float): Float {
    val c = cos(t); val s = sin(t)
    return when (form) {
        BubbleShape.CIRCLE -> 1f
        BubbleShape.SQUIRCLE -> 0.8409f / (c * c * c * c + s * s * s * s).pow(0.25f)
        BubbleShape.DROP -> (1 + 0.30f * cos(t - PI.toFloat() / 4).coerceAtLeast(0f).pow(7)) / 1.30f
        BubbleShape.HEXAGON -> { val sixth = PI.toFloat() / 3; val q = (t + sixth / 2).mod(sixth) - sixth / 2; 0.82f * 0.8660f / cos(q) + 0.18f }
        BubbleShape.FLOWER -> (1 + 0.15f * cos(6 * t)) / 1.15f
        BubbleShape.COOKIE -> (1 + 0.045f * cos(12 * t)) / 1.045f
        BubbleShape.DIAMOND -> 1 / (abs(c).pow(1.45f) + abs(s).pow(1.45f)).pow(0.6897f)
        BubbleShape.PEBBLE -> (1 + 0.08f * cos(2 * t + 0.6f) + 0.06f * cos(3 * t - 0.9f)) / 1.12f
    }
}

private fun trace(center: Offset, step: Int = 3, radius: (Float) -> Float) = Path().apply {
    for (d in 0 until 360 step step) {
        val t = d * PI.toFloat() / 180; val r = radius(t)
        if (d == 0) moveTo(center.x + r * cos(t), center.y + r * sin(t)) else lineTo(center.x + r * cos(t), center.y + r * sin(t))
    }
    close()
}

private class Drop(private val form: BubbleShape) : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline = Outline.Generic(trace(Offset(size.width / 2, size.height / 2), 2) { size.minDimension / 2 * outline(form, it) })
}
private val drops = BubbleShape.entries.associateWith { Drop(it) as Shape }
fun BubbleShape.shape(): Shape = drops.getValue(this)

// ── La même goutte sans le moteur d'Android 13 : peinte à la main, en entier ──

class Look(val motif: Motif, val form: BubbleShape, val sway: Float)

/** @param filled remplit le cadre ; l'appelant découpe la forme. */
fun DrawScope.paintDrop(look: Look, colors: Triple<Color, Color, Color>, time: Float, level: Float, energy: Float, filled: Boolean) {
    val (a, b, k) = colors
    val unit = size.minDimension / 2
    if (!filled) {
        val reach = unit * (0.84f + level * 0.14f)
        drawCircle(Brush.radialGradient(0.70f to a.copy(alpha = 0.16f + energy * 0.10f + level * 0.34f), 1f to a.copy(alpha = 0f), center = center, radius = reach), reach)
    }
    val edge = if (filled) Path().apply { addRect(androidx.compose.ui.geometry.Rect(Offset.Zero, size)) } else trace(center) { t ->
        val wave = sin(t * 3 + time * 1.3f) + 0.6f * sin(t * 5 - time * 1.9f) + 0.35f * sin(t * 8 + time * 2.7f)
        unit * ((0.70f + level * 0.09f) * outline(look.form, t) + look.sway * (0.012f + energy * 0.014f + level * 0.040f) * wave)
    }
    val r = unit * if (filled) 1f else 0.8f
    clipPath(edge) {
        inner(look.motif, a, b, k, r, time * 0.55f, level)
        // Le verre : plus sombre en bas, éclairé d'en haut à gauche.
        drawRect(Brush.radialGradient(0.55f to Color.Transparent, 1f to Color.Black.copy(alpha = 0.26f), center = center + Offset(-r * 0.25f, -r * 0.35f), radius = r * 1.5f))
        drawRect(Brush.radialGradient(0f to Color.White.copy(alpha = 0.42f), 1f to Color.Transparent, center = center + Offset(-r * 0.26f, -r * 0.46f), radius = r * 0.55f))
    }
    if (!filled) drawPath(edge, Brush.linearGradient(listOf(Color.White.copy(alpha = 0.55f), Color.White.copy(alpha = 0.04f), Color.White.copy(alpha = 0.22f)), center - Offset(r * 0.6f, r), center + Offset(r * 0.6f, r)), style = Stroke(unit * 0.018f))
}

private fun DrawScope.inner(motif: Motif, a: Color, b: Color, k: Color, r: Float, t: Float, level: Float) {
    fun at(x: Float, y: Float) = center + Offset(x * r, y * r)
    fun blob(c: Color, where: Offset, wide: Float, strong: Float = 1f) = drawRect(Brush.radialGradient(0f to c.copy(alpha = strong), 0.45f to c.copy(alpha = strong * 0.75f), 1f to c.copy(alpha = 0f), center = where, radius = wide * r))
    when (motif) {
        Motif.INK -> {
            drawRect(Brush.linearGradient(listOf(a, b), at(-0.8f, -0.9f), at(0.9f, 0.9f)))
            val grow = 1 + level * 0.25f
            blob(b, at(0.65f * sin(t + 1), 0.55f * cos(t * 0.8f)), 0.95f * grow); blob(a, at(0.7f * cos(t * 0.9f + 2), 0.6f * sin(t * 1.1f)), 0.85f)
            blob(k, at(0.6f * sin(t * 1.2f + 3.5f), 0.65f * cos(t * 0.7f + 1)), 0.62f * grow, 0.85f); blob(b, at(0.5f * cos(t * 1.3f + 5), 0.7f * sin(t * 0.9f + 2)), 0.5f, 0.8f)
        }
        Motif.WAVES -> {
            drawRect(Brush.verticalGradient(listOf(lerp(a, k, 0.15f), a), at(0f, -1f).y, at(0f, 0.6f).y))
            val top = 0.16f - level * 0.55f
            fun sea(line: (Float) -> Float) = Path().apply { moveTo(at(-1.6f, 1.6f).x, at(0f, 1.6f).y); for (i in 0..32) { val x = -1.6f + i * 0.1f; val p = at(x, line(x)); lineTo(p.x, p.y) }; lineTo(at(1.6f, 0f).x, at(0f, 1.6f).y); close() }
            drawPath(sea { x -> top - 0.06f + 0.09f * sin(x * 3.3f + t * 2.6f) + 0.05f * sin(x * 6.3f - t * 3.4f) }, lerp(a, k, 0.55f))
            drawPath(sea { x -> top + 0.09f * sin(x * 3.3f + t * 2.6f) + 0.05f * sin(x * 6.3f - t * 3.4f) }, b)
            drawPath(sea { x -> top + 0.26f + 0.08f * sin(x * 4.2f - t * 2.1f + 1) }, lerp(b, k, 0.28f).copy(alpha = 0.8f))
        }
        Motif.LAVA -> {
            drawRect(b)
            for (i in 0 until 6) { val p = at(0.62f * sin(t * (0.55f + 0.13f * i) + i * 2.1f), 0.62f * cos(t * (0.47f + 0.11f * i) + i * 1.3f)); val w = r * (0.30f + 0.05f * (i % 3) + level * 0.10f); drawCircle(Brush.radialGradient(0f to lerp(a, k, 0.8f), 0.6f to a, 0.86f to a.copy(alpha = 0.8f), 1f to a.copy(alpha = 0f), center = p, radius = w), w, p) }
        }
        Motif.AURORA -> {
            drawRect(Brush.verticalGradient(listOf(lerp(a, b, 0.3f), b), at(0f, -1f).y, at(0f, 1f).y))
            for (i in 0 until 4) { val x = ((i * 0.75f + t * 0.35f).mod(3f)) - 1.5f; val lean = 0.28f * sin(t + i); val c = if (i % 2 == 0) k else a
                drawRect(Brush.linearGradient(0f to c.copy(alpha = 0f), 0.5f to c.copy(alpha = 0.85f), 1f to c.copy(alpha = 0f), start = at(x - 0.34f, lean), end = at(x + 0.34f, -lean))) }
        }
        Motif.RIPPLES -> {
            drawRect(a)
            val step = 0.52f
            for (i in 5 downTo 0) { val w = (i + (t * 0.38f).mod(1f)) * step; val c = if ((i - (t * 0.38f).toInt()).mod(2) == 0) b else lerp(a, k, 0.5f); drawCircle(Brush.radialGradient(0f to c, 0.82f to c, 1f to c.copy(alpha = 0f), center = center, radius = (w * r).coerceAtLeast(1f)), w * r) }
        }
        Motif.SPIRAL -> rotate((t * 50) % 360) { val m = lerp(a, b, 0.5f); drawCircle(Brush.sweepGradient(listOf(a, m, b, m, k, a, m, b, m, k, a, m, b, m, a), center), r * 1.6f) }
        Motif.SPARKS -> {
            drawRect(Brush.verticalGradient(listOf(a, b), at(0f, -1f).y, at(0f, 1f).y))
            for (i in 0 until 26) { val x = sin(i * 12.9898f) * 0.95f + 0.05f * sin(t + i); val y = (sin(i * 78.233f) - t * (0.10f + 0.05f * (i % 3)) + 1).mod(2f) - 1; val lit = (0.5f + 0.5f * sin(t * 3 + i * 2.4f)).pow(2); drawCircle(k.copy(alpha = 0.25f + 0.75f * lit), r * (0.022f + 0.02f * (i % 3)) * (1 + level), at(x, y)) }
        }
        Motif.PLAIN -> drawRect(Brush.linearGradient(listOf(a, b), at(-0.7f, -0.9f), at(0.7f, 0.9f), TileMode.Clamp))
    }
}

// ── Dessins ──

object Pictures {
    fun file(ctx: android.content.Context, name: String) = File(ctx.filesDir, "figure_$name.png")
    fun load(ctx: android.content.Context, name: String): ImageBitmap? = runCatching { BitmapFactory.decodeFile(file(ctx, name).path)?.asImageBitmap() }.getOrNull()
}

/** Un tracé de symbole, sur 256 unités. */
fun symbolPath(data: String): Path? = runCatching { PathParser().parsePathString(data).toPath() }.getOrNull()

/** Le dessin choisi, centré, sur [wide] points. */
fun DrawScope.figure(f: Figure, path: Path?, picture: ImageBitmap?, ink: Color, wide: Float) {
    when (f.kind) {
        FigureKind.SYMBOL -> if (path != null) withTransform({ translate(center.x - wide / 2, center.y - wide / 2); scale(wide / 256, wide / 256, Offset.Zero) }) { drawPath(path, ink) }
        FigureKind.EMOJI -> drawIntoCanvas { c ->
            val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER; textSize = wide * 0.86f; color = android.graphics.Color.rgb((ink.red * 255).toInt(), (ink.green * 255).toInt(), (ink.blue * 255).toInt()); typeface = android.graphics.Typeface.DEFAULT_BOLD }
            val w = p.measureText(f.value); val most = wide * 1.25f
            if (w > most) p.textSize *= most / w
            c.nativeCanvas.drawText(f.value, center.x, center.y - (p.ascent() + p.descent()) / 2, p)
        }
        FigureKind.PICTURE -> if (picture != null) { val w = (wide * 1.2f).toInt(); drawImage(picture, dstOffset = IntOffset((center.x - w / 2f).toInt(), (center.y - w / 2f).toInt()), dstSize = IntSize(w, w)) }
        else -> Unit
    }
}

@Composable
fun FigureImage(f: Figure, ink: Color, wide: Dp, modifier: Modifier = Modifier) {
    val ctx = LocalContext.current
    val path = remember(f.path) { if (f.kind == FigureKind.SYMBOL) symbolPath(f.path) else null }
    val picture by produceState<ImageBitmap?>(null, f.value, f.kind) { value = if (f.kind == FigureKind.PICTURE) withContext(Dispatchers.IO) { Pictures.load(ctx, f.value) } else null }
    Canvas(modifier.size(wide)) { figure(f, path, picture, ink, size.minDimension) }
}
