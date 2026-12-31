package com.botillon.flowscribe.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.botillon.flowscribe.MainActivity
import com.botillon.flowscribe.QuickActivity
import com.botillon.flowscribe.R

object Notifications {

    const val CHANNEL_SERVICE = "flowscribe_bubble"
    const val CHANNEL_RESULTS = "flowscribe_results"
    const val SERVICE_ID = 1101
    const val RESULT_ID = 1102

    fun ensureChannels(context: Context) {
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        val service = NotificationChannel(
            CHANNEL_SERVICE,
            context.getString(R.string.notification_channel_service),
            NotificationManager.IMPORTANCE_LOW,
        ).apply {
            setShowBadge(false)
            enableVibration(false)
            setSound(null, null)
        }
        val results = NotificationChannel(
            CHANNEL_RESULTS,
            context.getString(R.string.notification_channel_results),
            NotificationManager.IMPORTANCE_DEFAULT,
        ).apply {
            setShowBadge(false)
        }
        manager.createNotificationChannel(service)
        manager.createNotificationChannel(results)
    }

    /** Notification permanente : ses boutons sont visibles même repliée. */
    fun bubble(ctx: Context, visible: Boolean, recording: Boolean, tap: com.botillon.flowscribe.data.NotifTap = com.botillon.flowscribe.data.NotifTap.DICTATE): Notification {
        val stop = PendingIntent.getService(ctx, 11, Intent(ctx, FloatingBubbleService::class.java).setAction(FloatingBubbleService.ACTION_STOP), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val title = ctx.getString(if (recording) R.string.state_listening else R.string.state_ready)
        val text = ctx.getString(if (recording) R.string.notif_recording else if (visible) R.string.notif_visible else R.string.notif_hidden)
        val show = if (visible) Quick.HIDE else Quick.SHOW
        fun view(layout: Int) = android.widget.RemoteViews(ctx.packageName, layout).apply {
            setTextViewText(R.id.title, title)
            setTextViewText(R.id.text, text)
            fun button(id: Int, icon: Int, label: Int, to: PendingIntent) { setImageViewResource(id, icon); setContentDescription(id, ctx.getString(label)); setOnClickPendingIntent(id, to) }
            button(R.id.a, if (recording) R.drawable.ic_w_stop else R.drawable.ic_w_mic, if (recording) R.string.finish else R.string.quick_dictate, QuickActivity.intent(ctx, Quick.DICTATE))
            button(R.id.b, show.icon, show.label, QuickActivity.intent(ctx, show))
            button(R.id.c, R.drawable.ic_w_power, R.string.stop, stop)
        }
        val touch = when (tap) {
            com.botillon.flowscribe.data.NotifTap.DICTATE -> QuickActivity.intent(ctx, Quick.DICTATE)
            com.botillon.flowscribe.data.NotifTap.BUBBLE -> QuickActivity.intent(ctx, show)
            com.botillon.flowscribe.data.NotifTap.OPEN -> PendingIntent.getActivity(ctx, 10, Intent(ctx, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        }
        return NotificationCompat.Builder(ctx, CHANNEL_SERVICE)
            .setSmallIcon(R.drawable.ic_stat_flow).setContentTitle(title).setContentText(text)
            .setCustomContentView(view(R.layout.notif_small)).setCustomBigContentView(view(R.layout.notif_big)).setStyle(NotificationCompat.DecoratedCustomViewStyle())
            .setContentIntent(touch).setColor(ctx.getColor(R.color.brand)).setOngoing(true).setSilent(true).setShowWhen(false)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .build()
    }

    fun update(ctx: Context, version: String) {
        val n = NotificationCompat.Builder(ctx, CHANNEL_RESULTS).setSmallIcon(R.drawable.ic_stat_flow).setColor(ctx.getColor(R.color.brand))
            .setContentTitle(ctx.getString(R.string.update_found, version)).setContentText(ctx.getString(R.string.update_tap)).setAutoCancel(true)
            .setContentIntent(PendingIntent.getActivity(ctx, 13, Intent(ctx, MainActivity::class.java).putExtra("page", "updates"), PendingIntent.FLAG_IMMUTABLE)).build()
        runCatching { NotificationManagerCompat.from(ctx).notify(1130, n) }
    }

    fun result(context: Context, text: String, copied: Boolean) {
        if (!NotificationManagerCompat.from(context).areNotificationsEnabled()) return
        val preview = text.replace("\n", " ").trim().let {
            if (it.length > 140) it.take(137) + "…" else it
        }
        val notification = NotificationCompat.Builder(context, CHANNEL_RESULTS)
            .setSmallIcon(R.drawable.ic_stat_flow)
            .setContentTitle(context.getString(if (copied) R.string.copied else R.string.note_written))
            .setContentText(preview)
            .setStyle(NotificationCompat.BigTextStyle().bigText(preview))
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setContentIntent(
                PendingIntent.getActivity(
                    context,
                    12,
                    Intent(context, MainActivity::class.java),
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
                ),
            )
            .build()
        runCatching {
            NotificationManagerCompat.from(context).notify(RESULT_ID + (System.currentTimeMillis() % 100).toInt(), notification)
        }
    }
}
