package com.tanos.inami.playback.analysis

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.roundToInt

class BpmAnalyzerMathTest {

    private val envRate = 86.13f // 44_100 / 512

    /** Synthetic onset envelope: a spike every [bpm] beat at the envelope rate. */
    private fun clickTrain(bpm: Float, seconds: Int, phaseFrames: Int = 0): FloatArray {
        val frames = (envRate * seconds).toInt()
        val period = 60f * envRate / bpm
        val onsets = FloatArray(frames)
        var beat = phaseFrames.toFloat()
        while (beat < frames) {
            onsets[beat.roundToInt().coerceAtMost(frames - 1)] = 1f
            beat += period
        }
        return onsets
    }

    @Test
    fun `detects 120 bpm from a synthetic click train`() {
        val estimate = estimateTempo(clickTrain(120f, seconds = 30), envRate)!!
        assertTrue("got ${estimate.bpm}", abs(estimate.bpm - 120f) <= 1f)
        assertTrue(estimate.confidence > 0f)
    }

    @Test
    fun `detects 90 bpm from a synthetic click train`() {
        val estimate = estimateTempo(clickTrain(90f, seconds = 30), envRate)!!
        assertTrue("got ${estimate.bpm}", abs(estimate.bpm - 90f) <= 1f)
    }

    @Test
    fun `phase lands on the first beat`() {
        val phase = 20
        val estimate = estimateTempo(clickTrain(120f, seconds = 30, phaseFrames = phase), envRate)!!
        val period = 60f * envRate / estimate.bpm
        // Phase is defined modulo the beat period.
        val delta = abs(estimate.phaseFrame - phase) % period
        assertTrue("phase ${estimate.phaseFrame}", delta <= 1f || abs(delta - period) <= 1f)
    }

    @Test
    fun `silent envelope yields no estimate`() {
        assertNull(estimateTempo(FloatArray(2_000), envRate))
        assertNull(estimateTempo(FloatArray(0), envRate))
    }

    @Test
    fun `onset envelope spikes on energy rises only`() {
        val energies = floatArrayOf(0.1f, 0.1f, 0.9f, 0.9f, 0.1f, 0.9f)
        val onsets = onsetEnvelope(energies)
        assertEquals(5, onsets.size)
        assertTrue(onsets[1] > 0f) // 0.1 → 0.9 rise
        assertEquals(0f, onsets[3], 0.0001f) // 0.9 → 0.1 fall is rectified away
        assertTrue(onsets[4] > 0f)
    }

    @Test
    fun `octave folding maps half and double tempos together`() {
        assertEquals(120f, foldBpm(120f), 0.001f)
        assertEquals(120f, foldBpm(60f), 0.001f)
        assertEquals(120f, foldBpm(240f), 0.001f)
        assertEquals(100f, foldBpm(200f), 0.001f)
    }

    @Test
    fun `dominant bpm is the confidence-weighted median of folded windows`() {
        fun window(bpm: Float, conf: Float) =
            BpmAnalyzer.WindowBpm(0L, 30_000L, bpm, conf, 0L)
        val windows = listOf(
            window(128f, 0.9f),
            window(64f, 0.8f),   // folds to 128
            window(97f, 0.1f),   // low-confidence outlier
        )
        assertEquals(128f, dominantBpm(windows), 0.5f)
    }

    @Test
    fun `dominant bpm of nothing is zero`() {
        assertEquals(0f, dominantBpm(emptyList()), 0.0001f)
    }
}
