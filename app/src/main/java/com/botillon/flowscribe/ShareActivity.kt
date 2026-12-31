package com.botillon.flowscribe

import com.botillon.flowscribe.data.title
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.content.IntentCompat
import com.botillon.flowscribe.ai.EngineInput
import com.botillon.flowscribe.ai.EngineResult
import com.botillon.flowscribe.audio.SoundFile
import com.botillon.flowscribe.data.HistoryEntry
import com.botillon.flowscribe.data.PromptPreset
import com.botillon.flowscribe.service.TextInserter
import com.botillon.flowscribe.ui.components.BigButton
import com.botillon.flowscribe.ui.components.Chip
import com.botillon.flowscribe.ui.theme.OpenFlowTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext

/**
 * Deux portes d'entrée depuis les autres applications : partager un message vocal pour le lire, ou sélectionner du
 * texte pour le faire réécrire dans un style.
 */
class ShareActivity : ComponentActivity() {
    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        enableEdgeToEdge()
        val sound = if (intent.action == Intent.ACTION_SEND) IntentCompat.getParcelableExtra(intent, Intent.EXTRA_STREAM, Uri::class.java) else null
        val chosen = intent.getCharSequenceExtra(Intent.EXTRA_PROCESS_TEXT)?.toString()
        val writable = !intent.getBooleanExtra(Intent.EXTRA_PROCESS_TEXT_READONLY, false)
        if (sound == null && chosen.isNullOrBlank()) return finish()
        setContent {
            val app = OpenFlowApp.instance
            var settings by remember { mutableStateOf<com.botillon.flowscribe.data.AppSettings?>(null) }
            LaunchedEffect(Unit) { settings = app.settingsStore.settings.first() }
            settings?.let { s -> OpenFlowTheme(s) { ModalBottomSheet({ finish() }) { if (sound != null) Heard(sound) else Rewrite(chosen!!, writable) } } }
        }
    }

    @Composable
    private fun Heard(uri: Uri) {
        var text by remember { mutableStateOf<String?>(null) }
        var error by remember { mutableStateOf<String?>(null) }
        LaunchedEffect(uri) {
            val app = OpenFlowApp.instance
            withContext(Dispatchers.IO) {
                val s = app.settingsStore.settings.first()
                val pieces = SoundFile.pieces(this@ShareActivity, uri)
                if (pieces.isEmpty()) { error = getString(R.string.share_unreadable); return@withContext }
                val out = StringBuilder()
                for (wav in pieces) when (val r = app.engine.transcribe(EngineInput(wav, s, app.settingsStore.prompts.first(), app.settingsStore.dictionary.first()))) {
                    is EngineResult.Success -> { out.append(r.data.text.trim()).append(' '); text = out.toString(); app.settingsStore.addHistory(HistoryEntry(text = r.data.text, provider = r.data.provider.id, model = r.data.model, latencyMs = r.data.latencyMs, injected = false)) }
                    is EngineResult.Failure -> if (out.isEmpty()) error = r.message
                }
                if (text == null && error == null) error = getString(R.string.error_silence)
            }
        }
        Answer(stringResource(R.string.share_audio), text, error, null)
    }

    @Composable
    private fun Rewrite(original: String, writable: Boolean) {
        val app = OpenFlowApp.instance
        var styles by remember { mutableStateOf<List<PromptPreset>>(emptyList()) }
        var style by remember { mutableStateOf<PromptPreset?>(null) }
        var text by remember { mutableStateOf<String?>(original) }
        var error by remember { mutableStateOf<String?>(null) }
        LaunchedEffect(Unit) { styles = app.settingsStore.prompts.first() }
        LaunchedEffect(style) {
            val p = style ?: return@LaunchedEffect
            text = null; error = null
            val out = withContext(Dispatchers.IO) { app.engine.rewrite(original, p, app.settingsStore.settings.first().copy(correct = true), app.settingsStore.dictionary.first()) }
            if (out == null) error = getString(R.string.share_no_writer) else text = out
        }
        LazyRow(Modifier.padding(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) { items(styles, key = { it.id }) { p -> Chip(p.title(this@ShareActivity), p == style) { style = p } } }
        Answer(stringResource(R.string.share_rewrite), text, error, if (writable && style != null) ({ t -> setResult(RESULT_OK, Intent().putExtra(Intent.EXTRA_PROCESS_TEXT, t)); finish() }) else null)
    }

    @Composable
    private fun Answer(title: String, text: String?, error: String?, onReplace: ((String) -> Unit)?) {
        Column(Modifier.fillMaxWidth().padding(20.dp).navigationBarsPadding(), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Text(title, style = MaterialTheme.typography.titleLarge)
            if (error != null) Text(error, color = MaterialTheme.colorScheme.error)
            else if (text == null) LinearProgressIndicator(Modifier.fillMaxWidth())
            if (text != null) {
                SelectionContainer(Modifier.heightIn(max = 340.dp).verticalScroll(rememberScrollState())) { Text(text, style = MaterialTheme.typography.bodyLarge) }
                if (onReplace != null) BigButton(stringResource(R.string.replace), Icons.Rounded.Check, Modifier.fillMaxWidth()) { onReplace(text) }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    BigButton(stringResource(R.string.copy), Icons.Rounded.ContentCopy, Modifier.weight(1f), filled = onReplace == null) { TextInserter.copyToClipboard(this@ShareActivity, text); finish() }
                    BigButton(stringResource(R.string.share), Icons.Rounded.Share, Modifier.weight(1f), filled = false) { startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text), null)) }
                }
            }
        }
    }
}
