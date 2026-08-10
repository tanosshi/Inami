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
    val frequenciesHz: FloatArray = FloatArray(0),
    val levelsDb: FloatArray = FloatArray(0),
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
    private val visible = AtomicBoolean(false)
    private val lowPowerMode = AtomicBoolean(false)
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
    private val latestMeters = MutableAnalyzerMeters()
    private val _spectrum = MutableStateFlow(EqualizerSpectrumSnapshot())
    private val _meters = MutableStateFlow(EqualizerAnalyzerMeters())

    val spectrum: StateFlow<EqualizerSpectrumSnapshot> = _spectrum.asStateFlow()
    val meters: StateFlow<EqualizerAnalyzerMeters> = _meters.asStateFlow()
    val shouldCapture: Boolean
        get() = (enabled.get() && visible.get()) || (auditionActive.get() && volumeMatchEnabled.get())

    init {
        scope.launch(Dispatchers.Default) {
            val normalWorkspace = AnalyzerWorkspace(NORMAL_FFT_SIZE, NORMAL_DISPLAY_BUCKETS)
            val lowPowerWorkspace = AnalyzerWorkspace(LOW_POWER_FFT_SIZE, LOW_POWER_DISPLAY_BUCKETS)
            while (isActive) {
                val lowPower = lowPowerMode.get()
                delay(if (lowPower) LOW_POWER_FRAME_INTERVAL_MS else NORMAL_FRAME_INTERVAL_MS)
                if (!shouldCapture) continue
                _meters.value = latestMeters.snapshot()
                if (enabled.get() && visible.get()) {
                    analyze(if (lowPower) lowPowerWorkspace else normalWorkspace)
                }
            }
        }
    }

    fun configure(enabled: Boolean, position: SpectrumPosition) {
        this.enabled.set(enabled)
        this.position.set(position)
        if (!enabled) _spectrum.value = EqualizerSpectrumSnapshot(sampleRate = sampleRate)
    }

    fun setVisible(visible: Boolean) {
        this.visible.set(visible)
        if (!visible) {
            _spectrum.value = EqualizerSpectrumSnapshot(sampleRate = sampleRate)
            _meters.value = EqualizerAnalyzerMeters()
        }
    }

    fun setLowPowerMode(enabled: Boolean) {
        lowPowerMode.set(enabled)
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
        latestMeters.update(
            inputPeak = meters.inputPeak,
            outputPeak = meters.outputPeak,
            limiterGainReductionDb = meters.limiterGainReductionDb,
            clipCount = meters.clipCount,
            preRmsDb = preDb.toFloat(),
            postRmsDb = postDb.toFloat(),
            comparisonGainDb = (20.0 * log10(comparisonGain.coerceAtLeast(1e-9))).toFloat(),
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
        latestMeters.reset()
    }

    private fun analyze(workspace: AnalyzerWorkspace) {
        val fftSize = workspace.fftSize
        if (!lock.tryLock()) return
        try {
            if (storedSamples < fftSize) return
            val start = (writeIndex - fftSize + ring.size) % ring.size
            var index = 0
            while (index < fftSize) {
                workspace.real[index] = ring[(start + index) % ring.size] * workspace.window[index]
                workspace.imaginary[index] = 0.0
                index++
            }
        } finally {
            lock.unlock()
        }
        Radix2Fft.transform(workspace.real, workspace.imaginary)
        val currentSampleRate = sampleRate
        workspace.updateFrequencies(currentSampleRate)
        var bucket = 0
        while (bucket < workspace.bucketCount) {
            val frequency = workspace.frequencies[bucket]
            val bin = ((frequency / currentSampleRate) * fftSize).toInt().coerceIn(1, fftSize / 2 - 1)
            val magnitude = sqrt(
                workspace.real[bin] * workspace.real[bin] +
                    workspace.imaginary[bin] * workspace.imaginary[bin],
            ) / (fftSize / 2.0)
            val db = (20.0 * log10(max(magnitude, 1e-9))).coerceIn(MIN_DB.toDouble(), 0.0).toFloat()
            val smoothing = if (db > workspace.smoothed[bucket]) ATTACK else RELEASE
            workspace.smoothed[bucket] += (db - workspace.smoothed[bucket]) * smoothing
            bucket++
        }
        _spectrum.value = EqualizerSpectrumSnapshot(
            sampleRate = currentSampleRate,
            frequenciesHz = workspace.frequencies,
            levelsDb = workspace.smoothed.copyOf(),
        )
    }

    private class AnalyzerWorkspace(
        val fftSize: Int,
        val bucketCount: Int,
    ) {
        val real = DoubleArray(fftSize)
        val imaginary = DoubleArray(fftSize)
        val window = DoubleArray(fftSize) { index ->
            0.5 - 0.5 * cos(2.0 * PI * index / (fftSize - 1))
        }
        val smoothed = FloatArray(bucketCount) { MIN_DB }
        var frequencies = FloatArray(bucketCount)
            private set
        private var frequencySampleRate = 0

        fun updateFrequencies(sampleRate: Int) {
            if (frequencySampleRate == sampleRate) return
            val maxFrequency = min(20_000.0, sampleRate / 2.0)
            frequencies = FloatArray(bucketCount) { bucket ->
                val fraction = bucket.toDouble() / (bucketCount - 1)
                (MIN_FREQUENCY_HZ * (maxFrequency / MIN_FREQUENCY_HZ).pow(fraction)).toFloat()
            }
            frequencySampleRate = sampleRate
        }
    }

    private class MutableAnalyzerMeters {
        @Volatile private var inputPeak = 0f
        @Volatile private var outputPeak = 0f
        @Volatile private var limiterGainReductionDb = 0f
        @Volatile private var clipCount = 0L
        @Volatile private var preRmsDb = MIN_DB
        @Volatile private var postRmsDb = MIN_DB
        @Volatile private var comparisonGainDb = 0f

        fun update(
            inputPeak: Float,
            outputPeak: Float,
            limiterGainReductionDb: Float,
            clipCount: Long,
            preRmsDb: Float,
            postRmsDb: Float,
            comparisonGainDb: Float,
        ) {
            this.inputPeak = inputPeak
            this.outputPeak = outputPeak
            this.limiterGainReductionDb = limiterGainReductionDb
            this.clipCount = clipCount
            this.preRmsDb = preRmsDb
            this.postRmsDb = postRmsDb
            this.comparisonGainDb = comparisonGainDb
        }

        fun snapshot() = EqualizerAnalyzerMeters(
            inputPeak = inputPeak,
            outputPeak = outputPeak,
            limiterGainReductionDb = limiterGainReductionDb,
            clipCount = clipCount,
            preRmsDb = preRmsDb,
            postRmsDb = postRmsDb,
            comparisonGainDb = comparisonGainDb,
        )

        fun reset() {
            update(0f, 0f, 0f, 0L, MIN_DB, MIN_DB, 0f)
        }
    }

    private fun powerToDb(power: Double): Double = 10.0 * log10(power.coerceAtLeast(1e-12))

    private companion object {
        const val NORMAL_FFT_SIZE = 2_048
        const val LOW_POWER_FFT_SIZE = 1_024
        const val RING_SIZE = 8_192
        const val NORMAL_DISPLAY_BUCKETS = 64
        const val LOW_POWER_DISPLAY_BUCKETS = 48
        const val NORMAL_FRAME_INTERVAL_MS = 33L
        const val LOW_POWER_FRAME_INTERVAL_MS = 66L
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
