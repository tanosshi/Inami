package com.tanos.inami.externalaudio

/**
 * DACs that stream audio over their maker's own USB class instead of the USB Audio Class, ported from Linux
 * (quirks-table.h, implicit.c). Some still carry standard format descriptors; the rest need their formats listed here.
 */
internal object VendorUsbDacs {
    const val CLASS_VENDOR = 0xff

    /** One playback format the descriptors do not (or wrongly) describe. */
    class FixedFormat(
        val interfaceNumber: Int,
        val alternateSetting: Int,
        val endpointAddress: Int,
        val channelCount: Int,
        val subslotBytes: Int,
        val bitDepth: Int,
        val ratesHz: Set<Int>,
        val rateControl: Boolean,
        /** UAC2 clock source that runs this format; null on interfaces without one. */
        val clockSourceId: Int? = null,
        val capture: Capture? = null,
    )

    /** The recording stream that carries the DAC's clock; [always] when its descriptors do not say so themselves. */
    class Capture(val interfaceNumber: Int, val endpointAddress: Int, val frameBytes: Int, val always: Boolean = false)

    private val CD_DVD = setOf(44_100, 48_000)
    private val TO_96K = setOf(44_100, 48_000, 88_200, 96_000)
    private val DJM_RATES = setOf(44_100, 48_000, 96_000)

    private fun id(vendorId: Int, productId: Int) = (vendorId shl 16) or productId

    private fun format(
        interfaceNumber: Int,
        endpoint: Int,
        channels: Int,
        bytes: Int,
        rates: Set<Int>,
        rateControl: Boolean = false,
        alternate: Int = 1,
        bits: Int = bytes * 8,
        clock: Int? = null,
        capture: Capture? = null,
    ) = FixedFormat(interfaceNumber, alternate, endpoint, channels, bytes, bits, rates, rateControl, clock, capture)

    /** Playback and recording share one interface on Pioneer mixers and controllers. */
    private fun pioneer(
        channels: Int,
        captureChannels: Int,
        rates: Set<Int>,
        rateControl: Boolean = false,
        endpoint: Int = 0x01,
        bytes: Int = 3,
    ) = listOf(
        format(
            0, endpoint, channels, bytes, rates, rateControl,
            capture = Capture(0, (endpoint + 1) or 0x80, captureChannels * bytes),
        ),
    )

    private fun rolandCapture(bytes: Int, channels: Int, captureChannels: Int, narrow: Int) =
        listOf(44_100, 48_000, 96_000, 192_000).mapIndexed { index, rate ->
            val last = index == 3
            format(
                0, 0x05, if (last) narrow else channels, bytes, setOf(rate), alternate = index + 1,
                capture = Capture(1, 0x85, (if (last) narrow else captureChannels) * bytes),
            )
        }

