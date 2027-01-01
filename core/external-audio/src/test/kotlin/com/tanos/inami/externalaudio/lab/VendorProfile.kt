package com.tanos.inami.externalaudio.lab

/** How the host sets the sample rate. */
internal enum class RateCommand { NONE, ENDPOINT, CAPTURE_ENDPOINT, ROLAND, CLOCK }

/**
 * A DAC that speaks its maker's own protocol, written down from Linux's quirks-table.h and quirks.c a second time and on
 * purpose, so a slip in the app's VendorUsbDacs shows here.
 */
internal class VendorProfile(
    val streamingInterface: Int,
    val playbackEndpoint: Int,
    val rateCommand: RateCommand,
    val captureInterface: Int = streamingInterface,
    val captureEndpoint: Int = 0x8F,
    val described: Boolean = false,
    val clockId: Int = 0,
) {
    companion object {
        private val to96k = listOf(44_100, 48_000, 88_200, 96_000)
        private val djm = listOf(44_100, 48_000, 96_000)

        private fun dac(
            vendorId: Int,
            productId: Int,
            highSpeed: Boolean,
            profile: VendorProfile,
            rates: List<Int>,
            channels: Int,
            bytes: Int,
            capture: Int? = null,
            bits: Int = bytes * 8,
            alternates: List<DacAlternate> = listOf(DacAlternate(1, bytes, bits, captureChannels = capture)),
        ) = DacSpec(
            vendorId = vendorId, productId = productId, highSpeed = highSpeed,
            uac2 = profile.rateCommand == RateCommand.CLOCK,
            sync = if (capture != null) DacSync.ASYNC_IMPLICIT else DacSync.SYNCHRONOUS,
            interval = 1, channels = channels, alternates = alternates, rates = rates,
            dualCrystal = false, driftPpm = 0, fault = null, vendor = profile,
        )

        private fun roland(productId: Int, bytes: Int, channels: Int, capture: Int, narrow: Int) = dac(
            0x0582, productId, true, VendorProfile(0, 0x05, RateCommand.ROLAND, 1, 0x85),
            listOf(44_100, 48_000, 96_000, 192_000), channels, bytes, capture,
            alternates = listOf(44_100, 48_000, 96_000, 192_000).mapIndexed { index, rate ->
                val width = if (index == 3) narrow else channels
                DacAlternate(index + 1, bytes, bytes * 8, channels = width, captureChannels = if (index == 3) narrow else capture, onlyRates = setOf(rate))
            },
        )

        private fun pioneer(vendorId: Int, productId: Int, channels: Int, capture: Int, rates: List<Int>, command: RateCommand, endpoint: Int = 1, bytes: Int = 3) =
            dac(vendorId, productId, true, VendorProfile(0, endpoint, command, 0, if (endpoint == 1) 0x82 else 0x86), rates, channels, bytes, capture)

        private fun edirol(productId: Int, rate: Int, packetBytes: Int) = dac(
            0x0582, productId, false, VendorProfile(1, 0x01, RateCommand.NONE), listOf(rate), 2, 3,
            alternates = listOf(DacAlternate(1, 3, 24, packetBytes = packetBytes)),
        )

        private fun described(vendorId: Int, productId: Int, highSpeed: Boolean, streaming: Int, capture: Int?, rates: List<Int>) = dac(
            vendorId, productId, highSpeed,
            VendorProfile(streaming, 0x01, RateCommand.ENDPOINT, captureInterface = streaming + 1, captureEndpoint = 0x82, described = true),
            rates, 2, 3, capture,
            alternates = listOf(DacAlternate(1, 2, 16, captureChannels = capture), DacAlternate(2, 3, 24, captureChannels = capture)),
        )

        val all: List<DacSpec> = listOf(
            dac(0x0582, 0x0000, false, VendorProfile(0, 0x01, RateCommand.NONE), listOf(44_100), 4, 2),
            dac(0x0582, 0x0025, false, VendorProfile(1, 0x01, RateCommand.NONE), listOf(44_100), 2, 3),
            roland(0x0120, 3, 10, 12, 4),
            roland(0x012f, 4, 4, 6, 2),
            edirol(0x002b, 44_100, 0x120),
            edirol(0x0074, 48_000, 0x138),
            edirol(0x00a3, 48_000, 0x140),
            edirol(0x00e6, 96_000, 0x258),
            dac(0x0763, 0x2030, true, VendorProfile(2, 0x01, RateCommand.ENDPOINT, 3, 0x81), to96k, 6, 3, 4),
            dac(0x0763, 0x2031, true, VendorProfile(2, 0x01, RateCommand.ENDPOINT, 3, 0x81), to96k, 8, 3, 6),
            dac(0x0763, 0x2080, true, VendorProfile(1, 0x01, RateCommand.ENDPOINT, 2, 0x81), to96k, 8, 3, 8),
            dac(0x0763, 0x2081, true, VendorProfile(1, 0x01, RateCommand.ENDPOINT, 2, 0x81), to96k, 8, 3, 8),
            dac(0x0644, 0x8021, true, VendorProfile(1, 0x02, RateCommand.ENDPOINT), to96k, 2, 3),
            dac(0x041e, 0x0005, false, VendorProfile(1, 0x03, RateCommand.NONE), listOf(48_000), 2, 2),
            dac(0x1235, 0x0010, false, VendorProfile(0, 0x01, RateCommand.ENDPOINT), listOf(44_100, 48_000), 4, 3),
            dac(0x1235, 0x0011, false, VendorProfile(0, 0x01, RateCommand.ENDPOINT), listOf(44_100, 48_000), 4, 2),
            dac(0x1235, 0x0018, false, VendorProfile(0, 0x01, RateCommand.ENDPOINT), listOf(44_100, 48_000), 4, 3),
            dac(0x154e, 0x500e, true, VendorProfile(1, 0x01, RateCommand.NONE), listOf(48_000), 8, 3),
            dac(0x194f, 0x0301, false, VendorProfile(2, 0x01, RateCommand.ENDPOINT), listOf(44_100, 48_000), 2, 3),
            dac(0x19b5, 0x0021, false, VendorProfile(1, 0x03, RateCommand.ENDPOINT), listOf(48_000), 2, 2),
            dac(0x200c, 0x100b, true, VendorProfile(1, 0x01, RateCommand.ENDPOINT), listOf(44_100, 48_000), 4, 3),
            dac(0x2b53, 0x0023, true, VendorProfile(1, 0x01, RateCommand.CLOCK, 2, 0x82, clockId = 0x29), listOf(48_000), 2, 4, 2, bits = 24),
            dac(0x2b53, 0x0024, true, VendorProfile(1, 0x01, RateCommand.CLOCK, 2, 0x82, clockId = 0x29), listOf(96_000), 2, 4, 2, bits = 24),
            dac(0x2b53, 0x0031, true, VendorProfile(1, 0x01, RateCommand.CLOCK, 2, 0x82, clockId = 0x29), listOf(48_000, 96_000), 2, 4, 2, bits = 24),
            pioneer(0x08e4, 0x0163, 8, 8, djm, RateCommand.CAPTURE_ENDPOINT, endpoint = 5),
            pioneer(0x08e4, 0x017f, 8, 8, djm, RateCommand.CAPTURE_ENDPOINT, endpoint = 5),
            pioneer(0x08e4, 0x0191, 10, 10, listOf(44_100), RateCommand.CAPTURE_ENDPOINT),
            pioneer(0x2b73, 0x000a, 10, 12, djm, RateCommand.CAPTURE_ENDPOINT),
            pioneer(0x2b73, 0x000d, 6, 4, listOf(44_100), RateCommand.NONE),
            pioneer(0x2b73, 0x000e, 4, 2, listOf(44_100), RateCommand.NONE),
            pioneer(0x2b73, 0x0013, 8, 8, listOf(48_000), RateCommand.CAPTURE_ENDPOINT),
            pioneer(0x2b73, 0x0017, 8, 8, listOf(48_000), RateCommand.NONE),
            pioneer(0x2b73, 0x001b, 10, 12, listOf(48_000), RateCommand.NONE),
            pioneer(0x2b73, 0x001e, 4, 6, listOf(44_100), RateCommand.NONE),
            pioneer(0x2b73, 0x0023, 12, 10, listOf(44_100), RateCommand.NONE, endpoint = 5, bytes = 4),
            pioneer(0x2b73, 0x0029, 6, 6, listOf(44_100), RateCommand.NONE),
            pioneer(0x2b73, 0x0034, 12, 12, djm, RateCommand.CAPTURE_ENDPOINT),
            dac(0x2b73, 0x0037, true, VendorProfile(1, 0x01, RateCommand.CLOCK, clockId = 1), listOf(48_000), 14, 3),
            described(0x0582, 0x0159, true, 0, 2, to96k), // Roland UA-22 and its relatives
            described(0x0582, 0x0113, false, 0, 2, listOf(44_100)),
            described(0x0499, 0x1503, false, 1, null, listOf(44_100, 48_000)), // Yamaha
            described(0x0763, 0x2001, false, 4, null, listOf(44_100, 48_000)),
            described(0x0a4e, 0x2040, false, 1, null, listOf(44_100, 48_000)),
        )
    }
}
