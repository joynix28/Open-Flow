package com.botillon.flowscribe.service

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Backspace
import androidx.compose.material.icons.automirrored.rounded.KeyboardReturn
import androidx.compose.material.icons.rounded.Keyboard
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.SpaceBar
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.botillon.flowscribe.OpenFlowApp
import com.botillon.flowscribe.R
import com.botillon.flowscribe.data.AppSettings
import com.botillon.flowscribe.ui.components.Chip
import com.botillon.flowscribe.ui.components.Waves
import com.botillon.flowscribe.ui.theme.LocalMotion
import com.botillon.flowscribe.ui.theme.OpenFlowTheme
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Clavier de dictée : parler d'abord, corriger ensuite. */
@Composable
fun KeyboardPanel(secure: Boolean, onDictate: () -> Unit, onType: (String) -> Unit, onBackspace: () -> Unit, onEnter: () -> Unit, onSwitch: () -> Unit) {
    val store = OpenFlowApp.instance.settingsStore
    val settings by store.settings.collectAsState(AppSettings())
    val prompts by store.prompts.collectAsState(emptyList())
    val live by FloatingBubbleService.live.collectAsState()
    val scope = rememberCoroutineScope()
    OpenFlowTheme(settings) {
        val scheme = MaterialTheme.colorScheme
        val motion = LocalMotion.current
        val recording = live.phase == BubblePhase.RECORDING
        val busy = live.phase == BubblePhase.PROCESSING
        Column(Modifier.fillMaxWidth().background(scheme.surfaceContainer).navigationBarsPadding().padding(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(prompts, key = { it.id }) { p -> Chip(p.name, p.id == settings.activePromptId) { scope.launch { store.update { copy(activePromptId = p.id) } } } }
            }
            val corner by animateDpAsState(if (recording) 24.dp else 44.dp, motion.spatial(), label = "corner")
            val from by animateColorAsState(if (recording) scheme.error else scheme.primary, motion.effects(), label = "from")
            Box(
                Modifier.fillMaxWidth().height(88.dp).clip(RoundedCornerShape(corner.coerceAtLeast(0.dp))).background(Brush.horizontalGradient(listOf(from, if (recording) scheme.error else scheme.tertiary)))
                    .graphicsLayer { alpha = if (secure) 0.4f else 1f }.key(stringResource(if (recording) R.string.finish else R.string.quick_dictate), onPress = { if (!secure && !busy) onDictate() }),
                contentAlignment = Alignment.Center,
            ) {
                val ink = if (recording) scheme.onError else scheme.onPrimary
                if (recording && live.partialText.isBlank()) Waves(live.amplitudes, Modifier.fillMaxWidth().padding(horizontal = 24.dp).height(56.dp), 40, ink, ink)
                else Row(Modifier.padding(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(if (recording) Icons.Rounded.Stop else Icons.Rounded.Mic, null, tint = ink)
                    Text(
                        when {
                            secure -> stringResource(R.string.keyboard_secure)
                            busy -> stringResource(R.string.state_writing)
                            live.phase == BubblePhase.ERROR -> live.errorText
                            recording -> live.partialText
                            else -> stringResource(R.string.quick_dictate)
                        },
                        style = MaterialTheme.typography.titleLarge, color = ink, maxLines = 2, overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf(",", ".", "?", "!", "'", "-", ":", "@").forEach { c -> Key(c, description = c) { onType(c) } }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Key(icon = Icons.Rounded.Keyboard, description = stringResource(R.string.keyboard_switch), weight = 1.2f, onPress = onSwitch)
                Key(icon = Icons.Rounded.SpaceBar, description = stringResource(R.string.keyboard_space), weight = 3.2f) { onType(" ") }
                Key(icon = Icons.AutoMirrored.Rounded.Backspace, description = stringResource(R.string.keyboard_delete), weight = 1.2f, repeats = true, onPress = onBackspace)
                Key(icon = Icons.AutoMirrored.Rounded.KeyboardReturn, description = stringResource(R.string.keyboard_enter), weight = 1.2f, strong = true, onPress = onEnter)
            }
        }
    }
}

@Composable
private fun RowScope.Key(text: String = "", icon: ImageVector? = null, description: String, weight: Float = 1f, strong: Boolean = false, repeats: Boolean = false, onPress: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val ink = if (strong) scheme.onSecondaryContainer else scheme.onSurface
    Box(
        Modifier.weight(weight).height(52.dp).clip(RoundedCornerShape(14.dp)).background(if (strong) scheme.secondaryContainer else scheme.surfaceContainerHighest).key(description, repeats, onPress),
        contentAlignment = Alignment.Center,
    ) { if (icon != null) Icon(icon, null, tint = ink) else Text(text, style = MaterialTheme.typography.titleLarge, color = ink) }
}

/** Une touche agit quand le doigt se pose ; l'effacement se répète tant qu'il reste. */
@Composable
private fun Modifier.key(description: String, repeats: Boolean = false, onPress: () -> Unit): Modifier {
    val act by rememberUpdatedState(onPress)
    var down by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val shade = if (down) Color.White.copy(alpha = 0.18f) else Color.Transparent
    return semantics { role = Role.Button; contentDescription = description; onClick { act(); true } }.background(shade).pointerInput(repeats) {
        detectTapGestures(onPress = {
            down = true
            act()
            val again = if (repeats) scope.launch { delay(380); while (true) { act(); delay(45) } } else null
            tryAwaitRelease()
            again?.cancel()
            down = false
        })
    }
}
