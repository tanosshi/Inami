package com.tanos.inami.playback.audio

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.AudioProcessor.AudioFormat
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.util.UnstableApi
import com.tanos.inami.model.ReverbSpace
import com.tanos.inami.model.SoundShape
import java.nio.ByteBuffer
import java.nio.ByteOrder
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.pow

/** The shape both players use right now; neutral while bit-perfect output is on. */
@Singleton
class SoundShapeRuntime @Inject constructor() {
    @Volatile
    var shape: SoundShape = SoundShape()
}

/**
 * Bass boost, reverb, mono and balance. Every amount glides to its new value, so a moving slider never clicks, and a
 * limiter holds what the bass and the reverb add below full scale.
 */
@UnstableApi
internal class SoundShapeProcessor(private val shape: () -> SoundShape) : BaseAudioProcessor() {
    private val quantizer = PcmSampleQuantizer()
    private var encoding = C.ENCODING_INVALID
    private var channelCount = 0
    private var frame = FloatArray(0)
    private var bassStates = FloatArray(0)
    private var reverb: Reverb? = null

    private var glide = 0f
    private var bassCoefficient = 0f
    private var limiterRelease = 0f
    private var limiterGain = 1f

    private var bass = 0f
    private var wet = 0f
    private var mono = 0f
    private var left = 1f
    private var right = 1f

    /** True once every amount has come to rest at zero effect, which is later than the moment the shape turns neutral. */
    @Volatile
    private var atRest = true

    /** True while the processor leaves samples bit-for-bit untouched. */
    val isTransparent: Boolean get() = shape().isNeutral && atRest

    override fun onConfigure(inputAudioFormat: AudioFormat): AudioFormat {
        if (inputAudioFormat.encoding !in DSP_PCM_ENCODINGS) {
            throw AudioProcessor.UnhandledAudioFormatException(inputAudioFormat)
        }
        encoding = inputAudioFormat.encoding
        channelCount = inputAudioFormat.channelCount
        quantizer.configure(channelCount)
        frame = FloatArray(channelCount)
        bassStates = FloatArray(channelCount)
        glide = 1f - perSample(GLIDE_SECONDS, inputAudioFormat.sampleRate)
        limiterRelease = 1f - perSample(LIMITER_RELEASE_SECONDS, inputAudioFormat.sampleRate)
        bassCoefficient = 1f - exp(-2.0 * PI * BASS_CORNER_HZ / inputAudioFormat.sampleRate).toFloat()
        if (reverb?.sampleRate != inputAudioFormat.sampleRate) reverb = null
        return inputAudioFormat
    }

    override fun onFlush() {
        bassStates.fill(0f)
        reverb?.clear()
        limiterGain = 1f
        // Nothing plays yet, so there is nothing to glide from.
        jumpTo(shape())
    }

    override fun onReset() {
        reverb = null
        jumpTo(SoundShape())
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        val size = inputBuffer.remaining()
        if (size == 0) return
        val out = replaceOutputBuffer(size).order(ByteOrder.LITTLE_ENDIAN)
        val target = shape()
        if (target.isNeutral && atRest) {
            out.put(inputBuffer)
            out.flip()
            return
        }
        inputBuffer.order(ByteOrder.LITTLE_ENDIAN)
        shapeFrames(inputBuffer, out, size / (pcmBytesPerSample(encoding) * channelCount), target)
        inputBuffer.position(inputBuffer.limit())
        out.flip()
    }

    private fun shapeFrames(input: ByteBuffer, out: ByteBuffer, frames: Int, target: SoundShape) {
        val stereo = channelCount == 2
        val bassTarget = bassGain(target)
        val wetTarget = wetGain(target)
        val monoTarget = if (target.mono && stereo) 1f else 0f
        val leftTarget = if (stereo) leftGain(target) else 1f
        val rightTarget = if (stereo) rightGain(target) else 1f
        val room = if (channelCount <= 2 && (wetTarget > 0f || wet > 0f)) {
            (reverb ?: Reverb(configuredRate()).also { reverb = it }).also { if (target.reverb != ReverbSpace.OFF) it.space = target.reverb }
        } else {
            null
        }

        repeat(frames) {
            bass += (bassTarget - bass) * glide
            wet += (wetTarget - wet) * glide
            mono += (monoTarget - mono) * glide
            left += (leftTarget - left) * glide
            right += (rightTarget - right) * glide

            for (channel in 0 until channelCount) {
                val sample = input.readNormalizedSample(encoding)
                bassStates[channel] += (sample - bassStates[channel]) * bassCoefficient
                frame[channel] = sample + bassStates[channel] * bass
            }
            if (room != null) {
                room.process(frame[0], if (stereo) frame[1] else frame[0])
                if (stereo) {
                    frame[0] += room.left * wet
                    frame[1] += room.right * wet
                } else {
                    frame[0] += (room.left + room.right) * 0.5f * wet
                }
            }
            if (stereo) {
                val middle = (frame[0] + frame[1]) * 0.5f
                frame[0] = (frame[0] + (middle - frame[0]) * mono) * left
                frame[1] = (frame[1] + (middle - frame[1]) * mono) * right
            }

            var peak = 0f
            for (channel in 0 until channelCount) peak = max(peak, abs(frame[channel]))
            limiterGain += (1f - limiterGain) * limiterRelease
            if (peak * limiterGain > LIMITER_CEILING) limiterGain = LIMITER_CEILING / peak
            for (channel in 0 until channelCount) quantizer.write(out, frame[channel] * limiterGain, encoding, channel)
        }

        val arrived = near(bass, bassTarget) && near(wet, wetTarget) && near(mono, monoTarget) &&
            near(left, leftTarget) && near(right, rightTarget) && limiterGain > 1f - SETTLED
        if (arrived) jumpTo(target) else atRest = false
        if (wet == 0f && room != null) reverb = null
    }

