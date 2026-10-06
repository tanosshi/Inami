package com.tanos.inami.playback.audio

import android.content.Context
import android.content.Intent
import android.media.audiofx.AudioEffect
import androidx.media3.common.C
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer

/**
 * Announces the player's audio session to the system so session-bound effects can attach: Samsung's
 * Dolby Atmos and SoundAlive equalizer, and third-party equalizers such as Wavelet. Without the
 * broadcast those effects ignore the app or fall back to a generic profile.
 */
@UnstableApi
class SystemAudioEffectsBridge(private val context: Context) {
    private var sessionId = C.AUDIO_SESSION_ID_UNSET
    private var announcedSessionId = C.AUDIO_SESSION_ID_UNSET
    private var enabled = true

    private val listener = object : Player.Listener {
        override fun onAudioSessionIdChanged(audioSessionId: Int) {
            sessionId = audioSessionId
            sync()
        }
    }

    fun attach(player: ExoPlayer) {
        sessionId = player.audioSessionId
        player.addListener(listener)
        sync()
    }

    fun setEnabled(enabled: Boolean) {
        this.enabled = enabled
        sync()
    }

    fun release() {
        announce(AudioEffect.ACTION_CLOSE_AUDIO_EFFECT_CONTROL_SESSION, announcedSessionId)
        announcedSessionId = C.AUDIO_SESSION_ID_UNSET
    }

    private fun sync() {
        val target = if (enabled) sessionId else C.AUDIO_SESSION_ID_UNSET
        if (target == announcedSessionId) return
        release()
        if (target != C.AUDIO_SESSION_ID_UNSET) {
            announce(AudioEffect.ACTION_OPEN_AUDIO_EFFECT_CONTROL_SESSION, target)
            announcedSessionId = target
        }
    }

    private fun announce(action: String, session: Int) {
        if (session == C.AUDIO_SESSION_ID_UNSET) return
        context.sendBroadcast(
            Intent(action)
                .putExtra(AudioEffect.EXTRA_AUDIO_SESSION, session)
                .putExtra(AudioEffect.EXTRA_PACKAGE_NAME, context.packageName)
                .putExtra(AudioEffect.EXTRA_CONTENT_TYPE, AudioEffect.CONTENT_TYPE_MUSIC),
        )
    }
}
