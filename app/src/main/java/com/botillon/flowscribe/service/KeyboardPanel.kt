package com.botillon.flowscribe.service

import android.view.HapticFeedbackConstants
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Backspace
import androidx.compose.material.icons.automirrored.rounded.KeyboardReturn
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.rounded.Keyboard
import androidx.compose.material.icons.rounded.SpaceBar
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.botillon.flowscribe.OpenFlowApp
import com.botillon.flowscribe.R
import com.botillon.flowscribe.data.AppSettings
import com.botillon.flowscribe.data.KeyStyle
import com.botillon.flowscribe.data.title
import com.botillon.flowscribe.ui.components.Chip
import com.botillon.flowscribe.ui.components.Waves
import com.botillon.flowscribe.ui.screens.OrbButton
import com.botillon.flowscribe.ui.theme.LocalMotion
import com.botillon.flowscribe.ui.theme.OpenFlowTheme
import com.botillon.flowscribe.ui.theme.ambient
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Ce que le pavé demande au champ de texte. */
class KeyActions(
    val dictate: () -> Unit = {}, val type: (String) -> Unit = {}, val erase: () -> Unit = {}, val undo: () -> Unit = {}, val enter: () -> Unit = {},
    val leave: () -> Unit = {}, val move: (Int) -> Unit = {},
)

/**
 * Le pavé de dictée : un grand bouton qui vit avec la voix, et juste de quoi finir la phrase. Pour taper, on revient à
 * son clavier d'un toucher. Sert aussi d'aperçu dans les réglages et le guide.
 */
@Composable
fun KeyboardPanel(secure: Boolean, actions: KeyActions, sample: Boolean = false) {
    val store = OpenFlowApp.instance.settingsStore
    val settings by store.settings.collectAsState(AppSettings())
    OpenFlowTheme(settings) {
        val d = LocalDensity.current
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr, LocalDensity provides Density(d.density, d.fontScale.coerceAtMost(1.15f))) { Pad(settings, secure, actions, sample) }
    }
}

@Composable
private fun Pad(s: AppSettings, secure: Boolean, act: KeyActions, sample: Boolean) {
    val store = OpenFlowApp.instance.settingsStore
    val ctx = LocalContext.current
    val prompts by store.prompts.collectAsState(emptyList())
    val state by FloatingBubbleService.live.collectAsState()
    val live = if (sample) OverlayState() else state
    val scope = rememberCoroutineScope()
    val scheme = MaterialTheme.colorScheme
    val recording = live.phase == BubblePhase.RECORDING
    fun set(change: AppSettings.() -> AppSettings) { if (!sample) scope.launch { store.update(change) } }

    Column(
        Modifier.fillMaxWidth().ambient { 0.35f }.then(if (sample) Modifier else Modifier.navigationBarsPadding()).padding(horizontal = 12.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp), horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        // En haut, ce qui se choisit avant de parler ; pendant la dictée, ce qui s'entend.
        Box(Modifier.fillMaxWidth().height(44.dp), contentAlignment = Alignment.Center) {
            val said = when {
                secure -> stringResource(R.string.keyboard_secure)
                live.phase == BubblePhase.ERROR -> live.errorText
                live.phase == BubblePhase.PROCESSING -> stringResource(R.string.state_writing)
                recording -> live.partialText.ifBlank { stringResource(R.string.state_listening) + "  " + duration(live.elapsedMs) }
                else -> null
            }
            if (said != null) Text(said, style = MaterialTheme.typography.titleMedium, color = if (live.phase == BubblePhase.ERROR) scheme.error else scheme.onSurface, textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis)
            else if (s.keyStyles) LazyRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                item {
                    val mine = listOf("auto") + s.languages.ifEmpty { listOf("fr", "en") }
                    Chip(Languages.name(ctx, s.language), false) { set { copy(language = mine[(mine.indexOf(language) + 1) % mine.size]) } }
                }
                items(prompts, key = { it.id }) { p -> Chip(p.title(ctx), p.id == s.activePromptId) { set { copy(activePromptId = p.id) } } }
            }
        }
        Box(Modifier.fillMaxWidth().height((s.keyOrb + 6).dp), contentAlignment = Alignment.Center) {
            // La voix passe derrière le bouton, d'un bord à l'autre.
            if (recording) Waves(live.amplitudes, Modifier.fillMaxWidth().padding(horizontal = 70.dp).height((s.keyOrb * 0.6f).dp).graphicsLayer { alpha = 0.55f }, 44)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    RoundKey(s, Icons.Rounded.Keyboard, stringResource(R.string.keyboard_switch), onPress = act.leave)
                    RoundKey(s, Icons.AutoMirrored.Rounded.Undo, stringResource(R.string.key_undo), onPress = act.undo)
                }
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    RoundKey(s, Icons.AutoMirrored.Rounded.Backspace, stringResource(R.string.keyboard_delete), repeats = true, onPress = act.erase)
                    RoundKey(s, Icons.AutoMirrored.Rounded.KeyboardReturn, stringResource(R.string.keyboard_enter), strong = true, onPress = act.enter)
                }
            }
            OrbButton(live, s.keyOrb.dp, enabled = !secure, onClick = act.dictate)
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            s.keyMarks.filterNot { it.isWhitespace() }.ifEmpty { ",.?!" }.take(12).forEach { c ->
                Tap(s, Modifier.weight(1f).height(s.keyHeight.dp), c.toString(), onPress = { act.type(c.toString()) }) { Text(c.toString(), fontSize = (s.keyHeight * 0.45f).sp, fontWeight = FontWeight.Medium, color = scheme.onSurface) }
            }
        }
        Space(s, act)
    }
}

