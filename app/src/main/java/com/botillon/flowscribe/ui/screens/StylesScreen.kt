package com.botillon.flowscribe.ui.screens

import com.botillon.flowscribe.data.title
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.botillon.flowscribe.R
import com.botillon.flowscribe.data.PromptPreset
import com.botillon.flowscribe.data.about
import com.botillon.flowscribe.ui.AppViewModel
import com.botillon.flowscribe.ui.components.BigButton
import com.botillon.flowscribe.ui.components.Group
import com.botillon.flowscribe.ui.components.Line
import com.botillon.flowscribe.ui.components.Page

@Composable
fun StylesScreen(vm: AppViewModel) {
    val s by vm.settings.collectAsStateWithLifecycle()
    val prompts by vm.prompts.collectAsStateWithLifecycle()
    val words by vm.dictionary.collectAsStateWithLifecycle()
    val ctx = androidx.compose.ui.platform.LocalContext.current
    var editing by remember { mutableStateOf<PromptPreset?>(null) }
    var term by remember { mutableStateOf("") }
    var replacement by remember { mutableStateOf("") }

    Page(stringResource(R.string.tab_styles), stringResource(R.string.styles_subtitle)) {
        items(prompts, key = { it.id }) { p ->
            val on = p.id == s.activePromptId
            Group(modifier = Modifier.animateItem()) {
                Line(p.title(ctx), p.about(ctx), if (on) Icons.Rounded.Check else Icons.Rounded.RadioButtonUnchecked, onClick = { vm.selectPrompt(p.id) }) {
                    Row {
                        IconButton({ editing = p }) { Icon(Icons.Rounded.Edit, stringResource(R.string.edit)) }
                        if (!p.builtIn) IconButton({ vm.deletePrompt(p.id) }) { Icon(Icons.Rounded.Delete, stringResource(R.string.delete)) }
                    }
                }
            }
        }
        item { BigButton(stringResource(R.string.style_new), Icons.Rounded.Add, Modifier.fillMaxWidth(), filled = false) { editing = PromptPreset(id = "", name = "", instructions = "") } }
        item {
            Group(stringResource(R.string.dictionary)) {
                Text(stringResource(R.string.dictionary_why), Modifier.padding(horizontal = 16.dp, vertical = 8.dp), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                words.forEach { w -> Line(w.term, if (w.replacement.isBlank()) "" else "→ ${w.replacement}") { IconButton({ vm.deleteDictionaryEntry(w.id) }) { Icon(Icons.Rounded.Delete, stringResource(R.string.delete)) } } }
                Row(Modifier.padding(horizontal = 16.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(term, { term = it }, Modifier.weight(1f), label = { Text(stringResource(R.string.word)) }, singleLine = true)
                    OutlinedTextField(replacement, { replacement = it }, Modifier.weight(1f), label = { Text(stringResource(R.string.word_becomes)) }, singleLine = true)
                }
                BigButton(stringResource(R.string.add), Icons.Rounded.Add, Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), enabled = term.isNotBlank()) { vm.addDictionaryEntry(term, replacement, false); term = ""; replacement = "" }
            }
        }
    }

    editing?.let { p ->
        var name by remember(p) { mutableStateOf(p.name) }
        var text by remember(p) { mutableStateOf(p.instructions) }
        var apps by remember(p) { mutableStateOf(p.appPackages.joinToString(", ")) }
        ModalBottomSheet({ editing = null }, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
            Column(Modifier.imePadding().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(name, { name = it }, Modifier.fillMaxWidth(), label = { Text(stringResource(R.string.name)) }, singleLine = true)
                OutlinedTextField(text, { text = it }, Modifier.fillMaxWidth(), label = { Text(stringResource(R.string.instructions)) }, supportingText = { Text("{{app}}  {{lang}}  {{date}}") }, minLines = 5)
                OutlinedTextField(apps, { apps = it }, Modifier.fillMaxWidth(), label = { Text(stringResource(R.string.style_apps)) }, placeholder = { Text("com.whatsapp, com.discord") })
                BigButton(stringResource(R.string.save), Icons.Rounded.Check, Modifier.fillMaxWidth(), enabled = name.isNotBlank() && text.isNotBlank()) {
                    val packages = apps.split(',', ' ', '\n').map { it.trim() }.filter { it.isNotBlank() }
                    if (p.id.isBlank()) vm.createPrompt(name, "", text, packages) else vm.updatePrompt(p.copy(name = name.trim(), instructions = text.trim(), appPackages = packages))
                    editing = null
                }
            }
        }
    }
}
