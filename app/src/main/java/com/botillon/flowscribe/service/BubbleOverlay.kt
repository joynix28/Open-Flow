package com.botillon.flowscribe.service

import com.botillon.flowscribe.data.title
import android.content.Context
import android.graphics.Color as AndroidColor
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.FiberManualRecord
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.lifecycle.setViewTreeViewModelStoreOwner
import androidx.savedstate.SavedStateRegistry
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import com.botillon.flowscribe.R
import com.botillon.flowscribe.data.AppSettings
import com.botillon.flowscribe.data.BubbleGesture
import com.botillon.flowscribe.data.BubbleIcon
import com.botillon.flowscribe.data.BubbleShape
import com.botillon.flowscribe.data.PromptPreset
import com.botillon.flowscribe.ui.components.BigButton
import com.botillon.flowscribe.ui.components.Chip
import com.botillon.flowscribe.ui.components.Waves
import com.botillon.flowscribe.ui.theme.Liquid
import com.botillon.flowscribe.ui.theme.LocalMotion
import com.botillon.flowscribe.ui.theme.liquidPossible
import com.botillon.flowscribe.ui.theme.rememberFlow
import com.botillon.flowscribe.ui.theme.OpenFlowTheme
import kotlinx.coroutines.flow.StateFlow
import java.util.Locale



enum class BubblePhase { IDLE, RECORDING, PROCESSING, RESULT, ERROR, MENU }

data class OverlayState(
    val phase: BubblePhase = BubblePhase.IDLE,
    val elapsedMs: Long = 0L,
    val level: Float = 0f,
    val amplitudes: List<Float> = emptyList(),
    val partialText: String = "",
    val resultText: String = "",
    val providerLabel: String = "",
    val latencyMs: Long = 0L,
    val model: String = "",
    val errorText: String = "",
    val insertionNote: String = "",
    val copied: Boolean = false,
    val settings: AppSettings = AppSettings(),
    val prompts: List<PromptPreset> = emptyList(),
    val activePromptId: String = "",
    val accessibilityConnected: Boolean = true,
    val usageTokens: Long = 0L,
    val usageAudioSeconds: Double = 0.0,
    val usageNeurons: Double = 0.0,
    val appName: String = "",
    val appPackage: String = "",
    val promptName: String = "",
    /** Dictée menée au clavier : tout s'y affiche, la pastille ne s'ouvre pas par-dessus. */
    val byKeyboard: Boolean = false,
) {
    /** Rien à montrer ni à fermer : tout se passe dans la pastille. */
    private val direct: Boolean get() = settings.bubbleDirect && (phase == BubblePhase.RECORDING || phase == BubblePhase.PROCESSING || phase == BubblePhase.RESULT && !copied)

    /** Panneau ouvert, ou simple pastille. En mode « maintenir », agrandir la fenêtre ferait perdre le doigt. */
    val expanded: Boolean
        get() = phase != BubblePhase.IDLE && !direct && (!byKeyboard || phase == BubblePhase.MENU) && !(phase == BubblePhase.RECORDING && settings.bubbleGesture == BubbleGesture.HOLD)
}

data class OverlayActions(
    val onTap: () -> Unit,
    val onLongPress: () -> Unit,
    val onPressStart: () -> Unit,
    val onPressEnd: (Boolean) -> Unit,
    val onStop: () -> Unit,
    val onCancel: () -> Unit,
    val onDismiss: () -> Unit,
    val onCopy: () -> Unit,
    val onRetry: () -> Unit,
    val onOpenApp: () -> Unit,
    val onCloseBubble: () -> Unit,
    val onSelectPrompt: (String) -> Unit,
    val onDrag: (Float, Float) -> Unit,
    val onDragEnd: () -> Unit,
)

class BubbleOverlayView(
    context: Context,
    state: StateFlow<OverlayState>,
    private val actions: OverlayActions,
) {
    private val lifecycleOwner = OverlayLifecycleOwner()
    val view: ComposeView = ComposeView(context).apply {
        setBackgroundColor(AndroidColor.TRANSPARENT)
        setViewTreeLifecycleOwner(lifecycleOwner)
        setViewTreeSavedStateRegistryOwner(lifecycleOwner)
        setViewTreeViewModelStoreOwner(lifecycleOwner)
        setContent {
            val overlay by state.collectAsState()
            OpenFlowTheme(overlay.settings, dark = true) { OverlayContent(overlay, actions) }
        }
    }

    fun attach() {
        lifecycleOwner.onCreate()
        lifecycleOwner.onStart()
        lifecycleOwner.onResume()
    }

    fun destroy() {
        lifecycleOwner.onPause()
        lifecycleOwner.onStop()
        lifecycleOwner.onDestroy()
    }
}

class OverlayLifecycleOwner : LifecycleOwner, ViewModelStoreOwner, SavedStateRegistryOwner {
    private val registry = LifecycleRegistry(this)
    private val store = ViewModelStore()
    private val controller = SavedStateRegistryController.create(this)

    override val lifecycle: Lifecycle get() = registry
    override val viewModelStore: ViewModelStore get() = store
    override val savedStateRegistry: SavedStateRegistry get() = controller.savedStateRegistry

