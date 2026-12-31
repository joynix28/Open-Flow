package com.botillon.flowscribe.link

import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.app.RemoteInput
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.botillon.flowscribe.R
import com.botillon.flowscribe.service.Notifications
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/** Le code à six chiffres se tape dans une notification : quitter les réglages le ferait disparaître. */
class PairingService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var search: Job? = null
    @Volatile private var port = 0

    override fun onBind(i: Intent?): IBinder? = null

    override fun onStartCommand(i: Intent?, flags: Int, id: Int): Int {
        val code = i?.let(RemoteInput::getResultsFromIntent)?.getCharSequence(CODE)?.filter { it.isDigit() }?.toString()
        when {
            i?.action == STOP -> stopSelf()
            code != null -> { show(R.string.pair_working); pair(code) }
            else -> { show(R.string.pair_waiting); look() }
        }
        return START_NOT_STICKY
    }

    private fun look() {
        search?.cancel()
        search = scope.launch {
            while (isActive) OwnAdb.port(this@PairingService, OwnAdb.PAIRING, 15_000)?.let { if (it != port) { port = it; show(R.string.pair_code, ask = true) } }
        }
    }

    private fun pair(code: String) {
        search?.cancel()
        scope.launch {
            val paired = runCatching { OwnAdb.get(this@PairingService).pair(OwnAdb.HOST, port, code) }.getOrDefault(false)
            if (!paired) { port = 0; show(R.string.pair_refused); look(); return@launch }
            SystemLink.paired(this@PairingService)
            val ok = SystemLink.setUp(this@PairingService)
            stopForeground(STOP_FOREGROUND_REMOVE)
            getSystemService(android.app.NotificationManager::class.java).notify(ID + 1, builder(if (ok) R.string.link_done else R.string.link_failed).setAutoCancel(true).build())
            stopSelf()
        }
    }

    private fun builder(text: Int) = NotificationCompat.Builder(this, Notifications.CHANNEL_RESULTS).setSmallIcon(R.drawable.ic_stat_flow)
        .setContentTitle(getString(R.string.link_own)).setContentText(getString(text)).setStyle(NotificationCompat.BigTextStyle().bigText(getString(text)))

    private fun show(text: Int, ask: Boolean = false) {
        val b = builder(text).setOngoing(true).setOnlyAlertOnce(!ask)
        val me = Intent(this, PairingService::class.java)
        if (ask) {
            val pi = PendingIntent.getForegroundService(this, 1, me, PendingIntent.FLAG_UPDATE_CURRENT or if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0)
            b.addAction(NotificationCompat.Action.Builder(0, getString(R.string.pair_enter), pi).addRemoteInput(RemoteInput.Builder(CODE).setLabel("123456").build()).build())
        }
        b.addAction(0, getString(R.string.cancel), PendingIntent.getService(this, 2, Intent(me).setAction(STOP), PendingIntent.FLAG_IMMUTABLE))
        runCatching { ServiceCompat.startForeground(this, ID, b.build(), if (Build.VERSION.SDK_INT >= 34) ServiceInfo.FOREGROUND_SERVICE_TYPE_SHORT_SERVICE else 0) }
    }

    override fun onTimeout(startId: Int) = stopSelf()
    override fun onDestroy() { scope.cancel(); super.onDestroy() }

    companion object {
        private const val CODE = "code"
        private const val STOP = "stop"
        private const val ID = 1120
        fun start(ctx: Context) { runCatching { ContextCompat.startForegroundService(ctx, Intent(ctx, PairingService::class.java)) } }
    }
}