    private val fixed: Map<Int, List<FixedFormat>> = mapOf(
        id(0x0582, 0x0000) to listOf(format(0, 0x01, 4, 2, setOf(44_100))), // Roland UA-100
        id(0x0582, 0x0025) to listOf(format(1, 0x01, 2, 3, setOf(44_100))), // Edirol UA-20
        id(0x0582, 0x0120) to rolandCapture(bytes = 3, channels = 10, captureChannels = 12, narrow = 4), // OCTA-CAPTURE
        id(0x0582, 0x012f) to rolandCapture(bytes = 4, channels = 4, captureChannels = 6, narrow = 2), // QUAD-CAPTURE
        // M-Audio Fast Track C400, C600, Ultra and Ultra 8R
        id(0x0763, 0x2030) to listOf(format(2, 0x01, 6, 3, TO_96K, true, capture = Capture(3, 0x81, 12, always = true))),
        id(0x0763, 0x2031) to listOf(format(2, 0x01, 8, 3, TO_96K, true, capture = Capture(3, 0x81, 18, always = true))),
        id(0x0763, 0x2080) to listOf(format(1, 0x01, 8, 3, TO_96K, true, capture = Capture(2, 0x81, 24, always = true))),
        id(0x0763, 0x2081) to listOf(format(1, 0x01, 8, 3, TO_96K, true, capture = Capture(2, 0x81, 24, always = true))),
        id(0x041e, 0x0005) to listOf(format(1, 0x03, 2, 2, setOf(48_000))), // Creative BT-D1
        id(0x0644, 0x8021) to listOf(format(1, 0x02, 2, 3, TO_96K, true)), // Tascam US-122 MKII
        id(0x1235, 0x0010) to listOf(format(0, 0x01, 4, 3, CD_DVD, true)), // Focusrite Saffire 6 USB
        id(0x1235, 0x0011) to listOf(format(0, 0x01, 4, 2, CD_DVD, true)), // Novation UltraNova
        id(0x1235, 0x0018) to listOf(format(0, 0x01, 4, 3, CD_DVD, true)), // Novation Twitch
        id(0x154e, 0x500e) to listOf(format(1, 0x01, 8, 3, setOf(48_000))), // Denon DN-X1600
        id(0x194f, 0x0301) to listOf(format(2, 0x01, 2, 3, CD_DVD, true)), // PreSonus AudioBox USB
        id(0x19b5, 0x0021) to listOf(format(1, 0x03, 2, 2, setOf(48_000), true)), // Bowers & Wilkins PX
        id(0x200c, 0x100b) to listOf(format(1, 0x01, 4, 3, CD_DVD, true)), // Reloop Play
        // Fiero SC-01, one ID per firmware
        id(0x2b53, 0x0023) to listOf(fiero(setOf(48_000))),
        id(0x2b53, 0x0024) to listOf(fiero(setOf(96_000))),
        id(0x2b53, 0x0031) to listOf(fiero(setOf(48_000, 96_000))),
        // Pioneer DJ mixers and controllers
        id(0x08e4, 0x0163) to pioneer(8, 8, DJM_RATES, rateControl = true, endpoint = 0x05), // DJM-850
        id(0x08e4, 0x017f) to pioneer(8, 8, DJM_RATES, rateControl = true, endpoint = 0x05), // DJM-750
        id(0x08e4, 0x0191) to pioneer(10, 10, setOf(44_100), rateControl = true), // DDJ-SZ
        id(0x2b73, 0x000a) to pioneer(10, 12, DJM_RATES, rateControl = true), // DJM-900NXS2
        id(0x2b73, 0x000d) to pioneer(6, 4, setOf(44_100)),
        id(0x2b73, 0x000e) to pioneer(4, 2, setOf(44_100)),
        id(0x2b73, 0x0013) to pioneer(8, 8, setOf(48_000), rateControl = true), // DJM-450
        id(0x2b73, 0x0017) to pioneer(8, 8, setOf(48_000)),
        id(0x2b73, 0x001b) to pioneer(10, 12, setOf(48_000)),
        id(0x2b73, 0x001e) to pioneer(4, 6, setOf(44_100)),
        id(0x2b73, 0x0023) to pioneer(12, 10, setOf(44_100), endpoint = 0x05, bytes = 4),
        id(0x2b73, 0x0029) to pioneer(6, 6, setOf(44_100)),
        id(0x2b73, 0x0034) to pioneer(12, 12, DJM_RATES, rateControl = true), // DJM-V10
        id(0x2b73, 0x0037) to listOf(format(1, 0x01, 14, 3, setOf(48_000), true, clock = 1)),
        id(0x2b73, 0x003c) to pioneer(10, 12, DJM_RATES),
    )

    private fun fiero(rates: Set<Int>) =
        format(1, 0x01, 2, 4, rates, true, bits = 24, clock = 0x29, capture = Capture(2, 0x82, 8))

    /** Edirol UA-700, UA-25, UA-4FX and UA-25EX: 24-bit stereo whose rate switch shows only in the packet size. */
    private val edirolUa = setOf(id(0x0582, 0x002b), id(0x0582, 0x0074), id(0x0582, 0x00a3), id(0x0582, 0x00e6))

    private val describedVendors = setOf(0x0499, 0x0582) // Yamaha and Roland
    private val describedDevices = setOf(
        id(0x0763, 0x2001), // M-Audio Quattro
        id(0x0763, 0x200d), // M-Audio OmniStudio
        id(0x0763, 0x2019), // M-Audio Ozone Academic
        id(0x0763, 0x2084), // M-Audio Venom
        id(0x0a4e, 0x2040), // Steinberg MI2
        id(0x0a4e, 0x4040), // Steinberg MI4
    )

    fun fixedFormats(vendorId: Int, productId: Int): List<FixedFormat> = fixed[id(vendorId, productId)].orEmpty()

    fun isEdirolUa(vendorId: Int, productId: Int): Boolean = id(vendorId, productId) in edirolUa

    fun edirolUaRateHz(maximumPacketSize: Int): Int? = when (maximumPacketSize) {
        0x120 -> 44_100
        0x138, 0x140 -> 48_000
        0x258, 0x260 -> 96_000
        else -> null
    }

    /** Whether the vendor-class interfaces of this device carry standard audio descriptors. */
    fun describesVendorClass(vendorId: Int, productId: Int): Boolean =
        vendorId in describedVendors || id(vendorId, productId) in describedDevices

    fun isKnown(vendorId: Int, productId: Int): Boolean =
        id(vendorId, productId) in fixed || isEdirolUa(vendorId, productId) || describesVendorClass(vendorId, productId)
}
