package com.botillon.flowscribe.ui.screens

import android.content.Intent
import android.net.Uri
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BarChart
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.BubbleChart
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Keyboard
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.School
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material.icons.rounded.TextFields
import androidx.compose.material.icons.rounded.Translate
import androidx.compose.material.icons.rounded.Widgets
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.botillon.flowscribe.BuildConfig
import com.botillon.flowscribe.Permissions
import com.botillon.flowscribe.R
import com.botillon.flowscribe.audio.Microphones
import com.botillon.flowscribe.data.AppSettings
import com.botillon.flowscribe.data.BubbleAccent
import com.botillon.flowscribe.data.BubbleGesture
import com.botillon.flowscribe.data.BubbleIcon
import com.botillon.flowscribe.data.BubbleShape
import com.botillon.flowscribe.data.GlassLevel
import com.botillon.flowscribe.data.InsertMode
import com.botillon.flowscribe.data.KeyStyle
import com.botillon.flowscribe.data.MicMode
import com.botillon.flowscribe.data.MotionLevel
import com.botillon.flowscribe.data.Palette
import com.botillon.flowscribe.data.ThemeMode
import com.botillon.flowscribe.service.BubbleFace
import com.botillon.flowscribe.service.CaptureShield
import com.botillon.flowscribe.service.KeyActions
import com.botillon.flowscribe.service.KeyboardPanel
import com.botillon.flowscribe.service.Languages
import com.botillon.flowscribe.system.KeepAlive
import com.botillon.flowscribe.system.Updates
import com.botillon.flowscribe.ui.AppViewModel
import com.botillon.flowscribe.ui.PermKind
import com.botillon.flowscribe.ui.PermissionState
import com.botillon.flowscribe.ui.components.BigButton
import com.botillon.flowscribe.ui.components.Chip
import com.botillon.flowscribe.ui.components.Choice
import com.botillon.flowscribe.ui.components.Group
import com.botillon.flowscribe.ui.components.Line
import com.botillon.flowscribe.ui.components.LiquidBar
import com.botillon.flowscribe.ui.components.Page
import com.botillon.flowscribe.ui.components.Range
import com.botillon.flowscribe.ui.components.Reveal
import com.botillon.flowscribe.ui.components.Toggle
import com.botillon.flowscribe.ui.theme.LocalDark
import com.botillon.flowscribe.ui.theme.ambient
import com.botillon.flowscribe.ui.theme.glassSource
import com.botillon.flowscribe.ui.theme.rememberGlassState
import com.botillon.flowscribe.ui.theme.scheme
import kotlinx.coroutines.launch

enum class Section(val title: Int) { LOOK(R.string.sec_look), DICTATION(R.string.sec_dictation), PHONE(R.string.sec_phone), YOURS(R.string.sec_yours) }

enum class SettingsPage(val section: Section, val title: Int, val text: Int, val icon: ImageVector) {
    LOOK(Section.LOOK, R.string.set_look, R.string.set_look_text, Icons.Rounded.Palette),
    BUBBLE(Section.LOOK, R.string.bubble, R.string.set_bubble_text, Icons.Rounded.BubbleChart),
    KEYBOARD(Section.LOOK, R.string.quick_keyboard, R.string.set_keyboard_text, Icons.Rounded.Keyboard),
    WIDGETS(Section.LOOK, R.string.set_widgets, R.string.set_widgets_text, Icons.Rounded.Widgets),
    NOTIFICATION(Section.LOOK, R.string.set_notification, R.string.set_notification_text, Icons.Rounded.Notifications),
    LANGUAGES(Section.DICTATION, R.string.set_languages, R.string.set_languages_text, Icons.Rounded.Translate),
    VOICE(Section.DICTATION, R.string.set_voice, R.string.set_voice_text, Icons.Rounded.Mic),
    TEXT(Section.DICTATION, R.string.set_text, R.string.set_text_text, Icons.Rounded.TextFields),
    GUARDED(Section.DICTATION, R.string.set_guarded, R.string.set_guarded_text, Icons.Rounded.Security),
    LINK(Section.PHONE, R.string.set_link, R.string.set_link_text, Icons.Rounded.Link),
    BACKGROUND(Section.PHONE, R.string.set_background, R.string.set_background_text, Icons.Rounded.BatteryChargingFull),
    UPDATES(Section.PHONE, R.string.set_updates, R.string.set_updates_text, Icons.Rounded.SystemUpdate),
    HISTORY(Section.YOURS, R.string.widget_history, R.string.set_history_text, Icons.Rounded.History),
    STATS(Section.YOURS, R.string.set_stats, R.string.set_stats_text, Icons.Rounded.BarChart),
    ABOUT(Section.YOURS, R.string.set_about, R.string.set_about_text, Icons.Rounded.Info),
}

