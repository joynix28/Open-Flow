package com.botillon.flowscribe.ui.screens

import android.graphics.Bitmap
import android.graphics.ImageDecoder
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AddToHomeScreen
import androidx.compose.material.icons.rounded.Casino
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.botillon.flowscribe.R
import com.botillon.flowscribe.data.AppSettings
import com.botillon.flowscribe.data.BubbleAccent
import com.botillon.flowscribe.data.BubbleIcon
import com.botillon.flowscribe.data.BubbleShape
import com.botillon.flowscribe.data.Figure
import com.botillon.flowscribe.data.FigureKind
import com.botillon.flowscribe.data.HomeIcon
import com.botillon.flowscribe.data.Motif
import com.botillon.flowscribe.data.WidgetLook
import com.botillon.flowscribe.service.BubbleFace
import com.botillon.flowscribe.service.BubblePhase
import com.botillon.flowscribe.service.HomeIcons
import com.botillon.flowscribe.service.BarWidget
import com.botillon.flowscribe.service.OverlayState
import com.botillon.flowscribe.service.Quick
import com.botillon.flowscribe.service.Symbols
import com.botillon.flowscribe.service.WidgetData
import com.botillon.flowscribe.service.Widgets
import com.botillon.flowscribe.ui.AppViewModel
import com.botillon.flowscribe.ui.components.BigButton
import com.botillon.flowscribe.ui.components.Chip
import com.botillon.flowscribe.ui.components.Choice
import com.botillon.flowscribe.ui.components.Group
import com.botillon.flowscribe.ui.components.Line
import com.botillon.flowscribe.ui.components.Range
import com.botillon.flowscribe.ui.components.Reveal
import com.botillon.flowscribe.ui.components.Toggle
import com.botillon.flowscribe.ui.theme.FigureImage
import com.botillon.flowscribe.ui.theme.Liquid
import com.botillon.flowscribe.ui.theme.Look
import com.botillon.flowscribe.ui.theme.Pictures
import com.botillon.flowscribe.ui.theme.bubbleInks
import com.botillon.flowscribe.ui.theme.hex
import com.botillon.flowscribe.ui.theme.hexOrNull
import com.botillon.flowscribe.ui.theme.rememberFlow
import com.botillon.flowscribe.ui.theme.shape
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.FileOutputStream
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.random.Random

private val Posed: () -> Float = { 7.3f }

private enum class Bench(val title: Int) { BUBBLE(R.string.bubble), BUTTON(R.string.st_button), ICONS(R.string.st_icons), WIDGETS(R.string.set_widgets) }

/** Trois couleurs qui vont ensemble : le fond, l'ombre, les reflets. */
private val MIXES = ("ff5a36 c5341a ff8a65|7a52e0 d63e9c ffb3e1|ff9a3d c02468 ffd29e|2bc4c4 1b4fa0 b8f3ff|18b26b 0b4b33 b8f55a|4a8dff 1d3fae a6c6ff|ff5c8a 7a1fa2 ffd0e0|ffc83d f0622b fff1b8|3df0c2 1c2a33 e2fff7|ff512f 2a0845 ffb347|" +
    "00b4db 3b1d73 a6f4ff|f953c6 5b0f5e ffc1ec|c9f24b 0e7c6b f4ffd1|d4af37 3a2a08 fff3c4|8e1010 2b0505 ff7a59|2a2e3a 08090d 8b93a7|f2f2f2 6b7280 ffffff|ffd6e0 b8c6ff ffffff").split('|').map { m -> m.split(' ').map { "#$it" } }
