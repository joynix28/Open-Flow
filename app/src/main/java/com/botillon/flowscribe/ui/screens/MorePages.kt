package com.botillon.flowscribe.ui.screens

import android.content.ComponentName
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.text.format.DateUtils
import android.widget.FrameLayout
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Accessibility
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Keyboard
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.LinkOff
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Phone
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.botillon.flowscribe.OpenFlowApp
import com.botillon.flowscribe.R
import com.botillon.flowscribe.data.AppSettings
import com.botillon.flowscribe.data.HistoryEntry
import com.botillon.flowscribe.data.LinkWay
import com.botillon.flowscribe.data.NotifTap
import com.botillon.flowscribe.data.Provider
import com.botillon.flowscribe.link.PairingService
import com.botillon.flowscribe.link.SystemLink
import com.botillon.flowscribe.service.FlowWidget
import com.botillon.flowscribe.service.Notifications
import com.botillon.flowscribe.service.TextInserter
import com.botillon.flowscribe.service.WidgetData
import com.botillon.flowscribe.service.Widgets
import com.botillon.flowscribe.ui.AppViewModel
import com.botillon.flowscribe.ui.PermKind
import com.botillon.flowscribe.ui.PermissionState
import com.botillon.flowscribe.ui.components.Badge
import com.botillon.flowscribe.ui.components.BigButton
import com.botillon.flowscribe.ui.components.Choice
import com.botillon.flowscribe.ui.components.Group
import com.botillon.flowscribe.ui.components.Line
import com.botillon.flowscribe.ui.components.Reveal
import com.botillon.flowscribe.ui.components.Toggle
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.TextStyle
import java.util.Locale

@Composable
internal fun Lead(text: Int) = Text(stringResource(text), Modifier.padding(horizontal = 8.dp), style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)

// --- Liaison système