    fun onCreate() {
        controller.performRestore(null)
        registry.handleLifecycleEvent(Lifecycle.Event.ON_CREATE)
    }

    fun onStart() = registry.handleLifecycleEvent(Lifecycle.Event.ON_START)
    fun onResume() = registry.handleLifecycleEvent(Lifecycle.Event.ON_RESUME)
    fun onPause() = registry.handleLifecycleEvent(Lifecycle.Event.ON_PAUSE)
    fun onStop() = registry.handleLifecycleEvent(Lifecycle.Event.ON_STOP)
    fun onDestroy() {
        registry.handleLifecycleEvent(Lifecycle.Event.ON_DESTROY)
        store.clear()
    }
}

/** Chaque visage arrive avec un ressort. Rien ne reste de l'ancien : la fenêtre a déjà changé de taille. */
@Composable
private fun OverlayContent(state: OverlayState, actions: OverlayActions) {
    key(state.expanded) {
        val motion = LocalMotion.current
        val enter = remember { Animatable(if (motion.still) 1f else 0.7f) }
        LaunchedEffect(Unit) { enter.animateTo(1f, motion.spatial()) }
        Box(Modifier.graphicsLayer { scaleX = enter.value; scaleY = enter.value; alpha = ((enter.value - 0.6f) * 4f).coerceIn(0f, 1f) }) {
            if (state.expanded) Panel(state, actions) else Bubble(state, actions)
        }
    }
}

fun BubbleIcon.vector(): ImageVector = when (this) {
    BubbleIcon.MIC -> Icons.Rounded.Mic
    BubbleIcon.SPARK -> Icons.Rounded.AutoAwesome
    BubbleIcon.WAVE -> Icons.Rounded.GraphicEq
    BubbleIcon.DOT -> Icons.Rounded.FiberManualRecord
}

fun BubbleShape.shape(size: Dp): Shape = when (this) {
    BubbleShape.CIRCLE -> CircleShape
    BubbleShape.SQUIRCLE -> RoundedCornerShape(size * 0.34f)
    BubbleShape.DROP -> RoundedCornerShape(topStart = size / 2, topEnd = size / 2, bottomEnd = size * 0.14f, bottomStart = size / 2)
}

/** L'apparence seule : aussi montrée en direct dans les réglages. */
@Composable
fun BubbleFace(s: AppSettings, recording: Boolean, level: Float, modifier: Modifier = Modifier, phase: BubblePhase = BubblePhase.IDLE) {
    val size = s.bubbleSizeDp.dp
    val shape = s.bubbleShape.shape(size)
    val motion = LocalMotion.current
    // Pendant l'écoute, la pastille respire avec la voix.
    val swell by animateFloatAsState(if (recording) 0.9f + level.coerceIn(0f, 1f) * 0.2f else 0.94f, motion.fast(), label = "swell")
    val base = Color(s.bubbleAccent.base)
    val deep = Color(s.bubbleAccent.deep)
    val glow = Color(s.bubbleAccent.glow)
    val lively = recording || phase == BubblePhase.PROCESSING
    val tint by androidx.compose.animation.animateColorAsState(if (recording) Color(0xFFE5304A) else glow, motion.effects(), label = "tint")
    Box(
        modifier.size(size).graphicsLayer { scaleX = swell; scaleY = swell; alpha = s.bubbleOpacity }
            .shadow(if (recording) 18.dp else 8.dp, shape, ambientColor = glow, spotColor = glow).clip(shape)
            .background(Brush.linearGradient(if (recording) listOf(Color(0xFFFF8A80), Color(0xFFD3203A)) else listOf(base, glow, deep)))
            // Reflet du haut et liseré : une goutte de verre teinté, lisible sur tout fond.
            .background(Brush.verticalGradient(0f to Color.White.copy(alpha = 0.34f), 0.45f to Color.Transparent))
            .border(1.2.dp, Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.75f), Color.White.copy(alpha = 0.12f))), shape),
        contentAlignment = Alignment.Center,
    ) {
        // La couleur coule pendant l'écoute ; au repos elle est posée, et ne coûte rien.
        if (liquidPossible && s.bubbleHalo) Liquid(Modifier.size(size), Triple(tint, if (recording) Color(0xFFFF8A65) else base, deep), rememberFlow(lively, idle = false), { swell.let { (it - 0.9f) * 5f }.coerceIn(0f, 1f) }, { if (lively) 1f else 0f }, filled = true)
        Box(Modifier.size(size).border(1.2.dp, Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.8f), Color.White.copy(alpha = 0.10f))), shape))
        if (phase == BubblePhase.PROCESSING) androidx.compose.material3.CircularProgressIndicator(Modifier.size(size * 0.5f), color = Color.White, strokeWidth = 3.dp)
        else Icon(if (recording) Icons.Rounded.Stop else if (phase == BubblePhase.RESULT) Icons.Rounded.Check else s.bubbleIcon.vector(), null, Modifier.size(size * 0.46f), tint = Color.White)
    }
}

