package com.tanos.inami.data.analysis

import kotlin.math.ln
import kotlin.math.log10

object TempoAnalyzer {
    const val FRAME_SIZE = 512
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

fun frameDensity(energies: FloatArray): Float {
    if (energies.isEmpty()) return 0f
    val decibels = FloatArray(energies.size) { 10f * log10(energies[it] + 1e-12f) }
    decibels.sort()
    val peak = decibels[(decibels.size * DENSITY_PERCENTILE).toInt().coerceAtMost(decibels.lastIndex)]
    if (peak <= SILENCE_CEILING_DB) return 0f
    val floor = peak - DENSITY_SPAN_DB
    var dense = 0
    for (value in decibels) if (value >= floor) dense++
    return dense.toFloat() / decibels.size
}

private const val DENSITY_SPAN_DB = 10f
private const val DENSITY_PERCENTILE = 0.9f
private const val SILENCE_CEILING_DB = -100f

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

private const val EPSILON = 1e-9
