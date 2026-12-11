package com.tanos.inami.playback.audio

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.AudioProcessor.AudioFormat
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.util.UnstableApi
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.log10
import kotlin.math.pow
import kotlin.math.sqrt

internal interface StreamBoundaryListener {
    fun onStreamBoundary()
}

/**
 * Brings every song to one loudness. A song the audio index has measured gets its gain from that measurement, set
 * before its first sample; at a gapless boundary the next song's gain takes over on the exact sample the sink hands
 * over, not when the player later reports the transition. Songs without a measurement fall back to listening: a
 * quick read of the opening, refined over the first seconds, and only ever turned down.
 *
 * Seeking keeps the song's gain: a seek is the same song, and measuring again from wherever it landed made the level
 * jump. Boosting a quiet song runs through a peak limiter, so lifting it never clips.
 */
@UnstableApi
/** [log] receives one line per gain decision; the audio thread calls it at most a few times per song. */
class VolumeNormalizationProcessor(
    private val log: (String) -> Unit = {},
) : BaseAudioProcessor(), StreamBoundaryListener {

    private class Plan(val currentId: String?, val currentDbfs: Double?, val nextId: String?, val nextDbfs: Double?)

    @Volatile private var enabled = false
    @Volatile private var plan = Plan(null, null, null, null)
    @Volatile private var planChanged = false

    private val quantizer = PcmSampleQuantizer()
    private var encoding = C.ENCODING_PCM_16BIT
    private var channelCount = 1
    private var sampleRate = 1
    private var frame = FloatArray(1)

    private var activeId: String? = null
    private var activeKnown = false
    private var targetFactor = 1f
    private var appliedFactor = 1f
    private var rampCoefficient = 1f
    private var framesSinceStart = 0L

    private var liveSumSquares = 0.0
    private var liveSamples = 0
    private var liveBlockSum = 0.0
    private var liveBlockSamples = 0
    private var liveGatedSum = 0.0
    private var liveGatedBlocks = 0
    private var liveStage = LiveStage.QUICK

    private var limiterGain = 1f
    private var limiterRelease = 1f

    private enum class LiveStage { QUICK, REFINING, SETTLED }

    val isTransparent: Boolean get() = !enabled

    fun configure(enabled: Boolean) {
        this.enabled = enabled
    }

    fun copyConfigurationFrom(source: VolumeNormalizationProcessor) {
        configure(source.enabled)
    }

    fun plan(currentId: String?, currentLoudnessDbfs: Double?, nextId: String?, nextLoudnessDbfs: Double?) {
        plan = Plan(currentId, currentLoudnessDbfs, nextId, nextLoudnessDbfs)
        planChanged = true
    }

    override fun onStreamBoundary() {
        if (framesSinceStart == 0L) return
        val upcoming = plan
        activate(upcoming.nextId, upcoming.nextDbfs, immediate = true)
    }

    override fun onConfigure(inputAudioFormat: AudioFormat): AudioFormat {
        if (inputAudioFormat.encoding !in DSP_PCM_ENCODINGS) {
            throw AudioProcessor.UnhandledAudioFormatException(inputAudioFormat)
        }
        encoding = inputAudioFormat.encoding
        channelCount = inputAudioFormat.channelCount.coerceAtLeast(1)
        sampleRate = inputAudioFormat.sampleRate.coerceAtLeast(1)
        frame = FloatArray(channelCount)
        quantizer.configure(channelCount)
        limiterRelease = (1.0 - exp(-1.0 / (LIMITER_RELEASE_SECONDS * sampleRate))).toFloat()
        return inputAudioFormat
    }

    override fun onFlush() {
        limiterGain = 1f
        appliedFactor = targetFactor
        framesSinceStart = 0L
    }

    override fun onReset() {
        activeId = null
        activeKnown = false
        targetFactor = 1f
        appliedFactor = 1f
        limiterGain = 1f
        planChanged = true
        resetLive()
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        val size = inputBuffer.remaining()
        if (size == 0) return
        if (planChanged) {
            planChanged = false
            val current = plan
            val early = framesSinceStart < HARD_SWITCH_SECONDS * sampleRate
            when {
                current.currentId != activeId -> activate(current.currentId, current.currentDbfs, immediate = early)
                !activeKnown && current.currentDbfs != null -> activate(
                    current.currentId,
                    current.currentDbfs,
                    immediate = early,
                    rampSeconds = if (framesSinceStart < SOON_AFTER_START_SECONDS * sampleRate) SOON_RAMP_SECONDS else LATE_RAMP_SECONDS,
                )
            }
        }
        val out = replaceOutputBuffer(size).order(ByteOrder.LITTLE_ENDIAN)
        if (!enabled) {
            out.put(inputBuffer)
            out.flip()
            return
        }
        inputBuffer.order(ByteOrder.LITTLE_ENDIAN)
        val frames = size / (pcmBytesPerSample(encoding) * channelCount)
        repeat(frames) {
            var power = 0f
            for (channel in 0 until channelCount) {
                val sample = inputBuffer.readNormalizedSample(encoding)
                frame[channel] = sample
                power += sample * sample
            }
            if (!activeKnown && liveStage != LiveStage.SETTLED) listen(power)
            appliedFactor += (targetFactor - appliedFactor) * rampCoefficient
            var factor = appliedFactor
            if (factor > 1f || limiterGain < 1f) factor = limit(factor)
            for (channel in 0 until channelCount) quantizer.write(out, frame[channel] * factor, encoding, channel)
            framesSinceStart++
        }
        inputBuffer.position(inputBuffer.limit())
        out.flip()
    }

    private fun activate(id: String?, loudnessDbfs: Double?, immediate: Boolean, rampSeconds: Float = LATE_RAMP_SECONDS) {
        activeId = id
        framesSinceStart = 0L
        resetLive()
        if (loudnessDbfs != null && loudnessDbfs > SILENCE_DB) {
            activeKnown = true
            targetFactor = normalizationGainFactor(measuredGainDb(loudnessDbfs))
            liveStage = LiveStage.SETTLED
        } else {
            activeKnown = false
            targetFactor = 1f
        }
        rampCoefficient = rampFor(if (immediate) 0f else rampSeconds)
        if (immediate) appliedFactor = targetFactor
        if (enabled) log("song $id: ${if (activeKnown) "measured ${"%.1f".format(loudnessDbfs)} dBFS, gain ${gainDbOf(targetFactor)} dB" else "unmeasured, listening"}${if (immediate) "" else ", ramped"}")
    }

    private fun gainDbOf(factor: Float) = "%.1f".format(20.0 * log10(factor.toDouble()))

    private fun listen(framePower: Float) {
        liveSumSquares += framePower
        liveSamples += channelCount
        liveBlockSum += framePower
        liveBlockSamples += channelCount
        if (liveBlockSamples >= LIVE_BLOCK_SECONDS * sampleRate * channelCount) {
            val blockPower = liveBlockSum / liveBlockSamples
            if (blockPower > LIVE_GATE_POWER) {
                liveGatedSum += blockPower
                liveGatedBlocks++
            }
            liveBlockSum = 0.0
            liveBlockSamples = 0
        }
        when (liveStage) {
            LiveStage.QUICK -> if (liveSamples >= QUICK_SECONDS * sampleRate * channelCount) {
                targetFactor = normalizationGainFactor(listenedGainDb(rmsDbFs(liveSumSquares * FULL_SCALE * FULL_SCALE, liveSamples)))
                rampCoefficient = rampFor(QUICK_RAMP_SECONDS)
                liveStage = LiveStage.REFINING
            }
            LiveStage.REFINING -> if (liveSamples >= REFINE_SECONDS * sampleRate * channelCount) {
                if (liveGatedBlocks > 0) {
                    val gatedDbfs = 10.0 * log10(liveGatedSum / liveGatedBlocks)
                    targetFactor = normalizationGainFactor(listenedGainDb(gatedDbfs))
                    rampCoefficient = rampFor(REFINE_RAMP_SECONDS)
                    log("song $activeId: listened ${"%.1f".format(gatedDbfs)} dBFS, gain ${gainDbOf(targetFactor)} dB")
                }
                liveStage = LiveStage.SETTLED
            }
            LiveStage.SETTLED -> Unit
        }
    }

    private fun limit(factor: Float): Float {
        var peak = 0f
        for (channel in 0 until channelCount) peak = maxOf(peak, abs(frame[channel]))
        val wanted = if (peak * factor > LIMITER_CEILING) LIMITER_CEILING / (peak * factor) else 1f
        limiterGain = if (wanted < limiterGain) wanted else limiterGain + (1f - limiterGain) * limiterRelease
        return factor * limiterGain
    }

    private fun resetLive() {
        liveSumSquares = 0.0
        liveSamples = 0
        liveBlockSum = 0.0
        liveBlockSamples = 0
        liveGatedSum = 0.0
        liveGatedBlocks = 0
        liveStage = LiveStage.QUICK
    }

    private fun rampFor(seconds: Float): Float =
        if (seconds <= 0f) 1f else (1f / (seconds * sampleRate)).coerceIn(MIN_RAMP, 1f)

    private companion object {
        const val QUICK_SECONDS = 0.4f
        const val REFINE_SECONDS = 6f
        const val LIVE_BLOCK_SECONDS = 0.4f
        const val LIVE_GATE_POWER = 1e-5
        const val QUICK_RAMP_SECONDS = 0.5f
        const val REFINE_RAMP_SECONDS = 2f
        const val LATE_RAMP_SECONDS = 1f
        const val SOON_AFTER_START_SECONDS = 2f
        const val SOON_RAMP_SECONDS = 0.25f
        const val HARD_SWITCH_SECONDS = 0.3f
        const val LIMITER_CEILING = 0.944f
        const val LIMITER_RELEASE_SECONDS = 0.15
        const val MIN_RAMP = 0.000001f
    }
}

