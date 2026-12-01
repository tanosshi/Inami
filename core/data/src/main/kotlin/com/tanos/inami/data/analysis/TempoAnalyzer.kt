package com.tanos.inami.data.analysis

import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.roundToInt

data class TempoEstimate(val bpm: Float, val confidence: Float, val phaseFrame: Int)

data class SharedTempoWindow(
    val startMs: Long,
    val endMs: Long,
    val bpm: Float,
    val confidence: Float,
    val beatPhaseMs: Long,
)

data class SharedTempoResult(
    val windows: List<SharedTempoWindow>,
    val dominantBpm: Float,
    val sampleRate: Int,
    val impact: Float = 0f,
    /** First order spectral tilt: how much of the energy sits in the top of the band (distortion, cymbals, air). */
    val brightness: Float = 0f,
)

object TempoAnalyzer {
    const val FRAME_SIZE = 512
    const val WINDOW_SECONDS = 30
    const val MIN_TAIL_SECONDS = 10

    fun analyzePcm16(
        samples: ShortArray,
        sampleRate: Int,
        channels: Int,
    ): SharedTempoResult {
        require(sampleRate > 0) { "Sample rate must be positive" }
        require(channels > 0) { "Channel count must be positive" }
        val interleavedFrame = FRAME_SIZE * channels
        val energies = ArrayList<Float>((samples.size / interleavedFrame).coerceAtLeast(1))
        var offset = 0
        while (offset + interleavedFrame <= samples.size) {
            var energy = 0.0
            for (index in offset until offset + interleavedFrame) {
                val value = samples[index] / 32768.0
                energy += value * value
            }
            energies += (energy / interleavedFrame).toFloat()
            offset += interleavedFrame
        }
        return analyzeEnergies(energies.toFloatArray(), sampleRate)
            .copy(brightness = highFrequencyRatio(samples))
    }

    fun analyzeEnergies(
        energies: FloatArray,
        sampleRate: Int,
        frameSize: Int = FRAME_SIZE,
    ): SharedTempoResult {
        require(sampleRate > 0) { "Sample rate must be positive" }
        require(frameSize > 0) { "Frame size must be positive" }
        val envelopeRate = sampleRate.toFloat() / frameSize
        val windowFrames = (envelopeRate * WINDOW_SECONDS).toInt().coerceAtLeast(1)
        val minimumTailFrames = (envelopeRate * MIN_TAIL_SECONDS).toInt()
        val windows = mutableListOf<SharedTempoWindow>()
        var start = 0
        while (start < energies.size) {
            var end = (start + windowFrames).coerceAtMost(energies.size)
            if (energies.size - end in 1 until minimumTailFrames) end = energies.size
            estimateTempo(onsetEnvelope(energies.copyOfRange(start, end)), envelopeRate)?.let { estimate ->
                val startMs = frameToMs(start, envelopeRate)
                windows += SharedTempoWindow(
                    startMs = startMs,
                    endMs = frameToMs(end, envelopeRate),
                    bpm = estimate.bpm,
                    confidence = estimate.confidence,
                    beatPhaseMs = startMs + frameToMs(estimate.phaseFrame, envelopeRate),
                )
            }
            start = end
        }
        return SharedTempoResult(
            windows = windows,
            dominantBpm = dominantSharedBpm(windows),
            sampleRate = sampleRate,
            impact = percussiveImpact(energies, envelopeRate),
        )
    }

    private fun frameToMs(frame: Int, envelopeRate: Float): Long =
        (frame * 1_000f / envelopeRate).toLong()
}

/**
 * How percussive a slice is: the rate of real hits, 0 for drifting ambient and 1 for a steady dance floor. Ambient
 * piano and speech have few sharp attacks while dance and rock hit almost every beat, which separates a loud mix from
 * a calm one even when the mastered level says otherwise. Measured from the envelope the tempo already uses.
 */
fun percussiveImpact(energies: FloatArray, envelopeRate: Float): Float {
    if (energies.size < 2 || envelopeRate <= 0f) return 0f
    var hits = 0
    for (index in 1 until energies.size) {
        val rise = ln(energies[index] + EPSILON) - ln(energies[index - 1] + EPSILON)
        if (rise > IMPACT_RISE_LOG) hits++
    }
    val seconds = (energies.size - 1) / envelopeRate
    if (seconds <= 0f) return 0f
    return (hits / seconds / IMPACT_HITS_PER_SECOND).coerceIn(0f, 1f)
}

private const val IMPACT_RISE_LOG = 1.38
private const val IMPACT_HITS_PER_SECOND = 8f

/**
 * How continuously a song fills the air: the share of frames within [DENSITY_SPAN_DB] of the song's own 90th
 * percentile. A compressed wall of guitars sits near its peak almost all the time; single piano notes and a voice
 * with reverb spend most of the song well below it. Measured against the song itself, so mastering level cancels.
 */
fun frameDensity(energies: FloatArray): Float {
    if (energies.isEmpty()) return 0f
    val decibels = FloatArray(energies.size) { 10f * log10(energies[it] + 1e-12f) }
    decibels.sort()
    val peak = decibels[(decibels.size * DENSITY_PERCENTILE).toInt().coerceAtMost(decibels.lastIndex)]
    // Digital silence floors at -120 dB, which would put every frame inside the window and call it a wall.
    if (peak <= SILENCE_CEILING_DB) return 0f
    val floor = peak - DENSITY_SPAN_DB
    var dense = 0
    for (value in decibels) if (value >= floor) dense++
    return dense.toFloat() / decibels.size
}

