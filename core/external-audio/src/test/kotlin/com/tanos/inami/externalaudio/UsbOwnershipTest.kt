package com.tanos.inami.externalaudio

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test

class UsbOwnershipTest {
    @Test
    fun `playback is claimed before audio control`() {
        val order = UsbClaimPlan.order(
            present = setOf(0, 1, 2),
            playback = listOf(1, 2),
            implicit = emptyList(),
            controls = listOf(0),
        )
        assertArrayEquals(intArrayOf(1, 2, 0), order)
    }

    @Test
    fun `missing and repeated interfaces are dropped`() {
        val order = UsbClaimPlan.order(
            present = setOf(0, 3),
            playback = listOf(3, 3, 9),
            implicit = listOf(9),
            controls = listOf(0),
        )
        assertArrayEquals(intArrayOf(3, 0), order)
    }

    @Test
    fun `a busy hal is not reported as an unsupported dac`() {
        val device = UsbAudioDeviceInfo(
            id = "1852:7022",
            identityStrength = UsbDeviceIdentityStrength.SESSION,
            displayName = "Test DAC",
            vendorId = 0x1852,
            productId = 0x7022,
            manufacturerName = null,
            productName = null,
            hasPermission = true,
            supportLevel = UsbAudioSupportLevel.DESCRIPTORS_PARSED,
            capabilities = UsbAudioCapabilities(
                usbAudioClassVersion = 0x0200,
                formats = emptyList(),
                audioControlInterfaceCount = 1,
                audioStreamingInterfaceCount = 1,
                supportsDirectPcmExperimental = false,
            ),
            error = ExternalAudioError.DeviceBusy,
        )

        val profile = DacSupportProfile.from(device)

        assertFalse(profile.checked)
        assertNull(profile.directUnavailableReason)
    }
}
