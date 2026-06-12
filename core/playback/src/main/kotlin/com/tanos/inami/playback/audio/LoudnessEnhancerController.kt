package com.tanos.inami.playback.audio

import android.media.audiofx.LoudnessEnhancer
import android.util.Log
import androidx.media3.common.C
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer

@UnstableApi
class LoudnessEnhancerController {

    private var enhancer: LoudnessEnhancer? = null
    private var audioSessionId: Int = C.AUDIO_SESSION_ID_UNSET
    private var enabled: Boolean = false
    private var targetGainMb: Int = 0

    val listener: Player.Listener = object : Player.Listener {
        override fun onAudioSessionIdChanged(audioSessionId: Int) {
            this@LoudnessEnhancerController.audioSessionId = audioSessionId
            rebuild()
        }
    }

    fun attach(player: ExoPlayer) {
        audioSessionId = player.audioSessionId
        player.addListener(listener)
        rebuild()
    }

    fun setEnabled(enabled: Boolean) {
        if (this.enabled == enabled) return
        this.enabled = enabled
        rebuild()
    }

    fun setTargetGainDb(db: Float) {
        targetGainMb = (db.coerceAtLeast(0f) * 100f).toInt()
        applyGain()
    }

    private fun rebuild() {
        release()
        if (!enabled || audioSessionId == C.AUDIO_SESSION_ID_UNSET) return
        runCatching {
            enhancer = LoudnessEnhancer(audioSessionId).apply {
                setEnabled(true)
                setTargetGain(targetGainMb)
            }
        }.onFailure { Log.w(TAG, "LoudnessEnhancer init failed for session $audioSessionId", it) }
    }

    private fun applyGain() {
        runCatching { enhancer?.setTargetGain(targetGainMb) }
            .onFailure { Log.w(TAG, "LoudnessEnhancer setTargetGain failed", it) }
    }

    /** Release the native effect. Safe to call repeatedly. */
    fun release() {
        runCatching { enhancer?.release() }
        enhancer = null
    }

    private companion object {
        const val TAG = "LoudnessEnhancer"
    }
}
