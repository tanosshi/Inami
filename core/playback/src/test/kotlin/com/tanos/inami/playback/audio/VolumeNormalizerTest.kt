package com.tanos.inami.playback.audio

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class VolumeNormalizerTest {
    private val rate = 48_000

    private fun processor() = VolumeNormalizationProcessor().apply {
        configure(true)
        configure(AudioProcessor.AudioFormat(rate, 2, C.ENCODING_PCM_FLOAT))
        flush()
    }

    private fun run(processor: VolumeNormalizationProcessor, level: Float, frames: Int): FloatArray {
        val input = ByteBuffer.allocateDirect(frames * 2 * 4).order(ByteOrder.LITTLE_ENDIAN)
        repeat(frames * 2) { input.putFloat(level) }
        input.flip()
        processor.queueInput(input)
        val output = processor.getOutput().order(ByteOrder.LITTLE_ENDIAN)
        return FloatArray(output.remaining() / 4) { output.getFloat(output.position() + it * 4) }
    }

    @Test
    fun `a measured loud song is turned down from its very first sample`() {
        val normalizer = processor()
        normalizer.plan("a", -8.0, null, null)
        val output = run(normalizer, 0.5f, 100)
        assertEquals(0.5f * normalizationGainFactor(-6.0), output.first(), 1e-4f)
    }

    @Test
    fun `the next song's gain starts exactly at the stream boundary`() {
        val normalizer = processor()
        normalizer.plan("a", -8.0, "b", -20.0)
        run(normalizer, 0.1f, 4_800)
        normalizer.onStreamBoundary()
        val output = run(normalizer, 0.1f, 100)
        assertEquals(0.1f * normalizationGainFactor(6.0), output.first(), 1e-4f)
    }

    @Test
    fun `a seek keeps the song's gain`() {
        val normalizer = processor()
        normalizer.plan("a", -8.0, null, null)
        run(normalizer, 0.4f, 4_800)
        normalizer.flush()
        val output = run(normalizer, 0.4f, 100)
        assertEquals(0.4f * normalizationGainFactor(-6.0), output.first(), 1e-4f)
    }

    @Test
    fun `a boundary right after a flush is not taken for the next song`() {
        val normalizer = processor()
        normalizer.plan("a", -8.0, "b", -20.0)
        normalizer.onStreamBoundary()
        val output = run(normalizer, 0.4f, 100)
        assertEquals(0.4f * normalizationGainFactor(-6.0), output.first(), 1e-4f)
    }

    @Test
    fun `boosting a quiet song never pushes peaks past the ceiling`() {
        val normalizer = processor()
        normalizer.plan("quiet", -30.0, null, null)
        val output = run(normalizer, 0.9f, 4_800)
        assertTrue(output.all { abs(it) <= 0.945f })
    }

    @Test
    fun `an unmeasured song is only ever turned down`() {
        val normalizer = processor()
        normalizer.plan("unknown", null, null, null)
        val output = run(normalizer, 0.01f, rate * 7)
        assertTrue(output.all { abs(it) <= 0.01f + 1e-6f })
    }

    @Test
    fun `measured gain moves toward the target both ways within its limits`() {
        assertEquals(6.0, measuredGainDb(-20.0), 1e-9)
        assertEquals(-6.0, measuredGainDb(-8.0), 1e-9)
        assertEquals(NormalizationProfile.maxBoostDb, measuredGainDb(-45.0), 1e-9)
        assertEquals(-NormalizationProfile.maxAttenuationDb, measuredGainDb(0.0), 1e-9)
        assertEquals(0.0, measuredGainDb(SILENCE_DB), 1e-9)
    }

    @Test
    fun `listened gain only attenuates`() {
        assertEquals(0.0, listenedGainDb(-20.0), 1e-9)
        assertTrue(listenedGainDb(-6.0) < 0.0)
        assertEquals(-NormalizationProfile.listenedMaxAttenuationDb, listenedGainDb(6.0), 1e-9)
    }

    @Test
    fun `rms of a full scale square wave is zero dbfs`() {
        val n = 1_000
        assertEquals(0.0, rmsDbFs(FULL_SCALE * FULL_SCALE * n, n), 0.01)
        assertEquals(SILENCE_DB, rmsDbFs(0.0, n), 1e-9)
    }
}
