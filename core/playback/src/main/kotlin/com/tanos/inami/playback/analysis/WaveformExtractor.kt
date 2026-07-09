package com.tanos.inami.playback.analysis

import android.net.Uri
import javax.inject.Inject
import kotlin.math.abs
import kotlin.math.sqrt

data class WaveformData(
    val amplitudes: FloatArray,
    val loadedFraction: Float = 1f,
    val complete: Boolean = true,
)

/** Extracts a coarse per-song amplitude envelope for the waveform seekbar. */
class WaveformExtractor @Inject constructor(private val decoder: PcmDecoder) {

    suspend fun extract(
        uri: Uri,
        durationMs: Long,
        buckets: Int = WAVEFORM_BUCKETS,
        onProgress: (WaveformData) -> Unit = {},
    ): FloatArray {
        val accumulator = WaveformAccumulator(buckets)
        var totalSamples = 0L
        var lastProgressBucket = -1
        decoder.decode(
            uri = uri,
            onFormat = { format ->
                val effectiveDurationUs = format.durationUs.takeIf { it > 0 } ?: (durationMs * 1_000)
                totalSamples = effectiveDurationUs * format.sampleRate / 1_000_000L * format.channels
                accumulator.expectTotal(totalSamples)
            },
            onSamples = { samples, count ->
                accumulator.add(samples, count)
                val loadedBucket = (accumulator.loadedFraction * buckets).toInt()
                if (loadedBucket > lastProgressBucket) {
                    lastProgressBucket = loadedBucket
                    onProgress(
                        WaveformData(
                            amplitudes = accumulator.snapshot(),
                            loadedFraction = accumulator.loadedFraction,
                            complete = false,
                        ),
                    )
                }
            },
        )
        return accumulator.finish()
    }
}

/**
 * Streaming per-bucket RMS accumulator: constant memory regardless of song length.
 * Normalized against the 95th-percentile bucket so one transient can't flatten the rest.
 */
class WaveformAccumulator(private val buckets: Int) {
    private val sumSquares = DoubleArray(buckets)
    private val counts = LongArray(buckets)
    private var expectedTotal = 1L
    private var position = 0L

    val loadedFraction: Float
        get() = (position.toDouble() / expectedTotal.toDouble()).coerceIn(0.0, 1.0).toFloat()

    fun expectTotal(totalSamples: Long) {
        expectedTotal = totalSamples.coerceAtLeast(1L)
    }

    fun add(samples: ShortArray, count: Int) {
        for (i in 0 until count) {
            val bucket = (position * buckets / expectedTotal).toInt().coerceIn(0, buckets - 1)
            val value = samples[i] / 32768.0
            sumSquares[bucket] += value * value
            counts[bucket]++
            position++
        }
    }

    fun finish(): FloatArray {
        return snapshot()
    }

    fun snapshot(): FloatArray {
        val rms = FloatArray(buckets) { index ->
            if (counts[index] == 0L) 0f else sqrt(sumSquares[index] / counts[index]).toFloat()
        }
        return normalizeWaveform(rms)
    }
}

/** Scales the envelope so the 95th-percentile bucket hits 1.0; everything clamps to 0..1. */
fun normalizeWaveform(rms: FloatArray): FloatArray {
    if (rms.isEmpty()) return rms
    val sorted = rms.sorted()
    val reference = sorted[((sorted.size - 1) * 95) / 100].takeIf { it > 0f }
        ?: sorted.last().takeIf { it > 0f }
        ?: return FloatArray(rms.size)
    return FloatArray(rms.size) { index -> (rms[index] / reference).coerceIn(0f, 1f) }
}

/** Deterministic stand-in drawn while the real waveform computes (and for streams/previews). */
fun placeholderWaveform(buckets: Int = WAVEFORM_BUCKETS): FloatArray =
    FloatArray(buckets) { index ->
        0.25f + 0.5f * abs(kotlin.math.sin(index * 0.37f))
    }

const val WAVEFORM_BUCKETS = 96