private const val EMOJI = "🎙️ 🎤 💬 ✍️ 📝 😎 🥳 🤖 👽 👻 🐱 🦊 🐼 🦁 🐸 🦄 🦋 🐙 🌸 🌻 🌴 🍀 🌈 ⭐ 🌙 ☀️ ⚡ 🔥 ❄️ 🌊 🍓 🍑 🍕 🍩 ☕ ⚽ 🏆 🎮 🎸 🎧 🚀 ❤️ 💜 💎 👑 💡"
private const val FIRST = "microphone microphone-stage waveform chat-teardrop-dots pen-nib sparkle star lightning heart rocket cat ghost crown moon-stars planet flower-lotus fire-simple robot music-notes paw-print"
private val IDEAS: List<(List<Symbols.Symbol>) -> (AppSettings.() -> AppSettings)> = listOf(
    idea(Motif.INK, BubbleShape.CIRCLE, 0, ""), idea(Motif.WAVES, BubbleShape.CIRCLE, 3, "waveform"), idea(Motif.LAVA, BubbleShape.PEBBLE, 9, "fire-simple"), idea(Motif.AURORA, BubbleShape.SQUIRCLE, 10, "moon-stars"),
    idea(Motif.SPARKS, BubbleShape.DIAMOND, 1, "sparkle"), idea(Motif.RIPPLES, BubbleShape.FLOWER, 6, "flower-lotus"), idea(Motif.SPIRAL, BubbleShape.COOKIE, 7, "star"), idea(Motif.LAVA, BubbleShape.DROP, 4, "ghost"),
    idea(Motif.AURORA, BubbleShape.HEXAGON, 8, "robot"), idea(Motif.PLAIN, BubbleShape.SQUIRCLE, 15, "microphone"), idea(Motif.SPARKS, BubbleShape.CIRCLE, 13, "crown"), idea(Motif.WAVES, BubbleShape.DROP, 5, "chat-teardrop-dots"),
)
private fun idea(m: Motif, f: BubbleShape, mix: Int, symbol: String): (List<Symbols.Symbol>) -> (AppSettings.() -> AppSettings) = { all ->
    { copy(motif = m, bubbleHalo = true, bubbleShape = f, orbShape = f, bubbleColors = MIXES[mix], bubbleInk = "#ffffff", figure = Symbols.figure(all, symbol), bubbleIcon = BubbleIcon.WAVE) }
}

