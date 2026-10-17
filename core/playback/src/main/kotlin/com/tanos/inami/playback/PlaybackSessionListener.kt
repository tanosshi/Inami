package com.tanos.inami.playback

import androidx.media3.common.Player

interface PlaybackSessionListener {
    fun onSessionCreated(player: Player)

    fun onSessionReleased()
}
