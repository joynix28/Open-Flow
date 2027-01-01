package com.botillon.flowscribe.service

import android.content.Context
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.os.Build
import androidx.annotation.DrawableRes
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import com.botillon.flowscribe.R
import com.botillon.flowscribe.data.AppSettings
import com.botillon.flowscribe.data.Palette
import com.botillon.flowscribe.data.WidgetLook
import com.botillon.flowscribe.ui.theme.hexOrNull
import com.botillon.flowscribe.ui.theme.scheme

/** Les couleurs d'un widget : celles de l'application, ou celles du fond d'écran si l'application les suit. */
class Ink(ctx: Context, val s: AppSettings) {
    val dark = ctx.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES
    private val k = scheme(s.palette, dark, s.customHue)
    private val wall = s.palette == Palette.DYNAMIC && Build.VERSION.SDK_INT >= 31
    private val vivid = s.widgetLook == WidgetLook.VIVID
    /** Fond, accent et texte choisis à la main : ils passent avant tout le reste. */
    private val own = s.widgetColors.mapNotNull(::hexOrNull).takeIf { it.size == 3 }
    private fun pick(id: Int, ours: Color, ctx: Context): Color = if (own != null) when (id) {
        R.color.widget_bg -> own[0]; R.color.widget_accent -> own[1]; R.color.widget_text -> own[2]
        R.color.widget_muted -> own[2].copy(alpha = 0.72f); R.color.widget_soft -> lerp(own[0], own[1], 0.22f)
        else -> if (own[1].luminance() > 0.45f) Color(0xFF161616) else Color.White
    } else if (wall) Color(ctx.getColor(id)) else ours
    val accent = pick(R.color.widget_accent, k.primary, ctx)
    val second = if (own != null) lerp(accent, own[0], 0.35f) else if (wall) lerp(accent, Color(ctx.getColor(R.color.widget_soft)), 0.35f) else k.tertiary
    val onAccent = pick(R.color.widget_on_accent, k.onPrimary, ctx)
    val pane = pick(R.color.widget_bg, k.surfaceContainerLow, ctx)
    val soft = if (vivid) onAccent.copy(alpha = 0.16f) else pick(R.color.widget_soft, k.secondaryContainer, ctx).copy(alpha = 0.85f)
    val text = if (vivid) onAccent else pick(R.color.widget_text, k.onSurface, ctx)
    val muted = if (vivid) onAccent.copy(alpha = 0.78f) else pick(R.color.widget_muted, k.onSurfaceVariant, ctx)
    val isVivid = vivid
}

/** Les widgets sont peints ici : le système ne sait afficher que des images et du texte. */
object WidgetArt {
    private fun paint(block: Paint.() -> Unit = {}) = Paint(Paint.ANTI_ALIAS_FLAG or Paint.DITHER_FLAG).apply(block)

    /** Le fond : une plaque de verre teintée, éclairée d'en haut. */
    fun pane(ctx: Context, ink: Ink, wDp: Int, hDp: Int): Bitmap {
        val density = ctx.resources.displayMetrics.density.coerceAtMost(2.25f)
        // Jamais plus de 1,2 million de points : le système refuse les widgets trop lourds.
        val fit = kotlin.math.sqrt(1_200_000f / (wDp * hDp * density * density)).coerceAtMost(1f)
        val u = density * fit
        val w = (wDp * u).toInt().coerceAtLeast(8); val h = (hDp * u).toInt().coerceAtLeast(8)
        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        if (ink.s.widgetLook == WidgetLook.BARE) return out
        val c = Canvas(out)
        val box = RectF(0.5f, 0.5f, w - 0.5f, h - 0.5f)
        val r = (ink.s.widgetRound * u).coerceAtMost(minOf(w, h) / 2f)
        val alpha = if (ink.s.widgetLook == WidgetLook.SOLID) 1f else ink.s.widgetAlpha
        val base = if (ink.isVivid) ink.accent else ink.pane
        fun fill(shader: Shader) = c.drawRoundRect(box, r, r, paint { this.shader = shader })
        fill(LinearGradient(0f, 0f, w.toFloat(), h.toFloat(), base.copy(alpha = alpha).toArgb(), (if (ink.isVivid) ink.second else base).copy(alpha = alpha).toArgb(), Shader.TileMode.CLAMP))
        if (ink.s.widgetLook == WidgetLook.SOLID) return out
        val far = maxOf(w, h).toFloat()
        val strength = if (ink.isVivid) 0.30f else if (ink.dark) 0.34f else 0.24f
        fill(RadialGradient(w * 0.08f, -h * 0.1f, far * 0.75f, (if (ink.isVivid) Color.White else ink.accent).copy(alpha = strength).toArgb(), 0, Shader.TileMode.CLAMP))
        fill(RadialGradient(w * 1.02f, h * 1.1f, far * 0.7f, ink.second.copy(alpha = strength * 0.9f).toArgb(), 0, Shader.TileMode.CLAMP))
        // Reflet du haut, puis liseré clair qui s'éteint vers le bas.
        fill(LinearGradient(0f, 0f, 0f, h * 0.55f, Color.White.copy(alpha = if (ink.dark) 0.10f else 0.34f).toArgb(), 0, Shader.TileMode.CLAMP))
        val line = 1.1f * u
        box.inset(line / 2, line / 2)
        c.drawRoundRect(box, r, r, paint { style = Paint.Style.STROKE; strokeWidth = line; shader = LinearGradient(0f, 0f, 0f, h.toFloat(), Color.White.copy(alpha = if (ink.dark) 0.42f else 0.95f).toArgb(), Color.White.copy(alpha = 0.08f).toArgb(), Shader.TileMode.CLAMP) })
        return out
    }

