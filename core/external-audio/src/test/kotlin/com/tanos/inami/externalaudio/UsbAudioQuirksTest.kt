package com.tanos.inami.externalaudio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class UsbAudioQuirksTest {
    @Test
    fun aDeviceRowWinsOverItsVendor() {
        assertEquals(
            UsbAudioQuirks.TENOR_FEEDBACK or UsbAudioQuirks.CONTROL_DELAY_20MS or UsbAudioQuirks.INTERFACE_DELAY,
            UsbAudioQuirks.flagsFor(0x0644, 0x8038),
        )
        assertEquals(UsbAudioQuirks.SLOW_CLOCK or UsbAudioQuirks.VALIDATE_RATES, UsbAudioQuirks.flagsFor(0x07fd, 0x0005))
        assertEquals(UsbAudioQuirks.VALIDATE_RATES, UsbAudioQuirks.flagsFor(0x07fd, 0x1234))
        assertEquals(0, UsbAudioQuirks.flagsFor(0x1209, 0x0001))
    }

    @Test
    fun focusriteAlternatesOnlyRunTheirOwnRates() {
        fun rates(alternate: Int, maximum: Int?, readable: Boolean, count: Int = 4) =
            UsbAudioQuirks.alternateRates(0x1235, 0x8213, alternate, count, maximum, readable)
        assertEquals(setOf(88_200, 96_000), rates(2, 96_000, readable = true))
        assertEquals(setOf(44_100, 48_000, 88_200, 96_000), rates(2, 96_000, readable = false))
        assertEquals(setOf(176_400, 192_000), rates(3, null, readable = true))
        assertNull(rates(1, null, readable = false))
        assertNull(rates(1, null, readable = true, count = 2))
        assertNull(UsbAudioQuirks.alternateRates(0x1209, 1, 1, 4, 96_000, true))
    }

    @Test
    fun aWideInterfaceIsPickedWhenOnlyItRunsTheSongsRate() {
        fun format(alternate: Int, channels: Int, rates: Set<Int>) = UsbAudioFormat(
            interfaceNumber = 1, alternateSetting = alternate, endpointAddress = 1, maximumPacketSize = 1_024, interval = 1,
            channelCount = channels, subslotSizeBytes = 4, bitDepth = 24, sampleRatesHz = rates, usbAudioClassVersion = 0x0200,
        )
        val capabilities = UsbAudioCapabilities(
            0x0200,
            listOf(format(1, 20, setOf(44_100, 48_000)), format(2, 10, setOf(88_200, 96_000))),
            1, 1, false, highSpeed = true,
        )
        val request = UsbPcmRequest(48_000, 2, UsbPcmEncoding.PCM_24)
        val plan = UsbOutputPlanner.plan(capabilities, request, allowResampling = true, allowChannelMixing = true)!!
        assertEquals(1 to 48_000, plan.format.alternateSetting to plan.outputRateHz)
    }
}