internal fun LazyListScope.link(vm: AppViewModel, s: AppSettings) {
    item { Lead(R.string.link_why) }
    item {
        val ctx = LocalContext.current
        val scope = rememberCoroutineScope()
        val state by SystemLink.state.collectAsStateWithLifecycle()
        LaunchedEffect(Unit) { SystemLink.refresh(ctx) }
        val on = state.by != null
        Group {
            Line(
                stringResource(if (state.busy) R.string.link_trying else if (on) R.string.link_on else R.string.link_cut),
                state.by?.let { stringResource(R.string.link_alive, stringResource(it.label)) } ?: stringResource(if (state.secure) R.string.link_cut_ok else R.string.link_cut_text),
                if (on) Icons.Rounded.Link else Icons.Rounded.LinkOff,
            )
            Reveal(state.busy) { LinearProgressIndicator(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) }
            state.done?.let { Line(stringResource(if (it) R.string.link_done else R.string.link_failed)) }
            Row(Modifier.padding(16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                BigButton(stringResource(if (on) R.string.link_test else R.string.link_connect), modifier = Modifier.weight(1f), enabled = !state.busy, filled = !on) { scope.launch { vm.notify(if (SystemLink.open(ctx)) R.string.link_on else R.string.link_redo) } }
                BigButton(stringResource(if (on && state.secure) R.string.link_close else R.string.set_up), modifier = Modifier.weight(1f), enabled = !state.busy && (on || state.way == SystemLink.Way.SHIZUKU || state.phone == SystemLink.Phone.READY), filled = on && !state.secure) {
                    if (on && state.secure) SystemLink.close(ctx) else scope.launch { SystemLink.setUp(ctx); vm.refreshPermissions() }
                }
            }
        }
    }
    item {
        val ctx = LocalContext.current
        val state by SystemLink.state.collectAsStateWithLifecycle()
        Group(stringResource(R.string.link_ways)) {
            Choice("", LinkWay.entries, s.linkWay, { stringResource(it.label) }) { vm.set { copy(linkWay = it) } }
            Line(stringResource(R.string.link_phone), stringResource(when (state.phone) {
                SystemLink.Phone.ABSENT -> R.string.phone_absent; SystemLink.Phone.STRANGER -> R.string.phone_stranger; SystemLink.Phone.OLD -> R.string.phone_old; SystemLink.Phone.READY -> R.string.phone_ready
            }), Icons.Rounded.Phone, onClick = {
                val app = SystemLink.phoneApp(ctx)
                runCatching { ctx.startActivity(app?.let { ctx.packageManager.getLaunchIntentForPackage(it) } ?: Intent(Intent.ACTION_VIEW, Uri.parse("https://github.com/joynix28/yet-another-dialer/releases"))) }
            })
            Line(stringResource(R.string.link_shizuku), stringResource(when (state.way) {
                SystemLink.Way.NONE -> R.string.shizuku_missing; SystemLink.Way.SHIZUKU_OFF -> R.string.shizuku_off; SystemLink.Way.SHIZUKU_ASK -> R.string.shizuku_ask; SystemLink.Way.SHIZUKU -> R.string.shizuku_ready
            }), Icons.Rounded.Security, onClick = {
                when (state.way) {
                    SystemLink.Way.NONE -> runCatching { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://shizuku.rikka.app/download/"))) }
                    SystemLink.Way.SHIZUKU_ASK -> SystemLink.askShizuku()
                    else -> runCatching { ctx.startActivity(ctx.packageManager.getLaunchIntentForPackage("moe.shizuku.privileged.api")!!) }
                }
            })
            if (SystemLink.ownPossible) {
                Line(stringResource(R.string.link_own), stringResource(R.string.own_text), Icons.Rounded.Wifi)
                Column(Modifier.padding(horizontal = 16.dp, vertical = 6.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) { listOf(R.string.own_step1, R.string.own_step2, R.string.own_step3).forEachIndexed { i, t -> Step(i + 1, stringResource(t)) } }
                BigButton(stringResource(R.string.own_start), modifier = Modifier.fillMaxWidth().padding(16.dp), filled = false) {
                    PairingService.start(ctx)
                    runCatching { ctx.startActivity(Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS)) }
                }
            }
        }
    }
    item {
        Group(stringResource(R.string.link_gains)) {
            Toggle(stringResource(R.string.gain_mic), stringResource(R.string.gain_mic_text), s.sharedMic) { vm.set { copy(sharedMic = it) } }
            Toggle(stringResource(R.string.gain_hop), stringResource(R.string.gain_hop_text), s.keyboardHop) { vm.set { copy(keyboardHop = it) } }
            Line(stringResource(R.string.gain_setup), stringResource(R.string.gain_setup_text), Icons.Rounded.Bolt)
            Line(stringResource(R.string.gain_keyboard), stringResource(R.string.gain_keyboard_text), Icons.Rounded.Keyboard)
            Line(stringResource(R.string.gain_access), stringResource(R.string.gain_access_text), Icons.Rounded.Accessibility)
        }
    }
}

// --- Banques, vidéos protégées et autres applications fermées

internal fun LazyListScope.guarded(vm: AppViewModel, s: AppSettings, perms: PermissionState, request: (PermKind) -> Unit) {
    item { Lead(R.string.guarded_why) }
    item {
        val link by SystemLink.state.collectAsStateWithLifecycle()
        Group {
            Line(stringResource(R.string.guarded_keyboard), stringResource(R.string.guarded_keyboard_text), if (perms.keyboard) Icons.Rounded.CheckCircle else Icons.Rounded.Keyboard, onClick = { request(PermKind.KEYBOARD) })
            Toggle(stringResource(R.string.bubble_reinforced), stringResource(if (perms.accessibility) R.string.bubble_reinforced_why else R.string.need_accessibility), s.bubbleReinforced, perms.accessibility) { vm.set { copy(bubbleReinforced = it) } }
            Toggle(stringResource(R.string.gain_hop), stringResource(if (link.by != null || link.secure) R.string.gain_hop_text else R.string.need_link), s.keyboardHop && (link.by != null || link.secure), link.by != null || link.secure) { vm.set { copy(keyboardHop = it) } }
        }
    }
    item { Group { Line(stringResource(R.string.guarded_password), stringResource(R.string.guarded_password_text), Icons.Rounded.Security) } }
}

// --- Notification

internal fun LazyListScope.notification(vm: AppViewModel, s: AppSettings) {
    item { Lead(R.string.notif_why) }
    item { val ctx = LocalContext.current; Group(stringResource(R.string.preview)) { Remote(Modifier.fillMaxWidth().height(84.dp).padding(horizontal = 16.dp, vertical = 6.dp), s) { Notifications.bubble(ctx, true, false, s.notifTap).bigContentView ?: Notifications.bubble(ctx, true, false, s.notifTap).contentView } } }
    item {
        val ctx = LocalContext.current
        Group {
            Choice(stringResource(R.string.notif_tap), NotifTap.entries, s.notifTap, { stringResource(it.label) }) { vm.set { copy(notifTap = it) } }
            Line(stringResource(R.string.notif_off), stringResource(R.string.notif_off_text), onClick = {
                runCatching { ctx.startActivity(Intent(Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, ctx.packageName).putExtra(Settings.EXTRA_CHANNEL_ID, Notifications.CHANNEL_SERVICE)) }
            })
        }
    }
}

/** Une vue d'Android telle qu'elle sera sur l'écran d'accueil ou dans le volet. */
@Composable
private fun Remote(modifier: Modifier, vararg keys: Any?, make: () -> android.widget.RemoteViews?) {
    AndroidView({ FrameLayout(it) }, modifier) { box ->
        if (box.tag != keys.toList()) {
            box.tag = keys.toList()
            box.removeAllViews()
            runCatching { make()?.apply(box.context.applicationContext, box)?.let(box::addView) }
        }
    }
}

internal fun LazyListScope.widgets(vm: AppViewModel, s: AppSettings) {
    item { Lead(R.string.widgets_why) }
    items(Widgets.all, key = { it.javaClass.name }) { w ->
        val ctx = LocalContext.current
        val live by vm.bubbleRunning.collectAsStateWithLifecycle()
        val history by vm.history.collectAsStateWithLifecycle()
        var data by remember { mutableStateOf<WidgetData?>(null) }
        LaunchedEffect(s, live, history.firstOrNull()?.id) { data = Widgets.data() }
        Group {
            Row(Modifier.padding(start = 12.dp, end = 12.dp, top = 8.dp, bottom = 8.dp), horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
                val (wide, tall) = shape(w)
                data?.let { d -> Remote(Modifier.size(wide, tall), d.s, d.running, d.history.firstOrNull()?.id) { Widgets.view(ctx, w.face, d) } } ?: Box(Modifier.size(wide, tall))
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(remember(w) { Widgets.name(ctx, w) }, style = MaterialTheme.typography.titleSmall)
                    BigButton(stringResource(R.string.add), filled = false) { if (!Widgets.pin(ctx, w)) vm.notify(R.string.widget_pin_failed) }
                }
            }
        }
    }
}

private fun shape(w: FlowWidget) = when (w.face) {
    is com.botillon.flowscribe.service.Face.Button -> 84.dp to 92.dp
    is com.botillon.flowscribe.service.Face.Pill -> 172.dp to 68.dp
    is com.botillon.flowscribe.service.Face.Bar -> 200.dp to 68.dp
    is com.botillon.flowscribe.service.Face.Text -> 200.dp to 140.dp
}

// --- Historique et chiffres

internal fun LazyListScope.history(vm: AppViewModel, all: List<HistoryEntry>, query: String, onQuery: (String) -> Unit) {
    item(key = "find") { OutlinedTextField(query, onQuery, Modifier.fillMaxWidth(), label = { Text(stringResource(R.string.search)) }, singleLine = true, shape = RoundedCornerShape(22.dp)) }
    val found = if (query.isBlank()) all else all.filter { query.trim().lowercase() in it.text.lowercase() }
    if (found.isEmpty()) item { Lead(R.string.history_empty) }
    items(found, key = { it.id }) { h ->
        val ctx = LocalContext.current
        var open by remember { mutableStateOf(false) }
        Group(modifier = Modifier.animateItem()) {
            Column(Modifier.padding(start = 16.dp, end = 8.dp, top = 8.dp, bottom = 4.dp)) {
                Text(h.text, style = MaterialTheme.typography.bodyLarge, maxLines = if (open) Int.MAX_VALUE else 4, overflow = TextOverflow.Ellipsis)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "${DateUtils.getRelativeTimeSpanString(h.at)} · ${Provider.fromId(h.provider).shortLabel} · ${"%.1f s".format(h.latencyMs / 1000.0)}",
                        Modifier.weight(1f), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    if (h.text.length > 160) IconButton({ open = !open }) { Icon(if (open) Icons.Rounded.CheckCircle else Icons.Rounded.Bolt, stringResource(R.string.show_all)) }
                    IconButton({ runCatching { ctx.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, h.text), null)) } }) { Icon(Icons.Rounded.Share, stringResource(R.string.share)) }
                    IconButton({ TextInserter.copyToClipboard(ctx, h.text); vm.notify(R.string.copied) }) { Icon(Icons.Rounded.ContentCopy, stringResource(R.string.copy)) }
                }
            }
        }
    }
    if (all.isNotEmpty()) item { BigButton(stringResource(R.string.history_clear), modifier = Modifier.fillMaxWidth(), filled = false) { vm.clearHistory() } }
}

