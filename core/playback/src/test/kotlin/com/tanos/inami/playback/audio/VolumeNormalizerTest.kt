package com.tanos.inami.playback.audio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class VolumeNormalizerTest {

    @Test
    fun `rms of a full scale signal is zero dbfs`() {
        val n = 1000
        val sumSquares = n * (FULL_SCALE * FULL_SCALE)
        assertEquals(0.0, rmsDbFs(sumSquares, n), 0.01)
    }

    @Test
    fun `rms of a half scale signal is about minus six dbfs`() {
        val n = 1000
        val amplitude = FULL_SCALE / 2.0
        val sumSquares = n * (amplitude * amplitude)
        assertEquals(-6.02, rmsDbFs(sumSquares, n), 0.05)
    }

    @Test
    fun `silence reports the floor`() {
        assertEquals(SILENCE_DB, rmsDbFs(0.0, 1000), 0.0001)
        assertEquals(SILENCE_DB, rmsDbFs(123.0, 0), 0.0001)
    }

    @Test
    fun `quiet songs are left untouched`() {
        assertEquals(0.0, targetGainDb(-20.0), 0.0001)
    }

    @Test
    fun `loud songs are attenuated`() {
        assertTrue(targetGainDb(-6.0) < 0.0)
    }

    @Test
    fun `attenuation is clamped to the profile maximum`() {
        assertEquals(-NormalizationProfile.maxAttenuationDb, targetGainDb(6.0), 0.0001)
    }

    @Test
    fun `gain is never boosted above unity`() {
        for (db in -120..6) {
            assertTrue(targetGainDb(db.toDouble()) <= 0.0)
        }
    }

    @Test
    fun `the profile sits just under the old soft setting`() {
        assertEquals(-10.0, NormalizationProfile.ceilingDbFs, 0.0001)
        assertEquals(8.0, NormalizationProfile.maxAttenuationDb, 0.0001)
    }

    @Test
    fun `gain factor matches decibels`() {
        assertEquals(1.0f, normalizationGainFactor(0.0), 0.0001f)
        assertEquals(0.5012f, normalizationGainFactor(-6.0), 0.001f)
        assertEquals(0.1f, normalizationGainFactor(-20.0), 0.0001f)
    }
}
