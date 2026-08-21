package com.tanos.inami.playback.analysis

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SharedTempoAnalyzerTest {
    @Test
    fun `android and desktop shared analyzer finds 120 bpm pulse train`() {
        val sampleRate = 11_025
        val seconds = 35
        val samples = ShortArray(sampleRate * seconds)
        val pulsePeriod = sampleRate / 2
        for (start in samples.indices step pulsePeriod) {
            for (index in start until (start + 256).coerceAtMost(samples.size)) samples[index] = 24_000
        }

        val result = SharedTempoAnalyzer.analyzePcm16(samples, sampleRate, channels = 1)

        assertTrue(result.windows.isNotEmpty())
        assertEquals(120f, result.dominantBpm, 2f)
    }
}
