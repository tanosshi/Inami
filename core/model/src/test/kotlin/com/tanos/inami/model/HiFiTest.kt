package com.tanos.inami.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HiFiTest {
    private val tuned = ExternalAudioSettings(
        volumeMode = UsbVolumeMode.SOFTWARE,
        sampleRateMode = UsbSampleRateMode.PREFERRED_RATE,
        preferredSampleRate = 96_000,
        maxSampleRateHz = 192_000,
        softwareDecoder = false,
        bufferProfile = UsbBufferProfile.LOW_LATENCY,
        preferredDeviceId = "dac",
    )

    @Test
    fun `hi-fi clears everything that blocks bit-perfect and leaves the rest alone`() {
        val hiFi = tuned.withHiFi()

        assertTrue(hiFi.isHiFi)
        assertEquals(HiFiChange.entries, tuned.hiFiChanges)
        assertEquals(emptyList<HiFiChange>(), hiFi.hiFiChanges)
        assertEquals(UsbBufferProfile.LOW_LATENCY, hiFi.bufferProfile)
        assertEquals("dac", hiFi.preferredDeviceId)
    }

    @Test
    fun `the full-level confirmation is never given by the preset`() {
        assertFalse(tuned.withHiFi().fixedOutputWarningAccepted)
    }

    @Test
    fun `fixed volume is full level already and stays`() {
        assertEquals(UsbVolumeMode.FIXED, tuned.copy(volumeMode = UsbVolumeMode.FIXED).withHiFi().volumeMode)
    }

    @Test
    fun `leaving hi-fi brings the earlier choices back but keeps later ones`() {
        val changedMeanwhile = tuned.withHiFi().copy(bufferProfile = UsbBufferProfile.SAFE)

        assertEquals(tuned.copy(bufferProfile = UsbBufferProfile.SAFE), changedMeanwhile.withoutHiFi(tuned))
    }

    @Test
    fun `leaving hi-fi without a memory only gives volume and effects back`() {
        val left = ExternalAudioSettings().withHiFi().withoutHiFi(before = null)

        assertFalse(left.bitPerfectEnabled)
        assertEquals(ExternalAudioMode.DIRECT_WHEN_AVAILABLE, left.mode)
    }
}
