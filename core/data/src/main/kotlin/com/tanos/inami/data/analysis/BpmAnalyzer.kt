package com.tanos.inami.data.analysis

import android.net.Uri
import com.tanos.inami.common.Dispatcher
import com.tanos.inami.common.InamiDispatcher
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import javax.inject.Inject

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
        startMs: Long = 0L,
        spanMs: Long = Long.MAX_VALUE,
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
            startUs = startMs.coerceAtLeast(0L) * 1_000,
            endUs = if (spanMs == Long.MAX_VALUE) Long.MAX_VALUE else (startMs.coerceAtLeast(0L) + spanMs) * 1_000,
            onFormat = { format ->
                sampleRate = format.sampleRate
                interleavedFrame = FRAME_SIZE * format.channels.coerceAtLeast(1)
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

        val analysis = TempoAnalyzer.analyzeEnergies(energies.toFloatArray(), sampleRate, FRAME_SIZE)
        val windows = analysis.windows.map { window ->
            WindowBpm(
                startMs = window.startMs,
                endMs = window.endMs,
                bpm = window.bpm,
                confidence = window.confidence,
                beatPhaseMs = window.beatPhaseMs,
            )
        }

        Result(
            windows = windows,
            dominantBpm = analysis.dominantBpm,
            sampleRate = sampleRate,
            analysisTimeMs = System.currentTimeMillis() - startedAt,
        )
    }

    companion object {
        const val FRAME_SIZE = 512
        private const val INITIAL_FRAMES = 32_768
    }
}

/** Confidence-weighted median of the octave-folded window tempos. */
fun dominantBpm(windows: List<BpmAnalyzer.WindowBpm>): Float =
    weightedMedianBpm(windows.map { foldBpm(it.bpm) to it.confidence })

