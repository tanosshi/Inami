package com.tanos.inami.data.analysis

import android.net.Uri
import com.tanos.inami.common.Dispatcher
import com.tanos.inami.common.InamiDispatcher
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import javax.inject.Inject
import kotlin.math.max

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
        val impact: Float = 0f,
        val brightness: Float = 0f,
    )

    /**
     * Density from a sparse probe: one second taken every few percent of the song, with every window compared in the
     * same absolute decibels. It reproduces the whole-file figure on real tracks (Slowdive 0.94 against 0.93, Taswell
     * 0.63 against 0.66) for a fifteenth of the decoding, which is what made the whole-file pass crawl.
     */
    suspend fun densityProbe(uri: Uri, durationMs: Long): Float = withContext(defaultDispatcher) {
        val spanMs = DENSITY_WINDOW_MS.coerceAtMost(durationMs.coerceAtLeast(DENSITY_WINDOW_MS))
        val lastStart = (durationMs - spanMs).coerceAtLeast(0L)
        val energies = ArrayList<Float>(DENSITY_WINDOWS * 96)
        var interleavedFrame = FRAME_SIZE * 2
        for (index in 0 until DENSITY_WINDOWS) {
            val fraction = (index + 0.5) / DENSITY_WINDOWS
            val startMs = ((durationMs * fraction).toLong() - spanMs / 2).coerceIn(0L, lastStart)
            decoder.decode(
                uri = uri,
                startUs = startMs * 1_000,
                endUs = (startMs + spanMs) * 1_000,
                onFormat = { format -> interleavedFrame = FRAME_SIZE * format.channels.coerceAtLeast(1) },
                onSamples = { samples, count ->
                    var offset = 0
                    while (offset + interleavedFrame <= count) {
                        var energy = 0.0
                        for (position in offset until offset + interleavedFrame) {
                            val value = samples[position] / 32768.0
                            energy += value * value
                        }
                        energies += (energy / interleavedFrame).toFloat()
                        offset += interleavedFrame
                    }
                },
            )
        }
        frameDensity(energies.toFloatArray())
    }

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
        var channels = 2
        var channelEnergy = 0.0
        var deltaEnergy = 0.0
        var previousSample = 0.0

        decoder.decode(
            uri = uri,
            startUs = startMs.coerceAtLeast(0L) * 1_000,
            endUs = if (spanMs == Long.MAX_VALUE) Long.MAX_VALUE else (startMs.coerceAtLeast(0L) + spanMs) * 1_000,
            onFormat = { format ->
                sampleRate = format.sampleRate
                channels = format.channels.coerceAtLeast(1)
                interleavedFrame = FRAME_SIZE * channels
            },
            onSamples = { samples, count ->
                // Brightness rides along with the energy pass, on one channel so stereo width cannot pass for
                // brightness: a wide live hall would otherwise read brighter than a distorted guitar.
                var monoIndex = 0
                while (monoIndex < count) {
                    val value = samples[monoIndex] / 32768.0
                    val difference = value - previousSample
                    channelEnergy += value * value
                    deltaEnergy += difference * difference
                    previousSample = value
                    monoIndex += channels
                }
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

        val brightness = if (channelEnergy > 0.0) (deltaEnergy / channelEnergy).toFloat() else 0f
        val analysis = TempoAnalyzer.analyzeEnergies(energies.toFloatArray(), sampleRate, FRAME_SIZE)
            .copy(brightness = brightness)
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
            impact = analysis.impact,
            brightness = analysis.brightness,
        )
    }

    companion object {
        const val FRAME_SIZE = 512
        const val WINDOW_SECONDS = 30
        const val MIN_TAIL_SECONDS = 10
        private const val INITIAL_FRAMES = 32_768
        private const val DENSITY_WINDOWS = 16
        private const val DENSITY_WINDOW_MS = 1_000L
    }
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

