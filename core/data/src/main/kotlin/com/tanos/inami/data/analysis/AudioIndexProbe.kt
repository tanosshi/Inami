package com.tanos.inami.data.analysis

import android.net.Uri
import android.os.Process
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.withContext
import kotlin.math.abs
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Measures everything Smart Shuffle needs from the audio of one song in a single decoder session: three 24 s slices
 * that carry both tempo and brightness, and twenty-four one-second windows compared on one shared scale. Opening one codec
 * for twenty-seven windows instead of twenty-seven codecs is what makes a library pass finish in minutes rather than an hour.
 */
@Singleton
class AudioIndexProbe @Inject constructor(
    private val decoder: PcmDecoder,
) {
    data class Measurement(
        val durationMs: Long,
        val introLevels: ByteArray?,
        val outroLevels: ByteArray?,
        val beatAnchors: ByteArray,
        val bpm: Double,
        val confidence: Double,
        val impact: Double,
        val brightness: Double,
        val density: Double,
        val levels: ByteArray,
        val loudnessDbfs: Double,
    )

    /**
     * Its own threads, because a full library keeps every slot busy for minutes: on the shared pool the songs held up
     * the lists on screen. The priority yields to the interface but stays above Android's background group, which would
     * confine the work to the slowest cores.
     */
    private val measureDispatcher = ThreadPoolExecutor(
        MEASURE_THREADS, MEASURE_THREADS, IDLE_THREAD_SECONDS, TimeUnit.SECONDS, LinkedBlockingQueue(),
    ) { task ->
        Thread({
            Process.setThreadPriority(Process.THREAD_PRIORITY_BACKGROUND + Process.THREAD_PRIORITY_MORE_FAVORABLE)
            task.run()
        }, "audio-index")
    }.apply { allowCoreThreadTimeOut(true) }.asCoroutineDispatcher()

    suspend fun measure(uri: Uri, durationMs: Long): Measurement? = withContext(measureDispatcher) {
        val knownMs = durationMs.takeIf { it > 0L } ?: (decoder.durationUs(uri) / 1_000)
        if (knownMs < MIN_DURATION_MS) return@withContext null
        val first = measureWindows(uri, knownMs, AudioDemuxer.Kind.PLATFORM)
        first.measurement?.let { return@withContext it }
        // Nothing usable heard: the platform demuxer may have seeked by a guessed bitrate (VBR MP3 without a Xing
        val reportedMs = first.reportedDurationMs
        val retryMs = if (reportedMs >= MIN_DURATION_MS && abs(reportedMs - knownMs) > knownMs / 10) reportedMs else knownMs
        val second = measureWindows(uri, retryMs, AudioDemuxer.Kind.MEDIA3)
        second.measurement?.let { return@withContext it }
        (second.failure ?: first.failure)?.let { throw it }
        null
    }

    private class Attempt(val measurement: Measurement?, val reportedDurationMs: Long, val failure: Exception?)

    private suspend fun measureWindows(uri: Uri, durationMs: Long, demuxer: AudioDemuxer.Kind): Attempt {
        val tempoWindows = TEMPO_STARTS.map { fraction -> AudioIndexWindows.anchored(durationMs, fraction, TEMPO_SPAN_MS) }
        val densityWindows = (0 until DENSITY_WINDOWS).map { window ->
            AudioIndexWindows.centered(durationMs, (window + 0.5) / DENSITY_WINDOWS, DENSITY_SPAN_MS)
        }
        val slices = tempoWindows.map { TempoSlice() }
        var envelopes = emptyList<TempoTracker.Envelope>()
        val density = FloatSink(DENSITY_FRAMES)
        val densitySeen = BooleanArray(DENSITY_WINDOWS)
        val windowEnergy = DoubleArray(DENSITY_WINDOWS)
        val windowFrames = IntArray(DENSITY_WINDOWS)
        val loudness = GatedPower()
        var loudnessRange = -1
        val edgeWindows = listOf(
            AnalysisWindow(0L, minOf(INTRO_EDGE_MS, durationMs)),
            (durationMs - OUTRO_EDGE_MS).coerceAtLeast(0L).let { start -> AnalysisWindow(start, durationMs - start) },
        )
        val edges = edgeWindows.map { EdgeLevels() }
        val firstEdge = tempoWindows.size + densityWindows.size
        val rangeStartsUs = LongArray(tempoWindows.size) { tempoWindows[it].startMs * 1_000 }
        val ranges = (tempoWindows + densityWindows + edgeWindows)
            .map { window -> PcmDecoder.Range(window.startMs * 1_000, (window.startMs + window.spanMs) * 1_000) }
        var sampleRate = 44_100
        var channels = 2
        var reportedDurationMs = 0L
        val failure = try {
            decoder.decodeRanges(
                uri = uri,
                ranges = ranges,
                demuxer = demuxer,
                dispatcher = measureDispatcher,
                onFormat = { format ->
                    reportedDurationMs = format.durationUs / 1_000
                    sampleRate = format.sampleRate
                    channels = format.channels.coerceAtLeast(1)
                    loudness.setFormat(format.sampleRate, channels)
                    envelopes = tempoWindows.map { TempoTracker.Envelope(format.sampleRate) }
                    edges.forEach { it.setFormat(format.sampleRate, channels) }
                },
                onRangeStart = { rangeIndex, timeUs ->
                    if (rangeIndex < rangeStartsUs.size) rangeStartsUs[rangeIndex] = timeUs
                },
                onSamples = { rangeIndex, samples, count ->
                    if (rangeIndex >= firstEdge) {
                        edges[rangeIndex - firstEdge].add(samples, count)
                    } else if (rangeIndex < tempoWindows.size) {
                        slices[rangeIndex].accept(samples, count, channels)
                        envelopes[rangeIndex].accept(samples, count, channels)
                        // A block never spans two slices: the gap between them is not audio that was heard.
                        if (rangeIndex != loudnessRange) {
                            loudness.resetBlock()
                            loudnessRange = rangeIndex
                        }
                        loudness.add(samples, count)
                    } else {
                        val window = rangeIndex - tempoWindows.size
                        val before = density.size
                        frameEnergies(samples, count, channels, density)
                        if (density.size > before) {
                            densitySeen[window] = true
                            windowEnergy[window] += density.sumFrom(before)
                            windowFrames[window] += density.size - before
                        }
                    }
                },
            )
            null
        } catch (unsupported: UnsupportedAudioException) {
            throw unsupported
        } catch (broken: DecodeException) {
            broken
        }

        val heard = slices.filter { it.isNotEmpty }
        if (heard.isEmpty() || densitySeen.count { it } < DENSITY_WINDOWS / 2) {
            return Attempt(null, reportedDurationMs, failure)
        }
        val frameRate = sampleRate.toFloat() / TempoAnalyzer.FRAME_SIZE
        val tempo = TempoTracker.estimate(envelopes)
        val brightness = heard.map { it.brightness }.sorted()
        val beatAnchors = envelopes.indices.map { index ->
            val envelope = envelopes[index]
            if (tempo.bpm <= 0f || envelope.hops == 0) return@map null
            rangeStartsUs[index] / 1_000 + (TempoTracker.beatPhaseSeconds(envelope, tempo.bpm) * 1_000).toLong()
        }
        val measurement = Measurement(
            durationMs = durationMs,
            introLevels = edges[0].encoded(),
            outroLevels = edges[1].encoded(),
            beatAnchors = SongBeats.encode(beatAnchors),
            bpm = tempo.bpm.toDouble(),
            confidence = tempo.confidence.toDouble(),
            impact = heard.sumOf { percussiveImpact(it.energies(), frameRate).toDouble() } / heard.size,
            brightness = if (brightness.isEmpty()) 0.0 else brightness[brightness.size / 2].toDouble(),
            density = frameDensity(density.toArray()).toDouble(),
            levels = SongLevels.encode(
                List(DENSITY_WINDOWS) { window ->
                    windowFrames[window].takeIf { it > 0 }?.let { frames -> windowEnergy[window] / frames }
                },
            ),
            loudnessDbfs = loudness.dbfs(),
        )
        return Attempt(measurement, reportedDurationMs, failure)
    }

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
                    addEnergy(left * left)
                    addBrightness(left)
                    index++
                    if (index < count) {
                        val right = samples[index] * PCM_INV
                        addEnergy(right * right)
                        index++
                    }
                }
            } else {
                var channel = 0
                for (index in 0 until count) {
                    val value = samples[index] * PCM_INV
                    addEnergy(value * value)
                    if (channel == 0) addBrightness(value)
                    if (++channel == channels) channel = 0
                }
            }
        }

        private fun addEnergy(power: Double) {
            sum += power
            if (++fill == frameSize) appendFrame()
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

    /** Mean power over 400 ms blocks, skipping near-silent ones, exactly as [LoudnessProbe] measures it. */
    private class GatedPower {
        private var blockSize = 0
        private var blockFill = 0
        private var blockSum = 0.0
        private var gatedSum = 0.0
        private var gatedBlocks = 0

        fun setFormat(sampleRate: Int, channels: Int) {
            blockSize = (sampleRate * channels * LOUDNESS_BLOCK_SECONDS).toInt().coerceAtLeast(1)
        }

        fun resetBlock() {
            blockFill = 0
            blockSum = 0.0
        }

        fun add(samples: ShortArray, count: Int) {
            if (blockSize == 0) return
            for (index in 0 until count) {
                val sample = samples[index] * PCM_INV
                blockSum += sample * sample
                if (++blockFill == blockSize) {
                    val power = blockSum / blockSize
                    if (power > LOUDNESS_SILENCE_POWER) {
                        gatedSum += power
                        gatedBlocks++
                    }
                    resetBlock()
                }
            }
        }

        fun dbfs(): Double = if (gatedBlocks == 0) LOUDNESS_SILENT_DBFS else 10.0 * kotlin.math.log10(gatedSum / gatedBlocks)
    }

    private class EdgeLevels {
        private val energies = ArrayList<Double?>()
        private var blockSize = 0
        private var fill = 0
        private var sum = 0.0

        fun setFormat(sampleRate: Int, channels: Int) {
            blockSize = (sampleRate.toLong() * channels * EDGE_BLOCK_MS / 1_000).toInt().coerceAtLeast(1)
        }

        fun add(samples: ShortArray, count: Int) {
            if (blockSize == 0) return
            for (index in 0 until count) {
                val sample = samples[index] * PCM_INV
                sum += sample * sample
                if (++fill == blockSize) {
                    energies += sum / blockSize
                    fill = 0
                    sum = 0.0
                }
            }
        }

        fun encoded(): ByteArray? = energies.takeIf { it.isNotEmpty() }?.let(SongLevels::encode)
    }

    private class FloatSink(initialCapacity: Int) {
        private var values = FloatArray(initialCapacity)
        var size = 0
            private set

        fun add(value: Float) {
            if (size == values.size) values = values.copyOf(size * 2)
            values[size++] = value
        }

        fun toArray(): FloatArray = values.copyOf(size)

        fun sumFrom(start: Int): Double {
            var sum = 0.0
            for (index in start until size) sum += values[index]
            return sum
        }
    }

    companion object {
        private const val MEASURE_THREADS = 4
        private const val IDLE_THREAD_SECONDS = 10L
        const val MIN_DURATION_MS = 2_000L
        const val TEMPO_SPAN_MS = 24_000L
        const val DENSITY_SPAN_MS = 1_000L
        const val DENSITY_WINDOWS = 24
        const val INTRO_EDGE_MS = 12_000L
        const val OUTRO_EDGE_MS = 20_000L
        const val EDGE_BLOCK_MS = 250L
        const val PCM_FULL_SCALE = 32_768.0
        val TEMPO_STARTS = listOf(0.12, 0.45, 0.72)
        private const val PCM_INV = 1.0 / PCM_FULL_SCALE
        private const val LOUDNESS_BLOCK_SECONDS = 0.4
        private const val LOUDNESS_SILENCE_POWER = 1e-5
        private const val LOUDNESS_SILENT_DBFS = -60.0
        private const val TEMPO_FRAMES = 4_096
        private const val DENSITY_FRAMES = 2_048
    }
}
