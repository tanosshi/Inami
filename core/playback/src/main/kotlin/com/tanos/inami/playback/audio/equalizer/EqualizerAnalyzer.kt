package com.tanos.inami.playback.audio.equalizer

import com.tanos.inami.common.ApplicationScope
import com.tanos.inami.model.SpectrumPosition
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference
import java.util.concurrent.locks.ReentrantLock
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

data class EqualizerSpectrumSnapshot(
    val sampleRate: Int = 48_000,
    val frequenciesHz: List<Float> = emptyList(),
    val levelsDb: List<Float> = emptyList(),
)

data class EqualizerAnalyzerMeters(
    val inputPeak: Float = 0f,
    val outputPeak: Float = 0f,
    val limiterGainReductionDb: Float = 0f,
    val clipCount: Long = 0,
    val preRmsDb: Float = -90f,
    val postRmsDb: Float = -90f,
    val comparisonGainDb: Float = 0f,
)

@Singleton
class EqualizerAnalyzer @Inject constructor(
    @ApplicationScope scope: CoroutineScope,
) {
    private val enabled = AtomicBoolean(false)
    private val auditionActive = AtomicBoolean(false)
    private val volumeMatchEnabled = AtomicBoolean(false)
    private val position = AtomicReference(SpectrumPosition.POST_EQ)
    private val lock = ReentrantLock()
    private val ring = FloatArray(RING_SIZE)
    private var writeIndex = 0
    private var storedSamples = 0
    @Volatile
    private var sampleRate = 48_000
    private var smoothedPrePower = 0.0
    private var smoothedPostPower = 0.0
    @Volatile
    private var comparisonGain = 1.0
    private val latestMeters = AtomicReference(EqualizerAnalyzerMeters())
    private val _spectrum = MutableStateFlow(EqualizerSpectrumSnapshot())
    private val _meters = MutableStateFlow(EqualizerAnalyzerMeters())

    val spectrum: StateFlow<EqualizerSpectrumSnapshot> = _spectrum.asStateFlow()
    val meters: StateFlow<EqualizerAnalyzerMeters> = _meters.asStateFlow()
    val shouldCapture: Boolean get() = enabled.get() || (auditionActive.get() && volumeMatchEnabled.get())

    init {
        scope.launch(Dispatchers.Default) {
            val real = DoubleArray(FFT_SIZE)
            val imaginary = DoubleArray(FFT_SIZE)
            val smoothed = FloatArray(DISPLAY_BUCKETS) { MIN_DB }
            while (isActive) {
                delay(FRAME_INTERVAL_MS)
                _meters.value = latestMeters.get()
                if (enabled.get()) analyze(real, imaginary, smoothed)
            }
        }
    }

    fun configure(enabled: Boolean, position: SpectrumPosition) {
        this.enabled.set(enabled)
        this.position.set(position)
        if (!enabled) _spectrum.value = EqualizerSpectrumSnapshot(sampleRate = sampleRate)
    }

    fun setAudition(active: Boolean, volumeMatch: Boolean) {
        auditionActive.set(active)
        volumeMatchEnabled.set(volumeMatch)
        if (!active || !volumeMatch) comparisonGain = 1.0
    }

    fun capture(
        input: FloatArray,
        output: FloatArray,
        frameCount: Int,
        channelCount: Int,
        sampleRate: Int,
        equalized: Boolean,
        meters: EqualizerMeterSnapshot,
    ): Float {
        if (!shouldCapture || frameCount <= 0 || channelCount <= 0) return 1f
        this.sampleRate = sampleRate
        var prePower = 0.0
        var postPower = 0.0
        var sampleCounter = 0
        val captureSpectrum = enabled.get()
        val source = if (position.get() == SpectrumPosition.PRE_EQ) input else output
        val locked = if (captureSpectrum) lock.tryLock() else false
        try {
            for (frame in 0 until frameCount) {
                var mono = 0.0
                val frameOffset = frame * channelCount
                for (channel in 0 until channelCount) {
                    val index = frameOffset + channel
                    val before = input[index].toDouble()
                    val after = output[index].toDouble()
                    prePower += before * before
                    postPower += after * after
                    mono += source[index]
                    sampleCounter++
                }
                if (locked) {
                    ring[writeIndex] = (mono / channelCount).toFloat()
                    writeIndex = (writeIndex + 1) % ring.size
                    storedSamples = min(storedSamples + 1, ring.size)
                }
            }
        } finally {
            if (locked) lock.unlock()
        }
        val count = sampleCounter.coerceAtLeast(1)
        val bufferAlpha = exp(-frameCount.toDouble() / (sampleRate.coerceAtLeast(1) * RMS_WINDOW_SECONDS))
        smoothedPrePower = bufferAlpha * smoothedPrePower + (1.0 - bufferAlpha) * (prePower / count)
        smoothedPostPower = bufferAlpha * smoothedPostPower + (1.0 - bufferAlpha) * (postPower / count)
        val preDb = powerToDb(smoothedPrePower)
        val postDb = powerToDb(smoothedPostPower)
        val targetGainDb = if (
            equalized && auditionActive.get() && volumeMatchEnabled.get() && preDb > SILENCE_GATE_DB
        ) {
            (preDb - postDb).coerceIn(-MAX_MATCH_DB, MAX_MATCH_DB)
        } else {
            0.0
        }
        val targetGain = 10.0.pow(targetGainDb / 20.0)
        val gainAlpha = exp(-frameCount.toDouble() / (sampleRate.coerceAtLeast(1) * GAIN_SMOOTH_SECONDS))
        comparisonGain = gainAlpha * comparisonGain + (1.0 - gainAlpha) * targetGain
        latestMeters.set(
            EqualizerAnalyzerMeters(
                inputPeak = meters.inputPeak,
                outputPeak = meters.outputPeak,
                limiterGainReductionDb = meters.limiterGainReductionDb,
                clipCount = meters.clipCount,
                preRmsDb = preDb.toFloat(),
                postRmsDb = postDb.toFloat(),
                comparisonGainDb = (20.0 * log10(comparisonGain.coerceAtLeast(1e-9))).toFloat(),
            ),
        )
        return if (equalized && auditionActive.get() && volumeMatchEnabled.get()) comparisonGain.toFloat() else 1f
    }

    fun flush() {
        if (lock.tryLock()) {
            try {
                writeIndex = 0
                storedSamples = 0
                ring.fill(0f)
            } finally {
                lock.unlock()
            }
        }
        smoothedPrePower = 0.0
        smoothedPostPower = 0.0
        comparisonGain = 1.0
        latestMeters.set(EqualizerAnalyzerMeters())
    }

    private fun analyze(real: DoubleArray, imaginary: DoubleArray, smoothed: FloatArray) {
        if (!lock.tryLock()) return
        try {
            if (storedSamples < FFT_SIZE) return
            val start = (writeIndex - FFT_SIZE + ring.size) % ring.size
            for (index in 0 until FFT_SIZE) {
                val sample = ring[(start + index) % ring.size]
                real[index] = sample * (0.5 - 0.5 * cos(2.0 * PI * index / (FFT_SIZE - 1)))
                imaginary[index] = 0.0
            }
        } finally {
            lock.unlock()
        }
        Radix2Fft.transform(real, imaginary)
        val nyquist = sampleRate / 2.0
        val maxFrequency = min(20_000.0, nyquist)
        val frequencies = ArrayList<Float>(DISPLAY_BUCKETS)
        val levels = ArrayList<Float>(DISPLAY_BUCKETS)
        repeat(DISPLAY_BUCKETS) { bucket ->
            val fraction = bucket.toDouble() / (DISPLAY_BUCKETS - 1)
            val frequency = MIN_FREQUENCY_HZ * (maxFrequency / MIN_FREQUENCY_HZ).pow(fraction)
            val bin = ((frequency / sampleRate) * FFT_SIZE).toInt().coerceIn(1, FFT_SIZE / 2 - 1)
            val magnitude = sqrt(real[bin] * real[bin] + imaginary[bin] * imaginary[bin]) / (FFT_SIZE / 2.0)
            val db = (20.0 * log10(max(magnitude, 1e-9))).coerceIn(MIN_DB.toDouble(), 0.0).toFloat()
            val smoothing = if (db > smoothed[bucket]) ATTACK else RELEASE
            smoothed[bucket] += (db - smoothed[bucket]) * smoothing
            frequencies += frequency.toFloat()
            levels += smoothed[bucket]
        }
        _spectrum.value = EqualizerSpectrumSnapshot(sampleRate, frequencies, levels)
    }

    private fun powerToDb(power: Double): Double = 10.0 * log10(power.coerceAtLeast(1e-12))

    private companion object {
        const val FFT_SIZE = 2_048
        const val RING_SIZE = 8_192
        const val DISPLAY_BUCKETS = 64
        const val FRAME_INTERVAL_MS = 33L
        const val MIN_DB = -90f
        const val MIN_FREQUENCY_HZ = 20.0
        const val ATTACK = 0.65f
        const val RELEASE = 0.12f
        const val RMS_WINDOW_SECONDS = 1.0
        const val GAIN_SMOOTH_SECONDS = 0.2
        const val SILENCE_GATE_DB = -55.0
        const val MAX_MATCH_DB = 12.0
    }
}