/** L'atelier : tout ce qui se voit se règle ici, avec le résultat toujours sous les yeux. */
@Composable
fun StudioScreen(vm: AppViewModel, s: AppSettings, onBack: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var bench by rememberSaveable { mutableStateOf(Bench.BUBBLE) }
    var draft by remember { mutableStateOf<HomeIcon?>(null) }
    var query by rememberSaveable { mutableStateOf("") }
    val symbols by produceState(emptyList<Symbols.Symbol>()) { value = withContext(Dispatchers.IO) { Symbols.all(ctx) } }
    val found = remember(symbols, query) { if (query.isBlank()) FIRST.split(' ').mapNotNull { n -> symbols.firstOrNull { it.name == n } }.let { f -> f + symbols.filter { it !in f } } else Symbols.find(symbols, query) }
    // L'image choisie est recadrée au carré et gardée ici : l'original peut disparaître.
    var picked by remember { mutableStateOf<(Figure) -> Unit>({}) }
    val gallery = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) scope.launch {
            val name = withContext(Dispatchers.IO) { runCatching {
                val b = ImageDecoder.decodeBitmap(ImageDecoder.createSource(ctx.contentResolver, uri)) { d, info, _ -> d.allocator = ImageDecoder.ALLOCATOR_SOFTWARE; val k = 320f / minOf(info.size.width, info.size.height); d.setTargetSize((info.size.width * k).roundToInt().coerceAtLeast(320), (info.size.height * k).roundToInt().coerceAtLeast(320)) }
                val id = System.currentTimeMillis().toString()
                FileOutputStream(Pictures.file(ctx, id)).use { Bitmap.createBitmap(b, (b.width - 320) / 2, (b.height - 320) / 2, 320, 320).compress(Bitmap.CompressFormat.PNG, 100, it) }; id
            }.getOrNull() }
            if (name != null) picked(Figure(FigureKind.PICTURE, name)) else vm.notify(R.string.error_title)
        }
    }
    val choosePicture: ((Figure) -> Unit) -> Unit = { then -> picked = then; gallery.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }
    val time = rememberFlow(lively = true, idle = true, pace = s.flowSpeed * 0.7f)

    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        Column(Modifier.widthIn(max = 720.dp).fillMaxSize().statusBarsPadding().padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(Modifier.padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, stringResource(R.string.back)) }
                Text(stringResource(R.string.studio), Modifier.weight(1f).padding(start = 4.dp).semantics { heading() }, style = MaterialTheme.typography.headlineMedium)
                IconButton({
                    if (bench == Bench.ICONS && draft != null) draft = draft?.chance(symbols)
                    else if (bench == Bench.WIDGETS) vm.set { copy(widgetColors = MIXES.random().let { listOf(hex(androidx.compose.ui.graphics.lerp(hexOrNull(it[1])!!, Color.Black, 0.55f)), it[0], "#ffffff") }) }
                    else vm.set { copy(motif = Motif.entries.random(), bubbleHalo = true, bubbleShape = BubbleShape.entries.random(), orbShape = BubbleShape.entries.random(), bubbleColors = MIXES.random(), bubbleInk = "#ffffff", figure = Symbols.figure(symbols, FIRST.split(' ').random()), flowSpeed = 0.6f + Random.nextInt(15) / 10f, flowSway = Random.nextInt(16) / 10f) }
                }) { Icon(Icons.Rounded.Casino, stringResource(R.string.random)) }
                IconButton({
                    val d = AppSettings()
                    if (bench == Bench.WIDGETS) vm.set { copy(widgetColors = emptyList(), widgetLook = d.widgetLook, widgetAlpha = d.widgetAlpha, widgetRound = d.widgetRound) }
                    else vm.set { copy(motif = d.motif, bubbleHalo = true, flowSpeed = d.flowSpeed, flowSway = d.flowSway, flowIdle = d.flowIdle, bubbleColors = emptyList(), bubbleInk = d.bubbleInk, listenColor = d.listenColor, figure = d.figure, figureSize = d.figureSize, bubbleRing = d.bubbleRing, bubbleShape = d.bubbleShape, bubbleAccent = d.bubbleAccent, bubbleIcon = d.bubbleIcon, bubbleSizeDp = d.bubbleSizeDp, bubbleOpacity = d.bubbleOpacity, orbShape = d.orbShape, orbSame = d.orbSame, orbSize = d.orbSize) }
                }) { Icon(Icons.Rounded.RestartAlt, stringResource(R.string.look_reset)) }
            }
            Stage(vm, s, bench, draft)
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) { Bench.entries.forEach { b -> Chip(stringResource(b.title), b == bench) { bench = b } } }
            LazyColumn(Modifier.weight(1f).fillMaxWidth(), contentPadding = PaddingValues(bottom = 128.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                when (bench) {
                    Bench.BUBBLE -> {
                        item(key = "ideas") {
                            Group(stringResource(R.string.st_ideas)) {
                                LazyRow(contentPadding = PaddingValues(12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                    items(IDEAS) { i -> val make = i(symbols); Box(Modifier.size(68.dp).clip(CircleShape).clickable(role = Role.Button) { vm.set(make) }, contentAlignment = Alignment.Center) { BubbleFace(s.make().copy(bubbleSizeDp = 60, bubbleOpacity = 1f, figureSize = 0.46f), false, 0f, posed = true) } }
                                }
                            }
                        }
                        flow(vm, s, time)
                        item(key = "form") { Group(stringResource(R.string.shape)) { Cells(BubbleShape.entries, s.bubbleShape, { stringResource(it.label) }, { vm.set { copy(bubbleShape = it) } }) { f -> Liquid(Modifier.size(52.dp).clip(f.shape()), s.bubbleInks(), if (f == s.bubbleShape) time else Posed, { 0.3f }, { 1f }, filled = true, look = Look(s.flow, f, 1f), posed = f != s.bubbleShape) } } }
                        item(key = "colors") {
                            Group(stringResource(R.string.colors)) {
                                Mixes(s.bubbleColors, BubbleAccent.entries.map { a -> listOf(a.glow, a.deep, a.base).map { hex(Color(it)) } }) { m -> vm.set { copy(bubbleColors = m) } }
                                val now = s.bubbleInks().toList().map(::hex)
                                listOf(R.string.color_first, R.string.color_second, R.string.color_third).forEachIndexed { n, title -> ColorLine(stringResource(title), now[n]) { v -> vm.set { copy(bubbleColors = now.mapIndexed { j, x -> if (j == n) v else x }) } } }
                                ColorLine(stringResource(R.string.color_ink), s.bubbleInk) { v -> vm.set { copy(bubbleInk = v) } }
                                ColorLine(stringResource(R.string.color_listen), s.listenColor) { v -> vm.set { copy(listenColor = v) } }
                            }
                        }
                        item(key = "sizes") {
                            Group(stringResource(R.string.size)) {
                                Range(stringResource(R.string.size), s.bubbleSizeDp.toFloat(), 36f..96f, show = { "${it.toInt()} dp" }) { vm.set { copy(bubbleSizeDp = it.toInt()) } }
                                Range(stringResource(R.string.icon_size), s.figureSize, 0.2f..0.8f, show = { "${(it * 100).toInt()} %" }) { vm.set { copy(figureSize = it) } }
                                Range(stringResource(R.string.opacity), s.bubbleOpacity, 0.25f..1f, show = { "${(it * 100).toInt()} %" }) { vm.set { copy(bubbleOpacity = it) } }
                                Toggle(stringResource(R.string.ring), checked = s.bubbleRing) { vm.set { copy(bubbleRing = it) } }
                            }
                        }
                        figure(s.figure, found, query, { query = it }, choosePicture, base = { Choice("", BubbleIcon.entries, s.bubbleIcon, { stringResource(it.label) }) { vm.set { copy(bubbleIcon = it) } } }) { f -> vm.set { copy(figure = f) } }
                    }
                    Bench.BUTTON -> {
                        item(key = "orb") {
                            Group {
                                Toggle(stringResource(R.string.button_same), stringResource(R.string.button_same_text), s.orbSame) { vm.set { copy(orbSame = it) } }
                                Range(stringResource(R.string.button_size), s.orbSize.toFloat(), 140f..280f, show = { "${it.toInt()} dp" }) { vm.set { copy(orbSize = it.toInt()) } }
                                Range(stringResource(R.string.button_size) + " · " + stringResource(R.string.quick_keyboard), s.keyOrb.toFloat(), 84f..200f, show = { "${it.toInt()} dp" }) { vm.set { copy(keyOrb = it.toInt()) } }
                            }
                        }
                        item(key = "form") { val c = MaterialTheme.colorScheme; val inks = if (s.orbSame) s.bubbleInks() else Triple(c.primary, c.tertiary, c.primaryContainer); Group(stringResource(R.string.shape)) { Cells(BubbleShape.entries, s.orbShape, { stringResource(it.label) }, { vm.set { copy(orbShape = it) } }) { f -> Liquid(Modifier.size(60.dp), inks, if (f == s.orbShape) time else Posed, { 0.2f }, { 0.4f }, look = Look(s.flow, f, s.flowSway), posed = f != s.orbShape) } } }
                        flow(vm, s, time)
                    }
                    Bench.ICONS -> icons(vm, s, draft, time, found, query, { query = it }, choosePicture) { draft = it }
                    Bench.WIDGETS -> {
                        item(key = "wcolors") {
                            Group(stringResource(R.string.widget_colors)) {
                                val own = s.widgetColors.size == 3
                                val c = MaterialTheme.colorScheme
                                val now = if (own) s.widgetColors else listOf(c.surfaceContainerLow, c.primary, c.onSurface).map(::hex)
                                Mixes(emptyList(), emptyList()) { m -> vm.set { copy(widgetColors = listOf(hex(androidx.compose.ui.graphics.lerp(hexOrNull(m[1])!!, Color.Black, 0.5f)), m[0], "#ffffff")) } }
                                listOf(R.string.widget_back, R.string.color_first, R.string.color_ink).forEachIndexed { n, title -> ColorLine(stringResource(title), now[n]) { v -> vm.set { copy(widgetColors = now.mapIndexed { j, x -> if (j == n) v else x }) } } }
                            }
                        }
                        item(key = "wlook") {
                            Group(stringResource(R.string.widget_look)) {
                                Choice("", WidgetLook.entries, s.widgetLook, { stringResource(it.label) }) { vm.set { copy(widgetLook = it) } }
                                Reveal(s.widgetLook == WidgetLook.GLASS || s.widgetLook == WidgetLook.VIVID) { Range(stringResource(R.string.opacity), s.widgetAlpha, 0.2f..1f, show = { "${(it * 100).toInt()} %" }) { vm.set { copy(widgetAlpha = it) } } }
                                Range(stringResource(R.string.round), s.widgetRound.toFloat(), 0f..44f, show = { "${it.toInt()} dp" }) { vm.set { copy(widgetRound = it.toInt()) } }
                            }
                        }
                    }
                }
            }
        }
    }
}

