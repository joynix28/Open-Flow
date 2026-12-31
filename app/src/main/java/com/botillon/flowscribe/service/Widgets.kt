package com.botillon.flowscribe.service

import com.botillon.flowscribe.data.title
import com.botillon.flowscribe.link.SystemLink
import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Build
import android.view.View
import android.widget.RemoteViews
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import com.botillon.flowscribe.MainActivity
import com.botillon.flowscribe.OpenFlowApp
import com.botillon.flowscribe.Permissions
import com.botillon.flowscribe.QuickActivity
import com.botillon.flowscribe.R
import com.botillon.flowscribe.data.AppSettings
import com.botillon.flowscribe.data.HistoryEntry
import com.botillon.flowscribe.data.PromptPreset
import com.botillon.flowscribe.data.Provider
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/** Ce qu'un toucher peut faire, depuis un widget, une tuile, une notification ou un raccourci. */
enum class Quick(@StringRes val label: Int, @DrawableRes val icon: Int) {
    DICTATE(R.string.quick_dictate, R.drawable.ic_w_mic),
    BUBBLE(R.string.quick_bubble, R.drawable.ic_w_bubble),
    SHOW(R.string.quick_show, R.drawable.ic_w_show),
    HIDE(R.string.quick_hide, R.drawable.ic_w_hide),
    SERVICE(R.string.quick_service, R.drawable.ic_w_power),
    COPY(R.string.quick_copy, R.drawable.ic_w_copy),
    STYLE(R.string.quick_style, R.drawable.ic_w_style),
    LANGUAGE(R.string.quick_language, R.drawable.ic_w_language),
    PROVIDER(R.string.quick_provider, R.drawable.ic_w_provider),
    GESTURE(R.string.quick_gesture, R.drawable.ic_w_gesture),
    LIVE(R.string.quick_live, R.drawable.ic_w_live),
    KEYBOARD(R.string.quick_keyboard, R.drawable.ic_w_keyboard),
    CAPTURE(R.string.quick_capture, R.drawable.ic_w_capture),
    OPEN(R.string.quick_open, R.drawable.ic_w_settings),
    LINK(R.string.quick_link, R.drawable.ic_w_link),
}

/** Tout ce que les widgets affichent, lu une seule fois pour tous. */
class WidgetData(val s: AppSettings, val prompts: List<PromptPreset>, val history: List<HistoryEntry>, val live: OverlayState, val running: Boolean) {
    val recording get() = live.phase == BubblePhase.RECORDING
    val shown get() = running && s.bubbleVisible

    fun on(q: Quick) = when (q) { Quick.DICTATE -> recording; Quick.BUBBLE -> shown; Quick.SERVICE -> running; Quick.LIVE -> s.streamingMode; Quick.LINK -> SystemLink.connected; else -> false }
    fun value(ctx: Context, q: Quick): String = when (q) {
        Quick.DICTATE -> ctx.getString(if (recording) R.string.state_listening else if (live.phase == BubblePhase.PROCESSING) R.string.state_writing else R.string.state_ready)
        Quick.BUBBLE, Quick.SERVICE, Quick.LIVE -> ctx.getString(if (on(q)) R.string.on else R.string.off)
        Quick.STYLE -> prompts.firstOrNull { it.id == s.activePromptId }?.title(ctx).orEmpty()
        Quick.LANGUAGE -> Languages.name(ctx, s.language)
        Quick.PROVIDER -> s.primary.shortLabel
        Quick.GESTURE -> ctx.getString(s.bubbleGesture.label)
        Quick.LINK -> SystemLink.state.value.let { l -> ctx.getString(if (l.busy) R.string.link_trying else if (!SystemLink.connected) R.string.link_cut else l.by?.label ?: R.string.on) }
        else -> ""
    }
}

/** Un modèle de mise en page, rempli par chaque widget. */
sealed interface Face {
    class Button(val action: Quick) : Face
    class Pill(val action: Quick) : Face
    class Bar(vararg val actions: Quick) : Face
    class Text(@StringRes val title: Int, vararg val actions: Quick, val lines: (Context, WidgetData) -> String) : Face
}

abstract class FlowWidget(val face: Face) : AppWidgetProvider() {
    override fun onUpdate(ctx: Context, manager: AppWidgetManager, ids: IntArray) {
        val pending = goAsync()
        OpenFlowApp.instance.appScope.launch { try { Widgets.draw(ctx, this@FlowWidget, ids) } finally { pending.finish() } }
    }
}

