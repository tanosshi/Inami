package com.tanos.inami.playback.analysis

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class WaveformMathTest {

    @Test
    fun `accumulator buckets samples across the expected total`() {
        val accumulator = WaveformAccumulator(buckets = 4)
        accumulator.expectTotal(8)
        // First half loud, second half quiet.
        accumulator.add(shortArrayOf(16384, 16384, 16384, 16384, 100, 100, 100, 100), 8)
        val result = accumulator.finish()
        assertEquals(4, result.size)
        assertTrue(result[0] > result[3])
        assertTrue(result.all { it in 0f..1f })
    }

    @Test
    fun `accumulator tolerates more samples than expected`() {
        val accumulator = WaveformAccumulator(buckets = 4)
        accumulator.expectTotal(4)
        accumulator.add(ShortArray(16) { 1000 }, 16)
        val result = accumulator.finish()
        assertEquals(4, result.size)
    }

    @Test
    fun `accumulator exposes partial waveform while loading`() {
        val accumulator = WaveformAccumulator(buckets = 4)
        accumulator.expectTotal(8)
        accumulator.add(shortArrayOf(16384, 16384), 2)

        val snapshot = accumulator.snapshot()

        assertEquals(0.25f, accumulator.loadedFraction, 0.0001f)
        assertTrue(snapshot[0] > 0f)
        assertEquals(0f, snapshot[2], 0.0001f)
    }

    @Test
    fun `normalization hits one at the 95th percentile and clamps outliers`() {
        val rms = FloatArray(100) { 0.1f }
        rms[99] = 10f // huge transient
        rms[50] = 0.2f
        val normalized = normalizeWaveform(rms)
        assertEquals(1f, normalized[99], 0.0001f) // clamped
        assertTrue(normalized[0] > 0.4f) // not crushed by the transient
    }

    @Test
    fun `silent input normalizes to zeros`() {
        val normalized = normalizeWaveform(FloatArray(8))
        assertTrue(normalized.all { it == 0f })
    }

    @Test
    fun `empty input passes through`() {
        assertEquals(0, normalizeWaveform(FloatArray(0)).size)
    }

    @Test
    fun `placeholder is deterministic and in range`() {
        val a = placeholderWaveform()
        val b = placeholderWaveform()
        assertTrue(a.contentEquals(b))
        assertEquals(WAVEFORM_BUCKETS, a.size)
        assertTrue(a.all { it in 0.2f..0.8f })
    }
}
