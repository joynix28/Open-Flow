package com.botillon.flowscribe.service

import com.botillon.flowscribe.data.title
import android.view.HapticFeedbackConstants
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Backspace
import androidx.compose.material.icons.automirrored.rounded.KeyboardReturn
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.KeyboardCapslock
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.botillon.flowscribe.OpenFlowApp
import com.botillon.flowscribe.R
import com.botillon.flowscribe.data.AppSettings
import com.botillon.flowscribe.data.KeyLayout
import com.botillon.flowscribe.data.KeyStyle
import com.botillon.flowscribe.ui.components.Chip
import com.botillon.flowscribe.ui.components.Waves
import com.botillon.flowscribe.ui.theme.LocalMotion
import com.botillon.flowscribe.ui.theme.OpenFlowTheme
import com.botillon.flowscribe.ui.theme.ambient
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/** Ce que le clavier demande au champ de texte. */
class KeyActions(
    val dictate: () -> Unit = {}, val type: (String) -> Unit = {}, val erase: () -> Unit = {}, val enter: () -> Unit = {},
    val leave: () -> Unit = {}, val move: (Int) -> Unit = {},
)

private enum class Shift { OFF, ONCE, LOCK }
private enum class Sheet { LETTERS, SYMBOLS, MORE }

private val SYMBOLS = listOf("1234567890", "@#€_&-+()/", "*\"':;!?")
private val MORE = listOf("~`|•√π÷×§∆", "£$¥^°={}\\%", "©®™✓[]<>")
/** Un appui long propose ces variantes ; on glisse vers la bonne sans lever le doigt. */
private val ACCENTS = mapOf(
    'a' to "àâäæáãå", 'e' to "éèêëē€", 'i' to "îïíìī", 'o' to "ôöœóòõø", 'u' to "ùûüúū", 'c' to "çćč", 'n' to "ñń", 'y' to "ÿý", 's' to "ßśš", 'l' to "ł", 'z' to "žźż",
    '\'' to "’«»\"", '.' to "…·•?!", ',' to ";:", '-' to "–—_", '?' to "¿", '!' to "¡", '0' to "°", '1' to "¹½", '2' to "²", '3' to "³",
)

private class Variants(val list: String, val center: Float, val top: Float, val picked: Int)

/** Le clavier d'Open Flow : on parle, on corrige, on tape. Sert aussi d'aperçu dans les réglages. */
@Composable
fun KeyboardPanel(secure: Boolean, capitals: Boolean, actions: KeyActions, sample: Boolean = false) {
    val store = OpenFlowApp.instance.settingsStore
    val settings by store.settings.collectAsState(AppSettings())
    OpenFlowTheme(settings) {
        // Un clavier se lit de gauche à droite, et ses touches gardent leur taille.
        val d = LocalDensity.current
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr, LocalDensity provides Density(d.density, d.fontScale.coerceAtMost(1.15f))) { Keys(settings, secure, capitals, actions, sample) }
    }
}

