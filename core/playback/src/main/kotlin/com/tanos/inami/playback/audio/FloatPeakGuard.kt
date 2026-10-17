package com.tanos.inami.playback.audio

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.util.UnstableApi
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs
import kotlin.math.exp

/**
 * Lossy codecs decoded to float often carry peaks above full scale. Converting those to integers (or letting the
 * output clamp them) clips, which is heard as crackling. This guard leaves every sample untouched until a peak
 * crosses full scale, then lowers the level just enough (instant attack, smooth release) so nothing clips.
 * Integer PCM can't exceed full scale and passes straight through.
 */
@UnstableApi
internal class FloatPeakGuard(private val enabled: () -> Boolean) : AudioProcessor {
    private var format = AudioProcessor.AudioFormat.NOT_SET
    private var output: ByteBuffer = AudioProcessor.EMPTY_BUFFER
    private var inputEnded = false
    private var gain = 1.0
    private var releaseCoefficient = 0.0

    @Volatile var isTransparent: Boolean = true
        private set

    override fun configure(inputAudioFormat: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat {
        format = inputAudioFormat
        val releaseSamples = RELEASE_MS * inputAudioFormat.sampleRate.coerceAtLeast(1) / 1_000.0
        releaseCoefficient = exp(-1.0 / releaseSamples.coerceAtLeast(1.0))
        return inputAudioFormat
    }

    override fun isActive(): Boolean = true

    override fun queueInput(inputBuffer: ByteBuffer) {
        // duplicate() resets the order to big-endian; the audio sink rejects anything but little-endian PCM.
        val passThrough = inputBuffer.duplicate().order(inputBuffer.order())
        inputBuffer.position(inputBuffer.limit())
        output = passThrough
        if (format.encoding != C.ENCODING_PCM_FLOAT || !enabled()) {
            gain = 1.0
            isTransparent = true
            return
        }
        limit(passThrough.duplicate().order(ByteOrder.nativeOrder()))
    }

    private fun limit(samples: ByteBuffer) {
        val channels = format.channelCount.coerceAtLeast(1)
        val frameBytes = channels * FLOAT_BYTES
        var position = samples.position()
        val end = samples.limit() - samples.remaining() % frameBytes
        while (position < end) {
            var peak = 0.0
            for (channel in 0 until channels) {
                peak = maxOf(peak, abs(samples.getFloat(position + channel * FLOAT_BYTES).toDouble()))
            }
            val required = if (peak > CEILING) CEILING / peak else 1.0
            gain = if (required < gain) required else minOf(1.0, gain + (1.0 - gain) * (1.0 - releaseCoefficient))
            if (gain > 1.0 - SNAP) gain = 1.0
            if (gain != 1.0) {
                for (channel in 0 until channels) {
                    val at = position + channel * FLOAT_BYTES
                    samples.putFloat(at, (samples.getFloat(at) * gain).toFloat().coerceIn(-1f, 1f))
                }
            }
            position += frameBytes
        }
        isTransparent = gain == 1.0
    }

    override fun queueEndOfStream() {
        inputEnded = true
    }

    override fun getOutput(): ByteBuffer {
        val current = output
        output = AudioProcessor.EMPTY_BUFFER
        return current
    }

    override fun isEnded(): Boolean = inputEnded && !output.hasRemaining()

    @Deprecated("Deprecated in Media3")
    override fun flush() {
        output = AudioProcessor.EMPTY_BUFFER
        inputEnded = false
        gain = 1.0
        isTransparent = true
    }

    override fun reset() {
        @Suppress("DEPRECATION")
        flush()
        format = AudioProcessor.AudioFormat.NOT_SET
    }

    private companion object {
        const val FLOAT_BYTES = 4
        const val CEILING = 1.0
        const val RELEASE_MS = 80.0
        const val SNAP = 1e-6
    }
}