internal object Radix2Fft {
    fun transform(real: DoubleArray, imaginary: DoubleArray) {
        require(real.size == imaginary.size && real.size > 1 && real.size.countOneBits() == 1)
        val size = real.size
        var target = 0
        for (source in 1 until size) {
            var bit = size shr 1
            while (target and bit != 0) {
                target = target xor bit
                bit = bit shr 1
            }
            target = target xor bit
            if (source < target) {
                val realSwap = real[source]
                real[source] = real[target]
                real[target] = realSwap
                val imaginarySwap = imaginary[source]
                imaginary[source] = imaginary[target]
                imaginary[target] = imaginarySwap
            }
        }
        var length = 2
        while (length <= size) {
            val angle = -2.0 * PI / length
            val stepReal = cos(angle)
            val stepImaginary = sin(angle)
            var offset = 0
            while (offset < size) {
                var twiddleReal = 1.0
                var twiddleImaginary = 0.0
                for (index in 0 until length / 2) {
                    val even = offset + index
                    val odd = even + length / 2
                    val oddReal = real[odd] * twiddleReal - imaginary[odd] * twiddleImaginary
                    val oddImaginary = real[odd] * twiddleImaginary + imaginary[odd] * twiddleReal
                    real[odd] = real[even] - oddReal
                    imaginary[odd] = imaginary[even] - oddImaginary
                    real[even] += oddReal
                    imaginary[even] += oddImaginary
                    val nextReal = twiddleReal * stepReal - twiddleImaginary * stepImaginary
                    twiddleImaginary = twiddleReal * stepImaginary + twiddleImaginary * stepReal
                    twiddleReal = nextReal
                }
                offset += length
            }
            length = length shl 1
        }
    }
}
