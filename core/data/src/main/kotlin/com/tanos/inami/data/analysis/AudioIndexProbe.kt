package com.tanos.inami.data.analysis

import android.net.Uri
import com.tanos.inami.common.Dispatcher
import com.tanos.inami.common.InamiDispatcher
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Measures everything Smart Shuffle needs from the audio of one song in a single decoder session: three 24 s slices
 * that carry both tempo and brightness, and sixteen one-second windows compared on one shared scale. Opening one codec
 * for nineteen windows instead of nineteen codecs is what makes a library pass finish in minutes rather than an hour.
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
        val densityWindows = (0 until DENSITY_WINDOWS).map { window ->
            AudioIndexWindows.centered(durationMs, (window + 0.5) / DENSITY_WINDOWS, DENSITY_SPAN_MS)
        }
        val slices = tempoWindows.map { TempoSlice() }
        val density = FloatSink(DENSITY_FRAMES)
        val densitySeen = BooleanArray(DENSITY_WINDOWS)
        val ranges = (tempoWindows + densityWindows)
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
                    if (rangeIndex < tempoWindows.size) {
                        slices[rangeIndex].accept(samples, count, channels)
                    } else {
                        val window = rangeIndex - tempoWindows.size
                        val before = density.size
                        frameEnergies(samples, count, channels, density)
                        if (density.size > before) densitySeen[window] = true
                    }
                },
            )
        }
        if (decoded.isFailure) return@withContext null

        val analyses = slices.filter { it.isNotEmpty }.map { slice ->
            TempoAnalyzer.analyzeEnergies(slice.energies(), sampleRate)
        }
        val sliceTempos = analyses.mapNotNull { result ->
            result.windows.maxByOrNull { it.confidence }?.let { window -> SliceTempo(window.bpm, window.confidence) }
        }
        if (analyses.isEmpty() || densitySeen.count { it } < DENSITY_WINDOWS / 2) {
            return@withContext null
        }
        val tempo = consensusTempo(sliceTempos)
        val brightness = slices.filter { it.isNotEmpty }.map { it.brightness }.sorted()
        Measurement(
            bpm = tempo.bpm.toDouble(),
            confidence = tempo.confidence.toDouble(),
            impact = analyses.sumOf { it.impact.toDouble() } / analyses.size,
            brightness = if (brightness.isEmpty()) 0.0 else brightness[brightness.size / 2].toDouble(),
            density = frameDensity(density.toArray()).toDouble(),
        )
    }

    /** Mono energy frames for tempo and one-channel sample change for brightness, in one decoded-slice pass. */
    private class TempoSlice {
        private val frames = FloatSink(TEMPO_FRAMES)
        private var frameSize = TempoAnalyzer.FRAME_SIZE * 2
        private var sum = 0.0
        private var fill = 0
        private var channelEnergy = 0.0
        private var deltaEnergy = 0.0
        private var previous = 0.0

        val isNotEmpty: Boolean get() = frames.size > 0

        /** Sample-to-sample change over total energy, on one channel: stereo width must not read as brightness. */
        val brightness: Float
            get() = if (channelEnergy > 0.0) (deltaEnergy / channelEnergy).toFloat() else 0f

        fun accept(samples: ShortArray, count: Int, channels: Int) {
            frameSize = TempoAnalyzer.FRAME_SIZE * channels
            if (channels == 2) {
                var index = 0
                while (index < count) {
                    val left = samples[index] * PCM_INV
                    sum += left * left
                    addBrightness(left)
                    if (++fill == frameSize) appendFrame()
                    index++
                    if (index < count) {
                        val right = samples[index] * PCM_INV
                        sum += right * right
                        if (++fill == frameSize) appendFrame()
                        index++
                    }
                }
            } else {
                var channel = 0
                for (index in 0 until count) {
                    val value = samples[index] * PCM_INV
                    sum += value * value
                    if (channel == 0) addBrightness(value)
                    if (++channel == channels) channel = 0
                    if (++fill == frameSize) appendFrame()
                }
            }
        }

        private fun appendFrame() {
            frames.add((sum / frameSize).toFloat())
            sum = 0.0
            fill = 0
        }

        private fun addBrightness(value: Double) {
            val difference = value - previous
            channelEnergy += value * value
            deltaEnergy += difference * difference
            previous = value
        }

        fun energies(): FloatArray = frames.toArray()
    }

    private fun frameEnergies(samples: ShortArray, count: Int, channels: Int, into: FloatSink) {
        val frame = TempoAnalyzer.FRAME_SIZE * channels
        var offset = 0
        while (offset + frame <= count) {
            var energy = 0.0
            for (index in offset until offset + frame) {
                val value = samples[index] * PCM_INV
                energy += value * value
            }
            into.add((energy / frame).toFloat())
            offset += frame
        }
    }

    /** Primitive growable array: the index keeps thousands of frame values per song off the collector. */
    private class FloatSink(initialCapacity: Int) {
        private var values = FloatArray(initialCapacity)
        var size = 0
            private set

        fun add(value: Float) {
            if (size == values.size) values = values.copyOf(size * 2)
            values[size++] = value
        }

        fun toArray(): FloatArray = values.copyOf(size)
    }

    companion object {
        const val MIN_DURATION_MS = 2_000L
        const val TEMPO_SPAN_MS = 24_000L
        const val DENSITY_SPAN_MS = 1_000L
        const val DENSITY_WINDOWS = 16
        const val PCM_FULL_SCALE = 32_768.0
        val TEMPO_STARTS = listOf(0.12, 0.45, 0.72)
        private const val PCM_INV = 1.0 / PCM_FULL_SCALE
        private const val TEMPO_FRAMES = 4_096
        private const val DENSITY_FRAMES = 2_048
    }
}
