package com.tanos.inami.playback.external

import com.tanos.inami.externalaudio.DacSupportProfile
import com.tanos.inami.externalaudio.ExternalAudioState
import com.tanos.inami.externalaudio.UsbAudioCapabilities
import com.tanos.inami.externalaudio.UsbAudioDeviceInfo
import com.tanos.inami.externalaudio.UsbAudioFormat
import com.tanos.inami.externalaudio.UsbAudioSupportLevel
import com.tanos.inami.externalaudio.UsbClockPath
import com.tanos.inami.externalaudio.UsbDeviceIdentityStrength
import com.tanos.inami.externalaudio.UsbPcmEncoding
import com.tanos.inami.externalaudio.UsbPcmRequest
import com.tanos.inami.model.ExternalAudioFailurePolicy
import com.tanos.inami.model.ExternalAudioMode
import com.tanos.inami.model.ExternalAudioSettings
import com.tanos.inami.model.UnsupportedUsbFormatPolicy
import com.tanos.inami.model.UsbOutputMethod
import com.tanos.inami.model.UsbSampleRateMode
import com.tanos.inami.model.UsbVolumeMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ExternalAudioRoutingTest {
    private val rates = setOf(44_100, 48_000, 88_200, 96_000, 176_400, 192_000)

    private fun format(alternate: Int, bits: Int, slot: Int, channels: Int = 2) = UsbAudioFormat(
        interfaceNumber = 1,
        alternateSetting = alternate,
        endpointAddress = 0x01,
        maximumPacketSize = 392,
        interval = 1,
        channelCount = channels,
        subslotSizeBytes = slot,
        bitDepth = bits,
        sampleRatesHz = emptySet(),
        usbAudioClassVersion = 0x0200,
        audioControlInterfaceNumber = 0,
        clockPaths = listOf(UsbClockPath(9)),
        endpointAttributes = 0x05,
    )

    private val dac = UsbAudioDeviceInfo(
        id = "dac",
        identityStrength = UsbDeviceIdentityStrength.DESCRIPTOR,
        displayName = "Test DAC",
        vendorId = 1,
        productId = 2,
        manufacturerName = null,
        productName = "Test DAC",
        hasPermission = true,
        supportLevel = UsbAudioSupportLevel.PROBE_WORKS,
        capabilities = UsbAudioCapabilities(
            usbAudioClassVersion = 0x0200,
            formats = listOf(format(1, 24, 4), format(2, 16, 2)),
            audioControlInterfaceCount = 1,
            audioStreamingInterfaceCount = 1,
            supportsDirectPcmExperimental = true,
            clockSourceRates = mapOf(9 to rates),
            highSpeed = true,
        ),
        error = null,
    )

    private val state = ExternalAudioState(devices = listOf(dac), selectedDeviceId = "dac")
    private val direct = ExternalAudioSettings(mode = ExternalAudioMode.DIRECT_WHEN_AVAILABLE)
    private val session = RoutingSession()

    private fun decide(
        settings: ExternalAudioSettings = direct,
        request: UsbPcmRequest = UsbPcmRequest(44_100, 2, UsbPcmEncoding.PCM_24),
        routing: RoutingSession = session,
        dspTransparent: Boolean = true,
    ) = ExternalAudioRouting.decide(settings, state, routing, request, dspTransparent)

    private val dop = UsbPcmRequest(176_400, 2, UsbPcmEncoding.PCM_24, dop = true)

    @Test
    fun dop_neverFallsBackToAndroid() {
        val unaccepted = direct.copy(bitPerfectEnabled = true)
        assertTrue(decide(unaccepted, dop) is ExternalAudioRouteDecision.Stop)
        assertTrue(decide(direct.copy(mode = ExternalAudioMode.ANDROID_AUDIO), dop) is ExternalAudioRouteDecision.Stop)
        assertTrue(decide(direct, dop, RoutingSession(failedDevices = mapOf("dac" to "failed"))) is ExternalAudioRouteDecision.Stop)
        val noDevice = ExternalAudioRouting.decide(direct, ExternalAudioState(), session, dop, true)
        assertTrue(noDevice is ExternalAudioRouteDecision.Stop)
    }

    @Test
    fun dop_needsTheFullLevelWarningEvenWithoutBitPerfect() {
        assertFalse(ExternalAudioRouting.supportsDop(direct, state, session, 2_822_400, 2))
        assertTrue(decide(direct, dop) is ExternalAudioRouteDecision.Stop)
        val accepted = direct.copy(fixedOutputWarningAccepted = true)
        assertTrue(ExternalAudioRouting.supportsDop(accepted, state, session, 2_822_400, 2))
        val decision = decide(accepted, dop) as ExternalAudioRouteDecision.Direct
        assertFalse(decision.softwareVolume)
        assertTrue(decision.bitPerfectActive)
    }

    @Test
    fun softwareVolume_appliesByDefaultAndRulesOutBitPerfect() {
        val automatic = decide() as ExternalAudioRouteDecision.Direct
        assertTrue(automatic.softwareVolume)
        val software = decide(direct.copy(bitPerfectEnabled = true, volumeMode = UsbVolumeMode.SOFTWARE)) as ExternalAudioRouteDecision.Direct
        assertFalse(software.bitPerfectActive)
        assertEquals("Software volume active", software.bitPerfectInactiveReason)
    }

    @Test
    fun savedHardwareVolume_runsAsSoftwareVolume() {
        val decision = decide(direct.copy(volumeMode = UsbVolumeMode.HARDWARE)) as ExternalAudioRouteDecision.Direct
        assertTrue(decision.softwareVolume)
    }

    @Test
    fun bitPerfect_holdsWithAcceptedFullLevelAndTransparentDsp() {
        val settings = direct.copy(bitPerfectEnabled = true, fixedOutputWarningAccepted = true)
        val clean = decide(settings) as ExternalAudioRouteDecision.Direct
        assertTrue(clean.bitPerfectActive)
        assertFalse(clean.softwareVolume)
        val eq = decide(settings, dspTransparent = false) as ExternalAudioRouteDecision.Direct
        assertEquals("ReplayGain, normalization or equalizer is active", eq.bitPerfectInactiveReason)
        assertTrue(decide(direct.copy(bitPerfectEnabled = true)) is ExternalAudioRouteDecision.Android)
    }

    @Test
    fun unpluggedDac_handsPlaybackToThePhone() {
        val unplugged = ExternalAudioState(devices = emptyList(), selectedDeviceId = null)
        val stopPolicy = direct.copy(failurePolicy = ExternalAudioFailurePolicy.STOP_PLAYBACK)
        for (settings in listOf(direct, stopPolicy, direct.copy(usbOutputMethod = UsbOutputMethod.INAMI_ENGINE))) {
            val request = UsbPcmRequest(44_100, 2, UsbPcmEncoding.PCM_24)
            assertEquals(
                ExternalAudioRouteDecision.Android("No USB DAC connected"),
                ExternalAudioRouting.decide(settings, unplugged, session, request, dspTransparent = true),
            )
        }
    }

    @Test
    fun phoneAudio_routesThroughAndroid() {
        assertEquals(ExternalAudioRouteDecision.Android(), decide(direct.copy(mode = ExternalAudioMode.ANDROID_AUDIO)))
        assertTrue(decide(direct) is ExternalAudioRouteDecision.Direct)
    }

    @Test
    fun unsupportedFixedRate_followsTheSourceAsTheProfileSays() {
        val settings = direct.copy(sampleRateMode = UsbSampleRateMode.PREFERRED_RATE, preferredSampleRate = 384_000)
        val profile = ExternalAudioRouting.profile(settings, state)
        assertEquals(null, profile.effectivePreferredRate(384_000))
        val decision = decide(settings, UsbPcmRequest(96_000, 2, UsbPcmEncoding.PCM_24)) as ExternalAudioRouteDecision.Direct
        assertEquals(96_000, decision.plan.outputRateHz)
        val supported = decide(settings.copy(preferredSampleRate = 192_000)) as ExternalAudioRouteDecision.Direct
        assertEquals(192_000, supported.plan.outputRateHz)
    }

    @Test
    fun routingAndSettingsShareOneProfile() {
        val settings = direct.copy(resampleUnsupportedRates = false)
        val profile = ExternalAudioRouting.profile(settings, state)
        assertEquals(DacSupportProfile.from(dac), profile)
        for (rate in listOf(44_100, 48_000, 88_200, 96_000, 176_400, 192_000, 352_800, 384_000)) {
            val routed = decide(settings, UsbPcmRequest(rate, 2, UsbPcmEncoding.PCM_24)) is ExternalAudioRouteDecision.Direct
            assertEquals("$rate Hz", profile.runsNatively(rate), routed)
        }
    }

    @Test
    fun rateLimit_resamplesDown() {
        val decision = decide(
            direct.copy(maxSampleRateHz = 96_000),
            UsbPcmRequest(192_000, 2, UsbPcmEncoding.PCM_24),
        ) as ExternalAudioRouteDecision.Direct
        assertEquals(96_000, decision.plan.outputRateHz)
    }

    @Test
    fun surround_isMixedToTheStereoDac() {
        val decision = decide(request = UsbPcmRequest(48_000, 6, UsbPcmEncoding.PCM_24)) as ExternalAudioRouteDecision.Direct
        assertTrue(decision.plan.channelMixing)
        assertEquals(2, decision.plan.format.channelCount)
        val bitPerfect = decide(
            direct.copy(bitPerfectEnabled = true, fixedOutputWarningAccepted = true),
            UsbPcmRequest(48_000, 6, UsbPcmEncoding.PCM_24),
        ) as ExternalAudioRouteDecision.Direct
        assertEquals("Mixing 6 channels to 2", bitPerfect.bitPerfectInactiveReason)
    }

    @Test
    fun convertPolicy_resamplesEvenWithResamplingOff() {
        val off = direct.copy(resampleUnsupportedRates = false)
        assertTrue(decide(off, UsbPcmRequest(352_800, 2, UsbPcmEncoding.PCM_24)) is ExternalAudioRouteDecision.Android)
        val convert = decide(
            off.copy(unsupportedFormatPolicy = UnsupportedUsbFormatPolicy.CONVERT_TO_PCM),
            UsbPcmRequest(352_800, 2, UsbPcmEncoding.PCM_24),
        ) as ExternalAudioRouteDecision.Direct
        assertEquals(176_400, convert.plan.outputRateHz)
        val stop = decide(
            off.copy(unsupportedFormatPolicy = UnsupportedUsbFormatPolicy.STOP_PLAYBACK),
            UsbPcmRequest(352_800, 2, UsbPcmEncoding.PCM_24),
        )
        assertTrue(stop is ExternalAudioRouteDecision.Stop)
    }

    @Test
    fun failedStart_followsTheFailurePolicy() {
        val failed = RoutingSession(failedDevices = mapOf("dac" to "The DAC didn't start"))
        val engineOnly = direct.copy(usbOutputMethod = UsbOutputMethod.INAMI_ENGINE)
        assertEquals(ExternalAudioRouteDecision.Android("The DAC didn't start"), decide(engineOnly, routing = failed))
        assertTrue(
            decide(engineOnly.copy(failurePolicy = ExternalAudioFailurePolicy.STOP_PLAYBACK), routing = failed) is
                ExternalAudioRouteDecision.Stop,
        )
        assertFalse(ExternalAudioRouting.directExpected(direct, state, failed))
    }

    @Test
    fun automatic_fallsBackToAndroidsUsbDriver() {
        val failed = RoutingSession(failedDevices = mapOf("dac" to "Inami's USB engine stopped"))
        assertEquals(
            ExternalAudioRouteDecision.Android("Inami's USB engine stopped", usbDriver = true),
            decide(routing = failed),
        )
        val unchecked = ExternalAudioRouting.decide(
            direct,
            state.copy(devices = listOf(dac.copy(supportLevel = UsbAudioSupportLevel.UNSUPPORTED))),
            session,
            UsbPcmRequest(44_100, 2, UsbPcmEncoding.PCM_24),
            true,
        ) as ExternalAudioRouteDecision.Android
        assertTrue(unchecked.usbDriver)
        assertTrue(
            decide(direct.copy(failurePolicy = ExternalAudioFailurePolicy.STOP_PLAYBACK), routing = failed) is
                ExternalAudioRouteDecision.Stop,
        )
        assertTrue(decide(direct.copy(fixedOutputWarningAccepted = true), dop, failed) is ExternalAudioRouteDecision.Stop)
    }

    @Test
    fun androidDriverMethod_routesThroughAndroidAndNeverDirect() {
        val driver = direct.copy(usbOutputMethod = UsbOutputMethod.ANDROID_DRIVER, fixedOutputWarningAccepted = true)
        assertEquals(ExternalAudioRouteDecision.Android(null, usbDriver = true), decide(driver))
        assertFalse(ExternalAudioRouting.directExpected(driver, state, session))
        assertFalse(ExternalAudioRouting.supportsDop(driver, state, session, 2_822_400, 2))
        assertTrue(decide(driver, dop) is ExternalAudioRouteDecision.Stop)
    }

    @Test
    fun mediaVolume_mapsToDecibelSteps() {
        assertEquals(0f, UsbSystemVolume.gainFor(0, 15))
        assertEquals(1f, UsbSystemVolume.gainFor(15, 15))
        val half = UsbSystemVolume.gainFor(5, 10)
        assertEquals(0.0316f, half, 0.001f)
        assertTrue((1..15).map { UsbSystemVolume.gainFor(it, 15) }.zipWithNext().all { (a, b) -> b > a })
    }
}
