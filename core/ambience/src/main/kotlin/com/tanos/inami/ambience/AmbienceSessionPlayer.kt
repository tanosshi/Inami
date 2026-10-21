package com.tanos.inami.ambience

import android.os.Looper
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.common.SimpleBasePlayer
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture

/** What the Ambience media card shows and controls; the sound itself plays in [AmbienceEngine]. */
internal class AmbienceSessionPlayer(
    private val controller: AmbienceController,
) : SimpleBasePlayer(Looper.getMainLooper()) {

    private var ambience = AmbienceState()

    fun update(state: AmbienceState) {
        if (state == ambience) return
        ambience = state
        invalidateState()
    }

    override fun getState(): State {
        val playing = ambience.status == AmbienceStatus.PLAYING
        val item = MediaItemData.Builder(ITEM_ID)
            .setMediaItem(MediaItem.Builder().setMediaId(ITEM_ID).build())
            .setMediaMetadata(
                MediaMetadata.Builder()
                    .setTitle(ambience.sound.label)
                    .setArtist(subtitle())
                    .setIsPlayable(true)
                    .build(),
            )
            .setIsSeekable(false)
            .setIsDynamic(true)
            .build()
        return State.Builder()
            .setAvailableCommands(COMMANDS)
            .setPlaylist(listOf(item))
            .setPlayWhenReady(playing || ambience.status == AmbienceStatus.HELD, Player.PLAY_WHEN_READY_CHANGE_REASON_USER_REQUEST)
            .setPlaybackState(if (ambience.status == AmbienceStatus.STOPPED) Player.STATE_IDLE else Player.STATE_READY)
            .build()
    }

    private fun subtitle(): String = when {
        ambience.holdReason == AmbienceHoldReason.CALL -> "Ambience · paused during call"
        ambience.holdReason == AmbienceHoldReason.MEDIA -> "Ambience · paused while media plays"
        else -> "Ambience"
    }

    override fun handleSetPlayWhenReady(playWhenReady: Boolean): ListenableFuture<*> {
        if (playWhenReady) controller.play() else controller.pause()
        return Futures.immediateVoidFuture()
    }

    override fun handleStop(): ListenableFuture<*> {
        controller.stop()
        return Futures.immediateVoidFuture()
    }

    private companion object {
        const val ITEM_ID = "ambience"
        val COMMANDS: Player.Commands = Player.Commands.Builder()
            .addAll(
                Player.COMMAND_PLAY_PAUSE,
                Player.COMMAND_STOP,
                Player.COMMAND_GET_CURRENT_MEDIA_ITEM,
                Player.COMMAND_GET_METADATA,
                Player.COMMAND_GET_TIMELINE,
            )
            .build()
    }
}