/** L'aperçu reste en haut : au repos, puis à l'écoute. */
@Composable
private fun Stage(vm: AppViewModel, s: AppSettings, bench: Bench, draft: HomeIcon?) {
    val ctx = LocalContext.current
    val scheme = MaterialTheme.colorScheme
    val beat = rememberFlow(lively = true, idle = true, pace = 1f)
    Box(Modifier.fillMaxWidth().height(148.dp).clip(MaterialTheme.shapes.large).background(Brush.linearGradient(listOf(scheme.primaryContainer.copy(alpha = 0.75f), scheme.surfaceContainerHigh, scheme.tertiaryContainer.copy(alpha = 0.75f)))), contentAlignment = Alignment.Center) {
        val level = 0.5f + 0.5f * sin(beat() * 4) * sin(beat() * 1.7f)
        when {
            bench == Bench.BUTTON -> Row(horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                OrbButton(OverlayState(settings = s), 136.dp) {}
                OrbButton(OverlayState(phase = BubblePhase.RECORDING, level = level, amplitudes = List(30) { 0.5f + 0.45f * sin(it * 1.3f + beat() * 5) }, settings = s), 136.dp) {}
            }
            bench == Bench.ICONS && draft != null -> Row(horizontalArrangement = Arrangement.spacedBy(28.dp), verticalAlignment = Alignment.CenterVertically) {
                listOf(CircleShape, RoundedCornerShape(22.dp)).forEach { sh -> Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) { IconPicture(draft, 76, sh); Text(draft.name.ifBlank { stringResource(HomeIcons.quick(draft).label) }, Modifier.width(96.dp), style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center) } }
            }
            bench == Bench.WIDGETS -> {
                val data by produceState<WidgetData?>(null, s) { value = Widgets.data() }
                data?.let { d -> Remote(Modifier.size(300.dp, 78.dp), d.s, d.running, d.history.firstOrNull()?.id) { Widgets.view(ctx, BarWidget().face, d) } }
            }
            else -> Row(horizontalArrangement = Arrangement.spacedBy(36.dp), verticalAlignment = Alignment.CenterVertically) { BubbleFace(s, false, 0f); BubbleFace(s, true, level) }
        }
    }
}

