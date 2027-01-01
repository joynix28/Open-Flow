package com.botillon.flowscribe.ui.screens

import androidx.compose.ui.graphics.graphicsLayer
import com.botillon.flowscribe.data.title
import com.botillon.flowscribe.ui.components.Badge
import com.botillon.flowscribe.ui.theme.card
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Accessibility
import androidx.compose.material.icons.rounded.BubbleChart
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Hub
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.botillon.flowscribe.R
import com.botillon.flowscribe.service.BubblePhase
import com.botillon.flowscribe.service.FloatingBubbleService
import com.botillon.flowscribe.service.OverlayState
import com.botillon.flowscribe.service.TextInserter
import com.botillon.flowscribe.service.duration
import com.botillon.flowscribe.ui.AppViewModel
import com.botillon.flowscribe.ui.PermKind
import com.botillon.flowscribe.ui.components.Chip
import com.botillon.flowscribe.ui.components.Group
import com.botillon.flowscribe.ui.components.Line
import com.botillon.flowscribe.ui.components.Page
import com.botillon.flowscribe.ui.components.springy
import com.botillon.flowscribe.ui.theme.LocalMotion
import java.text.DateFormat
import java.util.Date
import com.botillon.flowscribe.ui.theme.Liquid
import com.botillon.flowscribe.ui.theme.liquidPossible
import com.botillon.flowscribe.ui.theme.rememberFlow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

private const val OLD = "com.botillon.flowscribe"