@Composable
private fun Keys(s: AppSettings, secure: Boolean, capitals: Boolean, act: KeyActions, sample: Boolean) {
    val store = OpenFlowApp.instance.settingsStore
    val prompts by store.prompts.collectAsState(emptyList())
    val scope = rememberCoroutineScope()
    val scheme = MaterialTheme.colorScheme
    val layout = s.keyLayout.real
    var sheet by remember { mutableStateOf(Sheet.LETTERS) }
    var shift by remember { mutableStateOf(Shift.OFF) }
    var variants by remember { mutableStateOf<Variants?>(null) }
    var origin by remember { mutableStateOf(Offset.Zero) }
    LaunchedEffect(capitals) { if (shift != Shift.LOCK) shift = if (capitals && s.autoCapitalize) Shift.ONCE else Shift.OFF }
    val upper = shift != Shift.OFF
    fun type(t: String) { act.type(t); if (shift == Shift.ONCE && t.any { it.isLetter() }) shift = Shift.OFF; if (t == " " && sheet != Sheet.LETTERS) sheet = Sheet.LETTERS }

    Box(Modifier.fillMaxWidth().ambient { 0.35f }.onGloballyPositioned { origin = it.positionInRoot() }) {
        Column(Modifier.fillMaxWidth().then(if (sample) Modifier else Modifier.navigationBarsPadding()).padding(horizontal = 5.dp, vertical = 7.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            if (s.keyStyles && !secure) LazyRow(Modifier.padding(horizontal = 3.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                items(prompts, key = { it.id }) { p -> Chip(p.title(androidx.compose.ui.platform.LocalContext.current), p.id == s.activePromptId) { if (!sample) scope.launch { store.update { copy(activePromptId = p.id) } } } }
            }
            VoiceKey(s, secure, if (layout == KeyLayout.VOICE) 104 else 56, act.dictate)

            @Composable
            fun RowScope.key(c: Char, weight: Float = 1f) {
                val shown = if (upper && c.isLetter()) c.uppercaseChar().toString() else c.toString()
                Key(s, shown, weight = weight, variants = ACCENTS[c]?.let { v -> if (upper) v.uppercase().filter { it != 'S' || c == 's' } else v }, origin = origin, onVariants = { variants = it }, onReplace = { act.erase(); type(it) }) { type(shown) }
            }
            if (layout != KeyLayout.VOICE) {
                val rows = when (sheet) { Sheet.LETTERS -> layout.rows; Sheet.SYMBOLS -> SYMBOLS; Sheet.MORE -> MORE }
                val gap = Arrangement.spacedBy(5.dp)
                if (sheet == Sheet.LETTERS && s.keyNumbers) Row(horizontalArrangement = gap) { "1234567890".forEach { key(it) } }
                rows.take(2).forEach { row ->
                    Row(horizontalArrangement = gap) {
                        val side = (10 - row.length) / 2f
                        if (side > 0) Spacer(Modifier.weight(side))
                        row.forEach { key(it) }
                        if (side > 0) Spacer(Modifier.weight(side))
                    }
                }
                Row(horizontalArrangement = gap) {
                    if (sheet == Sheet.LETTERS) Key(s, icon = if (shift == Shift.LOCK) Icons.Rounded.KeyboardCapslock else Icons.Rounded.KeyboardArrowUp, name = stringResource(R.string.key_shift), weight = 1.45f, strong = upper, quiet = true) {
                        shift = when (shift) { Shift.OFF -> Shift.ONCE; Shift.ONCE -> Shift.LOCK; Shift.LOCK -> Shift.OFF }
                    } else Key(s, if (sheet == Sheet.SYMBOLS) "=\\<" else "?123", weight = 1.45f, quiet = true) { sheet = if (sheet == Sheet.SYMBOLS) Sheet.MORE else Sheet.SYMBOLS }
                    rows[2].forEach { key(it) }
                    Key(s, icon = Icons.AutoMirrored.Rounded.Backspace, name = stringResource(R.string.keyboard_delete), weight = 1.45f, quiet = true, repeats = true, onPress = act.erase)
                }
            } else Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) { ",.?!'-:@".forEach { key(it) } }

            Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                if (layout != KeyLayout.VOICE) Key(s, if (sheet == Sheet.LETTERS) "?123" else "ABC", weight = 1.4f, quiet = true) { sheet = if (sheet == Sheet.LETTERS) Sheet.SYMBOLS else Sheet.LETTERS }
                Key(s, icon = Icons.Rounded.Language, name = stringResource(R.string.keyboard_switch), quiet = true, onPress = act.leave)
                if (layout != KeyLayout.VOICE) key(',')
                Space(s, layout, act) { type(" ") }
                if (layout != KeyLayout.VOICE) key('.') else Key(s, icon = Icons.AutoMirrored.Rounded.Backspace, name = stringResource(R.string.keyboard_delete), weight = 1.4f, quiet = true, repeats = true, onPress = act.erase)
                Key(s, icon = Icons.AutoMirrored.Rounded.KeyboardReturn, name = stringResource(R.string.keyboard_enter), weight = 1.5f, strong = true, onPress = act.enter)
            }
        }
        variants?.let { v -> VariantStrip(s, v) }
    }
}

@Composable
private fun VariantStrip(s: AppSettings, v: Variants) {
    val one = LocalDensity.current.density
    val cell = 42 * one
    val screen = LocalView.current.width
    val left = stripLeft(v, cell, screen)
    val scheme = MaterialTheme.colorScheme
    Row(Modifier.offset { IntOffset(left.roundToInt(), (v.top - 54 * one).roundToInt().coerceAtLeast(0)) }.shadow(10.dp, RoundedCornerShape(16.dp)).clip(RoundedCornerShape(16.dp)).background(scheme.surfaceContainerHighest).padding(3.dp)) {
        v.list.forEachIndexed { i, c ->
            Box(Modifier.size(42.dp, 46.dp).clip(RoundedCornerShape(13.dp)).background(if (i == v.picked) scheme.primary else Color.Transparent), contentAlignment = Alignment.Center) {
                Text(c.toString(), fontSize = 21.sp, color = if (i == v.picked) scheme.onPrimary else scheme.onSurface)
            }
        }
    }
}

