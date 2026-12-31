package com.botillon.flowscribe.ui.components

import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.lazy.LazyListItemInfo
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.composed

/** Ranger une liste en tirant ses lignes. Près d'un bord, la liste défile sous la ligne tenue. */
class Reorder(private val list: LazyListState, private val keys: () -> List<Any>, private val move: (Int, Int) -> Unit) {
    var held by mutableStateOf<Any?>(null)
        private set
    /** Décalage de la ligne tenue par rapport à sa place. */
    var shift by mutableFloatStateOf(0f)
        private set

    private fun info(key: Any?): LazyListItemInfo? = list.layoutInfo.visibleItemsInfo.firstOrNull { it.key == key }
    fun take(key: Any) { held = key; shift = 0f }
    fun drop() { held = null; shift = 0f }

    fun drag(dy: Float) {
        shift += dy
        val me = info(held) ?: return
        val middle = me.offset + shift + me.size / 2f
        val other = list.layoutInfo.visibleItemsInfo.firstOrNull { it.key != held && it.key in keys() && middle.toInt() in it.offset..(it.offset + it.size) } ?: return
        // Échange quand le milieu passe celui du voisin : sans cela, deux lignes de tailles différentes se battraient.
        val theirs = other.offset + other.size / 2f
        if (other.offset > me.offset && middle < theirs || other.offset < me.offset && middle > theirs) return
        val from = keys().indexOf(held!!); val to = keys().indexOf(other.key)
        if (from < 0 || to < 0) return
        shift += if (to > from) (me.offset - (other.offset + other.size - me.size)).toFloat() else (me.offset - other.offset).toFloat()
        move(from, to)
    }

    suspend fun edges() {
        while (held != null) {
            withFrameNanos { }
            val me = info(held) ?: continue
            val top = me.offset + shift
            val by = when { top < list.layoutInfo.viewportStartOffset + 90 -> -14f; top + me.size > list.layoutInfo.viewportEndOffset - 260 -> 14f; else -> 0f }
            if (by != 0f) { val moved = list.scrollBy(by); if (moved != 0f) drag(moved) }
        }
    }
}

@Composable
fun rememberReorder(list: LazyListState, keys: List<Any>, onMove: (Int, Int) -> Unit): Reorder {
    val now by rememberUpdatedState(keys)
    val act by rememberUpdatedState(onMove)
    val r = remember(list) { Reorder(list, { now }) { a, b -> act(a, b) } }
    LaunchedEffect(r.held) { if (r.held != null) r.edges() }
    return r
}

/** La poignée : la ligne se soulève dès que le doigt bouge. */
fun Modifier.grip(reorder: Reorder, key: Any, onDone: () -> Unit): Modifier = composed {
    val haptic = LocalHapticFeedback.current
    val done by rememberUpdatedState(onDone)
    pointerInput(key) {
        detectDragGestures(
            onDragStart = { haptic.performHapticFeedback(HapticFeedbackType.LongPress); reorder.take(key) },
            onDragEnd = { reorder.drop(); done() }, onDragCancel = { reorder.drop(); done() },
        ) { c, d -> c.consume(); reorder.drag(d.y) }
    }
}
