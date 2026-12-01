package com.tanos.inami.data.analysis

import android.net.Uri
import com.tanos.inami.common.Dispatcher
import com.tanos.inami.common.InamiDispatcher
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Measures everything Smart Shuffle needs from the audio of one song in a single decoder session: three tempo slices, the
 * brightest of three short slices, and sixteen one-second windows compared on one shared scale. Opening one codec for
 * twenty-two windows instead of twenty-two codecs is what makes a library pass finish in minutes rather than an hour.
 */
@Singleton
class AudioIndexProbe @Inject constructor(
    private val decoder: PcmDecoder,
    @Dispatcher(InamiDispatcher.Default) private val defaultDispatcher: CoroutineDispatcher,
) {
    data class Measurement(
        val bpm: Double,
        val confidence: Double,
        val impact: Double,
        val brightness: Double,
        val density: Double,
    )

    suspend fun measure(uri: Uri, durationMs: Long): Measurement? = withContext(defaultDispatcher) {
        if (durationMs < MIN_DURATION_MS) return@withContext null
        val tempoWindows = TEMPO_STARTS.map { fraction -> AudioIndexWindows.anchored(durationMs, fraction, TEMPO_SPAN_MS) }
        val brightnessWindows = TEMPO_STARTS.map { fraction ->
            AudioIndexWindows.anchored(durationMs, fraction, BRIGHTNESS_SPAN_MS)
        }
        val densityWindows = (0 until DENSITY_WINDOWS).map { window ->
            AudioIndexWindows.centered(durationMs, (window + 0.5) / DENSITY_WINDOWS, DENSITY_SPAN_MS)
        }
        val tempoSlices = tempoWindows.map { TempoSlice() }
        val brightnessSlices = brightnessWindows.map { BrightnessSlice() }
        val windows = densityWindows.map { ArrayList<Float>(128) }
        val ranges = (tempoWindows + brightnessWindows + densityWindows)
            .map { window -> PcmDecoder.Range(window.startMs * 1_000, (window.startMs + window.spanMs) * 1_000) }
        var sampleRate = 44_100
        var channels = 2
        val decoded = runCatching {
            decoder.decodeRanges(
                uri = uri,
                ranges = ranges,
                onFormat = { format ->
                    sampleRate = format.sampleRate
                    channels = format.channels.coerceAtLeast(1)
                },
                onSamples = { rangeIndex, samples, count ->
                    when {
                        rangeIndex < tempoWindows.size ->
                            tempoSlices[rangeIndex].accept(samples, count, channels)
                        rangeIndex < tempoWindows.size + brightnessWindows.size ->
                            brightnessSlices[rangeIndex - tempoWindows.size].accept(samples, count, channels)
                        else -> frameEnergies(samples, count, channels, windows[rangeIndex - tempoWindows.size - brightnessWindows.size])
                    }
                },
            )
        }
        if (decoded.isFailure) return@withContext null

        val analyses = tempoSlices.filter { it.isNotEmpty }.map { slice ->
            TempoAnalyzer.analyzeEnergies(slice.energies(), sampleRate)
        }
        if (analyses.size < 2 || brightnessSlices.count { it.hasSamples } < 2 || windows.count { it.isNotEmpty() } < DENSITY_WINDOWS / 2) {
            return@withContext null
        }
        val confident = analyses.maxByOrNull { result -> result.windows.sumOf { it.confidence.toDouble() } }
        val tempos = confident?.windows.orEmpty()
        Measurement(
            bpm = confident?.dominantBpm?.toDouble() ?: 0.0,
            confidence = if (tempos.isEmpty()) 0.0 else tempos.sumOf { it.confidence.toDouble() } / tempos.size,
            impact = analyses.sumOf { it.impact.toDouble() } / analyses.size,
            brightness = brightnessSlices.maxOfOrNull { it.ratio }?.toDouble() ?: 0.0,
            density = frameDensity(windows.flatMapTo(ArrayList(windows.sumOf { it.size })) { it }.toFloatArray()).toDouble(),
        )
    }

    /** Mono energy frames for tempo, one frame per [TempoAnalyzer.FRAME_SIZE] interleaved samples. */
    private class TempoSlice {
        private val frames = ArrayList<Float>(8_192)
        private var frameSize = TempoAnalyzer.FRAME_SIZE * 2
        private var sum = 0.0
        private var fill = 0

        val isNotEmpty: Boolean get() = frames.isNotEmpty()

        fun accept(samples: ShortArray, count: Int, channels: Int) {
            frameSize = TempoAnalyzer.FRAME_SIZE * channels
            for (index in 0 until count) {
                val value = samples[index] / PCM_FULL_SCALE
                sum += value * value
                if (++fill == frameSize) {
                    frames += (sum / frameSize).toFloat()
                    sum = 0.0
                    fill = 0
                }
            }
        }

        fun energies(): FloatArray = frames.toFloatArray()
    }

    /** Sample-to-sample change over total energy, on one channel: stereo width must not read as brightness. */
    private class BrightnessSlice {
        private var energy = 0.0
        private var delta = 0.0
        private var previous = 0.0
        private var samples = 0

        val ratio: Float
            get() = if (energy > 0.0) (delta / energy).toFloat() else 0f
        val hasSamples: Boolean
            get() = samples > 0

        fun accept(samples: ShortArray, count: Int, channels: Int) {
            this.samples += count
            var index = 0
            while (index < count) {
                val value = samples[index] / PCM_FULL_SCALE
                val difference = value - previous
                energy += value * value
                delta += difference * difference
                previous = value
                index += channels
            }
        }
    }

    private fun frameEnergies(samples: ShortArray, count: Int, channels: Int, into: MutableList<Float>) {
        val frame = TempoAnalyzer.FRAME_SIZE * channels
        var offset = 0
        while (offset + frame <= count) {
            var energy = 0.0
            for (index in offset until offset + frame) {
                val value = samples[index] / PCM_FULL_SCALE
                energy += value * value
            }
            into += (energy / frame).toFloat()
            offset += frame
        }
    }

    companion object {
        const val MIN_DURATION_MS = 2_000L
        const val TEMPO_SPAN_MS = 24_000L
        const val BRIGHTNESS_SPAN_MS = 6_000L
        const val DENSITY_SPAN_MS = 1_000L
        const val DENSITY_WINDOWS = 16
        const val PCM_FULL_SCALE = 32_768.0
        val TEMPO_STARTS = listOf(0.12, 0.45, 0.72)
    }
}
