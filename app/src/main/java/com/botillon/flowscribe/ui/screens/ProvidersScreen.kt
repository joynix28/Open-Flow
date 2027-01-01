package com.botillon.flowscribe.ui.screens

import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.ErrorOutline
import com.botillon.flowscribe.ui.components.Line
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Add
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
import com.botillon.flowscribe.data.ApiKeyStore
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
import android.content.ClipboardManager
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.DragHandle
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material3.TextButton
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.zIndex
import com.botillon.flowscribe.ui.components.grip
import com.botillon.flowscribe.ui.components.rememberReorder
import com.botillon.flowscribe.ui.theme.LocalMotion
import com.botillon.flowscribe.ui.theme.card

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
    val history by vm.history.collectAsStateWithLifecycle()
    val local by OpenFlowApp.instance.engine.local.state.collectAsStateWithLifecycle()
    var open by rememberSaveable { mutableStateOf<Provider?>(null) }
    val ready = remember(s, keys, local) { OpenFlowApp.instance.engine.ready(s) }
    val list = rememberLazyListState()
    // Pendant que l'on tire une ligne, l'ordre vit ici ; il n'est enregistré qu'au lâcher.
    var ranked by remember(s.order, s.ranked) { mutableStateOf(s.ranked) }
    val reorder = rememberReorder(list, ranked.map { it.id }) { a, b -> ranked = ranked.toMutableList().apply { add(b, removeAt(a)) } }
    val speeds = remember(history) { history.groupBy { it.provider }.mapValues { (_, h) -> h.take(12).map { it.latencyMs }.average() } }

    Page(stringResource(R.string.tab_providers), stringResource(R.string.providers_subtitle), list = list) {
        item(key = "relay") {
            Group(stringResource(R.string.relay)) {
                Choice("", RelayMode.entries, s.relay, { stringResource(it.label) }, stringResource(s.relay.hint)) { vm.set { copy(relay = it) } }
                Reveal(s.relay == RelayMode.HEDGE) { Range(stringResource(R.string.patience), s.hedgeDelayMs / 1000f, 0.4f..5f, show = { "%.1f s".format(it) }) { vm.set { copy(hedgeDelayMs = (it * 1000).toLong()) } } }
            }
        }
        item(key = "keys") { MyKeys(vm) }
        item(key = "order") {
            Column(Modifier.padding(horizontal = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(R.string.order_how), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (speeds.size > 1) BigButton(stringResource(R.string.order_speed), Icons.Rounded.Speed, filled = false) {
                    vm.set { copy(order = ranked.filter { it.id in speeds }.sortedBy { speeds.getValue(it.id) } + ranked.filter { it.id !in speeds }) }
                }
            }
        }
        items(ranked, key = { it.id }) { p ->
            val held = reorder.held == p.id
            val lift by animateFloatAsState(if (held) 1f else 0f, LocalMotion.current.fast(), label = "lift")
            Column(
                (if (held) Modifier else Modifier.animateItem()).zIndex(if (held) 1f else 0f)
                    .graphicsLayer { translationY = if (held) reorder.shift else 0f; scaleX = 1f + 0.025f * lift; scaleY = 1f + 0.025f * lift; shadowElevation = 22f * lift; shape = RoundedCornerShape(24.dp); clip = false }
                    .fillMaxWidth().then(if (held) Modifier.background(MaterialTheme.colorScheme.surfaceContainerHigh, MaterialTheme.shapes.large) else Modifier).card(),
            ) {
                Row(Modifier.clickable { open = if (open == p) null else p }.padding(start = 14.dp, end = 4.dp, top = 10.dp, bottom = 10.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    val on = p in ready
                    Box(Modifier.size(34.dp).clip(CircleShape).background(if (on) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerHighest), contentAlignment = Alignment.Center) {
                        Text(if (on) "${ranked.filter { it in ready }.indexOf(p) + 1}" else "–", style = MaterialTheme.typography.titleSmall, color = if (on) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Column(Modifier.weight(1f)) {
                        Text(p.title(), style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(status(p, s, on, keys[p].orEmpty().size), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        // Le modèle se voit sans ouvrir la fiche.
                        val detail = listOfNotNull(
                            if (p.models.size > 1 || p == Provider.CUSTOM) s.model(p).substringAfterLast('/') else if (p == Provider.LOCAL) OpenFlowApp.instance.engine.local.chosen(s.localModel)?.let { localName(it) } else null,
                            speeds[p.id]?.let { "%.1f s".format(it / 1000) },
                        ).joinToString(" · ")
                        if (detail.isNotEmpty()) Text(detail, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    Switch(p !in s.disabled, { v -> vm.set { copy(disabled = if (v) disabled - p else disabled + p) } })
                    val index = ranked.indexOf(p)
                    fun shiftBy(by: Int): Boolean { val to = index + by; if (to !in ranked.indices) return false; vm.set { copy(order = ranked.toMutableList().apply { add(to, removeAt(index)) }) }; return true }
                    val up = stringResource(R.string.up); val down = stringResource(R.string.down); val handle = stringResource(R.string.order_handle)
                    Icon(
                        Icons.Rounded.DragHandle, handle, tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.grip(reorder, p.id) { vm.set { copy(order = ranked) } }.semantics { customActions = listOf(CustomAccessibilityAction(up) { shiftBy(-1) }, CustomAccessibilityAction(down) { shiftBy(1) }) }.padding(12.dp),
                    )
                }
                Reveal(open == p && reorder.held == null) { Details(vm, p, s) }
            }
        }
    }
}

@Composable
private fun status(p: Provider, s: AppSettings, ready: Boolean, keys: Int): String = listOfNotNull(
    stringResource(if (p in s.disabled) R.string.off else if (ready) R.string.provider_ready else if (p.requiresKey) R.string.provider_needs_key else R.string.provider_not_set),
    if (keys > 0) stringResource(R.string.keys_count, keys) else null,
    if (!p.takesKey) stringResource(R.string.provider_no_key) else if (p.keyOptional && p != Provider.CUSTOM) stringResource(R.string.provider_no_key) else if (p.free) stringResource(R.string.provider_free) else if (p.credit) stringResource(R.string.provider_credit) else stringResource(R.string.provider_paid),
).joinToString(" · ")

private val ABOUT = mapOf(
    Provider.GROQ to R.string.about_groq, Provider.GEMINI to R.string.about_gemini, Provider.AZURE to R.string.about_azure, Provider.SPEECHMATICS to R.string.about_slow, Provider.GLADIA to R.string.about_slow,
    Provider.ASSEMBLYAI to R.string.about_slow, Provider.HUGGINGFACE to R.string.about_huggingface, Provider.CLOUDFLARE to R.string.about_cloudflare, Provider.APERTURE to R.string.about_aperture,
    Provider.COHERE to R.string.about_cohere, Provider.QWEN to R.string.about_qwen, Provider.SYSTEM to R.string.about_system, Provider.LOCAL to R.string.about_local, Provider.CUSTOM to R.string.about_custom,
)

@Composable
private fun Details(vm: AppViewModel, p: Provider, s: AppSettings) {
    val keys by vm.keys.collectAsStateWithLifecycle()
    val probes by vm.probes.collectAsStateWithLifecycle()
    val found by vm.models.collectAsStateWithLifecycle()
    LaunchedEffect(p, keys[p]) { if (p in setOf(Provider.GEMINI, Provider.GROQ, Provider.MISTRAL, Provider.OPENAI, Provider.CUSTOM)) vm.findModels(p) }
    Column(Modifier.padding(bottom = 14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        ABOUT[p]?.let { Text(stringResource(it), Modifier.padding(horizontal = 16.dp), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        if (p == Provider.LOCAL) LocalModels(vm, s)
        if (p == Provider.CUSTOM) {
            var url by remember { mutableStateOf(s.customUrl) }
            OutlinedTextField(url, { url = it; vm.set { copy(customUrl = it.trim()) } }, Modifier.fillMaxWidth().padding(horizontal = 16.dp), label = { Text("URL") }, placeholder = { Text("https://…/v1") }, singleLine = true)
        }
        val offered = (p.models + found[p].orEmpty()).distinct()
        if (offered.size > 1) Choice(stringResource(R.string.model), offered, s.model(p), { it.substringAfterLast('/') }, if (p in found) stringResource(R.string.models_live) else "") { vm.set { copy(models = models + (p to it)) } }
        if (p.takesKey) {
            val mine = keys[p].orEmpty()
            Row(Modifier.padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                // Un point par place : plein si la clé marche, rouge si elle est refusée, creux s'il reste de la place.
                repeat(ApiKeyStore.MAX_KEYS) { i ->
                    val k = mine.getOrNull(i); val probe = k?.let { probes[it.id] }
                    val ink = if (k == null) MaterialTheme.colorScheme.outlineVariant else if (probe?.ok == false && !probe.running) MaterialTheme.colorScheme.error else if (k.isCoolingDown) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.primary
                    Box(Modifier.size(if (k == null) 8.dp else 12.dp).clip(CircleShape).background(ink))
                }
                Text(stringResource(R.string.keys_slots, mine.size, ApiKeyStore.MAX_KEYS), Modifier.weight(1f).padding(start = 6.dp), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (mine.size > 1) TextButton({ vm.testAll(p) }) { Text(stringResource(R.string.keys_test_all)) }
            }
            Text(stringResource(R.string.keys_how), Modifier.padding(horizontal = 16.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            mine.forEach { k ->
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
            // Une clé suffit : en ajouter une autre se demande.
            var more by remember(p) { mutableStateOf(false) }
            if (keys[p].orEmpty().isEmpty() || more) AddKey(vm, p, Modifier.padding(horizontal = 16.dp)) { more = false }
            else if (mine.size < ApiKeyStore.MAX_KEYS) BigButton(stringResource(R.string.key_more), Icons.Rounded.Add, Modifier.fillMaxWidth().padding(horizontal = 16.dp), filled = false) { more = true }
        }
    }
}

/** Les clés déjà là, avec leur état : la première chose à voir avant d'en ajouter une. Vérifiées à l'ouverture. */
@Composable
fun MyKeys(vm: AppViewModel) {
    val keys by vm.keys.collectAsStateWithLifecycle()
    val probes by vm.probes.collectAsStateWithLifecycle()
    val mine = keys.flatMap { (p, l) -> l.map { p to it } }
    LaunchedEffect(mine.map { it.second.id }) { mine.forEach { (p, k) -> if (probes[k.id] == null) vm.testKey(p, k) } }
    if (mine.isEmpty()) return
    Group(stringResource(R.string.key_mine, mine.size)) {
        mine.forEach { (p, k) ->
            val probe = probes[k.id]
            val ok = probe?.ok == true
            Line(p.shortLabel, k.masked + " · " + when { probe == null || probe.running -> "…"; ok -> stringResource(R.string.key_works); else -> probe.message.orEmpty() }, if (ok) Icons.Rounded.CheckCircle else if (probe == null || probe.running) Icons.Rounded.Key else Icons.Rounded.ErrorOutline)
        }
    }
}

/** Obtenir, copier, coller : trois gestes, dans l'ordre où on les fait. Partagé avec le guide. */
@Composable
fun AddKey(vm: AppViewModel, p: Provider, modifier: Modifier = Modifier, onAdded: () -> Unit = {}) {
    val ctx = LocalContext.current
    var secret by remember(p) { mutableStateOf("") }
    var region by rememberSaveable { mutableStateOf("francecentral") }
    var typing by remember(p) { mutableStateOf(false) }
    fun add(text: String) {
        val clean = if (p != Provider.AZURE) text.trim() else text.trim().split(Regex("\\s+")).filter { it.isNotBlank() }.joinToString("\n") { if ('|' in it) it else "$region|$it" }
        if (vm.pasteKeys(p, clean) != null) { secret = ""; typing = false; onAdded() }
    }
    Column(modifier, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (p.docsUrl.isNotBlank()) {
            Step(1, stringResource(R.string.key_step1, p.shortLabel))
            BigButton(stringResource(R.string.key_get), Icons.AutoMirrored.Rounded.OpenInNew, Modifier.fillMaxWidth(), filled = false) { runCatching { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(p.docsUrl))) } }
            Step(2, stringResource(if (p == Provider.CLOUDFLARE) R.string.key_cloudflare else R.string.key_step2, p.keyHint))
        }
        if (p == Provider.AZURE) OutlinedTextField(region, { region = it.trim() }, Modifier.fillMaxWidth(), label = { Text(stringResource(R.string.key_region)) }, singleLine = true)
        BigButton(stringResource(R.string.key_paste_now), Icons.Rounded.ContentPaste, Modifier.fillMaxWidth()) {
            // Lu seulement à ce toucher.
            val clip = ctx.getSystemService(ClipboardManager::class.java)?.primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(ctx)?.toString().orEmpty()
            if (clip.isBlank()) vm.notify(R.string.key_empty) else add(clip)
        }
        if (typing) {
            OutlinedTextField(secret, { secret = it }, Modifier.fillMaxWidth(), label = { Text(stringResource(R.string.key_paste)) }, placeholder = { Text(p.keyHint) }, singleLine = true, visualTransformation = PasswordVisualTransformation())
            BigButton(stringResource(R.string.add), Icons.Rounded.Add, Modifier.fillMaxWidth(), filled = false, enabled = secret.length >= 8) { add(secret) }
        } else TextButton({ typing = true }) { Text(stringResource(R.string.key_type)) }
    }
}

@Composable
fun Step(n: Int, text: String) = Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
    Box(Modifier.size(26.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primaryContainer), contentAlignment = Alignment.Center) { Text("$n", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onPrimaryContainer) }
    Text(text, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
}

@Composable
private fun localName(m: LocalModel) = stringResource(when (m) { LocalModel.TINY -> R.string.local_tiny; LocalModel.BASE -> R.string.local_base; LocalModel.SMALL -> R.string.local_small; LocalModel.TURBO -> R.string.local_turbo })

@Composable
private fun LocalModels(vm: AppViewModel, s: AppSettings) {
    val engine = OpenFlowApp.instance.engine.local
    val state by engine.state.collectAsStateWithLifecycle()
    if (!engine.possible) { Text(stringResource(R.string.local_impossible), Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.error); return }
    LocalModel.entries.forEach { m ->
        val here = m in state.installed
        Row(Modifier.clickable(enabled = here) { vm.set { copy(localModel = m.name) } }.padding(start = 16.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(localName(m) + if (engine.chosen(s.localModel) == m) " ✓" else "", style = MaterialTheme.typography.titleSmall)
                Text("${m.megabytes} Mo · Whisper ${m.name.lowercase()}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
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
