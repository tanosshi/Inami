package com.tanos.inami.playback.analysis

import kotlin.math.abs
import kotlin.math.sin

data class WaveformData(
    val amplitudes: FloatArray,
    val loadedFraction: Float = 1f,
    val complete: Boolean = true,
)

/** The first [fraction] of the song. */
fun WaveformData.endingAt(fraction: Float): WaveformData = copy(
    amplitudes = amplitudes.copyOf((amplitudes.size * fraction).toInt().coerceIn(1, amplitudes.size)),
    loadedFraction = (loadedFraction / fraction).coerceAtMost(1f),
)

fun placeholderWaveform(buckets: Int = WAVEFORM_BUCKETS): FloatArray =
    FloatArray(buckets) { index ->
        0.25f + 0.5f * abs(sin(index * 0.37f))
    }