@Composable
fun HomeScreen(vm: AppViewModel, request: (PermKind) -> Unit, onProviders: () -> Unit, onStyles: () -> Unit, onPage: (SettingsPage) -> Unit) {
    val settings by vm.settings.collectAsStateWithLifecycle()
    val prompts by vm.prompts.collectAsStateWithLifecycle()
    val history by vm.history.collectAsStateWithLifecycle()
    val perms by vm.permissions.collectAsStateWithLifecycle()
    val keys by vm.keys.collectAsStateWithLifecycle()
    val running by vm.bubbleRunning.collectAsStateWithLifecycle()
    val live by FloatingBubbleService.live.collectAsStateWithLifecycle()
    val ctx = LocalContext.current

    Page(stringResource(R.string.app_name), stringResource(R.string.home_subtitle)) {
        item { Orb(live) { vm.dictate() } }
        val missing = buildList {
            if (!perms.microphone) add(Triple(PermKind.MICROPHONE, R.string.perm_mic, R.string.perm_mic_why) to Icons.Rounded.Mic)
            if (!perms.overlay) add(Triple(PermKind.OVERLAY, R.string.perm_overlay, R.string.perm_overlay_why) to Icons.Rounded.Layers)
            if (!perms.accessibility) add(Triple(PermKind.ACCESSIBILITY, R.string.perm_accessibility, R.string.perm_accessibility_why) to Icons.Rounded.Accessibility)
        }
        // L'ancienne application porte une autre signature : elle reste à côté, avec une seconde pastille.
        if (com.botillon.flowscribe.BuildConfig.FAMILY && runCatching { ctx.packageManager.getPackageInfo(OLD, 0) }.isSuccess) item {
            Group { Line(stringResource(R.string.old_app), stringResource(R.string.old_app_text), Icons.Rounded.Delete, onClick = { runCatching { ctx.startActivity(android.content.Intent(android.content.Intent.ACTION_DELETE, android.net.Uri.parse("package:$OLD"))) } }) }
        }
        if (missing.isNotEmpty()) item { Group(stringResource(R.string.to_finish)) { missing.forEach { (p, icon) -> Line(stringResource(p.second), stringResource(p.third), icon, onClick = { request(p.first) }) } } }
        if (keys.values.all { it.isEmpty() }) item { Group { Line(stringResource(R.string.no_key), stringResource(R.string.no_key_why), Icons.Rounded.Hub, onClick = onProviders) } }
        item {
            Group {
                Line(stringResource(R.string.bubble), stringResource(if (running) R.string.notif_visible else R.string.bubble_why), Icons.Rounded.BubbleChart, Modifier.clickable(role = Role.Switch) { vm.toggleBubble() }) { Switch(running, null) }
            }
        }
        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(R.string.styles), Modifier.clickable(onClick = onStyles).padding(start = 12.dp, top = 10.dp), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) { items(prompts, key = { it.id }) { p -> Chip(p.title(ctx), p.id == settings.activePromptId) { vm.selectPrompt(p.id) } } }
            }
        }
        item {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(listOf(SettingsPage.LANGUAGES, SettingsPage.KEYBOARD, SettingsPage.LINK, SettingsPage.GUARDED, SettingsPage.WIDGETS, SettingsPage.STATS)) { p ->
                    val source = remember { MutableInteractionSource() }
                    Column(Modifier.springy(source).size(124.dp, 104.dp).card().clickable(source, null, role = Role.Button) { onPage(p) }.padding(14.dp), verticalArrangement = Arrangement.SpaceBetween) {
                        Badge(p.icon, 36.dp)
                        Text(stringResource(p.title), style = MaterialTheme.typography.labelLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
        item {
            Group(stringResource(R.string.widget_history)) {
                if (history.isEmpty()) Text(stringResource(R.string.history_empty), Modifier.padding(16.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
                history.take(5).forEach { h ->
                    Row(Modifier.padding(start = 16.dp, end = 4.dp, top = 6.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(h.text, style = MaterialTheme.typography.bodyLarge, maxLines = 3, overflow = TextOverflow.Ellipsis)
                            Text(DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT).format(Date(h.at)) + " · %.1f s".format(h.latencyMs / 1000.0), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        IconButton({ TextInserter.copyToClipboard(ctx, h.text); vm.notify(R.string.copied) }) { Icon(Icons.Rounded.ContentCopy, stringResource(R.string.copy)) }
                    }
                }
                if (history.size > 5) Line(stringResource(R.string.history_all, history.size), onClick = { onPage(SettingsPage.HISTORY) })
            }
        }
    }
}

/** Le cœur de l'application : une forme vivante qui enfle avec la voix. */
@Composable
fun OrbButton(live: OverlayState, wide: androidx.compose.ui.unit.Dp, enabled: Boolean = true, onClick: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val motion = LocalMotion.current
    val source = remember { MutableInteractionSource() }
    val recording = live.phase == BubblePhase.RECORDING
    val busy = live.phase == BubblePhase.PROCESSING
    val level by animateFloatAsState(if (recording) live.level.coerceIn(0f, 1f) else 0f, motion.fast(), label = "level")
    val petals by animateFloatAsState(if (recording) 1f else if (busy) 0.7f else 0.35f, motion.spatial(), label = "petals")
    val from by animateColorAsState(if (recording) scheme.error else scheme.primary, motion.effects(), label = "from")
    // La rotation ne tourne que pendant la dictée : au repos, l'écran ne coûte rien.
    val turn = if ((recording || busy) && !motion.still) rememberInfiniteTransition(label = "turn").animateFloat(0f, 360f, infiniteRepeatable(tween(14_000, easing = LinearEasing)), label = "angle").value else 0f
    val label = stringResource(if (recording) R.string.finish else R.string.quick_dictate)
        Box(Modifier.size(wide).graphicsLayer { alpha = if (enabled) 1f else 0.4f }.springy(source, 0.93f).clickable(source, null, enabled = enabled && !busy, role = Role.Button, onClick = onClick).semantics { contentDescription = label }, contentAlignment = Alignment.Center) {
            if (liquidPossible) {
                val flow = rememberFlow(recording || busy, idle = enabled)
                Liquid(Modifier.size(wide), Triple(from, scheme.tertiary, if (recording) scheme.errorContainer else scheme.primaryContainer), flow, { level }, { petals })
                // La voix, en couronne : chaque trait est un instant de ce qui vient d'être dit.
                val crown by animateFloatAsState(if (recording) 1f else 0f, motion.spatial(), label = "crown")
                if (crown > 0.01f) Canvas(Modifier.size(wide)) {
                    val heard = live.amplitudes
                    val count = 72
                    val base = size.minDimension / 2 * 0.86f
                    for (i in 0 until count) {
                        val mirrored = if (i <= count / 2) i else count - i
                        val v = heard.getOrElse(heard.size - 1 - mirrored * 29 / (count / 2)) { 0f }.coerceIn(0f, 1f)
                        val angle = (i * 360f / count - 90) * PI.toFloat() / 180
                        val length = size.minDimension / 2 * (0.012f + 0.11f * v) * crown
                        val way = Offset(cos(angle), sin(angle))
                        drawLine(androidx.compose.ui.graphics.lerp(from, scheme.tertiary, mirrored / (count / 2f)).copy(alpha = (0.35f + v) .coerceAtMost(1f) * crown), center + way * base, center + way * (base + length), size.minDimension * 0.011f, StrokeCap.Round)
                    }
                }
            } else Canvas(Modifier.size(wide)) {
                fun flower(radius: Float, depth: Float, count: Int, angle: Float) = Path().apply {
                    for (d in 0..360 step 3) {
                        val a = d * PI / 180
                        val r = radius * (1 + depth * cos(count * a + angle * PI / 180).toFloat())
                        val x = center.x + r * cos(a).toFloat()
                        val y = center.y + r * sin(a).toFloat()
                        if (d == 0) moveTo(x, y) else lineTo(x, y)
                    }
                    close()
                }
                val r = size.minDimension / 2
                drawPath(flower(r * (0.80f + level * 0.14f), 0.05f * petals, 9, turn * 2), scheme.primaryContainer.copy(alpha = 0.55f))
                drawPath(flower(r * (0.68f + level * 0.10f), 0.06f * petals, 7, -turn * 3), Brush.linearGradient(listOf(from, scheme.tertiary)))
            }
            Icon(if (recording) Icons.Rounded.Stop else Icons.Rounded.Mic, null, Modifier.size(wide * 0.3f), tint = if (recording) scheme.onError else scheme.onPrimary)
        }
}

/** Le même, en grand, avec ce qu'il a à dire. */
@Composable
fun Orb(live: OverlayState, onClick: () -> Unit) {
    Column(Modifier.fillMaxWidth().padding(vertical = 8.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        OrbButton(live, 216.dp, onClick = onClick)
        Text(
            when { live.phase == BubblePhase.RECORDING -> live.partialText.takeLast(90).ifBlank { duration(live.elapsedMs) }; live.phase == BubblePhase.PROCESSING -> stringResource(R.string.state_writing); live.phase == BubblePhase.ERROR -> live.errorText; else -> stringResource(R.string.home_hint) },
            Modifier.height(48.dp), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center, maxLines = 2,
        )
    }
}