private fun LazyListScope.flow(vm: AppViewModel, s: AppSettings, time: () -> Float) {
    item(key = "flow") {
        Group(stringResource(R.string.motif)) {
            Cells(Motif.entries, s.flow, { stringResource(it.label) }, { vm.set { copy(motif = it, bubbleHalo = true) } }) { m -> Liquid(Modifier.size(52.dp).clip(CircleShape), s.bubbleInks(), if (m == s.flow) time else Posed, { 0.3f }, { 1f }, filled = true, look = Look(m, BubbleShape.CIRCLE, 1f), posed = m != s.flow) }
            val still = stringResource(R.string.flow_stop)
            Range(stringResource(R.string.flow_speed), s.flowSpeed, 0f..3f, show = { if (it < 0.05f) still else "× %.1f".format(it) }) { vm.set { copy(flowSpeed = if (it < 0.05f) 0f else it) } }
            Range(stringResource(R.string.flow_sway), s.flowSway, 0f..2f, show = { "${(it * 100).toInt()} %" }) { vm.set { copy(flowSway = it) } }
            Toggle(stringResource(R.string.flow_idle), stringResource(R.string.flow_idle_text), s.flowIdle) { vm.set { copy(flowIdle = it) } }
        }
    }
}

/** Des cases que l'on reconnaît à l'œil : quatre par ligne, plus sur un grand écran. */
@Composable
private fun <T> Cells(values: List<T>, selected: T, name: @Composable (T) -> String, onPick: (T) -> Unit, picture: @Composable (T) -> Unit) {
    val scheme = MaterialTheme.colorScheme
    FlowRow(Modifier.fillMaxWidth().padding(8.dp), horizontalArrangement = Arrangement.SpaceEvenly, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        values.forEach { v ->
            val on = v == selected
            Column(
                Modifier.width(78.dp).clip(RoundedCornerShape(18.dp)).background(if (on) scheme.primary.copy(alpha = 0.14f) else Color.Transparent).border(2.dp, if (on) scheme.primary else Color.Transparent, RoundedCornerShape(18.dp))
                    .selectable(on, role = Role.RadioButton) { onPick(v) }.padding(vertical = 10.dp, horizontal = 2.dp),
                horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp),
            ) { picture(v); Text(name(v), style = MaterialTheme.typography.labelSmall, textAlign = TextAlign.Center, maxLines = 2) }
        }
    }
}

