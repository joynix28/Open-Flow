package com.botillon.flowscribe.service

import android.content.Context
import android.content.pm.ShortcutInfo
import android.content.pm.ShortcutManager
import android.graphics.Bitmap
import android.graphics.drawable.Icon
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import com.botillon.flowscribe.QuickActivity
import com.botillon.flowscribe.data.BubbleShape
import com.botillon.flowscribe.data.Figure
import com.botillon.flowscribe.data.FigureKind
import com.botillon.flowscribe.data.HomeIcon
import com.botillon.flowscribe.ui.theme.Look
import com.botillon.flowscribe.ui.theme.Pictures
import com.botillon.flowscribe.ui.theme.figure
import com.botillon.flowscribe.ui.theme.hexOrNull
import com.botillon.flowscribe.ui.theme.paintDrop
import com.botillon.flowscribe.ui.theme.symbolPath

/** Les symboles de Phosphor Icons, lus une seule fois, quand on ouvre l'atelier. */
object Symbols {
    class Symbol(val name: String, val words: String, val path: String)
    @Volatile private var kept: List<Symbol>? = null
    /** À appeler hors de l'écran. */
    fun all(ctx: Context): List<Symbol> = kept ?: runCatching {
        ctx.assets.open("symbols.txt").bufferedReader().useLines { l -> l.mapNotNull { r -> r.split('|', limit = 4).takeIf { it.size == 4 }?.let { Symbol(it[0], it[2], it[3]) } }.toList() }
    }.getOrDefault(emptyList()).also { kept = it }
    fun find(list: List<Symbol>, query: String): List<Symbol> {
        val w = java.text.Normalizer.normalize(query.lowercase(), java.text.Normalizer.Form.NFD).replace(Regex("\\p{Mn}+"), "").split(' ').filter { it.isNotBlank() }
        return if (w.isEmpty()) list else list.filter { s -> w.all { it in s.name || it in s.words } }.sortedWith(compareBy({ if (it.name.startsWith(w[0])) 0 else if (w[0] in it.name) 1 else 2 }, { it.name.length }))
    }
    fun figure(list: List<Symbol>, name: String) = list.firstOrNull { it.name == name }?.let { Figure(FigureKind.SYMBOL, it.name, it.path) } ?: Figure()
}

/** Les icônes de l'écran d'accueil que l'on dessine soi-même. Chacune lance un geste. */
object HomeIcons {
    enum class Done { ASKED, CHANGED, REFUSED }

    fun quick(i: HomeIcon) = Quick.entries.firstOrNull { it.name == i.does } ?: Quick.DICTATE
    fun colors(i: HomeIcon): Triple<Color, Color, Color> = i.colors.mapNotNull(::hexOrNull).let { c -> if (c.size == 3) Triple(c[0], c[1], c[2]) else Triple(Color(0xFFFF5A36), Color(0xFFC5341A), Color(0xFFFF8A65)) }

    /** 108 unités, dont les écrans d'accueil montrent les 72 du milieu. Le même dessin sert à l'aperçu. */
    fun draw(ctx: Context, i: HomeIcon, px: Int = 432): Bitmap {
        val out = Bitmap.createBitmap(px, px, Bitmap.Config.ARGB_8888)
        val ink = hexOrNull(i.ink) ?: Color.White
        val path = if (i.figure.kind == FigureKind.SYMBOL) symbolPath(i.figure.path) else null
        val picture = if (i.figure.kind == FigureKind.PICTURE) Pictures.load(ctx, i.figure.value) else null
        CanvasDrawScope().draw(Density(1f), LayoutDirection.Ltr, Canvas(out.asImageBitmap()), Size(px.toFloat(), px.toFloat())) {
            paintDrop(Look(i.motif, BubbleShape.CIRCLE, 0f), colors(i), 7.3f, 0.2f, 0f, filled = true)
            figure(i.figure, path, picture, ink, px * 0.42f * i.size)
        }
        // Sans dessin choisi : celui du geste.
        if (i.figure.kind == FigureKind.BASE) ctx.getDrawable(quick(i).icon)?.mutate()?.apply {
            val half = (px * 0.19f * i.size).toInt(); setTint(ink.toArgb()); setBounds(px / 2 - half, px / 2 - half, px / 2 + half, px / 2 + half); draw(android.graphics.Canvas(out))
        }
        return out
    }

    /** Déjà posée, elle change sur place ; sinon l'écran d'accueil demande où la mettre. */
    fun place(ctx: Context, i: HomeIcon): Done {
        val sm = ctx.getSystemService(ShortcutManager::class.java) ?: return Done.REFUSED
        return runCatching {
            val info = ShortcutInfo.Builder(ctx, i.id).setShortLabel(i.name.ifBlank { ctx.getString(quick(i).label) }).setIcon(Icon.createWithAdaptiveBitmap(draw(ctx, i)))
                .setIntent(QuickActivity.raw(ctx, quick(i)).setAction(android.content.Intent.ACTION_VIEW)).build()
            if (sm.pinnedShortcuts.any { it.id == i.id }) { sm.updateShortcuts(listOf(info)); Done.CHANGED }
            else if (sm.isRequestPinShortcutSupported && sm.requestPinShortcut(info, null)) Done.ASKED else Done.REFUSED
        }.getOrDefault(Done.REFUSED)
    }
}
