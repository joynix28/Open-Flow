package com.botillon.flowscribe.service

import android.content.ComponentName
import android.content.Context
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import androidx.core.service.quicksettings.PendingIntentActivityWrapper
import androidx.core.service.quicksettings.TileServiceCompat
import com.botillon.flowscribe.OpenFlowApp
import com.botillon.flowscribe.QuickActivity
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking

/** Tuiles du volet de réglages rapides. */
abstract class QuickTile(private val quick: Quick) : TileService() {
    override fun onStartListening() {
        val tile = qsTile ?: return
        val visible = runBlocking { OpenFlowApp.instance.settingsStore.settings.first().bubbleVisible }
        val on = if (quick == Quick.DICTATE) FloatingBubbleService.live.value.phase == BubblePhase.RECORDING else FloatingBubbleService.isRunning && visible
        tile.state = if (on) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
        tile.label = getString(quick.label)
        tile.updateTile()
    }

    override fun onClick() = TileServiceCompat.startActivityAndCollapse(this, PendingIntentActivityWrapper(this, quick.ordinal, QuickActivity.raw(this, quick), android.app.PendingIntent.FLAG_UPDATE_CURRENT, false))
}

class DictateTile : QuickTile(Quick.DICTATE)
class BubbleTile : QuickTile(Quick.BUBBLE)

object Tiles {
    fun refresh(ctx: Context) = listOf(DictateTile::class.java, BubbleTile::class.java).forEach { runCatching { TileService.requestListeningState(ctx, ComponentName(ctx, it)) } }
}