    private fun jumpTo(target: SoundShape) {
        bass = bassGain(target)
        wet = wetGain(target)
        mono = if (target.mono) 1f else 0f
        left = leftGain(target)
        right = rightGain(target)
        atRest = target.isNeutral
    }

    private fun configuredRate() = inputAudioFormat.sampleRate

    private fun near(value: Float, target: Float) = abs(value - target) < SETTLED

    private companion object {
        const val GLIDE_SECONDS = 0.03
        const val LIMITER_RELEASE_SECONDS = 0.2
        const val LIMITER_CEILING = 0.99f
        const val BASS_CORNER_HZ = 80.0
        const val MAX_BASS_DB = 12.0
        const val SETTLED = 0.0005f

        fun perSample(seconds: Double, sampleRate: Int) = exp(-1.0 / (seconds * sampleRate)).toFloat()

        /** What the low end gets on top of itself: a first-order shelf, so nothing rings. */
        fun bassGain(shape: SoundShape) = (10.0.pow(shape.bassPercent / 100.0 * MAX_BASS_DB / 20.0) - 1.0).toFloat()

        fun wetGain(shape: SoundShape) = if (shape.reverb == ReverbSpace.OFF) 0f else shape.reverbPercent / 100f

        fun leftGain(shape: SoundShape) = if (shape.balance > 0) 1f - shape.balance / 100f else 1f

        fun rightGain(shape: SoundShape) = if (shape.balance < 0) 1f + shape.balance / 100f else 1f
    }
}

/** Schroeder reverb with the public-domain Freeverb tunings: eight damped combs into four all-passes per side. */
private class Reverb(val sampleRate: Int) {
    var space: ReverbSpace = ReverbSpace.ROOM
        set(value) {
            field = value
            feedback = when (value) {
                ReverbSpace.OFF, ReverbSpace.ROOM -> 0.74f
                ReverbSpace.HALL -> 0.86f
                ReverbSpace.CATHEDRAL -> 0.94f
            }
            damping = when (value) {
                ReverbSpace.OFF, ReverbSpace.ROOM -> 0.45f
                ReverbSpace.HALL -> 0.3f
                ReverbSpace.CATHEDRAL -> 0.2f
            }
        }
    private var feedback = 0.74f
    private var damping = 0.45f

    private val leftSide = Side(0)
    private val rightSide = Side(STEREO_SPREAD)

    var left = 0f
        private set
    var right = 0f
        private set

    fun process(leftIn: Float, rightIn: Float) {
        val input = (leftIn + rightIn) * INPUT_GAIN
        left = leftSide.process(input)
        right = rightSide.process(input)
    }

    fun clear() {
        leftSide.clear()
        rightSide.clear()
    }

    private inner class Side(spread: Int) {
        private val combs = Array(COMBS.size) { FloatArray(scaled(COMBS[it] + spread)) }
        private val combAt = IntArray(COMBS.size)
        private val combLow = FloatArray(COMBS.size)
        private val passes = Array(PASSES.size) { FloatArray(scaled(PASSES[it] + spread)) }
        private val passAt = IntArray(PASSES.size)

        fun process(input: Float): Float {
            var sum = 0f
            for (index in combs.indices) {
                val line = combs[index]
                val at = combAt[index]
                val delayed = line[at]
                sum += delayed
                combLow[index] = delayed * (1f - damping) + combLow[index] * damping + ANTI_DENORMAL
                line[at] = input + combLow[index] * feedback
                combAt[index] = if (at + 1 == line.size) 0 else at + 1
            }
            for (index in passes.indices) {
                val line = passes[index]
                val at = passAt[index]
                val delayed = line[at]
                line[at] = sum + delayed * 0.5f
                sum = delayed - sum
                passAt[index] = if (at + 1 == line.size) 0 else at + 1
            }
            return sum
        }

        fun clear() {
            combs.forEach { it.fill(0f) }
            passes.forEach { it.fill(0f) }
            combLow.fill(0f)
        }
    }

    private fun scaled(samples: Int) = (samples.toLong() * sampleRate / TUNED_FOR_HZ).toInt().coerceAtLeast(1)

    private companion object {
        const val TUNED_FOR_HZ = 44_100
        const val STEREO_SPREAD = 23
        const val INPUT_GAIN = 0.045f
        const val ANTI_DENORMAL = 1e-20f
        val COMBS = intArrayOf(1116, 1188, 1277, 1356, 1422, 1491, 1557, 1617)
        val PASSES = intArrayOf(556, 441, 341, 225)
    }
}
