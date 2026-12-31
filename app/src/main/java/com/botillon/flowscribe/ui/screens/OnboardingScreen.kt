package com.botillon.flowscribe.ui.screens

import android.content.Intent
import android.net.Uri
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Accessibility
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.botillon.flowscribe.R
import com.botillon.flowscribe.data.BubbleGesture
import com.botillon.flowscribe.data.Provider
import com.botillon.flowscribe.service.OverlayState
import com.botillon.flowscribe.ui.AppViewModel
import com.botillon.flowscribe.ui.PermKind
import com.botillon.flowscribe.ui.components.BigButton
import com.botillon.flowscribe.ui.components.Choice
import com.botillon.flowscribe.ui.components.Group
import com.botillon.flowscribe.ui.components.Line
import com.botillon.flowscribe.ui.theme.LocalMotion

/** Quatre pas. Seul le micro est indispensable : tout le reste peut attendre, et se retrouve dans les réglages. */
@Composable
fun OnboardingScreen(vm: AppViewModel, request: (PermKind) -> Unit) {
    var step by rememberSaveable { mutableIntStateOf(0) }
    val s by vm.settings.collectAsStateWithLifecycle()
    val perms by vm.permissions.collectAsStateWithLifecycle()
    val keys by vm.keys.collectAsStateWithLifecycle()
    val motion = LocalMotion.current
    val ctx = LocalContext.current

    Box(Modifier.fillMaxSize().systemBarsPadding().imePadding(), contentAlignment = Alignment.TopCenter) {
        Column(Modifier.widthIn(max = 620.dp).fillMaxSize().padding(20.dp)) {
            LinearProgressIndicator({ (step + 1) / 4f }, Modifier.fillMaxWidth())
            AnimatedContent(step, Modifier.weight(1f), transitionSpec = {
                val way = if (targetState > initialState) 1 else -1
                (slideInHorizontally(motion.spatial()) { it / 4 * way } + fadeIn(motion.effects())) togetherWith (slideOutHorizontally(motion.effects()) { -it / 4 * way } + fadeOut(motion.effects()))
            }, label = "step") { now ->
                Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(vertical = 24.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    if (now == 0) Orb(OverlayState()) { step = 1 }
                    val (title, text) = listOf(R.string.app_name to R.string.on_hello, R.string.on_perms to R.string.on_perms_text, R.string.on_key to R.string.on_key_text, R.string.on_gesture to R.string.on_gesture_text)[now]
                    Text(stringResource(title), Modifier.fillMaxWidth(), style = MaterialTheme.typography.displaySmall, textAlign = if (now == 0) TextAlign.Center else TextAlign.Start)
                    Text(stringResource(text), Modifier.fillMaxWidth(), style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = if (now == 0) TextAlign.Center else TextAlign.Start)
                    when (now) {
                        1 -> Group {
                            @Composable
                            fun ask(kind: PermKind, name: Int, why: Int, icon: androidx.compose.ui.graphics.vector.ImageVector, ok: Boolean) =
                                Line(stringResource(name), stringResource(why), if (ok) Icons.Rounded.CheckCircle else icon, onClick = if (ok) null else ({ request(kind) }))
                            ask(PermKind.MICROPHONE, R.string.perm_mic, R.string.perm_mic_why, Icons.Rounded.Mic, perms.microphone)
                            ask(PermKind.OVERLAY, R.string.perm_overlay, R.string.perm_overlay_why, Icons.Rounded.Layers, perms.overlay)
                            ask(PermKind.ACCESSIBILITY, R.string.perm_accessibility, R.string.perm_accessibility_why, Icons.Rounded.Accessibility, perms.accessibility)
                            ask(PermKind.NOTIFICATIONS, R.string.perm_notifications, R.string.notifications_why, Icons.Rounded.Notifications, perms.notifications)
                            ask(PermKind.BATTERY, R.string.perm_battery, R.string.battery_why, Icons.Rounded.BatteryChargingFull, perms.battery)
                        }
                        2 -> {
                            var p by remember { mutableStateOf(Provider.GROQ) }
                            var secret by remember { mutableStateOf("") }
                            Choice("", listOf(Provider.GROQ, Provider.GEMINI, Provider.ELEVENLABS, Provider.CLOUDFLARE), p, { it.shortLabel }) { p = it }
                            BigButton(stringResource(R.string.key_get), Icons.AutoMirrored.Rounded.OpenInNew, Modifier.fillMaxWidth(), filled = false) { runCatching { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(p.docsUrl))) } }
                            OutlinedTextField(secret, { secret = it }, Modifier.fillMaxWidth(), label = { Text(stringResource(R.string.key_paste)) }, placeholder = { Text(p.keyHint) }, singleLine = true, visualTransformation = PasswordVisualTransformation())
                            BigButton(stringResource(R.string.add), modifier = Modifier.fillMaxWidth(), enabled = secret.length >= 8) { if (vm.addKey(p, "", secret).isSuccess) secret = "" }
                            if (keys.values.any { it.isNotEmpty() }) Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) { Icon(Icons.Rounded.CheckCircle, null, tint = MaterialTheme.colorScheme.primary); Text(stringResource(R.string.key_added)) }
                        }
                        3 -> Group { Choice("", BubbleGesture.entries, s.bubbleGesture, { stringResource(it.label) }) { vm.set { copy(bubbleGesture = it) } } }
                    }
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (step > 0) BigButton(stringResource(R.string.back), modifier = Modifier.weight(1f), filled = false) { step-- }
                BigButton(stringResource(if (step == 3) R.string.on_done else R.string.on_next), modifier = Modifier.weight(1f)) { if (step == 3) vm.completeOnboarding() else step++ }
            }
        }
    }
}