internal object NormalizationProfile {
    const val targetDbFs = -14.0
    const val maxAttenuationDb = 12.0
    const val maxBoostDb = 6.0
    const val listenedCeilingDbFs = -11.0
    const val listenedMaxAttenuationDb = 8.0
}

internal fun rmsDbFs(sumSquares: Double, sampleCount: Int): Double {
    if (sampleCount <= 0) return SILENCE_DB
    val rms = sqrt(sumSquares / sampleCount)
    if (rms <= 0.0) return SILENCE_DB
    return (20.0 * log10(rms / FULL_SCALE)).coerceAtLeast(SILENCE_DB)
}

internal fun measuredGainDb(loudnessDbfs: Double): Double {
    if (loudnessDbfs <= SILENCE_DB) return 0.0
    return (NormalizationProfile.targetDbFs - loudnessDbfs)
        .coerceIn(-NormalizationProfile.maxAttenuationDb, NormalizationProfile.maxBoostDb)
}

internal fun listenedGainDb(measuredDbFs: Double): Double {
    if (measuredDbFs <= SILENCE_DB || measuredDbFs <= NormalizationProfile.listenedCeilingDbFs) return 0.0
    val overBy = measuredDbFs - NormalizationProfile.listenedCeilingDbFs
    return (-overBy).coerceAtLeast(-NormalizationProfile.listenedMaxAttenuationDb)
}

internal fun normalizationGainFactor(db: Double): Float = 10.0.pow(db / 20.0).toFloat()

internal const val SILENCE_DB = -120.0
internal const val FULL_SCALE = 32768.0
