package com.tanos.inami.playback

import androidx.media3.common.ForwardingPlayer
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi

/**
 * The player the media session exposes. While a crossfade is audible the next song is already playing, so a skip
 * from the app, the notification or a headset moves past it instead of restarting it. Playing and pausing from there
 * is announced through [beforePlayPause], which sets it apart from pauses the system asks for.
 */
@UnstableApi
internal class CrossfadeAwarePlayer(
    player: Player,
    private val beforePlayPause: (play: Boolean) -> Unit = {},
    private val startOfCurrentMs: () -> Long = { 0L },
    private val skipPastFadeTarget: () -> Int?,
) : ForwardingPlayer(player) {
    override fun play() {
        beforePlayPause(true)
        super.play()
    }

    override fun pause() {
        beforePlayPause(false)
        super.pause()
    }

    override fun setPlayWhenReady(playWhenReady: Boolean) {
        beforePlayPause(playWhenReady)
        super.setPlayWhenReady(playWhenReady)
    }

    override fun seekToNext() {
        val target = skipPastFadeTarget()
        if (target != null) seekToDefaultPosition(target) else super.seekToNext()
    }

    override fun seekToNextMediaItem() {
        val target = skipPastFadeTarget()
        if (target != null) seekToDefaultPosition(target) else super.seekToNextMediaItem()
    }

    /** A trimmed song that has only just begun is already far into its own time. */
    override fun seekToPrevious() {
        val start = startOfCurrentMs()
        if (start > 0L && hasPreviousMediaItem() && currentPosition - start <= maxSeekToPreviousPosition) {
            seekToPreviousMediaItem()
        } else {
            super.seekToPrevious()
        }
    }
}
