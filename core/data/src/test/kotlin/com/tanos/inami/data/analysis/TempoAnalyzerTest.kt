package com.tanos.inami.data.analysis

import kotlin.math.PI
import kotlin.math.sin
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TempoAnalyzerTest {
    @Test
    fun `android and desktop shared analyzer finds 120 bpm pulse train`() {
        val sampleRate = 11_025
        val seconds = 35
        val samples = ShortArray(sampleRate * seconds)
        val pulsePeriod = sampleRate / 2
        for (start in samples.indices step pulsePeriod) {
            for (index in start until (start + 256).coerceAtMost(samples.size)) samples[index] = 24_000
        }

        val result = TempoAnalyzer.analyzePcm16(samples, sampleRate, channels = 1)

        assertTrue(result.windows.isNotEmpty())
        assertEquals(120f, result.dominantBpm, 2f)
    }

    @Test
    fun `density separates a sustained wall from sparse notes`() {
        val sampleRate = 11_025
        val seconds = 4
        val size = sampleRate * seconds
        val wall = ShortArray(size) { index -> (14_000 * sin(2.0 * PI * 440.0 * index / sampleRate)).toInt().toShort() }
        val notes = ShortArray(size)
        for (start in notes.indices step sampleRate / 2) {
            for (index in start until (start + 256).coerceAtMost(notes.size)) notes[index] = 24_000
        }

        val wallDensity = frameDensity(frameEnergies(wall, sampleRate))
        val noteDensity = frameDensity(frameEnergies(notes, sampleRate))

        assertTrue("wall=" + wallDensity + " notes=" + noteDensity, wallDensity > 0.9f)
        assertTrue("wall=" + wallDensity + " notes=" + noteDensity, noteDensity < 0.2f)
    }

    @Test
    fun `density keeps one scale across windows of different loudness`() {
        // Two windows of equal steadiness, the second 20 dB quieter: a shared percentile calls the quiet one sparse,
        // a percentile per window would call both dense. That is the difference the probe depends on.
        val loud = frameEnergies(ShortArray(8_192) { index -> (14_000 * sin(2.0 * PI * 440.0 * index / 22_050)).toInt().toShort() }, 22_050)
        val quiet = frameEnergies(ShortArray(8_192) { index -> (1_400 * sin(2.0 * PI * 440.0 * index / 22_050)).toInt().toShort() }, 22_050)

        val quietAlone = frameDensity(quiet)
        val together = frameDensity(loud + quiet)

        assertTrue("quiet alone=" + quietAlone, quietAlone > 0.9f)
        assertTrue("together=" + together, together < 0.75f)
    }

    private fun frameEnergies(samples: ShortArray, sampleRate: Int): FloatArray {
        val frame = 512
        val energies = ArrayList<Float>(samples.size / frame)
        var offset = 0
        while (offset + frame <= samples.size) {
            var energy = 0.0
            for (index in offset until offset + frame) {
                val value = samples[index] / 32768.0
                energy += value * value
            }
            energies += (energy / frame).toFloat()
            offset += frame
        }
        return energies.toFloatArray()
    }

    @Test
    fun `brightness ranks a bright signal above a slow one`() {
        val sampleRate = 22_050
        val samples = 4_096
        val slow = ShortArray(samples) { index -> (12_000 * sin(2.0 * PI * 120.0 * index / sampleRate)).toInt().toShort() }
        val bright = ShortArray(samples) { index ->
            val value = 12_000 * sin(2.0 * PI * 120.0 * index / sampleRate) +
                4_000 * sin(2.0 * PI * 7_000.0 * index / sampleRate)
            value.toInt().toShort()
        }

        val dark = highFrequencyRatio(slow)
        val glowing = highFrequencyRatio(bright)

        assertTrue("dark=$dark bright=$glowing", glowing > dark * 4f)
        assertEquals(0f, highFrequencyRatio(ShortArray(0)), 0f)
    }
}