private fun words(t: String) = t.split(Regex("\\s+")).count { it.isNotBlank() }

internal fun LazyListScope.stats(vm: AppViewModel, all: List<HistoryEntry>, s: AppSettings) {
    val zone = ZoneId.systemDefault()
    val today = LocalDate.now()
    val byDay = all.groupBy { Instant.ofEpochMilli(it.at).atZone(zone).toLocalDate() }
    item {
        val total = all.sumOf { words(it.text) }
        // Taper prend environ 40 mots par minute, parler 130.
        val minutes = (total / 40.0 - total / 130.0).toInt()
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Figure("$total", stringResource(R.string.stat_words), Modifier.weight(1f))
            Figure("$minutes min", stringResource(R.string.stat_saved), Modifier.weight(1f))
        }
    }
    item {
        Group(stringResource(R.string.stat_week)) {
            val days = (6 downTo 0).map { today.minusDays(it.toLong()) }
            val counts = days.map { d -> byDay[d].orEmpty().sumOf { words(it.text) } }
            val top = counts.max().coerceAtLeast(1)
            Row(Modifier.fillMaxWidth().height(170.dp).padding(16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.Bottom) {
                days.zip(counts).forEach { (d, n) ->
                    Column(Modifier.weight(1f).fillMaxHeight(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(5.dp, Alignment.Bottom)) {
                        Text(if (n == 0) "" else "$n", style = MaterialTheme.typography.labelSmall, maxLines = 1)
                        Box(Modifier.fillMaxWidth().height((96f * n / top + 4).dp).clip(RoundedCornerShape(7.dp)).background(Brush.verticalGradient(listOf(MaterialTheme.colorScheme.primary, MaterialTheme.colorScheme.tertiary))))
                        Text(d.dayOfWeek.getDisplayName(TextStyle.NARROW, Locale.getDefault()), style = MaterialTheme.typography.labelMedium)
                    }
                }
            }
        }
    }
    item {
        Group(stringResource(R.string.stat_engines)) {
            if (all.isEmpty()) Text(stringResource(R.string.history_empty), Modifier.padding(16.dp))
            all.groupBy { it.provider }.entries.sortedBy { (_, h) -> h.map { it.latencyMs }.average() }.forEach { (id, h) -> Line(Provider.fromId(id).title(), stringResource(R.string.stat_engine, h.size)) { Text("%.1f s".format(h.map { it.latencyMs }.average() / 1000), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary) } }
        }
    }
    item {
        val keys by vm.keys.collectAsStateWithLifecycle()
        Group(stringResource(R.string.stat_keys)) {
            keys.flatMap { (p, l) -> l.map { p to it } }.forEach { (p, k) -> Line("${p.shortLabel} ${k.label}", stringResource(R.string.key_today, k.requestsToday)) { Text("${k.requests}", style = MaterialTheme.typography.titleMedium) } }
            com.botillon.flowscribe.ui.components.Range(stringResource(R.string.daily_limit), s.dailyKeyRequestLimit.toFloat(), 0f..500f, 19, { if (it < 1) "∞" else it.toInt().toString() }) { vm.set { copy(dailyKeyRequestLimit = it.toInt()) } }
        }
    }
}

@Composable
private fun Figure(value: String, name: String, modifier: Modifier) = Group(modifier = modifier) {
    Column(Modifier.padding(16.dp)) {
        Text(value, style = MaterialTheme.typography.headlineMedium, color = MaterialTheme.colorScheme.primary)
        Text(name, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