private fun stripLeft(v: Variants, cell: Float, width: Int) = (v.center - v.list.length * cell / 2).coerceIn(6f, (width - v.list.length * cell - 12f).coerceAtLeast(6f))

/** La touche qui écoute : tout le retour de la dictée s'y lit. */
@Composable
private fun VoiceKey(s: AppSettings, secure: Boolean, tall: Int, onDictate: () -> Unit) {
    val live by FloatingBubbleService.live.collectAsState()
    val scheme = MaterialTheme.colorScheme
    val motion = LocalMotion.current
    val recording = live.phase == BubblePhase.RECORDING
    val busy = live.phase == BubblePhase.PROCESSING
    val from by animateColorAsState(if (recording) scheme.error else scheme.primary, motion.effects(), label = "from")
    val to by animateColorAsState(if (recording) scheme.error else scheme.tertiary, motion.effects(), label = "to")
    val ink = if (recording) scheme.onError else scheme.onPrimary
    val swell by animateFloatAsState(if (recording) 1f + live.level.coerceIn(0f, 1f) * 0.02f else 1f, motion.fast(), label = "swell")
    val shape = RoundedCornerShape((tall / 2).coerceAtMost(s.keyRound * 2 + 6).dp)
    val label = stringResource(if (recording) R.string.finish else R.string.quick_dictate)
    val press by rememberUpdatedState { if (!secure && !busy) onDictate() }
    Box(
        Modifier.padding(horizontal = 3.dp).fillMaxWidth().height(tall.dp).graphicsLayer { scaleX = swell; scaleY = swell; alpha = if (secure) 0.45f else 1f }.clip(shape)
            .background(Brush.horizontalGradient(listOf(from, to))).background(Brush.verticalGradient(0f to Color.White.copy(alpha = 0.26f), 0.5f to Color.Transparent))
            .border(1.dp, Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.55f), Color.Transparent)), shape)
            .semantics { role = Role.Button; contentDescription = label; onClick { press(); true } }
            .pointerInput(Unit) { awaitEachGesture { awaitFirstDown().consume(); press() } },
        contentAlignment = Alignment.Center,
    ) {
        if (recording && live.partialText.isBlank()) Waves(live.amplitudes, Modifier.fillMaxWidth().padding(horizontal = 28.dp).height((tall * 0.66f).dp), 40, ink, ink)
        else Row(Modifier.padding(horizontal = 18.dp), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(if (recording) Icons.Rounded.Stop else Icons.Rounded.Mic, null, tint = ink)
            Text(
                when {
                    secure -> stringResource(R.string.keyboard_secure)
                    busy -> stringResource(R.string.state_writing)
                    live.phase == BubblePhase.ERROR -> live.errorText
                    recording -> live.partialText
                    else -> label
                }, style = MaterialTheme.typography.titleMedium, color = ink, maxLines = if (tall > 80) 3 else 1, overflow = TextOverflow.StartEllipsis,
            )
        }
    }
}

@Composable
private fun RowScope.Space(s: AppSettings, layout: KeyLayout, act: KeyActions, onSpace: () -> Unit) {
    val name = stringResource(R.string.keyboard_space)
    val press by rememberUpdatedState(onSpace)
    val view = LocalView.current
    var down by remember { mutableStateOf(false) }
    // Glisser sur l'espace déplace le curseur.
    Box(
        Modifier.weight(4.2f).height(s.keyHeight.dp).keyFace(s, down, strong = false, quiet = false).semantics { role = Role.Button; contentDescription = name; onClick { press(); true } }
            .pointerInput(s.keyHaptics) {
                awaitEachGesture {
                    val first = awaitFirstDown(); first.consume(); down = true
                    if (s.keyHaptics) view.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                    var at = first.position.x
                    var slid = false
                    while (true) {
                        val c = awaitPointerEvent().changes.firstOrNull { it.id == first.id } ?: break
                        c.consume()
                        val step = 11 * density
                        while (c.position.x - at > step) { at += step; slid = true; act.move(1) }
                        while (at - c.position.x > step) { at -= step; slid = true; act.move(-1) }
                        if (!c.pressed) break
                    }
                    down = false
                    if (!slid) press()
                }
            },
        contentAlignment = Alignment.Center,
    ) { Text(if (layout == KeyLayout.VOICE) name else layout.name.lowercase(), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) }
}

