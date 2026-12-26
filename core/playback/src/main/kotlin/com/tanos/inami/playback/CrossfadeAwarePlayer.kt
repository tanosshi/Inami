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
        if (target != null) seekTo(target, 0L) else super.seekToNext()
    }

    override fun seekToNextMediaItem() {
        val target = skipPastFadeTarget()
        if (target != null) seekTo(target, 0L) else super.seekToNextMediaItem()
    }
}
