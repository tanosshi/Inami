package com.tanos.inami.playback.analysis

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.exp
import kotlin.math.sin

/**
 * Soft metronome tick: a synthesized 50ms decaying 1.8kHz sine click (no bundled asset)
 * played over the music without ducking it, plus a short vibration per beat.
 */
@Singleton
class MetronomeEngine @Inject constructor(
    @dagger.hilt.android.qualifiers.ApplicationContext private val context: Context,
) {
    private val clickPcm: ShortArray = synthesizeClick()

    private var track: AudioTrack? = null

    private val vibrator: Vibrator? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        context.getSystemService(VibratorManager::class.java)?.defaultVibrator
    } else {
        @Suppress("DEPRECATION")
        context.getSystemService(Vibrator::class.java)
    }

    fun tick() {
        runCatching {
            val audio = track ?: buildTrack().also { track = it }
            audio.stop()
            audio.setPlaybackHeadPosition(0)
            audio.play()
        }.onFailure {
            // Some OEMs dislike MODE_STATIC retriggering — rebuild once and retry.
            runCatching {
                track?.release()
                track = buildTrack().also { it.play() }
            }
        }
        runCatching {
            vibrator?.takeIf { it.hasVibrator() }
                ?.vibrate(VibrationEffect.createOneShot(30L, VibrationEffect.DEFAULT_AMPLITUDE))
        }
    }

    fun release() {
        runCatching { track?.release() }
        track = null
    }

    private fun buildTrack(): AudioTrack {
        val audioTrack = AudioTrack.Builder()
            .setAudioAttributes(
                AudioAttributes.Builder()
                    // Sonification overlays the music instead of ducking it.
                    .setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build(),
            )
            .setAudioFormat(
                AudioFormat.Builder()
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .setSampleRate(SAMPLE_RATE)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                    .build(),
            )
            .setTransferMode(AudioTrack.MODE_STATIC)
            .setBufferSizeInBytes(clickPcm.size * 2)
            .build()
        audioTrack.write(clickPcm, 0, clickPcm.size)
        return audioTrack
    }

    private fun synthesizeClick(): ShortArray {
        val samples = SAMPLE_RATE * CLICK_MS / 1_000
        return ShortArray(samples) { index ->
            val t = index.toDouble() / SAMPLE_RATE
            val envelope = exp(-t / 0.012)
            (0.4 * sin(2.0 * Math.PI * CLICK_FREQ_HZ * t) * envelope * Short.MAX_VALUE).toInt().toShort()
        }
    }

    private companion object {
        const val SAMPLE_RATE = 44_100
        const val CLICK_MS = 50
        const val CLICK_FREQ_HZ = 1_800.0
    }
}
