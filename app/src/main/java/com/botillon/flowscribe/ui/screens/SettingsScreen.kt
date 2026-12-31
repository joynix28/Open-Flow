package com.botillon.flowscribe.ui.screens

import android.content.Intent
import android.net.Uri
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.BubbleChart
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Keyboard
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material.icons.rounded.TextFields
import androidx.compose.material.icons.rounded.Widgets
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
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
import com.botillon.flowscribe.data.MicMode
import com.botillon.flowscribe.data.MotionLevel
import com.botillon.flowscribe.data.Palette
import com.botillon.flowscribe.data.ThemeMode
import com.botillon.flowscribe.link.PairingService
import com.botillon.flowscribe.link.SystemLink
import com.botillon.flowscribe.service.BubbleFace
import com.botillon.flowscribe.service.Languages
import com.botillon.flowscribe.system.KeepAlive
import com.botillon.flowscribe.system.Updates
import com.botillon.flowscribe.ui.AppViewModel
import com.botillon.flowscribe.ui.PermKind
import com.botillon.flowscribe.ui.PermissionState
import com.botillon.flowscribe.ui.components.BigButton
import com.botillon.flowscribe.ui.components.Choice
import com.botillon.flowscribe.ui.components.Group
import com.botillon.flowscribe.ui.components.Line
import com.botillon.flowscribe.ui.components.Page
import com.botillon.flowscribe.ui.components.Range
import com.botillon.flowscribe.ui.components.Reveal
import com.botillon.flowscribe.ui.components.Toggle
import com.botillon.flowscribe.ui.theme.LocalDark
import com.botillon.flowscribe.ui.theme.scheme
import kotlinx.coroutines.launch
import com.botillon.flowscribe.service.Widgets as FlowWidgets

enum class SettingsPage(val title: Int, val text: Int, val icon: ImageVector) {
    LOOK(R.string.set_look, R.string.set_look_text, Icons.Rounded.Palette),
    BUBBLE(R.string.bubble, R.string.set_bubble_text, Icons.Rounded.BubbleChart),
    VOICE(R.string.set_voice, R.string.set_voice_text, Icons.Rounded.Mic),
    TEXT(R.string.set_text, R.string.set_text_text, Icons.Rounded.TextFields),
    KEYBOARD(R.string.quick_keyboard, R.string.set_keyboard_text, Icons.Rounded.Keyboard),
    BACKGROUND(R.string.set_background, R.string.set_background_text, Icons.Rounded.BatteryChargingFull),
    LINK(R.string.set_link, R.string.set_link_text, Icons.Rounded.Link),
    WIDGETS(R.string.set_widgets, R.string.set_widgets_text, Icons.Rounded.Widgets),
    UPDATES(R.string.set_updates, R.string.set_updates_text, Icons.Rounded.SystemUpdate),
    ABOUT(R.string.set_about, R.string.set_about_text, Icons.Rounded.Info),
}

@Composable
fun SettingsScreen(vm: AppViewModel, page: SettingsPage?, request: (PermKind) -> Unit, onPage: (SettingsPage?) -> Unit) {
    val s by vm.settings.collectAsStateWithLifecycle()
    val perms by vm.permissions.collectAsStateWithLifecycle()
    if (page == null) {
        Page(stringResource(R.string.tab_settings)) {
            item { Group { SettingsPage.entries.forEach { p -> Line(stringResource(p.title), stringResource(p.text), p.icon, onClick = { onPage(p) }) } } }
        }
        return
    }
    Page(stringResource(page.title), onBack = { onPage(null) }) {
        when (page) {
            SettingsPage.LOOK -> look(vm, s)
            SettingsPage.BUBBLE -> bubble(vm, s, perms)
            SettingsPage.VOICE -> voice(vm, s)
            SettingsPage.TEXT -> text(vm, s)
            SettingsPage.KEYBOARD -> keyboard(vm, s, perms, request)
            SettingsPage.BACKGROUND -> background(vm, s, perms, request)
            SettingsPage.LINK -> link()
            SettingsPage.WIDGETS -> widgets(vm)
            SettingsPage.UPDATES -> updates(vm, s)
            SettingsPage.ABOUT -> about(vm)
        }
    }
}

