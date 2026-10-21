package com.tanos.inami.ambience

import android.content.ComponentName
import android.content.Context
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import javax.inject.Inject

/** Quick Settings tile: tap plays or stops the last sound, long-press opens the Ambience quick panel. */
@AndroidEntryPoint
class AmbienceTileService : TileService() {

    @Inject internal lateinit var engine: AmbienceEngine

    private var listeningScope: CoroutineScope? = null

    override fun onStartListening() {
        super.onStartListening()
        listeningScope?.cancel()
        listeningScope = MainScope().also { scope -> scope.launch { engine.state.collect(::renderTile) } }
    }

    override fun onStopListening() {
        listeningScope?.cancel()
        listeningScope = null
        super.onStopListening()
    }

    override fun onClick() {
        super.onClick()
        val state = engine.state.value
        if (state.blockedByDirectOutput && !state.isOn) {
            openQuickPanel(startPlaying = false)
            return
        }
        if (!engine.toggleOrOpen()) openQuickPanel(startPlaying = true)
        renderTile(engine.state.value)
    }

    private fun openQuickPanel(startPlaying: Boolean) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startActivityAndCollapse(AmbienceIntents.quickPanel(this, startPlaying))
        } else {
            @Suppress("DEPRECATION")
            startActivityAndCollapse(AmbienceIntents.quickPanelIntent(this, startPlaying))
        }
    }

    private fun renderTile(state: AmbienceState) {
        val tile = qsTile ?: return
        tile.state = when {
            state.isOn -> Tile.STATE_ACTIVE
            else -> Tile.STATE_INACTIVE
        }
        tile.label = getString(R.string.ambience_tile_label)
        val detail = tileSubtitle(state)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) tile.subtitle = detail
        tile.contentDescription = "${tile.label}, $detail"
        tile.updateTile()
    }

    companion object {
        internal fun tileSubtitle(state: AmbienceState): String = when {
            state.blockedByDirectOutput && !state.isOn -> "USB DAC in use"
            state.holdReason == AmbienceHoldReason.CALL -> "Paused · call"
            state.holdReason == AmbienceHoldReason.MEDIA -> "Paused · media"
            state.status == AmbienceStatus.PAUSED -> "Paused"
            state.isOn -> state.sound.label
            else -> "Off · ${state.sound.label}"
        }

        internal fun refresh(context: Context) {
            runCatching {
                requestListeningState(context, ComponentName(context, AmbienceTileService::class.java))
            }
        }
    }
}