private const val DENSITY_SPAN_DB = 10f
private const val DENSITY_PERCENTILE = 0.9f
private const val SILENCE_CEILING_DB = -100f

/**
 * Brightness as the ratio of sample to sample change energy over total energy. Distorted guitars and cymbals climb
 * well above a piano or a pad, which is what separates a shoegaze wall from an ambient recording at a similar level.
 */
fun highFrequencyRatio(samples: ShortArray, step: Int = 1): Float {
    val stride = step.coerceAtLeast(1)
    if (samples.size <= stride) return 0f
    var energy = 0.0
    var delta = 0.0
    var previous = samples[0] / 32768.0
    var index = stride
    while (index < samples.size) {
        val value = samples[index] / 32768.0
        energy += value * value
        val difference = value - previous
        delta += difference * difference
        previous = value
        index += stride
    }
    if (energy <= 0.0) return 0f
    return (delta / energy).toFloat()
}

fun onsetEnvelope(energies: FloatArray): FloatArray {
    if (energies.size < 2) return FloatArray(0)
    val onsets = FloatArray(energies.size - 1)
    for (index in 1 until energies.size) {
        val flux = ln(energies[index] + EPSILON) - ln(energies[index - 1] + EPSILON)
        onsets[index - 1] = max(0.0, flux).toFloat()
    }
    val mean = onsets.average().toFloat()
    for (index in onsets.indices) onsets[index] = max(0f, onsets[index] - mean)
    return onsets
}

fun estimateTempo(onsets: FloatArray, envelopeRate: Float): TempoEstimate? {
    val minLag = (60f * envelopeRate / MAX_BPM).roundToInt().coerceAtLeast(2)
    val maxLag = (60f * envelopeRate / MIN_BPM).roundToInt().coerceAtMost(onsets.size / 2)
    if (maxLag <= minLag || onsets.all { it == 0f }) return null

    fun autocorrelation(lag: Int): Float {
        if (lag >= onsets.size) return 0f
        var sum = 0.0
        for (index in lag until onsets.size) sum += onsets[index] * onsets[index - lag]
        return (sum / (onsets.size - lag)).toFloat()
    }

    val scores = FloatArray(maxLag + 1)
    var bestLag = -1
    var scoreSum = 0.0
    for (lag in minLag..maxLag) {
        val base = autocorrelation(lag) + 0.5f * autocorrelation(2 * lag)
        val bpm = 60f * envelopeRate / lag
        val prior = exp(-0.5 * squared(ln((bpm / 120f).toDouble()) / 0.9)).toFloat()
        scores[lag] = base * prior
        scoreSum += scores[lag]
        if (bestLag < 0 || scores[lag] > scores[bestLag]) bestLag = lag
    }
    if (bestLag < 0 || scores[bestLag] <= 0f) return null

    val refinedLag = if (bestLag in (minLag + 1) until maxLag) {
        val left = scores[bestLag - 1]
        val center = scores[bestLag]
        val right = scores[bestLag + 1]
        val denominator = left - 2f * center + right
        if (denominator == 0f) bestLag.toFloat() else bestLag + 0.5f * (left - right) / denominator
    } else {
        bestLag.toFloat()
    }
    val meanScore = (scoreSum / (maxLag - minLag + 1)).toFloat()
    val confidence = if (meanScore <= 0f) 0f else {
        ((scores[bestLag] / meanScore - 1f) / 4f).coerceIn(0f, 1f)
    }
    val period = refinedLag.roundToInt().coerceAtLeast(1)
    var bestPhase = 0
    var bestPhaseScore = -1f
    for (phase in 0 until period) {
        var score = 0f
        var index = phase
        while (index < onsets.size) {
            score += onsets[index]
            index += period
        }
        if (score > bestPhaseScore) {
            bestPhaseScore = score
            bestPhase = phase
        }
    }
    return TempoEstimate(60f * envelopeRate / refinedLag, confidence, bestPhase)
}

fun foldBpm(bpm: Float): Float {
    var folded = bpm
    while (folded < 75f) folded *= 2f
    while (folded >= 150f) folded /= 2f
    return folded
}

private fun dominantSharedBpm(windows: List<SharedTempoWindow>): Float =
    weightedMedianBpm(windows.map { foldBpm(it.bpm) to it.confidence })

/** Confidence-weighted median on a BPM list. Empty input yields 0. */
internal fun weightedMedianBpm(values: List<Pair<Float, Float>>): Float {
    if (values.isEmpty()) return 0f
    val weighted = values.map { it.first to it.second.coerceAtLeast(0.01f) }.sortedBy { it.first }
    val halfway = weighted.sumOf { it.second.toDouble() } / 2.0
    var cumulative = 0.0
    for ((bpm, weight) in weighted) {
        cumulative += weight
        if (cumulative >= halfway) return bpm
    }
    return weighted.last().first
}

private fun squared(value: Double): Double = value * value

private const val EPSILON = 1e-9
private const val MIN_BPM = 60f
private const val MAX_BPM = 200f
