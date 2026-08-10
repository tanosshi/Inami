package com.tanos.inami.playback

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor.AudioFormat
import androidx.media3.common.util.UnstableApi
import com.tanos.inami.model.EqualizerBand
import com.tanos.inami.model.EqualizerChannelTarget
import com.tanos.inami.model.EqualizerFilterType
import com.tanos.inami.model.EqualizerPreset
import com.tanos.inami.model.LimiterConfig
import com.tanos.inami.model.PreampConfig
import com.tanos.inami.playback.audio.equalizer.EqualizerAnalyzer
import com.tanos.inami.playback.audio.equalizer.EqualizerDspEngine
import com.tanos.inami.playback.audio.equalizer.EqualizerRuntime
import com.tanos.inami.playback.audio.equalizer.EqualizerRuntimeCompiler
import com.tanos.inami.playback.audio.equalizer.FilterCoefficientFactory
import com.tanos.inami.playback.audio.equalizer.ParametricEqualizerAudioProcessor
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class EqualizerDspTest {
    @Test
    fun coefficientsStayFiniteAndUnityAtZeroGain() {
        val types = listOf(
            EqualizerFilterType.PEAK,
            EqualizerFilterType.LOW_SHELF,
            EqualizerFilterType.HIGH_SHELF,
            EqualizerFilterType.NOTCH,
            EqualizerFilterType.ALL_PASS,
        )
        types.forEach { type ->
            val coefficients = FilterCoefficientFactory.create(
                EqualizerBand(id = type.name, type = type, gainDb = 0.0, shelfSlope = 2.0),
                sampleRate = 48_000,
            )
            assertTrue(coefficients.isNotEmpty())
            assertTrue(coefficients.all { it.isFinite })
            assertTrue(coefficients.all { it.magnitudeDb(1_000.0, 48_000).isFinite() })
        }
        val unity = FilterCoefficientFactory.create(
            EqualizerBand(id = "peak", type = EqualizerFilterType.PEAK, gainDb = 0.0),
            48_000,
        ).single()
        assertEquals(0.0, unity.magnitudeDb(1_000.0, 48_000), 1e-9)
    }

    @Test
    fun compilerRemovesIdentitySections() {
        val preset = EqualizerPreset(
            id = "identity",
            name = "Identity",
            bands = listOf(
                EqualizerBand(id = "peak", type = EqualizerFilterType.PEAK, gainDb = 0.0),
                EqualizerBand(id = "low", type = EqualizerFilterType.LOW_SHELF, gainDb = 0.0),
                EqualizerBand(id = "high", type = EqualizerFilterType.HIGH_SHELF, gainDb = 0.0),
            ),
        )

        val snapshot = EqualizerRuntimeCompiler.compile(preset, true, 48_000, 1)

        assertTrue(snapshot.sections.isEmpty())
    }

    @Test
    fun channelTargetAndLimiterRemainFinite() {
        val preset = EqualizerPreset(
            id = "test",
            name = "Test",
            preamp = PreampConfig(autoHeadroomEnabled = false),
            limiter = LimiterConfig(enabled = true, thresholdDb = -6.0, releaseMs = 100.0),
            bands = listOf(
                EqualizerBand(
                    id = "left",
                    type = EqualizerFilterType.PEAK,
                    frequencyHz = 1_000.0,
                    gainDb = 6.0,
                    channelTarget = EqualizerChannelTarget.LEFT,
                ),
            ),
        )
        val engine = EqualizerDspEngine()
        engine.configure(48_000, 2)
        engine.submit(EqualizerRuntimeCompiler.compile(preset, true, 48_000, 1))
        val samples = FloatArray(4_096) { if (it % 2 == 0) 0.9f else 0.4f }
        engine.processInterleaved(samples, samples.size / 2)
        assertTrue(samples.all(Float::isFinite))
        assertTrue(samples.all { abs(it) <= 0.5013f })
        assertTrue(samples.indices.any { it % 2 == 0 && samples[it] != samples[it + 1] })
        engine.flush()
        assertEquals(0f, engine.meterSnapshot().inputPeak, 0f)
    }

    @OptIn(UnstableApi::class)
    @Test
    fun pcm24AndPcm32BoundariesDoNotOverflow() {
        val runtime = EqualizerRuntime().apply {
            submit(
                EqualizerRuntimeCompiler.compile(
                    preset = EqualizerPreset(id = "flat", name = "Flat"),
                    enabled = true,
                    sampleRate = 48_000,
                    revision = 1,
                ),
            )
        }
        val analyzerScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val analyzer = EqualizerAnalyzer(analyzerScope)
        listOf(C.ENCODING_PCM_24BIT, C.ENCODING_PCM_32BIT).forEach { encoding ->
            val processor = ParametricEqualizerAudioProcessor(runtime, analyzer)
            processor.configure(AudioFormat(48_000, 1, encoding))
            processor.flush()
            val input = when (encoding) {
                C.ENCODING_PCM_24BIT -> ByteBuffer.allocate(6).order(ByteOrder.LITTLE_ENDIAN).apply {
                    put(0); put(0); put(0x80.toByte())
                    put(0xFF.toByte()); put(0xFF.toByte()); put(0x7F)
                    flip()
                }
                else -> ByteBuffer.allocate(8).order(ByteOrder.LITTLE_ENDIAN).apply {
                    putInt(Int.MIN_VALUE)
                    putInt(Int.MAX_VALUE)
                    flip()
                }
            }
            processor.queueInput(input)
            val output = processor.getOutput()
            assertEquals(input.capacity(), output.remaining())
        }
        analyzerScope.cancel()
    }
}