@Composable
private fun RowScope.Key(
    s: AppSettings, text: String = "", icon: ImageVector? = null, name: String = text, weight: Float = 1f, strong: Boolean = false, quiet: Boolean = false, repeats: Boolean = false,
    variants: String? = null, origin: Offset = Offset.Zero, onVariants: (Variants?) -> Unit = {}, onReplace: (String) -> Unit = {}, onPress: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val act by rememberUpdatedState(onPress)
    val more by rememberUpdatedState(variants)
    val replace by rememberUpdatedState(onReplace)
    val corner by rememberUpdatedState(origin)
    val view = LocalView.current
    val scope = rememberCoroutineScope()
    var down by remember { mutableStateOf(false) }
    var place by remember { mutableStateOf(Offset.Zero) }
    var width by remember { mutableStateOf(0) }
    val ink = if (strong) scheme.onPrimary else scheme.onSurface
    Box(
        Modifier.weight(weight).height(s.keyHeight.dp).onGloballyPositioned { place = it.positionInRoot(); width = it.size.width }.keyFace(s, down, strong, quiet)
            .semantics { role = Role.Button; contentDescription = name; onClick { act(); true } }
            .pointerInput(repeats, s.keyHaptics) {
                awaitEachGesture {
                    val first = awaitFirstDown(); first.consume(); down = true
                    if (s.keyHaptics) view.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                    act()
                    var strip: Variants? = null
                    val cell = 42 * density
                    val wait = scope.launch {
                        delay(360)
                        if (repeats) while (true) { act(); delay(45) }
                        more?.let { v ->
                            strip = Variants(v, place.x - corner.x + width / 2f, place.y - corner.y, 0).let { Variants(it.list, it.center, it.top, pick(it, place.x - corner.x + first.position.x, cell, view.width)) }
                            view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                            onVariants(strip)
                        }
                    }
                    try {
                        while (true) {
                            val c = awaitPointerEvent().changes.firstOrNull { it.id == first.id } ?: break
                            c.consume()
                            strip?.let { v -> val i = pick(v, place.x - corner.x + c.position.x, cell, view.width); if (i != v.picked) { strip = Variants(v.list, v.center, v.top, i); onVariants(strip); view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK) } }
                            if (!c.pressed) { strip?.let { replace(it.list[it.picked].toString()) }; break }
                        }
                    } finally { wait.cancel(); down = false; if (strip != null) onVariants(null) }
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        if (icon != null) Icon(icon, null, Modifier.size(22.dp), tint = ink)
        else Text(text, fontSize = if (text.length > 1) 15.sp else (s.keyHeight * 0.44f).sp, fontWeight = if (text.length > 1) FontWeight.Medium else FontWeight.Normal, color = ink, maxLines = 1)
    }
}

private fun pick(v: Variants, x: Float, cell: Float, width: Int) = ((x - stripLeft(v, cell, width)) / cell).toInt().coerceIn(0, v.list.lastIndex)

@Composable
private fun Modifier.keyFace(s: AppSettings, down: Boolean, strong: Boolean, quiet: Boolean): Modifier {
    val c = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(s.keyRound.coerceAtMost(s.keyHeight / 2).dp)
    val dark = com.botillon.flowscribe.ui.theme.LocalDark.current
    val scale by animateFloatAsState(if (down) 0.93f else 1f, LocalMotion.current.fast(), label = "key")
    val fill = when {
        strong -> c.primary
        s.keyStyle == KeyStyle.PLAIN -> Color.Transparent
        s.keyStyle == KeyStyle.SOLID -> if (quiet) c.surfaceContainerHigh else c.surfaceContainerHighest
        else -> Color.White.copy(alpha = if (dark) (if (quiet) 0.07f else 0.13f) else (if (quiet) 0.38f else 0.72f))
    }
    val face = graphicsLayer { scaleX = scale; scaleY = scale }.clip(shape).background(fill).background(if (down) c.primary.copy(alpha = 0.32f) else Color.Transparent)
    return if (s.keyStyle != KeyStyle.GLASS) face else face.border(0.8.dp, Brush.verticalGradient(listOf(Color.White.copy(alpha = if (dark) 0.34f else 0.9f), Color.White.copy(alpha = 0.03f))), shape)
}
