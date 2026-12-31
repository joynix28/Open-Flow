package com.botillon.flowscribe.ui.screens

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Verified
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.botillon.flowscribe.OpenFlowApp
import com.botillon.flowscribe.R
import com.botillon.flowscribe.ai.LocalModel
import com.botillon.flowscribe.data.AppSettings
import com.botillon.flowscribe.data.Provider
import com.botillon.flowscribe.data.RelayMode
import com.botillon.flowscribe.ui.AppViewModel
import com.botillon.flowscribe.ui.components.BigButton
import com.botillon.flowscribe.ui.components.Choice
import com.botillon.flowscribe.ui.components.Group
import com.botillon.flowscribe.ui.components.Page
import com.botillon.flowscribe.ui.components.Range
import com.botillon.flowscribe.ui.components.Reveal

@Composable
fun Provider.title(): String = when (this) {
    Provider.SYSTEM -> stringResource(R.string.provider_system)
    Provider.LOCAL -> stringResource(R.string.provider_local)
    Provider.CUSTOM -> stringResource(R.string.provider_custom)
    else -> label
}

@Composable
fun ProvidersScreen(vm: AppViewModel) {
    val s by vm.settings.collectAsStateWithLifecycle()
    val keys by vm.keys.collectAsStateWithLifecycle()
    val local by OpenFlowApp.instance.engine.local.state.collectAsStateWithLifecycle()
    var open by rememberSaveable { mutableStateOf<Provider?>(null) }
    val all = s.order + Provider.entries.filter { it !in s.order }
    val ready = remember(s, keys, local) { OpenFlowApp.instance.engine.ready(s) }

    Page(stringResource(R.string.tab_providers), stringResource(R.string.providers_subtitle)) {
        item {
            Group(stringResource(R.string.relay)) {
                Choice("", RelayMode.entries, s.relay, { stringResource(it.label) }, stringResource(s.relay.hint)) { vm.set { copy(relay = it) } }
                Reveal(s.relay == RelayMode.HEDGE) { Range(stringResource(R.string.patience), s.hedgeDelayMs / 1000f, 0.4f..5f, show = { "%.1f s".format(it) }) { vm.set { copy(hedgeDelayMs = (it * 1000).toLong()) } } }
            }
        }
        itemsIndexed(all, key = { _, p -> p.id }) { i, p ->
            Column(Modifier.animateItem().fillMaxWidth().clip(MaterialTheme.shapes.large).background(MaterialTheme.colorScheme.surfaceContainer)) {
                Row(Modifier.clickable { open = if (open == p) null else p }.padding(start = 16.dp, end = 8.dp, top = 10.dp, bottom = 10.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    val on = p in ready
                    Box(Modifier.size(34.dp).clip(CircleShape).background(if (on) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerHighest), contentAlignment = Alignment.Center) {
                        Text(if (on) "${ready.indexOf(p) + 1}" else "–", style = MaterialTheme.typography.titleSmall, color = if (on) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Column(Modifier.weight(1f)) {
                        Text(p.title(), style = MaterialTheme.typography.titleMedium)
                        Text(status(p, s, on, keys[p].orEmpty().size), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Switch(p !in s.disabled, { v -> vm.set { copy(disabled = if (v) disabled - p else disabled + p) } })
                }
                Reveal(open == p) { Details(vm, p, s, i, all) }
            }
        }
    }
}

@Composable
private fun status(p: Provider, s: AppSettings, ready: Boolean, keys: Int): String = listOfNotNull(
    stringResource(if (p in s.disabled) R.string.off else if (ready) R.string.provider_ready else if (p.requiresKey) R.string.provider_needs_key else R.string.provider_not_set),
    if (keys > 0) stringResource(R.string.keys_count, keys) else null,
    if (p.free) stringResource(R.string.provider_free) else null,
).joinToString(" · ")

@Composable
private fun Details(vm: AppViewModel, p: Provider, s: AppSettings, index: Int, all: List<Provider>) {
    val ctx = LocalContext.current
    val keys by vm.keys.collectAsStateWithLifecycle()
    val probes by vm.probes.collectAsStateWithLifecycle()
    var secret by remember { mutableStateOf("") }
    fun move(by: Int) { val to = index + by; if (to in all.indices) vm.set { copy(order = all.toMutableList().apply { add(to, removeAt(index)) }) } }
    Column(Modifier.padding(bottom = 14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(Modifier.padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.priority), Modifier.weight(1f).padding(start = 8.dp), style = MaterialTheme.typography.titleMedium)
            IconButton({ move(-1) }, enabled = index > 0) { Icon(Icons.Rounded.ArrowUpward, stringResource(R.string.up)) }
            IconButton({ move(1) }, enabled = index < all.lastIndex) { Icon(Icons.Rounded.ArrowDownward, stringResource(R.string.down)) }
        }
        val about = when (p) { Provider.APERTURE -> R.string.about_aperture; Provider.SYSTEM -> R.string.about_system; Provider.LOCAL -> R.string.about_local; Provider.CUSTOM -> R.string.about_custom; else -> null }
        if (about != null) Text(stringResource(about), Modifier.padding(horizontal = 16.dp), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (p == Provider.LOCAL) LocalModels(vm, s)
        if (p == Provider.CUSTOM) {
            var url by remember { mutableStateOf(s.customUrl) }
            var model by remember { mutableStateOf(s.model(p)) }
            OutlinedTextField(url, { url = it; vm.set { copy(customUrl = it.trim()) } }, Modifier.fillMaxWidth().padding(horizontal = 16.dp), label = { Text("URL") }, placeholder = { Text("https://…/v1") }, singleLine = true)
            OutlinedTextField(model, { model = it; vm.set { copy(models = models + (p to it.trim())) } }, Modifier.fillMaxWidth().padding(horizontal = 16.dp), label = { Text(stringResource(R.string.model)) }, singleLine = true)
        }
        if (p.models.size > 1) Choice(stringResource(R.string.model), p.models, s.model(p), { it.substringAfterLast('/') }) { vm.set { copy(models = models + (p to it)) } }
        if (p.requiresKey || p == Provider.CUSTOM) {
            keys[p].orEmpty().forEach { k ->
                val probe = probes[k.id]
                Row(Modifier.padding(start = 16.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("${k.label} · ${k.masked}", style = MaterialTheme.typography.titleSmall)
                        val note = when { probe?.running == true -> "…"; probe?.ok == true -> stringResource(R.string.key_works); probe != null -> probe.message.orEmpty(); k.isCoolingDown -> stringResource(R.string.key_resting); else -> stringResource(R.string.key_today, k.requestsToday) }
                        Text(note, style = MaterialTheme.typography.bodySmall, color = if (probe != null && !probe.ok && !probe.running) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    IconButton({ vm.testKey(p, k) }) { Icon(if (probe?.ok == true) Icons.Rounded.CheckCircle else Icons.Rounded.Verified, stringResource(R.string.key_test)) }
                    IconButton({ vm.deleteKey(p, k.id) }) { Icon(Icons.Rounded.Delete, stringResource(R.string.delete)) }
                }
            }
            OutlinedTextField(secret, { secret = it }, Modifier.fillMaxWidth().padding(horizontal = 16.dp), label = { Text(stringResource(R.string.key_paste)) }, placeholder = { Text(p.keyHint) }, singleLine = true, visualTransformation = PasswordVisualTransformation())
            Row(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                BigButton(stringResource(R.string.add), Icons.Rounded.Add, Modifier.weight(1f), enabled = secret.length >= 8) { if (vm.addKey(p, "", secret).isSuccess) secret = "" }
                if (p.docsUrl.isNotBlank()) BigButton(stringResource(R.string.key_get), Icons.AutoMirrored.Rounded.OpenInNew, Modifier.weight(1f), filled = false) { runCatching { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(p.docsUrl))) } }
            }
        }
    }
}

@Composable
private fun LocalModels(vm: AppViewModel, s: AppSettings) {
    val engine = OpenFlowApp.instance.engine.local
    val state by engine.state.collectAsStateWithLifecycle()
    if (!engine.possible) { Text(stringResource(R.string.local_impossible), Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.error); return }
    val names = mapOf(LocalModel.BASE to R.string.local_base, LocalModel.SMALL to R.string.local_small, LocalModel.TURBO to R.string.local_turbo)
    LocalModel.entries.forEach { m ->
        val here = m in state.installed
        Row(Modifier.clickable(enabled = here) { vm.set { copy(localModel = m.name) } }.padding(start = 16.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(stringResource(names.getValue(m)) + if (engine.chosen(s.localModel) == m) " ✓" else "", style = MaterialTheme.typography.titleSmall)
                Text("${m.megabytes} Mo · Whisper", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (state.fetching == m) LinearProgressIndicator({ state.progress }, Modifier.fillMaxWidth().padding(top = 4.dp, end = 12.dp))
            }
            when {
                here -> IconButton({ engine.delete(m) }) { Icon(Icons.Rounded.Delete, stringResource(R.string.delete)) }
                state.fetching == null -> IconButton({ engine.download(m) }) { Icon(Icons.Rounded.Download, stringResource(R.string.download)) }
            }
        }
    }
    if (state.failed) Text(stringResource(R.string.error_network), Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.error)
}
