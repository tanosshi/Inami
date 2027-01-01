package com.tanos.inami.externalaudio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class UsbOutputPlannerTest {
    private fun format(
        alternate: Int,
        bits: Int,
        slot: Int,
        paths: List<UsbClockPath> = listOf(UsbClockPath(clockSourceId = 9)),
    ) = UsbAudioFormat(
        interfaceNumber = 1,
        alternateSetting = alternate,
        endpointAddress = 0x01,
        maximumPacketSize = 1_024,
        interval = 1,
        channelCount = 2,
        subslotSizeBytes = slot,
        bitDepth = bits,
        sampleRatesHz = emptySet(),
        usbAudioClassVersion = 0x0200,
        audioControlInterfaceNumber = 0,
        clockPaths = paths,
    )

    private fun capabilities(formats: List<UsbAudioFormat>, rates: Map<Int, Set<Int>>) = UsbAudioCapabilities(
        usbAudioClassVersion = 0x0200,
        formats = formats,
        audioControlInterfaceCount = 1,
        audioStreamingInterfaceCount = 1,
        supportsDirectPcmExperimental = true,
        clockSourceRates = rates,
    )

    @Test
    fun nativeRate_isDeliveredWithoutResampling() {
        val caps = capabilities(listOf(format(1, 24, 3)), mapOf(9 to setOf(44_100, 48_000, 96_000)))
        val plan = UsbOutputPlanner.plan(caps, UsbPcmRequest(44_100, 2, UsbPcmEncoding.PCM_24), allowResampling = true)!!

        assertFalse(plan.resampling)
        assertEquals(44_100, plan.outputRateHz)
    }

    @Test
    fun stereoUsesAWiderLayoutBeforeItIsResampled() {
        val narrow = format(4, 32, 4, emptyList()).copy(sampleRatesHz = setOf(192_000))
        val wide = format(1, 32, 4, emptyList()).copy(channelCount = 4, sampleRatesHz = setOf(44_100))
        val caps = capabilities(listOf(narrow, wide), emptyMap())
        val song = UsbPcmRequest(44_100, 2, UsbPcmEncoding.PCM_24)

        val mixed = UsbOutputPlanner.plan(caps, song, allowResampling = true, allowChannelMixing = true)!!
        assertEquals(44_100, mixed.outputRateHz)
        assertEquals(4, mixed.format.channelCount)
        assertEquals(192_000, UsbOutputPlanner.plan(caps, song, allowResampling = true)!!.outputRateHz)
    }

    @Test
    fun singleCrystalDac_resamplesToLowestRateAboveSourceWhenFamilyMissing() {
        val caps = capabilities(listOf(format(1, 24, 3)), mapOf(9 to setOf(48_000, 96_000, 192_000)))
        val plan = UsbOutputPlanner.plan(caps, UsbPcmRequest(44_100, 2, UsbPcmEncoding.PCM_16), allowResampling = true)!!

        assertTrue(plan.resampling)
        assertEquals(48_000, plan.outputRateHz)
    }

    @Test
    fun resampling_prefersSameFamilyMultiple() {
        val caps = capabilities(listOf(format(1, 24, 3)), mapOf(9 to setOf(48_000, 88_200, 96_000)))
        val plan = UsbOutputPlanner.plan(caps, UsbPcmRequest(44_100, 2, UsbPcmEncoding.PCM_24), allowResampling = true)!!

        assertEquals(88_200, plan.outputRateHz)
    }

    @Test
    fun unsupportedRate_withoutResampling_hasNoPlan() {
        val caps = capabilities(listOf(format(1, 24, 3)), mapOf(9 to setOf(48_000)))

        assertNull(UsbOutputPlanner.plan(caps, UsbPcmRequest(44_100, 2, UsbPcmEncoding.PCM_16), allowResampling = false))
    }

    @Test
    fun dualCrystalDac_routesEachFamilyToItsOscillator() {
        val paths = listOf(UsbClockPath(10, selectorId = 12, selectorPin = 1), UsbClockPath(11, selectorId = 12, selectorPin = 2))
        val caps = capabilities(
            listOf(format(1, 24, 3, paths)),
            mapOf(10 to setOf(44_100, 88_200, 176_400), 11 to setOf(48_000, 96_000, 192_000)),
        )

        val cd = UsbOutputPlanner.plan(caps, UsbPcmRequest(176_400, 2, UsbPcmEncoding.PCM_24), allowResampling = false)!!
        val hiRes = UsbOutputPlanner.plan(caps, UsbPcmRequest(96_000, 2, UsbPcmEncoding.PCM_24), allowResampling = false)!!

        assertEquals(UsbClockPath(10, 12, 1), cd.clockPath)
        assertEquals(UsbClockPath(11, 12, 2), hiRes.clockPath)
        assertTrue(caps.hasDualClockFamilies)
    }

    @Test
    fun dualCrystalDacWithoutReportedRates_usesTheClocksTheProbeFound() {
        val a = UsbClockPath(10, 12, 1)
        val b = UsbClockPath(11, 12, 2)
        val dac = format(1, 24, 4, paths = listOf(a, b))
        val probes = listOf(
            UsbAlternateProbe(dac.interfaceNumber, dac.alternateSetting, 48_000, 0, b),
            UsbAlternateProbe(dac.interfaceNumber, dac.alternateSetting, 44_100, 0, a),
        )
        val capabilities = capabilities(listOf(dac), emptyMap()).copy(alternateProbes = probes)
        fun clockFor(rate: Int) = UsbOutputPlanner.plan(
            capabilities,
            UsbPcmRequest(rate, 2, UsbPcmEncoding.PCM_16),
            allowResampling = true,
        )?.clockPath
        assertEquals(b, clockFor(96_000))
        assertEquals(a, clockFor(88_200))
    }

    @Test
    fun integerSource_prefersMatchingDepthAndFloatPrefersDeepest() {
        val formats = listOf(format(1, 16, 2), format(2, 24, 3), format(3, 32, 4))
        val caps = capabilities(formats, mapOf(9 to setOf(48_000)))

        val sixteen = UsbOutputPlanner.plan(caps, UsbPcmRequest(48_000, 2, UsbPcmEncoding.PCM_16), allowResampling = false)!!
        val twentyFour = UsbOutputPlanner.plan(caps, UsbPcmRequest(48_000, 2, UsbPcmEncoding.PCM_24), allowResampling = false)!!
        val float = UsbOutputPlanner.plan(caps, UsbPcmRequest(48_000, 2, UsbPcmEncoding.PCM_FLOAT), allowResampling = false)!!

        assertEquals(16, sixteen.format.bitDepth)
        assertEquals(24, twentyFour.format.bitDepth)
        assertEquals(32, float.format.bitDepth)
    }

    @Test
    fun rangesExpandToStandardRatesOnResolutionGrid() {
        val rates = UsbAudioNativeBridge.expandRanges(
            listOf(
                UsbAudioNativeBridge.ClockRange(44_100, 176_400, 44_100),
                UsbAudioNativeBridge.ClockRange(48_000, 48_000, 0),
            ),
        )

        // 132.3 kHz sits on the grid but is not a rate anything plays at, so it is not offered.
        assertEquals(setOf(44_100, 88_200, 176_400, 48_000), rates)
    }
}