@Composable
private fun Mixes(selected: List<String>, more: List<List<String>>, onPick: (List<String>) -> Unit) {
    val scheme = MaterialTheme.colorScheme
    LazyRow(contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        items(MIXES + more.drop(1)) { m ->
            val c = m.map { hexOrNull(it) ?: Color.Gray }
            Box(Modifier.size(48.dp).clip(CircleShape).background(Brush.linearGradient(listOf(c[2], c[0], c[1]))).border(if (m == selected) 3.dp else 1.dp, if (m == selected) scheme.onSurface else scheme.outlineVariant, CircleShape)
                .selectable(m == selected, role = Role.RadioButton) { onPick(m) }.semantics { contentDescription = m.joinToString(" ") })
        }
    }
}

/** Une couleur, son code, et de quoi la changer. */
@Composable
private fun ColorLine(title: String, value: String, onPick: (String) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Line(title, value.uppercase(), onClick = { open = true }) { Box(Modifier.size(36.dp).clip(CircleShape).background(hexOrNull(value) ?: Color.Gray).border(1.dp, MaterialTheme.colorScheme.outline, CircleShape)) }
    if (!open) return
    val start = remember { FloatArray(3).also { android.graphics.Color.colorToHSV((hexOrNull(value) ?: Color.Gray).toArgb(), it) } }
    var hsv by remember { mutableStateOf(Triple(start[0], start[1], start[2])) }
    var code by remember { mutableStateOf(value) }
    val color = hexOrNull(code) ?: Color.hsv(hsv.first, hsv.second, hsv.third)
    fun slide(h: Float = hsv.first, sat: Float = hsv.second, v: Float = hsv.third) { hsv = Triple(h.coerceIn(0f, 359.9f), sat, v); code = hex(Color.hsv(hsv.first, sat, v)) }
    AlertDialog(
        { open = false }, title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Box(Modifier.fillMaxWidth().height(64.dp).clip(RoundedCornerShape(20.dp)).background(color))
                OutlinedTextField(code, { t -> code = t.take(7); hexOrNull(t)?.let { c -> val a = FloatArray(3); android.graphics.Color.colorToHSV(c.toArgb(), a); hsv = Triple(a[0], a[1], a[2]) } }, Modifier.fillMaxWidth(), label = { Text(stringResource(R.string.color_hex)) }, singleLine = true, isError = hexOrNull(code) == null)
                Rail(stringResource(R.string.hue), hsv.first, 0f..359f, List(7) { Color.hsv((it * 60f).coerceAtMost(359f), 1f, 1f) }) { slide(h = it) }
                Rail(stringResource(R.string.saturation), hsv.second, 0f..1f, listOf(Color.hsv(hsv.first, 0f, hsv.third), Color.hsv(hsv.first, 1f, hsv.third))) { slide(sat = it) }
                Rail(stringResource(R.string.brightness), hsv.third, 0f..1f, listOf(Color.Black, Color.hsv(hsv.first, hsv.second, 1f))) { slide(v = it) }
            }
        },
        confirmButton = { TextButton({ open = false; onPick(hex(color)) }, enabled = hexOrNull(code) != null) { Text(stringResource(R.string.save)) } },
        dismissButton = { TextButton({ open = false }) { Text(stringResource(R.string.cancel)) } },
    )
}

@Composable
private fun Rail(title: String, value: Float, range: ClosedFloatingPointRange<Float>, colors: List<Color>, onChange: (Float) -> Unit) {
    Column {
        Text(title, style = MaterialTheme.typography.labelLarge)
        Box(contentAlignment = Alignment.Center) {
            Box(Modifier.fillMaxWidth().height(14.dp).clip(CircleShape).background(Brush.horizontalGradient(colors)))
            androidx.compose.material3.Slider(value, onChange, Modifier.semantics { contentDescription = title }, valueRange = range, colors = androidx.compose.material3.SliderDefaults.colors(activeTrackColor = Color.Transparent, inactiveTrackColor = Color.Transparent))
        }
    }
}

