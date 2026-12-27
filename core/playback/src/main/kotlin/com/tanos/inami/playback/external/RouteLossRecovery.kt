package com.tanos.inami.playback.external

import androidx.media3.common.PlaybackException
import androidx.media3.common.Player

/**
 * DoP may not go to the phone, so pulling the DAC out ends native DSD with an error. Prepared again, the same song
 * plays as PCM. Tried once for every route, so an output that really doesn't work still reports its error.
 */
internal class RouteLossRecovery(
    private val player: Player,
    private val isActive: () -> Boolean,
    private val route: () -> Long,
) : Player.Listener {
    private var workingRoute = route()

    override fun onIsPlayingChanged(isPlaying: Boolean) {
        if (isPlaying) workingRoute = route()
    }

    override fun onPlayerError(error: PlaybackException) {
        if (!isActive()) return
        val current = route()
        if (error.errorCode !in OUTPUT_ERRORS || current == workingRoute) return
        workingRoute = current
        player.prepare()
    }

    private companion object {
        val OUTPUT_ERRORS = setOf(
            PlaybackException.ERROR_CODE_AUDIO_TRACK_INIT_FAILED,
            PlaybackException.ERROR_CODE_AUDIO_TRACK_WRITE_FAILED,
        )
    }
}
