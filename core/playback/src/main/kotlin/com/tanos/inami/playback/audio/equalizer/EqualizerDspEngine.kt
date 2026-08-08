package com.tanos.inami.playback.audio.equalizer

import com.tanos.inami.model.EqualizerChannelTarget
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.pow
import kotlin.math.sqrt

data class EqualizerMeterSnapshot(
    val inputPeak: Float = 0f,
    val outputPeak: Float = 0f,
    val limiterGainReductionDb: Float = 0f,
    val clipCount: Long = 0,
)

class EqualizerDspEngine(
    private val maxChannels: Int = 8,
    private val maxSections: Int = EqualizerRuntimeCompiler.MAX_RUNTIME_SECTIONS,
) {
    private var sampleRate = 48_000
    private var channelCount = 2
    private var activeBank = FilterBank(EqualizerRuntimeSnapshot.BYPASSED, maxChannels, maxSections)
    private var previousBank: FilterBank? = null
    private var transitionFramesRemaining = 0
    private var transitionFramesTotal = 1
    private var activeRevision = Long.MIN_VALUE
    private var limiter = SamplePeakLimiter()
    private var inputPeak = 0f
    private var outputPeak = 0f
    private var clipCount = 0L
    private val activeFrame = DoubleArray(maxChannels)
    private val previousFrame = DoubleArray(maxChannels)

    val isTransitioning: Boolean get() = transitionFramesRemaining > 0

    fun configure(sampleRate: Int, channelCount: Int) {
        require(sampleRate > 0)
        require(channelCount in 1..maxChannels)
        this.sampleRate = sampleRate
        this.channelCount = channelCount
        flush()
    }

    fun submit(snapshot: EqualizerRuntimeSnapshot) {
        if (snapshot.revision == activeRevision) return
        val next = FilterBank(snapshot, maxChannels, maxSections)
        val firstConfiguration = activeRevision == Long.MIN_VALUE
        previousBank = if (firstConfiguration) null else activeBank
        activeBank = next
        activeRevision = snapshot.revision
        transitionFramesTotal = (sampleRate * TRANSITION_MS / 1_000).coerceAtLeast(1)
        transitionFramesRemaining = if (firstConfiguration) 0 else transitionFramesTotal
        limiter.configure(snapshot.limiterThresholdDb, snapshot.limiterReleaseMs, sampleRate)
    }

    fun processInterleaved(samples: FloatArray, frameCount: Int) {
        val safeFrames = frameCount.coerceAtMost(samples.size / channelCount)
        for (frame in 0 until safeFrames) {
            val offset = frame * channelCount
            for (channel in 0 until channelCount) {
                val value = samples[offset + channel].toDouble()
                inputPeak = maxOf(inputPeak, abs(value).toFloat())
                activeFrame[channel] = value
                previousFrame[channel] = value
            }
            activeBank.process(activeFrame, channelCount)
            val old = previousBank
            if (old != null && transitionFramesRemaining > 0) {
                old.process(previousFrame, channelCount)
                val newWeight = 1.0 - transitionFramesRemaining.toDouble() / transitionFramesTotal
                for (channel in 0 until channelCount) {
                    activeFrame[channel] = previousFrame[channel] * (1.0 - newWeight) +
                        activeFrame[channel] * newWeight
                }
                transitionFramesRemaining--
                if (transitionFramesRemaining == 0) previousBank = null
            }
            if (activeBank.snapshot.enabled && activeBank.snapshot.limiterEnabled) {
                limiter.process(activeFrame, channelCount)
            }
            for (channel in 0 until channelCount) {
                val value = activeFrame[channel]
                if (abs(value) > 1.0) clipCount++
                val finite = value.takeIf(Double::isFinite) ?: 0.0
                outputPeak = maxOf(outputPeak, abs(finite).toFloat())
                samples[offset + channel] = finite.toFloat()
            }
        }
    }

    fun meterSnapshot(resetPeaks: Boolean = true): EqualizerMeterSnapshot {
        val snapshot = EqualizerMeterSnapshot(
            inputPeak = inputPeak,
            outputPeak = outputPeak,
            limiterGainReductionDb = limiter.gainReductionDb.toFloat(),
            clipCount = clipCount,
        )
        if (resetPeaks) {
            inputPeak = 0f
            outputPeak = 0f
        }
        return snapshot
    }

    fun flush() {
        activeBank.reset()
        previousBank = null
        transitionFramesRemaining = 0
        limiter.reset()
        inputPeak = 0f
        outputPeak = 0f
        clipCount = 0L
    }

    fun reset() {
        activeRevision = Long.MIN_VALUE
        activeBank = FilterBank(EqualizerRuntimeSnapshot.BYPASSED, maxChannels, maxSections)
        flush()
    }

    private class FilterBank(
        val snapshot: EqualizerRuntimeSnapshot,
        maxChannels: Int,
        maxSections: Int,
    ) {
        private val sections = snapshot.sections.take(maxSections)
        private val states = Array(sections.size) { Array(maxChannels) { BiquadState() } }
        private val preamp = 10.0.pow(snapshot.effectivePreampDb / 20.0)
        private val sideGain = 10.0.pow(snapshot.sideGainDb / 20.0)

        fun process(frame: DoubleArray, channelCount: Int) {
            if (!snapshot.enabled) return
            for (channel in 0 until channelCount) frame[channel] *= preamp
            sections.forEachIndexed { sectionIndex, section ->
                when (section.target) {
                    EqualizerChannelTarget.ALL -> for (channel in 0 until channelCount) {
                        frame[channel] = states[sectionIndex][channel]
                            .process(frame[channel], section.coefficients)
                    }
                    EqualizerChannelTarget.LEFT -> if (channelCount >= 1) {
                        frame[0] = states[sectionIndex][0].process(frame[0], section.coefficients)
                    }
                    EqualizerChannelTarget.RIGHT -> if (channelCount >= 2) {
                        frame[1] = states[sectionIndex][1].process(frame[1], section.coefficients)
                    }
                    EqualizerChannelTarget.MID -> if (channelCount == 2) {
                        val mid = (frame[0] + frame[1]) * INVERSE_SQRT_TWO
                        val side = (frame[0] - frame[1]) * INVERSE_SQRT_TWO
                        val processed = states[sectionIndex][0].process(mid, section.coefficients)
                        frame[0] = (processed + side) * INVERSE_SQRT_TWO
                        frame[1] = (processed - side) * INVERSE_SQRT_TWO
                    }
                    EqualizerChannelTarget.SIDE -> if (channelCount == 2) {
                        val mid = (frame[0] + frame[1]) * INVERSE_SQRT_TWO
                        val side = (frame[0] - frame[1]) * INVERSE_SQRT_TWO
                        val processed = states[sectionIndex][1].process(side, section.coefficients)
                        frame[0] = (mid + processed) * INVERSE_SQRT_TWO
                        frame[1] = (mid - processed) * INVERSE_SQRT_TWO
                    }
                }
            }
            if (channelCount == 2 && sideGain != 1.0) {
                val mid = (frame[0] + frame[1]) * INVERSE_SQRT_TWO
                val side = (frame[0] - frame[1]) * INVERSE_SQRT_TWO * sideGain
                frame[0] = (mid + side) * INVERSE_SQRT_TWO
                frame[1] = (mid - side) * INVERSE_SQRT_TWO
            }
        }

        fun reset() = states.forEach { channels -> channels.forEach(BiquadState::reset) }
    }

    private class SamplePeakLimiter {
        private var threshold = 10.0.pow(-0.5 / 20.0)
        private var releaseCoefficient = 0.999
        private var appliedGain = 1.0
        val gainReductionDb: Double
            get() = -20.0 * kotlin.math.log10(appliedGain.coerceAtLeast(1e-12))

        fun configure(thresholdDb: Double, releaseMs: Double, sampleRate: Int) {
            threshold = 10.0.pow(thresholdDb.coerceIn(-24.0, 0.0) / 20.0)
            val releaseSamples = releaseMs.coerceIn(10.0, 2_000.0) * sampleRate / 1_000.0
            releaseCoefficient = exp(-1.0 / releaseSamples.coerceAtLeast(1.0))
        }

        fun process(frame: DoubleArray, channelCount: Int) {
            var peak = 0.0
            for (channel in 0 until channelCount) peak = maxOf(peak, abs(frame[channel]))
            val requiredGain = if (peak > threshold) threshold / peak else 1.0
            appliedGain = if (requiredGain < appliedGain) {
                requiredGain
            } else {
                minOf(requiredGain, releaseCoefficient * appliedGain + (1.0 - releaseCoefficient))
            }
            for (channel in 0 until channelCount) {
                frame[channel] = (frame[channel] * appliedGain).coerceIn(-threshold, threshold)
            }
        }

        fun reset() {
            appliedGain = 1.0
        }
    }

    private companion object {
        const val TRANSITION_MS = 15
        const val INVERSE_SQRT_TWO = 0.7071067811865476
    }
}