class DictateWidget : FlowWidget(Face.Button(Quick.DICTATE))
class DictatePillWidget : FlowWidget(Face.Pill(Quick.DICTATE))
class BubbleWidget : FlowWidget(Face.Button(Quick.BUBBLE))
class BubblePillWidget : FlowWidget(Face.Pill(Quick.BUBBLE))
class ShowWidget : FlowWidget(Face.Button(Quick.SHOW))
class HideWidget : FlowWidget(Face.Button(Quick.HIDE))
class ServiceWidget : FlowWidget(Face.Button(Quick.SERVICE))
class CopyWidget : FlowWidget(Face.Button(Quick.COPY))
class StyleWidget : FlowWidget(Face.Pill(Quick.STYLE))
class LanguageWidget : FlowWidget(Face.Pill(Quick.LANGUAGE))
class ProviderWidget : FlowWidget(Face.Pill(Quick.PROVIDER))
class GestureWidget : FlowWidget(Face.Pill(Quick.GESTURE))
class LiveWidget : FlowWidget(Face.Button(Quick.LIVE))
class KeyboardWidget : FlowWidget(Face.Button(Quick.KEYBOARD))
class CaptureWidget : FlowWidget(Face.Button(Quick.CAPTURE))
class LinkWidget : FlowWidget(Face.Pill(Quick.LINK))
class LinkButtonWidget : FlowWidget(Face.Button(Quick.LINK))
class BarWidget : FlowWidget(Face.Bar(Quick.DICTATE, Quick.BUBBLE, Quick.COPY, Quick.KEYBOARD))
class TuneWidget : FlowWidget(Face.Bar(Quick.STYLE, Quick.LANGUAGE, Quick.PROVIDER, Quick.LIVE))
class LastWidget : FlowWidget(Face.Text(R.string.widget_last, Quick.DICTATE, Quick.COPY) { ctx, d -> d.history.firstOrNull()?.text ?: ctx.getString(R.string.history_empty) })
class HistoryWidget : FlowWidget(Face.Text(R.string.widget_history, Quick.DICTATE, Quick.OPEN) { ctx, d ->
    d.history.take(5).joinToString("\n\n") { "• " + it.text.take(140) }.ifBlank { ctx.getString(R.string.history_empty) }
})
class DayWidget : FlowWidget(Face.Text(R.string.widget_day, Quick.DICTATE) { ctx, d ->
    val start = java.time.LocalDate.now().atStartOfDay(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli()
    val today = d.history.filter { it.at >= start }
    ctx.getString(R.string.widget_day_text, today.size, today.sumOf { h -> h.text.split(Regex("\\s+")).size })
})
class HealthWidget : FlowWidget(Face.Text(R.string.widget_health, Quick.SERVICE, Quick.OPEN) { ctx, _ ->
    listOf(
        R.string.perm_mic to Permissions.hasMicrophone(ctx), R.string.perm_overlay to Permissions.canDrawOverlays(ctx),
        R.string.perm_accessibility to Permissions.isAccessibilityEnabled(ctx), R.string.perm_battery to Permissions.ignoresBatteryOptimizations(ctx),
    ).joinToString("\n") { (name, ok) -> (if (ok) "✓ " else "✕ ") + ctx.getString(name) }
})

object Widgets {
    val all: List<FlowWidget> = listOf(
        DictateWidget(), DictatePillWidget(), BubbleWidget(), BubblePillWidget(), ShowWidget(), HideWidget(), ServiceWidget(), CopyWidget(), StyleWidget(), LanguageWidget(),
        ProviderWidget(), GestureWidget(), LiveWidget(), KeyboardWidget(), CaptureWidget(), BarWidget(), TuneWidget(), LastWidget(), HistoryWidget(), DayWidget(), HealthWidget(), LinkWidget(), LinkButtonWidget(),
    )

    /** Les widgets suivent l'application sans jamais l'interroger : pas de réveil inutile. */
    @OptIn(FlowPreview::class)
    fun follow(app: OpenFlowApp) {
        app.appScope.launch {
            combine(
                app.settingsStore.settings, app.settingsStore.prompts, app.settingsStore.history,
                FloatingBubbleService.live, combine(FloatingBubbleService.running, SystemLink.state) { r, l -> r to l },
            ) { s, p, h, live, more -> listOf(s, p, h.firstOrNull()?.id, live.phase, more) }
                .distinctUntilChanged().debounce(120).collect { refresh(app); Tiles.refresh(app) }
        }
    }

    suspend fun refresh(ctx: Context) {
        val manager = AppWidgetManager.getInstance(ctx) ?: return
        val placed = all.mapNotNull { w -> manager.getAppWidgetIds(ComponentName(ctx, w.javaClass)).takeIf { it.isNotEmpty() }?.let { w to it } }
        if (placed.isEmpty()) return
        val data = data()
        placed.forEach { (w, ids) -> manager.updateAppWidget(ids, view(ctx, w.face, data)) }
    }

    suspend fun draw(ctx: Context, w: FlowWidget, ids: IntArray) = AppWidgetManager.getInstance(ctx).updateAppWidget(ids, view(ctx, w.face, data()))

    suspend fun data(): WidgetData {
        val store = OpenFlowApp.instance.settingsStore
        return WidgetData(store.settings.first(), store.prompts.first(), store.history.first(), FloatingBubbleService.live.value, FloatingBubbleService.isRunning)
    }

    fun view(ctx: Context, face: Face, d: WidgetData): RemoteViews {
        val pkg = ctx.packageName
        fun RemoteViews.icon(id: Int, q: Quick, root: Int = id) {
            setImageViewResource(id, if (q == Quick.DICTATE && d.recording) R.drawable.ic_w_stop else q.icon)
            setInt(id, "setBackgroundResource", if (d.on(q) || q == Quick.DICTATE) R.drawable.widget_accent else R.drawable.widget_soft)
            setInt(id, "setColorFilter", ctx.getColor(if (d.on(q) || q == Quick.DICTATE) R.color.widget_on_accent else R.color.widget_text))
            setContentDescription(id, ctx.getString(q.label))
            setOnClickPendingIntent(root, QuickActivity.intent(ctx, q))
        }
        return when (face) {
            is Face.Button -> RemoteViews(pkg, R.layout.widget_button).apply {
                icon(R.id.icon, face.action, R.id.root)
                setTextViewText(R.id.title, d.value(ctx, face.action).ifBlank { ctx.getString(face.action.label) })
            }
            is Face.Pill -> RemoteViews(pkg, R.layout.widget_pill).apply {
                icon(R.id.icon, face.action, R.id.root)
                setTextViewText(R.id.title, ctx.getString(face.action.label))
                setTextViewText(R.id.text, d.value(ctx, face.action))
            }
            is Face.Bar -> RemoteViews(pkg, R.layout.widget_bar).apply { SLOTS.zip(face.actions.toList()).forEach { (id, q) -> icon(id, q) } }
            is Face.Text -> RemoteViews(pkg, R.layout.widget_text).apply {
                setTextViewText(R.id.title, ctx.getString(face.title))
                setTextViewText(R.id.text, face.lines(ctx, d))
                SLOTS.take(2).forEachIndexed { i, id -> face.actions.getOrNull(i)?.let { icon(id, it) } ?: setViewVisibility(id, View.GONE) }
                setOnClickPendingIntent(R.id.root, PendingIntent.getActivity(ctx, 90, Intent(ctx, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE))
            }
        }
    }

    private val SLOTS = listOf(R.id.a, R.id.b, R.id.c, R.id.d)

    fun pin(ctx: Context, w: FlowWidget): Boolean = AppWidgetManager.getInstance(ctx).let { it.isRequestPinAppWidgetSupported && it.requestPinAppWidget(ComponentName(ctx, w.javaClass), null, null) }
    fun name(ctx: Context, w: FlowWidget): String = ctx.packageManager.getReceiverInfo(ComponentName(ctx, w.javaClass), 0).loadLabel(ctx.packageManager).toString()
}

object Languages {
    val all = listOf("auto", "fr", "en", "es", "pt", "de", "it", "nl", "ru", "ar", "hi", "zh", "ja", "ko", "tr", "pl", "uk")
    fun name(ctx: Context, code: String): String = if (code == "auto") ctx.getString(R.string.language_auto)
    else java.util.Locale.forLanguageTag(code).let { l -> l.getDisplayLanguage(l).replaceFirstChar { c -> c.titlecase(l) } }
}