@Composable
private fun RoundKey(s: AppSettings, icon: ImageVector, name: String, strong: Boolean = false, repeats: Boolean = false, onPress: () -> Unit) =
    Tap(s, Modifier.size(56.dp), name, strong, repeats, round = 28, onPress = onPress) { Icon(icon, null, Modifier.size(24.dp), tint = if (strong) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface) }

/** Une touche agit quand le doigt se pose ; l'effacement se répète tant qu'il reste. */
@Composable
private fun Tap(s: AppSettings, modifier: Modifier, name: String, strong: Boolean = false, repeats: Boolean = false, round: Int = s.keyRound, onPress: () -> Unit, content: @Composable () -> Unit) {
    val act by rememberUpdatedState(onPress)
    val view = LocalView.current
    val scope = rememberCoroutineScope()
    var down by remember { mutableStateOf(false) }
    Box(
        modifier.keyFace(s, down, strong, round).semantics { role = Role.Button; contentDescription = name; onClick { act(); true } }.pointerInput(repeats, s.keyHaptics) {
            detectTapGestures(onPress = {
                down = true
                if (s.keyHaptics) view.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                act()
                val again = if (repeats) scope.launch { delay(380); while (true) { act(); delay(45) } } else null
                tryAwaitRelease()
                again?.cancel()
                down = false
            })
        }, contentAlignment = Alignment.Center,
    ) { content() }
}

/** Glisser sur l'espace déplace le curseur. */
@Composable
private fun Space(s: AppSettings, act: KeyActions) {
    val name = stringResource(R.string.keyboard_space)
    val now by rememberUpdatedState(act)
    val view = LocalView.current
    var down by remember { mutableStateOf(false) }
    Box(
        Modifier.fillMaxWidth().height(s.keyHeight.dp).keyFace(s, down, false, s.keyRound).semantics { role = Role.Button; contentDescription = name; onClick { now.type(" "); true } }.pointerInput(s.keyHaptics) {
            awaitEachGesture {
                val first = awaitFirstDown(); first.consume(); down = true
                if (s.keyHaptics) view.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                var at = first.position.x
                var slid = false
                while (true) {
                    val c = awaitPointerEvent().changes.firstOrNull { it.id == first.id } ?: break
                    c.consume()
                    val step = 11 * density
                    while (c.position.x - at > step) { at += step; slid = true; now.move(1) }
                    while (at - c.position.x > step) { at -= step; slid = true; now.move(-1) }
                    if (!c.pressed) break
                }
                down = false
                if (!slid) now.type(" ")
            }
        }, contentAlignment = Alignment.Center,
    ) { Icon(Icons.Rounded.SpaceBar, null, tint = MaterialTheme.colorScheme.onSurfaceVariant) }
}

@Composable
private fun Modifier.keyFace(s: AppSettings, down: Boolean, strong: Boolean, round: Int): Modifier {
    val c = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(round.dp)
    val dark = com.botillon.flowscribe.ui.theme.LocalDark.current
    val scale by animateFloatAsState(if (down) 0.93f else 1f, LocalMotion.current.fast(), label = "key")
    val fill = when {
        strong -> c.primary
        s.keyStyle == KeyStyle.PLAIN -> Color.Transparent
        s.keyStyle == KeyStyle.SOLID -> c.surfaceContainerHighest
        else -> Color.White.copy(alpha = if (dark) 0.12f else 0.66f)
    }
    val face = graphicsLayer { scaleX = scale; scaleY = scale }.clip(shape).background(fill).background(if (down) c.primary.copy(alpha = 0.32f) else Color.Transparent)
    return if (s.keyStyle != KeyStyle.GLASS) face else face.border(0.8.dp, Brush.verticalGradient(listOf(Color.White.copy(alpha = if (dark) 0.34f else 0.9f), Color.White.copy(alpha = 0.03f))), shape)
}