private fun LazyListScope.look(vm: AppViewModel, s: AppSettings) {
    item {
        Group {
            val dark = LocalDark.current
            Choice(stringResource(R.string.theme), ThemeMode.entries, s.theme, { stringResource(it.label) }) { vm.set { copy(theme = it) } }
            Choice(stringResource(R.string.palette), Palette.entries.filter { it != Palette.DYNAMIC || Build.VERSION.SDK_INT >= 31 }, s.palette, { stringResource(it.label) }, swatch = { if (it == Palette.DYNAMIC) Color.Gray else scheme(it, dark).primary }) { vm.set { copy(palette = it) } }
        }
    }
    item {
        Group {
            Choice(stringResource(R.string.glass), GlassLevel.entries, s.glass, { stringResource(it.label) }, stringResource(if (Build.VERSION.SDK_INT >= 31) R.string.glass_why else R.string.glass_old)) { vm.set { copy(glass = it) } }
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
            Range(stringResource(R.string.size), s.bubbleSizeDp.toFloat(), 40f..88f, show = { "${it.toInt()} dp" }) { vm.set { copy(bubbleSizeDp = it.toInt()) } }
            Range(stringResource(R.string.opacity), s.bubbleOpacity, 0.35f..1f, show = { "${(it * 100).toInt()} %" }) { vm.set { copy(bubbleOpacity = it) } }
        }
    }
    item {
        Group {
            Toggle(stringResource(R.string.bubble_visible), stringResource(R.string.bubble_visible_why), s.bubbleVisible) { vm.set { copy(bubbleVisible = it) } }
            Choice(stringResource(R.string.quick_gesture), BubbleGesture.entries, s.bubbleGesture, { stringResource(it.label) }) { vm.set { copy(bubbleGesture = it) } }
            Toggle(stringResource(R.string.bubble_snap), checked = s.bubbleSnap) { vm.set { copy(bubbleSnap = it) } }
            Toggle(stringResource(R.string.bubble_capture), stringResource(if (perms.accessibility) R.string.bubble_capture_why else R.string.need_accessibility), s.hideOnCapture, perms.accessibility) { vm.set { copy(hideOnCapture = it) } }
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
    item { val ctx = LocalContext.current; Group { Choice(stringResource(R.string.language_spoken), Languages.all, s.language, { Languages.name(ctx, it) }) { vm.set { copy(language = it) } } } }
    item {
        Group {
            Toggle(stringResource(R.string.quick_live), stringResource(R.string.live_why), s.streamingMode) { vm.set { copy(streamingMode = it) } }
            Reveal(s.streamingMode) { Toggle("Gemini Live", stringResource(R.string.gemini_live_why), s.geminiLiveEnabled) { vm.set { copy(geminiLiveEnabled = it) } } }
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
            Toggle(stringResource(R.string.formatting), stringResource(R.string.formatting_why), s.formatting) { vm.set { copy(formatting = it) } }
            Toggle(stringResource(R.string.app_context), stringResource(R.string.app_context_why), s.sendAppContext) { vm.set { copy(sendAppContext = it) } }
            Toggle(stringResource(R.string.app_styles), stringResource(R.string.app_styles_why), s.appAwarePrompts) { vm.set { copy(appAwarePrompts = it) } }
        }
    }
}

private fun LazyListScope.keyboard(vm: AppViewModel, s: AppSettings, perms: PermissionState, request: (PermKind) -> Unit) {
    item {
        val ctx = LocalContext.current
        Group {
            Line(stringResource(R.string.keyboard_enable), stringResource(R.string.keyboard_why), Icons.Rounded.Keyboard, onClick = { request(PermKind.KEYBOARD) }) { Switch(perms.keyboard, null) }
            if (perms.keyboard) Line(stringResource(R.string.keyboard_choose), onClick = { Permissions.showInputMethodPicker(ctx) })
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

private fun LazyListScope.link() {
    item { Text(stringResource(R.string.link_why), Modifier.padding(horizontal = 8.dp), style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant) }
    item {
        val ctx = LocalContext.current
        val scope = rememberCoroutineScope()
        val state by SystemLink.state.collectAsStateWithLifecycle()
        Group("Shizuku") {
            val (text, action) = when (state.way) {
                SystemLink.Way.NONE -> R.string.shizuku_missing to R.string.shizuku_get
                SystemLink.Way.SHIZUKU_OFF -> R.string.shizuku_off to R.string.open
                SystemLink.Way.SHIZUKU_ASK -> R.string.shizuku_ask to R.string.allow
                SystemLink.Way.SHIZUKU -> R.string.shizuku_ready to R.string.set_up
            }
            Line(stringResource(text), icon = Icons.Rounded.Link)
            BigButton(stringResource(action), modifier = Modifier.fillMaxWidth().padding(16.dp), enabled = !state.busy) {
                when (state.way) {
                    SystemLink.Way.NONE -> runCatching { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://shizuku.rikka.app/download/"))) }
                    SystemLink.Way.SHIZUKU_OFF -> runCatching { ctx.startActivity(ctx.packageManager.getLaunchIntentForPackage("moe.shizuku.privileged.api")!!) }
                    SystemLink.Way.SHIZUKU_ASK -> SystemLink.askShizuku()
                    SystemLink.Way.SHIZUKU -> scope.launch { SystemLink.setUpByShizuku(ctx) }
                }
                SystemLink.refresh(ctx)
            }
            Reveal(state.busy) { LinearProgressIndicator(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) }
            state.done?.let { Line(stringResource(if (it) R.string.link_done else R.string.link_failed)) }
        }
    }
    if (SystemLink.ownPossible) item {
        val ctx = LocalContext.current
        Group(stringResource(R.string.link_own)) {
            listOf(R.string.own_step1, R.string.own_step2, R.string.own_step3).forEachIndexed { i, t -> Line("${i + 1}. ${stringResource(t)}") }
            BigButton(stringResource(R.string.own_start), modifier = Modifier.fillMaxWidth().padding(16.dp), filled = false) {
                PairingService.start(ctx)
                runCatching { ctx.startActivity(Intent(android.provider.Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS)) }
            }
        }
    }
}

private fun LazyListScope.widgets(vm: AppViewModel) {
    item { Text(stringResource(R.string.widgets_why), Modifier.padding(horizontal = 8.dp), style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant) }
    item {
        val ctx = LocalContext.current
        Group { FlowWidgets.all.forEach { w -> Line(FlowWidgets.name(ctx, w)) { IconButton({ if (!FlowWidgets.pin(ctx, w)) vm.notify(R.string.widget_pin_failed) }) { Icon(Icons.Rounded.Add, stringResource(R.string.add)) } } } }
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