/** Le dessin au milieu : de base, parmi les symboles, un emoji, ou une image à soi. */
private fun LazyListScope.figure(f: Figure, found: List<Symbols.Symbol>, query: String, onQuery: (String) -> Unit, choosePicture: ((Figure) -> Unit) -> Unit, base: @Composable () -> Unit, onPick: (Figure) -> Unit) {
    item(key = "figure") {
        Group(stringResource(R.string.icon)) {
            Choice("", FigureKind.entries, f.kind, { stringResource(it.label) }) { k ->
                when (k) {
                    FigureKind.SYMBOL -> found.firstOrNull()?.let { onPick(Figure(k, it.name, it.path)) }
                    FigureKind.EMOJI -> onPick(Figure(k, "🎙️"))
                    FigureKind.PICTURE -> choosePicture(onPick)
                    else -> onPick(Figure(k))
                }
            }
            when (f.kind) {
                FigureKind.BASE -> base()
                FigureKind.SYMBOL -> OutlinedTextField(query, onQuery, Modifier.fillMaxWidth().padding(16.dp), label = { Text(stringResource(R.string.search)) }, singleLine = true, shape = RoundedCornerShape(22.dp))
                FigureKind.EMOJI -> {
                    var own by remember { mutableStateOf(f.value) }
                    OutlinedTextField(own, { own = it.take(12); if (it.isNotBlank()) onPick(Figure(FigureKind.EMOJI, it.trim().take(12))) }, Modifier.fillMaxWidth().padding(16.dp), label = { Text(stringResource(R.string.fig_type)) }, singleLine = true, shape = RoundedCornerShape(22.dp))
                    FlowRow(Modifier.padding(horizontal = 12.dp, vertical = 4.dp)) { EMOJI.split(' ').forEach { e -> Box(Modifier.size(46.dp).clip(CircleShape).clickable(role = Role.Button) { own = e; onPick(Figure(FigureKind.EMOJI, e)) }, contentAlignment = Alignment.Center) { Text(e, style = MaterialTheme.typography.headlineSmall) } } }
                }
                FigureKind.PICTURE -> Box(Modifier.padding(16.dp)) { BigButton(stringResource(R.string.fig_choose), Icons.Rounded.Image, filled = false) { choosePicture(onPick) } }
                FigureKind.NONE -> Unit
            }
        }
    }
    if (f.kind == FigureKind.SYMBOL) items(found.chunked(6), key = { it.first().name }) { row ->
        val scheme = MaterialTheme.colorScheme
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            row.forEach { y ->
                val on = y.name == f.value
                Box(Modifier.weight(1f).height(54.dp).clip(RoundedCornerShape(16.dp)).background(if (on) scheme.primary else scheme.surfaceContainerHigh).selectable(on, role = Role.RadioButton) { onPick(Figure(FigureKind.SYMBOL, y.name, y.path)) }.semantics { contentDescription = y.name.replace('-', ' ') }, contentAlignment = Alignment.Center) {
                    FigureImage(Figure(FigureKind.SYMBOL, y.name, y.path), if (on) scheme.onPrimary else scheme.onSurface, 28.dp)
                }
            }
            repeat(6 - row.size) { Box(Modifier.weight(1f)) }
        }
    }
}

// ── Les icônes de l'écran d'accueil ──

private fun HomeIcon.chance(all: List<Symbols.Symbol>) = copy(motif = Motif.entries.random(), colors = MIXES.random(), ink = "#ffffff", figure = Symbols.figure(all, all.randomOrNull()?.name ?: ""), size = 1f)

@Composable
private fun IconPicture(i: HomeIcon, wide: Int, shape: androidx.compose.ui.graphics.Shape) {
    val ctx = LocalContext.current
    val picture by produceState<androidx.compose.ui.graphics.ImageBitmap?>(null, i) { value = withContext(Dispatchers.Default) { HomeIcons.draw(ctx, i, 324).let { b -> Bitmap.createBitmap(b, 54, 54, 216, 216).asImageBitmap() } } }
    Box(Modifier.size(wide.dp).clip(shape)) { picture?.let { Image(it, null, Modifier.fillMaxSize()) } }
}

