package com.botillon.flowscribe

import android.app.Activity
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.widget.Toast
import com.botillon.flowscribe.data.BubbleGesture
import com.botillon.flowscribe.link.SystemLink
import com.botillon.flowscribe.service.DictationAccessibilityService
import com.botillon.flowscribe.service.FloatingBubbleService
import com.botillon.flowscribe.service.Languages
import com.botillon.flowscribe.service.Quick
import com.botillon.flowscribe.service.TextInserter
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * Fenêtre invisible par où passent widgets, tuiles et raccourcis. Android n'ouvre le micro qu'à une
 * application visible : une fenêtre d'un instant suffit, et l'application en cours reste à l'écran.
 */
class QuickActivity : Activity() {
    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        val quick = Quick.entries.firstOrNull { it.name == intent?.data?.lastPathSegment }
        if (quick != null && state == null) run(quick)
        finish()
        overridePendingTransition(0, 0)
    }

    private fun run(q: Quick) {
        val app = OpenFlowApp.instance
        val store = app.settingsStore
        fun edit(block: suspend () -> Unit) { app.appScope.launch { block() } }
        when (q) {
            Quick.DICTATE -> if (Permissions.hasMicrophone(this)) FloatingBubbleService.start(this, FloatingBubbleService.ACTION_TOGGLE_DICTATION) else open()
            Quick.SHOW -> { edit { store.update { copy(bubbleVisible = true) } }; bubble() }
            Quick.HIDE -> edit { store.update { copy(bubbleVisible = false) } }
            Quick.BUBBLE -> { if (!FloatingBubbleService.isRunning) { edit { store.update { copy(bubbleVisible = true) } }; bubble() } else edit { store.update { copy(bubbleVisible = !bubbleVisible) } } }
            Quick.SERVICE -> if (FloatingBubbleService.isRunning) FloatingBubbleService.stop(this) else bubble()
            Quick.COPY -> edit { store.history.first().firstOrNull()?.let { h -> runOnUiThread { TextInserter.copyToClipboard(app, h.text); Toast.makeText(app, R.string.copied, Toast.LENGTH_SHORT).show() } } }
            Quick.STYLE -> edit { val p = store.prompts.first(); store.update { copy(activePromptId = p[(p.indexOfFirst { it.id == activePromptId } + 1) % p.size].id) } }
            Quick.LANGUAGE -> edit { store.update { val mine = if (languages.isEmpty()) Languages.all else listOf("auto") + languages; copy(language = mine[(mine.indexOf(language) + 1) % mine.size]) } }
            Quick.PROVIDER -> edit { val ready = app.engine.ready(store.settings.first()); if (ready.size > 1) store.update { copy(order = listOf(ready[1]) + order.filter { it != ready[1] && it != ready[0] } + ready[0]) } }
            Quick.GESTURE -> edit { store.update { copy(bubbleGesture = if (bubbleGesture == BubbleGesture.TAP) BubbleGesture.HOLD else BubbleGesture.TAP) } }
            Quick.LIVE -> edit { store.update { copy(streamingMode = !streamingMode) } }
            Quick.KEYBOARD -> if (!SystemLink.switchKeyboard(this)) Permissions.showInputMethodPicker(applicationContext)
            Quick.CAPTURE -> if (DictationAccessibilityService.instance?.captureCleanly() != true) Toast.makeText(app, R.string.need_accessibility, Toast.LENGTH_LONG).show()
            Quick.OPEN -> open()
            // Refait la liaison si elle est tombée. S'il manque un geste que seul Android ou Shizuku accepte, on l'ouvre directement.
            Quick.LINK -> edit {
                val ok = SystemLink.open(app)
                if (ok) SystemLink.auto(app)
                runOnUiThread {
                    Toast.makeText(app, if (ok) app.getString(R.string.link_alive, app.getString(SystemLink.state.value.by?.label ?: R.string.set_link)) else app.getString(SystemLink.why(app)), Toast.LENGTH_LONG).show()
                    if (!ok) runCatching {
                        val next = if (SystemLink.state.value.way == SystemLink.Way.SHIZUKU_OFF) app.packageManager.getLaunchIntentForPackage("moe.shizuku.privileged.api")!! else Intent(app, MainActivity::class.java).putExtra("page", "link")
                        app.startActivity(next.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                    }
                }
            }
        }
    }

    private fun bubble() { if (Permissions.hasMicrophone(this) && Permissions.canDrawOverlays(this)) FloatingBubbleService.start(this) else open() }
    private fun open() = startActivity(Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))

    companion object {
        fun raw(ctx: Context, q: Quick): Intent = Intent(ctx, QuickActivity::class.java).setData(Uri.parse("openflow://quick/${q.name}")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_ANIMATION)
        fun intent(ctx: Context, q: Quick): PendingIntent = PendingIntent.getActivity(ctx, q.ordinal, raw(ctx, q), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    }
}
