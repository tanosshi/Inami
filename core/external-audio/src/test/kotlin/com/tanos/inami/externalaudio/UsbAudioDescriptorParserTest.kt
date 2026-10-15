package com.tanos.inami.externalaudio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class UsbAudioDescriptorParserTest {
    private val allRates = listOf(44_100, 48_000, 88_200, 96_000, 176_400, 192_000, 352_800, 384_000)
    private val dsdRates = listOf(Dsd.DSD64_RATE_HZ, Dsd.DSD128_RATE_HZ, Dsd.DSD256_RATE_HZ)

    private fun parse(raw: ByteArray, active: Int? = null) = UsbAudioDescriptorParser.parse(raw, active).getOrThrow()

    private fun probed(raw: ByteArray, rates: Set<Int>, highSpeed: Boolean = true): UsbAudioCapabilities {
        val parsed = parse(raw)
        val clocks = parsed.formats.flatMap { it.clockPaths }.map { it.clockSourceId }.distinct()
        return parsed.copy(clockSourceRates = clocks.associateWith { rates }, highSpeed = highSpeed)
    }

    private fun device(capabilities: UsbAudioCapabilities, name: String) = UsbAudioDeviceInfo(
        id = name,
        identityStrength = UsbDeviceIdentityStrength.DESCRIPTOR,
        displayName = name,
        vendorId = capabilities.vendorId,
        productId = capabilities.productId,
        manufacturerName = null,
        productName = name,
        hasPermission = true,
        supportLevel = UsbAudioSupportLevel.PROBE_WORKS,
        capabilities = capabilities,
        error = null,
    )

    private fun plan(capabilities: UsbAudioCapabilities, rate: Int, encoding: UsbPcmEncoding, resample: Boolean = false) =
        UsbOutputPlanner.plan(capabilities, UsbPcmRequest(rate, 2, encoding), allowResampling = resample)

    private fun dopPlan(capabilities: UsbAudioCapabilities, dsdRate: Int) = UsbOutputPlanner.plan(
        capabilities,
        UsbPcmRequest(Dsd.dopRateHz(dsdRate), 2, UsbPcmEncoding.PCM_24, dop = true),
        allowResampling = false,
    )

    @Test
    fun xmosWithDsd_neverOffersTheRawDsdAlternateForPcm() {
        for (alt1Bits in listOf(24, 32)) {
            val raw = UsbDescriptorFixtures.xmosWithDsd(alt1Bits)
            val parsed = parse(raw)
            assertEquals(listOf(1, 2), parsed.formats.map { it.alternateSetting }.sorted())
            assertEquals(listOf(UsbNonPcmAlternate(1, 3, UsbNonPcmKind.RAW_DSD, 32)), parsed.nonPcmAlternates)
            assertTrue(parsed.hasNativeDsdAlternate)

            val capabilities = probed(raw, allRates.toSet())
            for (rate in allRates) {
                for (encoding in UsbPcmEncoding.entries) {
                    val plan = plan(capabilities, rate, encoding)
                    assertNotNull("$alt1Bits-bit alt 1, $rate Hz $encoding", plan)
                    plan!!
                    assertNotEquals(3, plan.format.alternateSetting)
                    assertEquals(rate, plan.outputRateHz)
                    assertEquals(0x29, plan.clockPath?.clockSourceId)
                    val expectedAlt = if (encoding == UsbPcmEncoding.PCM_16) 2 else 1
                    assertEquals("$rate Hz $encoding", expectedAlt, plan.format.alternateSetting)
                }
            }
            assertEquals(1, dopPlan(capabilities, Dsd.DSD64_RATE_HZ)?.format?.alternateSetting)
            assertEquals(1, dopPlan(capabilities, Dsd.DSD128_RATE_HZ)?.format?.alternateSetting)
            assertNull(dopPlan(capabilities, Dsd.DSD256_RATE_HZ))

            val profile = DacSupportProfile.from(device(capabilities, "K7"))
            assertTrue(profile.checked)
            assertEquals(allRates.toSet(), profile.nativeRates.keys.intersect(allRates.toSet()))
            assertEquals(alt1Bits, profile.maxBitDepth)
            assertEquals(setOf(Dsd.DSD64_RATE_HZ, Dsd.DSD128_RATE_HZ), profile.dopDsdRates)
            assertEquals("K7 can't run 705.6 kHz", profile.rateUnavailableReason(705_600))
            assertFalse(profile.resamplingEverNeeded)
            assertNull(profile.bitPerfectLimit)
        }
    }

    @Test
    fun xmosWithDsd_32BitPcmGoesToA32BitAlternate() {
        val capabilities = probed(UsbDescriptorFixtures.xmosWithDsd(alt1Bits = 32), allRates.toSet())
        val plan = plan(capabilities, 96_000, UsbPcmEncoding.PCM_32)!!
        assertEquals(1, plan.format.alternateSetting)
        assertEquals(32, plan.format.bitDepth)
    }

    @Test
    fun xmosWithoutDsd_resamplesAboveItsTopRateOnlyWhenAllowed() {
        val capabilities = probed(UsbDescriptorFixtures.xmosWithoutDsd(), allRates.filter { it <= 192_000 }.toSet())
        assertTrue(capabilities.nonPcmAlternates.isEmpty())
        for (rate in allRates) {
            for (encoding in UsbPcmEncoding.entries) {
                val native = plan(capabilities, rate, encoding)
                if (rate <= 192_000) {
                    assertEquals(rate, native?.outputRateHz)
                } else {
                    assertNull(native)
                    val resampled = plan(capabilities, rate, encoding, resample = true)!!
                    assertEquals(if (rate % 11_025 == 0) 176_400 else 192_000, resampled.outputRateHz)
                }
            }
        }
        assertEquals(setOf(Dsd.DSD64_RATE_HZ), dsdRates.filter { dopPlan(capabilities, it) != null }.toSet())
        val profile = DacSupportProfile.from(device(capabilities, "E10K-TC"))
        assertEquals("E10K-TC can't run 352.8 kHz", profile.rateUnavailableReason(352_800))
        assertTrue(profile.resamplingEverNeeded.not())
        assertEquals(setOf(Dsd.DSD64_RATE_HZ), profile.dopDsdRates)
    }

    @Test
    fun xmosWithInputs_usesImplicitFeedbackFromTheCaptureInterface() {
        val format = parse(UsbDescriptorFixtures.xmosWithInputs()).formats.single()
        assertNull(format.feedbackEndpointAddress)
        assertEquals(UsbImplicitFeedback(2, 1, 0x82, 392, 1, 8), format.implicitFeedback)
        assertEquals(1, format.syncType)
    }

    @Test
    fun uac1FullSpeed_followsDeclaredRatesAndPacketSizes() {
        val raw = UsbDescriptorFixtures.uac1FullSpeed()
        val parsed = parse(raw)
        assertEquals(0x0100, parsed.usbAudioClassVersion)
        assertEquals(listOf(2 to 24, 1 to 16), parsed.formats.map { it.alternateSetting to it.bitDepth })
        assertTrue(parsed.formats.all { it.sampleRateControl && it.syncType == 2 && it.feedbackEndpointAddress == null })
        assertEquals(3, parsed.formats.first().subslotSizeBytes)

        val capabilities = parsed.copy(highSpeed = false)
        for (rate in allRates) {
            for (encoding in UsbPcmEncoding.entries) {
                val plan = plan(capabilities, rate, encoding)
                if (rate in setOf(44_100, 48_000, 96_000)) {
                    plan!!
                    assertEquals(rate, plan.outputRateHz)
                    assertEquals(if (encoding == UsbPcmEncoding.PCM_16) 1 else 2, plan.format.alternateSetting)
                    assertNull(plan.clockPath)
                } else {
                    assertNull("$rate", plan)
                }
            }
        }
        assertTrue(dsdRates.none { dopPlan(capabilities, it) != null })
        val profile = DacSupportProfile.from(device(capabilities, "E10K"))
        assertEquals(setOf(44_100, 48_000, 96_000), profile.nativeRates.keys)
        assertEquals(24, profile.maxBitDepth)
        assertEquals("E10K has no 24-bit format at 176.4 kHz for DoP", profile.dopUnavailableReason)
        assertTrue(profile.resamplingEverNeeded)
    }

    @Test
    fun dualCrystal_routesEachFamilyThroughTheSelector() {
        val parsed = parse(UsbDescriptorFixtures.dualCrystal())
        val format = parsed.formats.single()
        assertEquals(listOf(UsbClockPath(0x0A, 0x0C, 1), UsbClockPath(0x0B, 0x0C, 2)), format.clockPaths)
        assertEquals(2, parsed.clockSelectors[0x0C]?.pins)
        assertTrue(parsed.clockSelectors[0x0C]!!.writable)
        val capabilities = parsed.copy(
            highSpeed = true,
            clockSourceRates = mapOf(
                0x0A to setOf(44_100, 88_200, 176_400, 352_800),
                0x0B to setOf(48_000, 96_000, 192_000, 384_000),
            ),
        )
        for (rate in allRates) {
            for (encoding in UsbPcmEncoding.entries) {
                val plan = plan(capabilities, rate, encoding)!!
                val expected = if (rate % 11_025 == 0) UsbClockPath(0x0A, 0x0C, 1) else UsbClockPath(0x0B, 0x0C, 2)
                assertEquals(expected, plan.clockPath)
            }
        }
        val flags = UsbAudioNativeBridge.Config.clockFlags(capabilities, format, UsbClockPath(0x0A, 0x0C, 1))
        assertTrue(flags and UsbAudioNativeBridge.Config.DESCRIBED != 0)
        assertTrue(flags and UsbAudioNativeBridge.Config.SELECTOR_WRITABLE != 0)
        assertTrue(flags and UsbAudioNativeBridge.Config.SOURCE_FREQUENCY_WRITABLE != 0)
    }

    @Test
    fun ieeeFloatAlternate_isNeverUsedForPcm() {
        val parsed = parse(UsbDescriptorFixtures.withFloatAlternate())
        assertEquals(listOf(2), parsed.formats.map { it.alternateSetting })
        assertEquals(UsbNonPcmKind.IEEE_FLOAT, parsed.nonPcmAlternates.single().kind)
        val capabilities = parsed.copy(highSpeed = true, clockSourceRates = mapOf(5 to setOf(48_000)))
        assertEquals(2, plan(capabilities, 48_000, UsbPcmEncoding.PCM_FLOAT)?.format?.alternateSetting)
    }

    @Test
    fun zeroFormatBitmap_isTreatedAsPcm() {
        val parsed = parse(UsbDescriptorFixtures.zeroFormats())
        assertEquals(1, parsed.formats.single().alternateSetting)
        assertTrue(parsed.nonPcmAlternates.isEmpty())
    }

    @Test
    fun multiConfiguration_readsOnlyTheActiveConfiguration() {
        val raw = UsbDescriptorFixtures.multiConfiguration()
        val active = parse(raw, active = 2)
        assertEquals(2, active.configurationValue)
        assertEquals(24, active.formats.single().bitDepth)
        val first = UsbAudioDescriptorParser.parse(raw, 1)
        assertTrue(first.isFailure)
        assertEquals(
            ExternalAudioError.AudioStreamingInterfaceMissing,
            (first.exceptionOrNull() as UsbDescriptorException).error,
        )
        assertTrue(UsbAudioDescriptorParser.activeDescriptorHex(raw, 2).startsWith("12010002"))
    }

    @Test
    fun truncatedOrGarbageDescriptors_failCleanly() {
        val fixtures = listOf(
            UsbDescriptorFixtures.xmosWithDsd(),
            UsbDescriptorFixtures.uac1FullSpeed(),
            UsbDescriptorFixtures.dualCrystal(),
            UsbDescriptorFixtures.xmosWithInputs(),
        )
        for (raw in fixtures) {
            for (cut in 0 until raw.size) {
                val result = UsbAudioDescriptorParser.parse(raw.copyOf(cut), null)
                result.getOrNull()?.formats?.forEach { format ->
                    assertTrue(format.bitDepth in 16..32 && format.subslotSizeBytes in 2..4)
                }
            }
        }
        val random = Random(7)
        repeat(2_000) {
            val garbage = ByteArray(random.nextInt(0, 400)).also(random::nextBytes)
            val result = UsbAudioDescriptorParser.parse(garbage, random.nextInt(0, 3))
            assertTrue(result.isFailure || result.getOrThrow().formats.isNotEmpty())
        }
        assertTrue(UsbAudioDescriptorParser.parse(ByteArray(0)).isFailure)
    }

    @Test
    fun failedProbe_rulesOutThatFamilyForTheUiAndThePlanner() {
        val capabilities = probed(UsbDescriptorFixtures.xmosWithoutDsd(), allRates.toSet()).copy(
            alternateProbes = listOf(
                UsbAlternateProbe(1, 1, 44_100, -71),
                UsbAlternateProbe(1, 1, 48_000, 0),
                UsbAlternateProbe(1, 2, 44_100, -71),
                UsbAlternateProbe(1, 2, 48_000, 0),
            ),
        )
        assertNull(plan(capabilities, 44_100, UsbPcmEncoding.PCM_24))
        assertEquals(48_000, plan(capabilities, 44_100, UsbPcmEncoding.PCM_24, resample = true)?.outputRateHz)
        val profile = DacSupportProfile.from(device(capabilities, "DAC"))
        assertFalse(profile.runsNatively(88_200))
        assertTrue(profile.runsNatively(96_000))
    }

    @Test
    fun notChecked_profileRulesNothingOut() {
        val profile = DacSupportProfile.from(null)
        assertFalse(profile.checked)
        assertTrue(allRates.all(profile::runsNatively))
        assertNull(profile.dopUnavailableReason)
        assertTrue(profile.resamplingEverNeeded)
    }

    @Test
    fun rateCap_isEnforcedByPlannerAndProfile() {
        val capabilities = probed(UsbDescriptorFixtures.xmosWithDsd(), allRates.toSet())
        val capped = UsbOutputPlanner.plan(
            capabilities,
            UsbPcmRequest(384_000, 2, UsbPcmEncoding.PCM_24),
            allowResampling = true,
            maxRateHz = 192_000,
        )!!
        assertEquals(192_000, capped.outputRateHz)
        val profile = DacSupportProfile.from(device(capabilities, "K7"), maxRateHz = 192_000)
        assertEquals("Above the 192 kHz limit", profile.rateUnavailableReason(352_800))
    }
}
