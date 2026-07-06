package com.tanos.inami.playback.analysis

import android.net.Uri
import com.tanos.inami.common.Dispatcher
import com.tanos.inami.common.InamiDispatcher
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import javax.inject.Inject
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * Experiment-grade tempo estimation, pure Kotlin (no FFT):
 * decode → mono energy frames (~86 Hz envelope) → half-wave-rectified log-energy flux
 * onsets → autocorrelation over 60–200 BPM lags with harmonic reinforcement and a mild
 * 120 BPM prior → per-30-second windows (tempo can change mid-song) → confidence-weighted
 * dominant BPM with octave folding.
 */
class BpmAnalyzer @Inject constructor(
    private val decoder: PcmDecoder,
    @Dispatcher(InamiDispatcher.Default) private val defaultDispatcher: CoroutineDispatcher,
) {
    data class WindowBpm(
        val startMs: Long,
        val endMs: Long,
        val bpm: Float,
        val confidence: Float,
        /** Absolute song position of a beat inside this window — the metronome anchors here. */
        val beatPhaseMs: Long,
    )

    data class Result(
        val windows: List<WindowBpm>,
        val dominantBpm: Float,
        val sampleRate: Int,
        val analysisTimeMs: Long,
    )

    suspend fun analyze(
        uri: Uri,
        durationMs: Long,
        onProgress: (Float) -> Unit = {},
    ): Result = withContext(defaultDispatcher) {
        val startedAt = System.currentTimeMillis()
        val energies = ArrayList<Float>(INITIAL_FRAMES)
        var sampleRate = 44_100
        var interleavedFrame = FRAME_SIZE * 2
        var acc = 0.0
        var accCount = 0

        decoder.decode(
            uri = uri,
            onFormat = { format ->
                sampleRate = format.sampleRate
                interleavedFrame = FRAME_SIZE * format.channels
            },
            onSamples = { samples, count ->
                for (i in 0 until count) {
                    val value = samples[i] / 32768.0
                    acc += value * value
                    accCount++
                    if (accCount == interleavedFrame) {
                        energies.add((acc / accCount).toFloat())
                        acc = 0.0
                        accCount = 0
                    }
                }
                if (durationMs > 0) {
                    val analyzedMs = energies.size.toLong() * FRAME_SIZE * 1_000 / sampleRate
                    onProgress((analyzedMs.toFloat() / durationMs).coerceIn(0f, 1f))
                }
            },
        )

        val envRate = sampleRate.toFloat() / FRAME_SIZE
        val energyArray = energies.toFloatArray()
        val windowFrames = (envRate * WINDOW_SECONDS).toInt().coerceAtLeast(1)
        val minTailFrames = (envRate * MIN_TAIL_SECONDS).toInt()

        val windows = mutableListOf<WindowBpm>()
        var start = 0
        while (start < energyArray.size) {
            var end = (start + windowFrames).coerceAtMost(energyArray.size)
            // A short leftover tail merges into the previous window instead of standing alone.
            if (energyArray.size - end in 1 until minTailFrames) end = energyArray.size
            val slice = energyArray.copyOfRange(start, end)
            val onsets = onsetEnvelope(slice)
            val estimate = estimateTempo(onsets, envRate)
            if (estimate != null) {
                val startMs = frameToMs(start, envRate)
                windows += WindowBpm(
                    startMs = startMs,
                    endMs = frameToMs(end, envRate),
                    bpm = estimate.bpm,
                    confidence = estimate.confidence,
                    beatPhaseMs = startMs + frameToMs(estimate.phaseFrame, envRate),
                )
            }
            start = end
        }

        Result(
            windows = windows,
            dominantBpm = dominantBpm(windows),
            sampleRate = sampleRate,
            analysisTimeMs = System.currentTimeMillis() - startedAt,
        )
    }

    private fun frameToMs(frame: Int, envRate: Float): Long =
        (frame * 1_000f / envRate).toLong()

    companion object {
        const val FRAME_SIZE = 512
        const val WINDOW_SECONDS = 30
        const val MIN_TAIL_SECONDS = 10
        private const val INITIAL_FRAMES = 32_768
    }
}

data class TempoEstimate(val bpm: Float, val confidence: Float, val phaseFrame: Int)