    /** Un bouton de verre avec son pictogramme. @param on coloré, ou discret. */
    fun disc(ctx: Context, ink: Ink, @DrawableRes icon: Int, on: Boolean, red: Boolean = false, px: Int = 132, blank: Boolean = false): Bitmap {
        val out = Bitmap.createBitmap(px, px, Bitmap.Config.ARGB_8888)
        val c = Canvas(out)
        val m = px * 0.05f
        val r = px / 2f - m
        val p = px.toFloat()
        val from = if (red) Color(0xFFFF6A5E) else ink.accent
        val to = if (red) Color(0xFFC21D4A) else ink.second
        if (on) {
            c.drawCircle(p / 2, p / 2 + m * 0.6f, r, paint { color = 0; setShadowLayer(m, 0f, m * 0.4f, to.copy(alpha = 0.55f).toArgb()); shader = LinearGradient(0f, 0f, p, p, from.toArgb(), to.toArgb(), Shader.TileMode.CLAMP) })
            c.drawCircle(p / 2, p / 2, r, paint { shader = LinearGradient(p * 0.15f, 0f, p * 0.85f, p, if (ink.isVivid && !red) intArrayOf(Color.White.toArgb(), Color.White.copy(alpha = 0.82f).toArgb()) else intArrayOf(from.toArgb(), to.toArgb()), null, Shader.TileMode.CLAMP) })
        } else c.drawCircle(p / 2, p / 2, r, paint { color = ink.soft.toArgb() })
        // La lumière : une tache en haut, un filet sur le bord.
        c.drawCircle(p / 2, p / 2, r, paint { shader = RadialGradient(p * 0.36f, p * 0.18f, r * 0.95f, Color.White.copy(alpha = if (on) 0.42f else 0.20f).toArgb(), 0, Shader.TileMode.CLAMP) })
        c.drawCircle(p / 2, p / 2, r - 1.5f, paint { style = Paint.Style.STROKE; strokeWidth = px * 0.018f; shader = LinearGradient(0f, m, 0f, p - m, Color.White.copy(alpha = if (on) 0.85f else 0.45f).toArgb(), Color.White.copy(alpha = 0.06f).toArgb(), Shader.TileMode.CLAMP) })
        if (!blank) ctx.getDrawable(icon)?.mutate()?.apply {
            setTint((if (!on) ink.text else if (red) Color.White else if (ink.isVivid) ink.accent else ink.onAccent).toArgb())
            val i = (px * 0.29f).toInt()
            setBounds(i, i, px - i, px - i)
            draw(c)
        }
        return out
    }

    /** Sept jours en barres, le dernier en couleur. */
    fun week(ink: Ink, values: List<Int>, letters: List<String>, w: Int = 460, h: Int = 170): Bitmap {
        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(out)
        val top = (values.maxOrNull() ?: 0).coerceAtLeast(1)
        val step = w / values.size.toFloat()
        val wide = step * 0.46f
        val floor = h - 34f
        val label = paint { color = ink.muted.toArgb(); textSize = 22f; textAlign = Paint.Align.CENTER }
        values.forEachIndexed { i, v ->
            val x = step * (i + 0.5f)
            val tall = (floor - 6f) * v / top
            val bar = RectF(x - wide / 2, floor - tall.coerceAtLeast(wide * 0.35f), x + wide / 2, floor)
            val last = i == values.lastIndex
            c.drawRoundRect(bar, wide / 2, wide / 2, paint { shader = LinearGradient(0f, bar.top, 0f, floor, (if (last) ink.accent else ink.muted.copy(alpha = 0.55f)).toArgb(), (if (last) ink.second else ink.muted.copy(alpha = 0.20f)).toArgb(), Shader.TileMode.CLAMP) })
            c.drawText(letters[i], x, h - 6f, label)
        }
        return out
    }
}