@Composable
fun SettingsScreen(vm: AppViewModel, page: SettingsPage?, request: (PermKind) -> Unit, onPage: (SettingsPage?) -> Unit) {
    val s by vm.settings.collectAsStateWithLifecycle()
    val perms by vm.permissions.collectAsStateWithLifecycle()
    val history by vm.history.collectAsStateWithLifecycle()
    var query by rememberSaveable(page) { mutableStateOf("") }
    if (page == null) {
        val ctx = LocalContext.current
        Page(stringResource(R.string.tab_settings)) {
            item(key = "find") { OutlinedTextField(query, { query = it }, Modifier.fillMaxWidth(), leadingIcon = { Icon(Icons.Rounded.Search, null) }, label = { Text(stringResource(R.string.search_settings)) }, singleLine = true, shape = RoundedCornerShape(22.dp)) }
            val found = SettingsPage.entries.filter { p -> query.isBlank() || query.trim().lowercase() in (ctx.getString(p.title) + " " + ctx.getString(p.text)).lowercase() }
            Section.entries.forEach { sec ->
                val pages = found.filter { it.section == sec }
                if (pages.isNotEmpty()) item(key = sec.name) { Group(stringResource(sec.title)) { pages.forEach { p -> Line(stringResource(p.title), stringResource(p.text), p.icon, onClick = { onPage(p) }) } } }
            }
            if (query.isBlank()) item(key = "guide") { Group { Line(stringResource(R.string.guide), stringResource(R.string.guide_text), Icons.Rounded.School, onClick = vm::replayGuide) } }
        }
        return
    }
    Page(stringResource(page.title), onBack = { onPage(null) }) {
        when (page) {
            SettingsPage.LOOK -> look(vm, s)
            SettingsPage.BUBBLE -> bubble(vm, s, perms)
            SettingsPage.LANGUAGES -> languages(vm, s)
            SettingsPage.VOICE -> voice(vm, s)
            SettingsPage.TEXT -> text(vm, s)
            SettingsPage.KEYBOARD -> keyboard(vm, s, perms, request)
            SettingsPage.NOTIFICATION -> notification(vm, s)
            SettingsPage.GUARDED -> guarded(vm, s, perms, request)
            SettingsPage.BACKGROUND -> background(vm, s, perms, request)
            SettingsPage.LINK -> link(vm, s)
            SettingsPage.WIDGETS -> widgets(vm, s)
            SettingsPage.UPDATES -> updates(vm, s)
            SettingsPage.HISTORY -> history(vm, history, query) { query = it }
            SettingsPage.STATS -> stats(vm, history, s)
            SettingsPage.ABOUT -> about(vm)
        }
    }
}

