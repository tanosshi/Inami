package com.tanos.inami.playback.audio

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.AudioProcessor.AudioFormat
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.util.UnstableApi
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.log10
import kotlin.math.pow
import kotlin.math.sqrt

@UnstableApi
class VolumeNormalizationProcessor : BaseAudioProcessor() {

    @Volatile private var enabled = false
    @Volatile private var resetRequested = false

    private val quantizer = PcmSampleQuantizer()
    private var encoding = C.ENCODING_PCM_16BIT
    private var channelCount = 1
    private var samplesPerSecond = 1
    private var windowCapacity = 1
    private var windowSumSquares = 0.0
    private var windowSampleCount = 0
    private var measured = false
    private var targetFactor = 1f
    private var appliedFactor = 1f

    val isTransparent: Boolean get() = !enabled

    fun configure(enabled: Boolean) {
        this.enabled = enabled
        resetRequested = true
    }

    fun copyConfigurationFrom(source: VolumeNormalizationProcessor) {
        configure(source.enabled)
    }

    fun onNewSong() {
        resetRequested = true
    }

    private fun resetMeasurement() {
        windowSumSquares = 0.0
        windowSampleCount = 0
        measured = false
        targetFactor = 1f
        appliedFactor = 1f
    }

    override fun onConfigure(inputAudioFormat: AudioFormat): AudioFormat {
        if (inputAudioFormat.encoding !in DSP_PCM_ENCODINGS) {
            throw AudioProcessor.UnhandledAudioFormatException(inputAudioFormat)
        }
        encoding = inputAudioFormat.encoding
        channelCount = inputAudioFormat.channelCount
        quantizer.configure(channelCount)
        samplesPerSecond = (inputAudioFormat.sampleRate * inputAudioFormat.channelCount).coerceAtLeast(1)
        windowCapacity = (samplesPerSecond * WINDOW_SECONDS).toInt().coerceAtLeast(1)
        return inputAudioFormat
    }

    override fun onReset() {
        resetMeasurement()
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        val size = inputBuffer.remaining()
        if (size == 0) return
        if (resetRequested) {
            resetRequested = false
            resetMeasurement()
        }
        val out = replaceOutputBuffer(size).order(ByteOrder.LITTLE_ENDIAN)
        if (!enabled) {
            out.put(inputBuffer)
            out.flip()
            return
        }
        inputBuffer.order(ByteOrder.LITTLE_ENDIAN)
        val rampCoefficient = (1f / (NormalizationProfile.rampSeconds * samplesPerSecond))
            .coerceIn(MIN_RAMP, 1f)
        val sampleCount = size / pcmBytesPerSample(encoding)
        var channel = 0
        repeat(sampleCount) {
            val normalized = inputBuffer.readNormalizedSample(encoding)
            val sample = normalized * FULL_SCALE.toFloat()
            if (!measured) {
                windowSumSquares += (sample * sample).toDouble()
                windowSampleCount++
                if (windowSampleCount >= windowCapacity) {
                    val measuredDbFs = rmsDbFs(windowSumSquares, windowSampleCount)
                    targetFactor = normalizationGainFactor(targetGainDb(measuredDbFs))
                    measured = true
                }
            }
            appliedFactor += (targetFactor - appliedFactor) * rampCoefficient
            quantizer.write(out, normalized * appliedFactor, encoding, channel)
            if (++channel == channelCount) channel = 0
        }
        inputBuffer.position(inputBuffer.limit())
        out.flip()
    }

    private companion object {
        const val WINDOW_SECONDS = 0.4
        const val MIN_RAMP = 0.000001f
    }
}

internal object NormalizationProfile {
    const val ceilingDbFs = -10.0
    const val maxAttenuationDb = 8.0
    const val rampSeconds = 0.5f
}

internal fun rmsDbFs(sumSquares: Double, sampleCount: Int): Double {
    if (sampleCount <= 0) return SILENCE_DB
    val rms = sqrt(sumSquares / sampleCount)
    if (rms <= 0.0) return SILENCE_DB
    return (20.0 * log10(rms / FULL_SCALE)).coerceAtLeast(SILENCE_DB)
}

internal fun targetGainDb(measuredDbFs: Double): Double {
    if (measuredDbFs <= SILENCE_DB) return 0.0
    if (measuredDbFs <= NormalizationProfile.ceilingDbFs) return 0.0
    val overBy = measuredDbFs - NormalizationProfile.ceilingDbFs
    return (-overBy).coerceAtLeast(-NormalizationProfile.maxAttenuationDb)
}

internal fun normalizationGainFactor(db: Double): Float = 10.0.pow(db / 20.0).toFloat()

internal const val SILENCE_DB = -120.0
internal const val FULL_SCALE = 32768.0