/** Half-wave-rectified log-energy flux: rises in loudness become onset spikes. */
fun onsetEnvelope(energies: FloatArray): FloatArray {
    if (energies.size < 2) return FloatArray(0)
    val onsets = FloatArray(energies.size - 1)
    for (i in 1 until energies.size) {
        val flux = ln(energies[i] + EPSILON) - ln(energies[i - 1] + EPSILON)
        onsets[i - 1] = max(0.0, flux).toFloat()
    }
    // Mean-center and clamp so sustained loudness doesn't masquerade as beats.
    val mean = onsets.average().toFloat()
    for (i in onsets.indices) onsets[i] = max(0f, onsets[i] - mean)
    return onsets
}

/**
 * Autocorrelation tempo pick over 60–200 BPM with harmonic reinforcement
 * (`S(lag) = AC(lag) + 0.5·AC(2·lag)`), a mild log-Gaussian 120 BPM prior, and
 * parabolic peak interpolation. Returns null when the envelope carries no beat.
 */
fun estimateTempo(onsets: FloatArray, envRate: Float): TempoEstimate? {
    val minLag = (60f * envRate / MAX_BPM).roundToInt().coerceAtLeast(2)
    val maxLag = (60f * envRate / MIN_BPM).roundToInt().coerceAtMost(onsets.size / 2)
    if (maxLag <= minLag || onsets.all { it == 0f }) return null

    fun autocorrelation(lag: Int): Float {
        if (lag >= onsets.size) return 0f
        var sum = 0.0
        for (i in lag until onsets.size) sum += onsets[i] * onsets[i - lag]
        return (sum / (onsets.size - lag)).toFloat()
    }

    val scores = FloatArray(maxLag + 1)
    var bestLag = -1
    var scoreSum = 0.0
    for (lag in minLag..maxLag) {
        val base = autocorrelation(lag) + 0.5f * autocorrelation(2 * lag)
        val bpm = 60f * envRate / lag
        val prior = exp(-0.5 * squared(ln((bpm / 120f).toDouble()) / 0.9)).toFloat()
        scores[lag] = base * prior
        scoreSum += scores[lag]
        if (bestLag < 0 || scores[lag] > scores[bestLag]) bestLag = lag
    }
    if (bestLag < 0 || scores[bestLag] <= 0f) return null

    // Parabolic interpolation for sub-lag precision.
    val refinedLag = if (bestLag in (minLag + 1) until maxLag) {
        val left = scores[bestLag - 1]
        val center = scores[bestLag]
        val right = scores[bestLag + 1]
        val denom = left - 2f * center + right
        if (denom == 0f) bestLag.toFloat() else bestLag + 0.5f * (left - right) / denom
    } else {
        bestLag.toFloat()
    }
    val bpm = 60f * envRate / refinedLag

    val meanScore = (scoreSum / (maxLag - minLag + 1)).toFloat()
    val confidence = if (meanScore <= 0f) 0f else {
        ((scores[bestLag] / meanScore - 1f) / 4f).coerceIn(0f, 1f)
    }

    // Beat phase: the offset whose comb of period-spaced taps collects the most onset energy.
    val period = refinedLag.roundToInt().coerceAtLeast(1)
    var bestPhase = 0
    var bestPhaseScore = -1f
    for (phase in 0 until period) {
        var sum = 0f
        var i = phase
        while (i < onsets.size) {
            sum += onsets[i]
            i += period
        }
        if (sum > bestPhaseScore) {
            bestPhaseScore = sum
            bestPhase = phase
        }
    }
    return TempoEstimate(bpm = bpm, confidence = confidence, phaseFrame = bestPhase)
}

/** Folds a BPM into the canonical [75, 150) octave so half/double-tempo windows agree. */
fun foldBpm(bpm: Float): Float {
    var folded = bpm
    while (folded < 75f) folded *= 2f
    while (folded >= 150f) folded /= 2f
    return folded
}

/** Confidence-weighted median of the octave-folded window tempos. */
fun dominantBpm(windows: List<BpmAnalyzer.WindowBpm>): Float {
    if (windows.isEmpty()) return 0f
    val weighted = windows
        .map { foldBpm(it.bpm) to max(it.confidence, 0.01f) }
        .sortedBy { it.first }
    val half = weighted.sumOf { it.second.toDouble() } / 2.0
    var cumulative = 0.0
    for ((bpm, weight) in weighted) {
        cumulative += weight
        if (cumulative >= half) return bpm
    }
    return weighted.last().first
}

private fun squared(x: Double): Double = x * x

private const val EPSILON = 1e-9
private const val MIN_BPM = 60f
private const val MAX_BPM = 200f
