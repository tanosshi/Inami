package com.tanos.inami.playback.audio.equalizer

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor.AudioFormat
import androidx.media3.common.util.UnstableApi
import com.tanos.inami.model.EqualizerPreset
import com.tanos.inami.model.PreampConfig
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class EqualizerRuntimeDisableTest {
    private val wetPreset = EqualizerPreset(
        id = "wet",
        name = "Wet",
        preamp = PreampConfig(userPreampDb = -6.0, autoHeadroomEnabled = false),
    )

    @Test
    fun globalOffWinsOverListeningLabOverride() {
        val runtime = EqualizerRuntime()
        runtime.submit(wetPreset, true)
        runtime.setAuditionOverride(wetPreset, true)
        val enabledRevision = runtime.latest().revision

        runtime.submit(wetPreset, false)

        val disabled = runtime.latest()
        assertTrue(disabled.revision > enabledRevision)
        assertFalse(disabled.globallyEnabled)
        assertFalse(disabled.enabled)
        runtime.submit(wetPreset, true)
        assertTrue(runtime.latest().enabled)
    }

    @Test
    fun disablingDuringBankTransitionReachesDryOutput() {
        val engine = EqualizerDspEngine()
        engine.configure(48_000, 1)
        engine.submit(EqualizerRuntimeCompiler.compile(wetPreset, true, 48_000, 1))
        engine.processInterleaved(FloatArray(64) { 0.5f }, 64)
        engine.submit(
            EqualizerRuntimeCompiler.compile(
                wetPreset.copy(preamp = wetPreset.preamp.copy(userPreampDb = -12.0)),
                true,
                48_000,
                2,
            ),
        )
        engine.processInterleaved(FloatArray(32) { 0.5f }, 32)

        engine.submit(EqualizerRuntimeCompiler.compile(wetPreset, false, 48_000, 3))
        engine.processInterleaved(FloatArray(1_024) { 0.5f }, 1_024)
        val dry = FloatArray(128) { 0.5f }
        engine.processInterleaved(dry, dry.size)

        dry.forEach { assertEquals(0.5f, it, 0f) }
        assertFalse(engine.isTransitioning)
    }

    @OptIn(UnstableApi::class)
    @Test
    fun processorCopiesDryPcmExactlyAfterBypassTransition() {
        val runtime = EqualizerRuntime().apply { submit(wetPreset, true) }
        val analyzerScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val analyzer = EqualizerAnalyzer(analyzerScope).apply {
            configure(enabled = true, position = com.tanos.inami.model.SpectrumPosition.POST_EQ)
        }
        val processor = ParametricEqualizerAudioProcessor(runtime, analyzer)
        processor.configure(AudioFormat(48_000, 1, C.ENCODING_PCM_16BIT))
        processor.flush()
        drain(processor, pcm16(ShortArray(1_024) { 12_000 }))

        runtime.submit(wetPreset, false)
        drain(processor, pcm16(ShortArray(1_024) { 12_000 }))
        val source = shortArrayOf(Short.MIN_VALUE, -12_345, -1, 0, 1, 12_345, Short.MAX_VALUE)
        val input = pcm16(source)
        val expected = ByteArray(input.remaining()).also { input.duplicate().get(it) }

        assertArrayEquals(expected, drain(processor, input))
        analyzerScope.cancel()
    }

    @OptIn(UnstableApi::class)
    private fun drain(processor: ParametricEqualizerAudioProcessor, input: ByteBuffer): ByteArray {
        processor.queueInput(input)
        return processor.getOutput().let { output -> ByteArray(output.remaining()).also(output::get) }
    }

    private fun pcm16(samples: ShortArray): ByteBuffer =
        ByteBuffer.allocate(samples.size * Short.SIZE_BYTES).order(ByteOrder.LITTLE_ENDIAN).apply {
            samples.forEach(::putShort)
            flip()
        }
}
