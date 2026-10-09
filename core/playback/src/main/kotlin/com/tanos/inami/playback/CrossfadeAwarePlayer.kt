package com.tanos.inami.playback

import androidx.media3.common.ForwardingPlayer
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi

/**
 * The player the media session exposes. While a crossfade is audible the next song is already playing, so a skip
 * from the app, the notification or a headset moves past it instead of restarting it.
 */
@UnstableApi
internal class CrossfadeAwarePlayer(
    player: Player,
    private val skipPastFadeTarget: () -> Int?,
) : ForwardingPlayer(player) {
    override fun seekToNext() {
        val target = skipPastFadeTarget()
        if (target != null) seekTo(target, 0L) else super.seekToNext()
    }

    override fun seekToNextMediaItem() {
        val target = skipPastFadeTarget()
        if (target != null) seekTo(target, 0L) else super.seekToNextMediaItem()
    }
}