@Composable
private fun Bubble(state: OverlayState, actions: OverlayActions) {
    val hold = state.settings.bubbleGesture == BubbleGesture.HOLD
    val act by rememberUpdatedState(actions)
    val label = stringResource(if (state.phase == BubblePhase.RECORDING) R.string.finish else R.string.quick_dictate)
    Box(
        Modifier.size((state.settings.bubbleSizeDp + 8).dp)
            .semantics { role = Role.Button; contentDescription = label; onClick { act.onTap(); true } }
            .pointerInput(Unit) { detectDragGestures(onDragEnd = { act.onDragEnd() }, onDragCancel = { act.onDragEnd() }) { change, d -> change.consume(); act.onDrag(d.x, d.y) } }
            .pointerInput(hold) {
                detectTapGestures(
                    onPress = { if (hold) { act.onPressStart(); act.onPressEnd(tryAwaitRelease()) } },
                    onTap = { if (!hold) act.onTap() },
                    onDoubleTap = if (hold) { _: Offset -> act.onLongPress() } else null,
                    onLongPress = { if (!hold) act.onLongPress() },
                )
            },
        contentAlignment = Alignment.Center,
    ) { BubbleFace(state.settings, state.phase == BubblePhase.RECORDING, state.level, phase = state.phase) }
}

@Composable
private fun Panel(state: OverlayState, actions: OverlayActions) {
    val scheme = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(30.dp)
    Column(
        Modifier.fillMaxWidth().padding(4.dp).shadow(14.dp, shape).clip(shape).background(scheme.surfaceContainer)
            .background(Brush.verticalGradient(0f to scheme.primary.copy(alpha = 0.16f), 0.5f to Color.Transparent))
            .border(1.dp, Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.28f), Color.White.copy(alpha = 0.05f))), shape).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        when (state.phase) {
            BubblePhase.RECORDING -> {
                Head(stringResource(R.string.state_listening), duration(state.elapsedMs), actions.onCancel)
                Waves(state.amplitudes, Modifier.fillMaxWidth().height(52.dp))
                if (state.partialText.isNotBlank()) Said(state.partialText, 4)
                Pair(R.string.finish, Icons.Rounded.Check, actions.onStop, R.string.cancel, Icons.Rounded.Close, actions.onCancel)
            }
            BubblePhase.PROCESSING -> {
                Head(stringResource(R.string.state_writing), state.settings.primary.shortLabel, actions.onCancel)
                LinearProgressIndicator(Modifier.fillMaxWidth())
            }
            BubblePhase.RESULT -> {
                Head(state.insertionNote.ifBlank { stringResource(R.string.note_written) }, String.format(Locale.getDefault(), "%s · %.1f s", state.providerLabel, state.latencyMs / 1000.0), actions.onDismiss)
                Said(state.resultText, 6)
                BigButton(stringResource(if (state.copied) R.string.copied else R.string.copy), Icons.Rounded.ContentCopy, Modifier.fillMaxWidth(), filled = false, onClick = actions.onCopy)
            }
            BubblePhase.ERROR -> {
                Head(stringResource(R.string.error_title), "", actions.onDismiss, Icons.Rounded.ErrorOutline)
                Said(state.errorText, 5)
                Pair(R.string.retry, Icons.Rounded.Refresh, actions.onRetry, R.string.close, Icons.Rounded.Close, actions.onDismiss)
            }
            BubblePhase.MENU -> {
                Head(stringResource(R.string.styles), "", actions.onDismiss)
                Column(Modifier.heightIn(max = 220.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    state.prompts.forEach { p -> Chip(p.title(androidx.compose.ui.platform.LocalContext.current), p.id == state.activePromptId) { actions.onSelectPrompt(p.id) } }
                }
                Pair(R.string.quick_open, Icons.AutoMirrored.Rounded.OpenInNew, { actions.onDismiss(); actions.onOpenApp() }, R.string.stop, Icons.Rounded.Close, actions.onCloseBubble)
            }
            BubblePhase.IDLE -> Unit
        }
    }
}

@Composable
private fun Head(title: String, detail: String, onClose: () -> Unit, icon: ImageVector? = null) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        if (icon != null) Icon(icon, null, tint = MaterialTheme.colorScheme.error)
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface, maxLines = 2)
            if (detail.isNotBlank()) Text(detail, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
        }
        IconButton(onClose) { Icon(Icons.Rounded.Close, stringResource(R.string.close), tint = MaterialTheme.colorScheme.onSurfaceVariant) }
    }
}

@Composable
private fun Said(text: String, lines: Int) = Text(text, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurface, maxLines = lines, overflow = TextOverflow.Ellipsis)

@Composable
private fun Pair(first: Int, firstIcon: ImageVector, onFirst: () -> Unit, second: Int, secondIcon: ImageVector, onSecond: () -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        BigButton(stringResource(first), firstIcon, Modifier.weight(1f), onClick = onFirst)
        BigButton(stringResource(second), secondIcon, Modifier.weight(1f), filled = false, onClick = onSecond)
    }
}

fun duration(ms: Long): String = String.format(Locale.getDefault(), "%d:%02d", ms / 60_000, ms / 1000 % 60)
