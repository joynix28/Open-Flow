package com.botillon.flowscribe.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Accessibility
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Keyboard
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.botillon.flowscribe.R
import com.botillon.flowscribe.data.BubbleGesture
import com.botillon.flowscribe.data.Palette
import com.botillon.flowscribe.data.Provider
import com.botillon.flowscribe.service.BubbleFace
import com.botillon.flowscribe.service.KeyActions
import com.botillon.flowscribe.service.KeyboardPanel
import com.botillon.flowscribe.service.OverlayState
import com.botillon.flowscribe.ui.AppViewModel
import com.botillon.flowscribe.ui.PermKind
import com.botillon.flowscribe.ui.components.BigButton
import com.botillon.flowscribe.ui.components.Choice
import com.botillon.flowscribe.ui.components.Group
import com.botillon.flowscribe.ui.components.Line
import com.botillon.flowscribe.ui.theme.LocalDark
import com.botillon.flowscribe.ui.theme.LocalMotion
import com.botillon.flowscribe.ui.theme.ambient
import com.botillon.flowscribe.ui.theme.card
import com.botillon.flowscribe.ui.theme.scheme
import kotlin.math.sin

private enum class Lesson(val title: Int, val text: Int) {
    HELLO(R.string.app_name, R.string.on_hello), RIGHTS(R.string.on_perms, R.string.on_perms_text), ENGINE(R.string.on_key, R.string.on_key_text),
    GESTURE(R.string.on_gesture, R.string.on_gesture_text), KEYBOARD(R.string.on_keyboard, R.string.on_keyboard_text), LOOK(R.string.on_look, R.string.on_look_text), MORE(R.string.on_more, R.string.on_more_text),
}

/**
 * Le guide. Chaque leçon montre la vraie chose, en mouvement, et la règle au passage. Rien n'y est obligatoire : on
 * passe quand on veut, et on le revoit depuis les réglages.
 */
