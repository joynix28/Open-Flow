package com.botillon.flowscribe.ui.components

import android.view.HapticFeedbackConstants
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.MutatePriority
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.selection.selectable
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.botillon.flowscribe.ui.theme.GlassState
import com.botillon.flowscribe.ui.theme.LocalMotion
import com.botillon.flowscribe.ui.theme.glass
import com.botillon.flowscribe.ui.theme.glassDrop
import com.botillon.flowscribe.ui.theme.glassSource
import com.botillon.flowscribe.ui.theme.lift
import com.botillon.flowscribe.ui.theme.rememberGlassState
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch
import kotlin.math.absoluteValue
import kotlin.math.exp
import kotlin.math.roundToInt

private val TALL = 66.dp
private val EDGE = 6.dp

/**
 * La barre de navigation, reprise de Yet Another Dialer : une plaque de verre, et une goutte qui vient sous le doigt,
 * le suit, s'étire quand il va vite et déforme ce qu'elle recouvre. Les pages défilent avec elle.
 */
@Composable
fun LiquidBar(pager: PagerState, tabs: List<Pair<Int, ImageVector>>, glass: GlassState, modifier: Modifier = Modifier, onTab: (Int) -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val calm = LocalMotion.current.still
    val view = LocalView.current
    val scope = rememberCoroutineScope()
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val density = LocalDensity.current
    val plate = rememberGlassState(glass.level)
    val bright = rememberGraphicsLayer()
    val tail = remember { Animatable(pager.currentPage.toFloat()) }
    /** Où est le doigt, en pages ; null quand il est levé. */
    var finger by remember { mutableStateOf<Float?>(null) }
    fun position() = (pager.currentPage + pager.currentPageOffsetFraction).coerceIn(0f, tabs.lastIndex.toFloat())

    // Les pages courent après le doigt, image par image : tenues, mais jamais brusques.
    LaunchedEffect(pager, calm) {
        snapshotFlow { finger != null }.collectLatest { held ->
            if (!held || calm) return@collectLatest
            // Un toucher bref va droit à sa page : il ne doit pas croiser un défilement qui commence.
            delay(70)
            if (finger == null) return@collectLatest
            pager.scroll(MutatePriority.Default) {
                var before = withFrameNanos { it }
                while (true) {
                    val to = finger ?: break
                    val now = withFrameNanos { it }
                    val ms = ((now - before) / 1_000_000f).coerceIn(1f, 50f)
                    before = now
                    scrollBy((to - position()) * (1f - exp(-ms / 34f)) * (pager.layoutInfo.pageSize + pager.layoutInfo.pageSpacing))
                }
            }
        }
    }
    LaunchedEffect(pager) { snapshotFlow { position() }.collectLatest { if (calm) tail.snapTo(it) else tail.animateTo(it, spring(0.78f, 300f)) } }
    LaunchedEffect(pager) { snapshotFlow { pager.currentPage }.drop(1).collect { if (finger != null) view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK) } }
    val moving by remember(calm) { derivedStateOf { !calm && (finger != null || pager.isScrollInProgress || (position() - tail.value).absoluteValue > 0.02f) } }
    val swell by animateFloatAsState(if (moving) 1f else 0f, tween(if (moving) 90 else 320), label = "swell")

    // Même limite que les barres d'Android : les noms restent sur une ligne.
    CompositionLocalProvider(LocalDensity provides Density(density.density, density.fontScale.coerceAtMost(1.2f))) {
        BoxWithConstraints(modifier.widthIn(max = 480.dp).fillMaxWidth().height(TALL)) {
            val wide = constraints.maxWidth.toFloat()
            val high = constraints.maxHeight.toFloat()
            val one = density.density
            val edge = EDGE.value * one
            val slot = (wide - 2 * edge) / tabs.size
            fun along(p: Float) = edge + slot * (p + 0.5f)
            fun place(x: Float) = ((if (rtl) wide - x else x) - edge) / slot - 0.5f
            fun box(): Rect {
                val head = along(position())
                val pull = (along(tail.value.coerceIn(0f, tabs.lastIndex.toFloat())) - head).coerceIn(-slot * 1.3f, slot * 1.3f)
                val long = pull.absoluteValue
                val w = slot - 2 * one + 14 * one * swell + long
                val h = (TALL.value - 12 + 18 * swell) * one * (1f - 0.14f * (long / slot).coerceAtMost(1f))
                val x = (head + pull / 2).let { if (rtl) wide - it else it }
                return Rect(Offset(x - w / 2, (high - h) / 2), Size(w, h))
            }
            var origin by remember { mutableStateOf(Offset.Zero) }
            val hole = remember { Path() }
            val row = Modifier.matchParentSize().padding(horizontal = EDGE)

            Box(
                Modifier.matchParentSize().onGloballyPositioned { origin = it.positionInRoot() }.pointerInput(rtl, slot, calm) {
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                        val home = pager.settledPage
                        var last = down.position.x
                        var moved = false
                        var up = false
                        down.consume()
                        finger = place(last).coerceIn(0f, tabs.lastIndex.toFloat())
                        view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                        try {
                            while (true) {
                                val c = awaitPointerEvent(PointerEventPass.Initial).changes.firstOrNull { it.id == down.id } ?: break
                                last = c.position.x
                                if ((last - down.position.x).absoluteValue > viewConfiguration.touchSlop) moved = true
                                c.consume()
                                if (!c.pressed) { up = true; break }
                                finger = place(last).coerceIn(0f, tabs.lastIndex.toFloat())
                            }
                        } finally {
                            finger = null
                            val to = if (up) place(last).coerceIn(0f, tabs.lastIndex.toFloat()).roundToInt() else home
                            if (up && !moved) onTab(to) else scope.launch { pager.animateScrollToPage(to, animationSpec = spring(0.82f, 420f)) }
                        }
                    }
                },
            ) {
                Box(Modifier.matchParentSize().lift(TALL / 2).glassSource(plate).glass(glass, TALL / 2, scheme.surfaceContainer, scheme.outlineVariant, veil = (glass.level.veil + 0.12f).coerceAtMost(0.8f)))
                Row(row.drawWithContent {
                    hole.rewind()
                    val b = box().translate(-edge, 0f)
                    hole.addRoundRect(RoundRect(b, CornerRadius(b.height / 2)))
                    clipPath(hole, ClipOp.Difference) { this@drawWithContent.drawContent() }
                }) {
                    tabs.forEachIndexed { i, t -> Item(t, scheme.onSurfaceVariant, false, Modifier.weight(1f).selectable(pager.currentPage == i, role = Role.Tab, interactionSource = null, indication = null) { onTab(i) }) }
                }
                // La même rangée, en couleur, jamais dessinée seule : la goutte en montre un morceau.
                Row(row.clearAndSetSemantics {}.drawWithContent { bright.record { this@drawWithContent.drawContent() } }) { tabs.forEach { Item(it, scheme.primary, true, Modifier.weight(1f)) } }
                Spacer(
                    Modifier.matchParentSize().glassDrop(glass, scheme.primary, rest = 0.16f, moving = 0.06f, box = ::box, force = { swell }, picture = {
                        if (glass.enabled) {
                            translate(glass.origin.x - origin.x, glass.origin.y - origin.y) { drawLayer(glass.layer) }
                            translate(plate.origin.x - origin.x, plate.origin.y - origin.y) { drawLayer(plate.layer) }
                        }
                    }, words = { translate(edge, 0f) { drawLayer(bright) } }),
                )
            }
        }
    }
}

@Composable
private fun Item(tab: Pair<Int, ImageVector>, ink: Color, on: Boolean, modifier: Modifier) = Column(modifier.fillMaxHeight(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
    Icon(tab.second, null, Modifier.size(25.dp), tint = ink)
    Text(stringResource(tab.first), Modifier.padding(top = 1.dp), style = MaterialTheme.typography.labelMedium, fontWeight = if (on) FontWeight.SemiBold else null, color = ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
}