private fun LazyListScope.icons(vm: AppViewModel, s: AppSettings, draft: HomeIcon?, time: () -> Float, found: List<Symbols.Symbol>, query: String, onQuery: (String) -> Unit, choosePicture: ((Figure) -> Unit) -> Unit, edit: (HomeIcon?) -> Unit) {
    if (draft == null) {
        item(key = "why") { Lead(R.string.own_icons_text) }
        item(key = "new") { BigButton(stringResource(R.string.own_icon_new), Icons.Rounded.Add, Modifier.fillMaxWidth()) { edit(HomeIcon(motif = s.flow, colors = s.bubbleInks().toList().map(::hex))) } }
        if (s.homeIcons.isNotEmpty()) item(key = "mine") {
            Group {
                s.homeIcons.forEach { i ->
                    Row(Modifier.fillMaxWidth().clickable { edit(i) }.padding(12.dp), horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
                        IconPicture(i, 52, CircleShape)
                        Column(Modifier.weight(1f)) { val does = stringResource(HomeIcons.quick(i).label); Text(i.name.ifBlank { does }, style = MaterialTheme.typography.titleMedium); Text(does, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                        IconButton({ vm.set { copy(homeIcons = homeIcons.filter { it.id != i.id }) } }) { Icon(Icons.Rounded.Delete, stringResource(R.string.delete)) }
                    }
                }
            }
        }
        return
    }
    item(key = "place") {
        val ctx = LocalContext.current
        val scope = rememberCoroutineScope()
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            BigButton(stringResource(R.string.own_icon_place), Icons.Rounded.AddToHomeScreen, Modifier.weight(1f)) {
                vm.set { copy(homeIcons = homeIcons.filter { it.id != draft.id } + draft) }
                scope.launch {
                    when (withContext(Dispatchers.Default) { HomeIcons.place(ctx, draft) }) { HomeIcons.Done.CHANGED -> vm.notify(R.string.own_icon_changed); HomeIcons.Done.REFUSED -> vm.notify(R.string.own_icon_refused); HomeIcons.Done.ASKED -> Unit }
                }
            }
            BigButton(stringResource(R.string.close), filled = false) { edit(null) }
        }
    }
    item(key = "what") {
        Group {
            OutlinedTextField(draft.name, { edit(draft.copy(name = it.take(24))) }, Modifier.fillMaxWidth().padding(16.dp), label = { Text(stringResource(R.string.name_it)) }, placeholder = { Text(stringResource(HomeIcons.quick(draft).label)) }, singleLine = true, shape = RoundedCornerShape(22.dp))
            Choice(stringResource(R.string.own_icon_does), Quick.entries.toList(), HomeIcons.quick(draft), { stringResource(it.label) }) { edit(draft.copy(does = it.name)) }
        }
    }
    item(key = "icolors") {
        Group(stringResource(R.string.colors)) {
            Mixes(draft.colors, emptyList()) { edit(draft.copy(colors = it)) }
            val now = HomeIcons.colors(draft).toList().map(::hex)
            listOf(R.string.color_first, R.string.color_second, R.string.color_third).forEachIndexed { n, title -> ColorLine(stringResource(title), now[n]) { v -> edit(draft.copy(colors = now.mapIndexed { j, x -> if (j == n) v else x })) } }
            ColorLine(stringResource(R.string.color_ink), draft.ink) { edit(draft.copy(ink = it)) }
        }
    }
    item(key = "iback") {
        Group(stringResource(R.string.widget_back)) {
            Cells(Motif.entries, draft.motif, { stringResource(it.label) }, { edit(draft.copy(motif = it)) }) { m -> Liquid(Modifier.size(52.dp).clip(CircleShape), HomeIcons.colors(draft), { 7.3f }, { 0.2f }, { 0f }, filled = true, look = Look(m, BubbleShape.CIRCLE, 0f), posed = true) }
            Range(stringResource(R.string.icon_size), draft.size, 0.4f..1.6f, show = { "${(it * 100).toInt()} %" }) { edit(draft.copy(size = it)) }
        }
    }
    figure(draft.figure, found, query, onQuery, choosePicture, base = {}) { edit(draft.copy(figure = it)) }
}