@Composable
fun OnboardingScreen(vm: AppViewModel, request: (PermKind) -> Unit) {
    var step by rememberSaveable { mutableIntStateOf(0) }
    val s by vm.settings.collectAsStateWithLifecycle()
    val perms by vm.permissions.collectAsStateWithLifecycle()
    val keys by vm.keys.collectAsStateWithLifecycle()
    val motion = LocalMotion.current
    val last = Lesson.entries.lastIndex
    val progress by androidx.compose.animation.core.animateFloatAsState((step + 1f) / Lesson.entries.size, motion.spatial(), label = "progress")
    androidx.activity.compose.BackHandler(step > 0) { step-- }

    Box(Modifier.fillMaxSize().ambient { progress }.systemBarsPadding().imePadding(), contentAlignment = Alignment.TopCenter) {
        Column(Modifier.widthIn(max = 620.dp).fillMaxSize().padding(horizontal = 20.dp, vertical = 12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                LinearProgressIndicator({ progress }, Modifier.weight(1f))
                TextButton({ vm.completeOnboarding() }) { Text(stringResource(R.string.on_skip)) }
            }
            AnimatedContent(step, Modifier.weight(1f), transitionSpec = {
                val way = if (targetState > initialState) 1 else -1
                (slideInHorizontally(motion.spatial()) { it / 3 * way } + fadeIn(motion.effects())) togetherWith (slideOutHorizontally(motion.effects()) { -it / 4 * way } + fadeOut(motion.effects()))
            }, label = "step") { now ->
                val lesson = Lesson.entries[now]
                Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(vertical = 16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    if (lesson == Lesson.HELLO) Orb(OverlayState()) { step = 1 }
                    val align = if (lesson == Lesson.HELLO) TextAlign.Center else TextAlign.Start
                    Text(stringResource(lesson.title), Modifier.fillMaxWidth(), style = MaterialTheme.typography.displaySmall, textAlign = align)
                    Text(stringResource(lesson.text), Modifier.fillMaxWidth(), style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = align)
                    when (lesson) {
                        Lesson.HELLO -> Unit
                        Lesson.RIGHTS -> Group {
                            @Composable
                            fun ask(kind: PermKind, name: Int, why: Int, icon: androidx.compose.ui.graphics.vector.ImageVector, ok: Boolean) =
                                Line(stringResource(name), stringResource(why), if (ok) Icons.Rounded.CheckCircle else icon, onClick = if (ok) null else ({ request(kind) }))
                            ask(PermKind.MICROPHONE, R.string.perm_mic, R.string.perm_mic_why, Icons.Rounded.Mic, perms.microphone)
                            ask(PermKind.OVERLAY, R.string.perm_overlay, R.string.perm_overlay_why, Icons.Rounded.Layers, perms.overlay)
                            ask(PermKind.ACCESSIBILITY, R.string.perm_accessibility, R.string.perm_accessibility_why, Icons.Rounded.Accessibility, perms.accessibility)
                            ask(PermKind.NOTIFICATIONS, R.string.perm_notifications, R.string.notifications_why, Icons.Rounded.Notifications, perms.notifications)
                            ask(PermKind.BATTERY, R.string.perm_battery, R.string.battery_why, Icons.Rounded.BatteryChargingFull, perms.battery)
                        }
                        Lesson.ENGINE -> {
                            var p by rememberSaveable { mutableStateOf(Provider.GROQ) }
                            MyKeys(vm)
                            Choice("", listOf(Provider.GROQ, Provider.GEMINI, Provider.AZURE, Provider.ELEVENLABS, Provider.CLOUDFLARE, Provider.SPEECHMATICS), p, { it.shortLabel + if (keys[it].orEmpty().isNotEmpty()) " ✓" else "" }, stringResource(if (keys.values.any { it.isNotEmpty() }) R.string.key_more else R.string.key_first)) { p = it }
                            if (keys[p].orEmpty().isNotEmpty()) Text(stringResource(R.string.key_has, p.shortLabel), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.primary)
                            AddKey(vm, p)
                        }
                        Lesson.GESTURE -> {
                            GestureDemo(s)
                            Group { Choice("", BubbleGesture.entries, s.bubbleGesture, { stringResource(it.label) }) { vm.set { copy(bubbleGesture = it) } } }
                        }
                        Lesson.KEYBOARD -> {
                            Box(Modifier.fillMaxWidth().clip(MaterialTheme.shapes.large)) { KeyboardPanel(false, KeyActions(), sample = true) }
                            BigButton(stringResource(R.string.keyboard_enable), if (perms.keyboard) Icons.Rounded.CheckCircle else Icons.Rounded.Keyboard, Modifier.fillMaxWidth(), filled = !perms.keyboard) { request(PermKind.KEYBOARD) }
                        }
                        Lesson.LOOK -> {
                            val dark = LocalDark.current
                            Group {
                                Choice(stringResource(R.string.palette), Palette.entries.filter { it != Palette.DYNAMIC && it != Palette.CUSTOM }, s.palette, { stringResource(it.label) }, swatch = { scheme(it, dark).primary }) { vm.set { copy(palette = it) } }
                                Choice(stringResource(R.string.glass), com.botillon.flowscribe.data.GlassLevel.entries, s.glass, { stringResource(it.label) }) { vm.set { copy(glass = it) } }
                            }
                        }
                        Lesson.MORE -> Group {
                            Line(stringResource(R.string.set_guarded), stringResource(R.string.set_guarded_text), Icons.Rounded.Security)
                            Line(stringResource(R.string.set_link), stringResource(R.string.set_link_text), Icons.Rounded.Link)
                            Line(stringResource(R.string.share_audio), stringResource(R.string.share_audio_text), Icons.Rounded.Mic)
                            Line(stringResource(R.string.share_rewrite), stringResource(R.string.share_rewrite_text), Icons.Rounded.AutoAwesome)
                        }
                    }
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (step > 0) BigButton(stringResource(R.string.back), modifier = Modifier.weight(1f), filled = false) { step-- }
                BigButton(stringResource(if (step == last) R.string.on_done else R.string.on_next), modifier = Modifier.weight(1f)) { if (step == last) vm.completeOnboarding() else step++ }
            }
        }
    }
}

/** Le geste, joué en boucle : la pastille écoute, puis le texte s'écrit dans un champ. */
@Composable
private fun GestureDemo(s: com.botillon.flowscribe.data.AppSettings) {
    val still = LocalMotion.current.still
    val t = if (still) 0.8f else rememberInfiniteTransition(label = "demo").animateFloat(0f, 1f, infiniteRepeatable(tween(5_200, easing = LinearEasing)), label = "time").value
    val listening = t in 0.15f..0.5f
    val sentence = stringResource(R.string.on_sample)
    val written = sentence.take((sentence.length * ((t - 0.56f) / 0.2f).coerceIn(0f, 1f)).toInt())
    Row(Modifier.fillMaxWidth().height(132.dp).card().padding(16.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        Box(Modifier.weight(1f).height(92.dp).clip(RoundedCornerShape(18.dp)).background(MaterialTheme.colorScheme.surfaceContainerHighest).padding(14.dp)) {
            Text(written + if ((t * 10).toInt() % 2 == 0) "|" else "", style = MaterialTheme.typography.bodyLarge)
        }
        val press = if (t in 0.12f..0.17f || s.bubbleGesture == BubbleGesture.TAP && t in 0.47f..0.52f || s.bubbleGesture == BubbleGesture.HOLD && listening) 0.86f else 1f
        BubbleFace(s, listening, if (listening) 0.5f + 0.5f * sin(t * 90f) else 0f, Modifier.graphicsLayer { scaleX = press; scaleY = press })
    }
}