/** Les langues parlées. Une seule : elle est imposée au moteur, qui ne devine plus. Plusieurs : il choisit parmi elles. */
private fun LazyListScope.languages(vm: AppViewModel, s: AppSettings) {
    item { Lead(R.string.languages_why) }
    item {
        val ctx = LocalContext.current
        val mine = s.languages.ifEmpty { if (s.language == "auto") emptyList() else listOf(s.language) }
        fun use(l: List<String>) = vm.set { copy(languages = l, language = l.singleOrNull() ?: "auto") }
        Group(stringResource(R.string.languages_mine)) {
            FlowRow(Modifier.padding(16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Chip(stringResource(R.string.languages_all), mine.isEmpty()) { use(emptyList()) }
                Languages.all.drop(1).forEach { l -> Chip(Languages.name(ctx, l), l in mine) { use(if (l in mine) mine - l else mine + l) } }
            }
        }
    }
    item {
        Group {
            Toggle(stringResource(R.string.mixed), stringResource(R.string.mixed_why), s.mixed) { vm.set { copy(mixed = it) } }
            Toggle(stringResource(R.string.correct), stringResource(R.string.correct_why), s.correct) { vm.set { copy(correct = it) } }
        }
    }
    item { val ctx = LocalContext.current; Group { Choice(stringResource(R.string.translate), listOf("") + Languages.all.drop(1), s.translateTo, { if (it.isEmpty()) stringResource(R.string.translate_none) else Languages.name(ctx, it) }, stringResource(R.string.translate_why)) { vm.set { copy(translateTo = it) } } } }
}

private fun LazyListScope.look(vm: AppViewModel, s: AppSettings) {
    item {
        Group(stringResource(R.string.preview)) {
            Box(Modifier.fillMaxWidth().height(150.dp), contentAlignment = Alignment.Center) {
                val glass = rememberGlassState(s.glass)
                Box(Modifier.matchParentSize().glassSource(glass).ambient { 0.5f }) { Row(Modifier.padding(16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) { Chip(stringResource(R.string.quick_dictate), true) {}; Chip(stringResource(R.string.tab_styles), false) {} } }
                // Tirer la barre d'ici suffit à voir la goutte.
                LiquidBar(rememberPagerState { 3 }, listOf(R.string.tab_home to Icons.Rounded.Mic, R.string.tab_styles to Icons.Rounded.Palette, R.string.tab_settings to Icons.Rounded.Keyboard), glass, Modifier.align(Alignment.BottomCenter).padding(12.dp)) {}
            }
        }
    }
    item {
        Group {
            val dark = LocalDark.current
            Choice(stringResource(R.string.theme), ThemeMode.entries, s.theme, { stringResource(it.label) }) { vm.set { copy(theme = it) } }
            Choice(stringResource(R.string.palette), Palette.entries.filter { it != Palette.DYNAMIC || Build.VERSION.SDK_INT >= 31 }, s.palette, { stringResource(it.label) }, swatch = { if (it == Palette.DYNAMIC) Color.Gray else scheme(it, dark, s.customHue).primary }) { vm.set { copy(palette = it) } }
            Reveal(s.palette == Palette.CUSTOM) { Range(stringResource(R.string.hue), s.customHue, 0f..359f, show = { "${it.toInt()}°" }) { vm.set { copy(customHue = it) } } }
        }
    }
    item {
        Group {
            Choice(stringResource(R.string.glass), GlassLevel.entries, s.glass, { stringResource(it.label) }, stringResource(if (Build.VERSION.SDK_INT >= 31) R.string.glass_why else R.string.glass_old)) { vm.set { copy(glass = it) } }
            Toggle(stringResource(R.string.ambient), stringResource(R.string.ambient_why), s.ambient) { vm.set { copy(ambient = it) } }
            Range(stringResource(R.string.round), s.cardRound.toFloat(), 8f..40f, show = { "${it.toInt()} dp" }) { vm.set { copy(cardRound = it.toInt()) } }
            Range(stringResource(R.string.text_size), s.textScale, 0.85f..1.3f, show = { "${(it * 100).toInt()} %" }) { vm.set { copy(textScale = it) } }
            Choice(stringResource(R.string.motion), MotionLevel.entries, s.motion, { stringResource(it.label) }) { vm.set { copy(motion = it) } }
            Toggle(stringResource(R.string.haptics), checked = s.haptics) { vm.set { copy(haptics = it) } }
        }
    }
    item { val ctx = LocalContext.current; Group { Line(stringResource(R.string.app_language), icon = Icons.Rounded.Language, onClick = { KeepAlive.openLanguage(ctx) }) } }
}

private fun LazyListScope.bubble(vm: AppViewModel, s: AppSettings, perms: PermissionState) {
    item { Group { Box(Modifier.fillMaxWidth().height(116.dp), contentAlignment = Alignment.Center) { Row(horizontalArrangement = Arrangement.spacedBy(28.dp)) { BubbleFace(s, false, 0f); BubbleFace(s, true, 0.5f) } } } }
    item {
        Group {
            Choice(stringResource(R.string.color), BubbleAccent.entries, s.bubbleAccent, { it.name.lowercase().replaceFirstChar(Char::uppercase) }, swatch = { Color(it.glow) }) { vm.set { copy(bubbleAccent = it) } }
            Choice(stringResource(R.string.shape), BubbleShape.entries, s.bubbleShape, { stringResource(it.label) }) { vm.set { copy(bubbleShape = it) } }
            Choice(stringResource(R.string.icon), BubbleIcon.entries, s.bubbleIcon, { stringResource(it.label) }) { vm.set { copy(bubbleIcon = it) } }
            if (com.botillon.flowscribe.ui.theme.liquidPossible) Toggle(stringResource(R.string.bubble_halo), stringResource(R.string.bubble_halo_text), s.bubbleHalo) { vm.set { copy(bubbleHalo = it) } }
            Range(stringResource(R.string.size), s.bubbleSizeDp.toFloat(), 40f..88f, show = { "${it.toInt()} dp" }) { vm.set { copy(bubbleSizeDp = it.toInt()) } }
            Range(stringResource(R.string.opacity), s.bubbleOpacity, 0.35f..1f, show = { "${(it * 100).toInt()} %" }) { vm.set { copy(bubbleOpacity = it) } }
        }
    }
    item {
        Group {
            Toggle(stringResource(R.string.bubble_visible), stringResource(R.string.bubble_visible_why), s.bubbleVisible) { vm.set { copy(bubbleVisible = it) } }
            Choice(stringResource(R.string.quick_gesture), BubbleGesture.entries, s.bubbleGesture, { stringResource(it.label) }) { vm.set { copy(bubbleGesture = it) } }
            Toggle(stringResource(R.string.bubble_direct), stringResource(R.string.bubble_direct_why), s.bubbleDirect) { vm.set { copy(bubbleDirect = it) } }
            Toggle(stringResource(R.string.bubble_snap), checked = s.bubbleSnap) { vm.set { copy(bubbleSnap = it) } }
            Toggle(stringResource(R.string.bubble_capture), stringResource(if (CaptureShield.possible) R.string.bubble_capture_why else R.string.bubble_capture_old), s.hideOnCapture) { vm.set { copy(hideOnCapture = it) } }
            Toggle(stringResource(R.string.bubble_reinforced), stringResource(if (perms.accessibility) R.string.bubble_reinforced_why else R.string.need_accessibility), s.bubbleReinforced, perms.accessibility) { vm.set { copy(bubbleReinforced = it) } }
        }
    }
}

private fun LazyListScope.voice(vm: AppViewModel, s: AppSettings) {
    item {
        val ctx = LocalContext.current
        val mics by remember { Microphones.watch(ctx) }.collectAsStateWithLifecycle(emptyList())
        Group(stringResource(R.string.microphones)) {
            Choice("", listOf("") + mics.map { it.key }, s.micDevice, { k -> mics.firstOrNull { it.key == k }?.let { "${stringResource(it.kind)} · ${it.name}" } ?: stringResource(R.string.theme_system) }, stringResource(R.string.microphones_why)) { vm.set { copy(micDevice = it) } }
            Choice(stringResource(R.string.mic_mode), MicMode.entries, s.micMode, { stringResource(it.label) }, stringResource(R.string.mic_mode_why)) { vm.set { copy(micMode = it) } }
        }
    }
    item {
        Group {
            if (Build.VERSION.SDK_INT >= 33) Toggle(stringResource(R.string.live_voice), stringResource(R.string.live_voice_text), s.liveVoice) { vm.set { copy(liveVoice = it) } }
            Toggle(stringResource(R.string.hush), stringResource(R.string.hush_text), s.hush) { vm.set { copy(hush = it) } }
            Toggle(stringResource(R.string.send_after), stringResource(R.string.send_after_text), s.sendAfter) { vm.set { copy(sendAfter = it) } }
            Toggle(stringResource(R.string.quick_live), stringResource(R.string.live_why), s.streamingMode) { vm.set { copy(streamingMode = it) } }
            Reveal(s.streamingMode) { Toggle("Gemini Live", stringResource(R.string.gemini_live_why), s.geminiLiveEnabled) { vm.set { copy(geminiLiveEnabled = it) } } }
            Range(stringResource(R.string.auto_stop), s.autoStopSec.toFloat(), 0f..8f, 7, { if (it < 1) "–" else "${it.toInt()} s" }) { vm.set { copy(autoStopSec = it.toInt()) } }
            Toggle(stringResource(R.string.gain_mic), stringResource(R.string.gain_mic_text), s.sharedMic) { vm.set { copy(sharedMic = it) } }
            Range(stringResource(R.string.max_duration), s.maxDurationSec.toFloat(), 30f..600f, 18, { "${it.toInt() / 60} min ${it.toInt() % 60} s" }) { vm.set { copy(maxDurationSec = it.toInt()) } }
        }
    }
}

private fun LazyListScope.text(vm: AppViewModel, s: AppSettings) {
    item {
        Group {
            Toggle(stringResource(R.string.punctuation), checked = s.punctuation) { vm.set { copy(punctuation = it) } }
            Toggle(stringResource(R.string.capitals), checked = s.autoCapitalize) { vm.set { copy(autoCapitalize = it) } }
            Toggle(stringResource(R.string.spaces), checked = s.autoSpace) { vm.set { copy(autoSpace = it) } }
            Toggle(stringResource(R.string.spoken_commands), stringResource(R.string.spoken_commands_why), s.spokenCommands) { vm.set { copy(spokenCommands = it) } }
            Toggle(stringResource(R.string.french_typography), checked = s.frenchTypography) { vm.set { copy(frenchTypography = it) } }
        }
    }
    item {
        Group {
            Toggle(stringResource(R.string.always_copy), checked = s.alwaysCopy) { vm.set { copy(alwaysCopy = it) } }
            Toggle(stringResource(R.string.formatting), stringResource(R.string.formatting_why), s.formatting) { vm.set { copy(formatting = it) } }
            Toggle(stringResource(R.string.app_context), stringResource(R.string.app_context_why), s.sendAppContext) { vm.set { copy(sendAppContext = it) } }
            Toggle(stringResource(R.string.app_styles), stringResource(R.string.app_styles_why), s.appAwarePrompts) { vm.set { copy(appAwarePrompts = it) } }
        }
    }
}

private fun LazyListScope.keyboard(vm: AppViewModel, s: AppSettings, perms: PermissionState, request: (PermKind) -> Unit) {
    item { Box(Modifier.fillMaxWidth().clip(MaterialTheme.shapes.large)) { KeyboardPanel(false, KeyActions(), sample = true) } }
    item {
        val ctx = LocalContext.current
        Group {
            Line(stringResource(R.string.keyboard_enable), stringResource(R.string.keyboard_why), Icons.Rounded.Keyboard, onClick = { request(PermKind.KEYBOARD) }) { Switch(perms.keyboard, null) }
            if (perms.keyboard) Line(stringResource(R.string.keyboard_choose), onClick = { Permissions.showInputMethodPicker(ctx) })
        }
    }
    item {
        Group {
            Choice(stringResource(R.string.key_style), KeyStyle.entries, s.keyStyle, { stringResource(it.label) }) { vm.set { copy(keyStyle = it) } }
            Range(stringResource(R.string.key_orb), s.keyOrb.toFloat(), 120f..190f, show = { "${it.toInt()} dp" }) { vm.set { copy(keyOrb = it.toInt()) } }
            Range(stringResource(R.string.key_height), s.keyHeight.toFloat(), 38f..60f, show = { "${it.toInt()} dp" }) { vm.set { copy(keyHeight = it.toInt()) } }
            Range(stringResource(R.string.round), s.keyRound.toFloat(), 0f..28f, show = { "${it.toInt()} dp" }) { vm.set { copy(keyRound = it.toInt()) } }
            var marks by remember { mutableStateOf(s.keyMarks) }
            OutlinedTextField(marks, { marks = it.filterNot(Char::isWhitespace).take(12); vm.set { copy(keyMarks = marks) } }, Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), label = { Text(stringResource(R.string.key_marks)) }, singleLine = true)
            Toggle(stringResource(R.string.key_styles), checked = s.keyStyles) { vm.set { copy(keyStyles = it) } }
            Toggle(stringResource(R.string.key_haptics), checked = s.keyHaptics) { vm.set { copy(keyHaptics = it) } }
            Text(stringResource(R.string.key_tips), Modifier.padding(16.dp), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
    item { Group { Choice(stringResource(R.string.insert), InsertMode.entries, s.insertMode, { stringResource(it.label) }, stringResource(R.string.insert_why)) { vm.set { copy(insertMode = it) } } } }
}

private fun LazyListScope.background(vm: AppViewModel, s: AppSettings, perms: PermissionState, request: (PermKind) -> Unit) {
    item {
        Group {
            Toggle(stringResource(R.string.start_on_boot), stringResource(R.string.start_on_boot_why), s.startOnBoot) { vm.set { copy(startOnBoot = it) } }
            Toggle(stringResource(R.string.keep_alive), stringResource(R.string.keep_alive_why), s.keepAlive) { vm.set { copy(keepAlive = it) } }
        }
    }
    item {
        val ctx = LocalContext.current
        Group {
            Line(stringResource(R.string.perm_battery), stringResource(R.string.battery_why), onClick = { request(PermKind.BATTERY) }) { Switch(perms.battery, null) }
            Line(stringResource(R.string.perm_notifications), stringResource(R.string.notifications_why), onClick = { request(PermKind.NOTIFICATIONS) }) { Switch(perms.notifications, null) }
            Line(stringResource(R.string.admin), stringResource(R.string.admin_why), onClick = { request(PermKind.ADMIN) }) { Switch(perms.admin, null) }
            if (KeepAlive.hasAutostart(ctx)) Line(stringResource(R.string.autostart), stringResource(R.string.autostart_why), onClick = { KeepAlive.openAutostart(ctx) })
        }
    }
}

private fun LazyListScope.updates(vm: AppViewModel, s: AppSettings) {
    item {
        val ctx = LocalContext.current
        val scope = rememberCoroutineScope()
        val state by Updates.state.collectAsStateWithLifecycle()
        Group {
            val text = when (val u = state) {
                is Updates.State.Found -> stringResource(R.string.update_found, u.release.version)
                is Updates.State.Fetching -> stringResource(R.string.update_fetching)
                Updates.State.Installing -> stringResource(R.string.update_installing)
                Updates.State.Latest -> stringResource(R.string.update_latest)
                Updates.State.Offline -> stringResource(R.string.error_network)
                Updates.State.Failed -> stringResource(R.string.update_failed)
                Updates.State.Looking -> "…"
                Updates.State.Idle -> ""
            }
            Line("Open Flow ${BuildConfig.VERSION_NAME}", text, Icons.Rounded.SystemUpdate)
            (state as? Updates.State.Fetching)?.let { LinearProgressIndicator({ it.progress }, Modifier.fillMaxWidth().padding(horizontal = 16.dp)) }
            val found = state is Updates.State.Found
            BigButton(stringResource(if (found) R.string.update_install else R.string.update_look), modifier = Modifier.fillMaxWidth().padding(16.dp), enabled = state !is Updates.State.Fetching && state != Updates.State.Looking && state != Updates.State.Installing) {
                if (found) Updates.install(ctx) else scope.launch { Updates.look() }
            }
            Toggle(stringResource(R.string.update_auto), checked = s.autoCheckUpdates) { vm.set { copy(autoCheckUpdates = it) } }
        }
    }
}

private fun LazyListScope.about(vm: AppViewModel) {
    item {
        val ctx = LocalContext.current
        val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> uri?.let { u -> runCatching { ctx.contentResolver.openInputStream(u)!!.bufferedReader().use { it.readText() } }.onSuccess(vm::importJson) } }
        val save = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri -> uri?.let { u -> runCatching { ctx.contentResolver.openOutputStream(u)!!.use { it.write(vm.exportJson().toByteArray()) } } } }
        Group {
            Line(stringResource(R.string.export), stringResource(R.string.export_why), onClick = { save.launch("open-flow.json") })
            Line(stringResource(R.string.import_settings), onClick = { pick.launch(arrayOf("*/*")) })
            Line(stringResource(R.string.history_clear), onClick = { vm.clearHistory() })
        }
        Group(modifier = Modifier.padding(top = 12.dp)) {
            Line(stringResource(R.string.source_code), "github.com/${Updates.REPO}", Icons.Rounded.Code, onClick = { runCatching { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://github.com/${Updates.REPO}"))) } })
            Line(stringResource(R.string.about_ai), stringResource(R.string.about_ai_text))
        }
    }
}
