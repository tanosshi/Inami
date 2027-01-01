package com.tanos.inami.externalaudio.lab

import java.io.ByteArrayOutputStream

/**
 * Complete descriptors for a [DacSpec]. They must satisfy the kernel's own snd-usb-audio as well as Inami's parser,
 * because both read them when the DAC is attached.
 */
internal class DacDescriptors(private val spec: DacSpec) {
    val device: ByteArray = bytes(
        18, 0x01, 0x00, 0x02,
        if (spec.uac2) 0xEF else 0, if (spec.uac2) 0x02 else 0, if (spec.uac2) 0x01 else 0,
        64, lo(spec.vendorId), hi(spec.vendorId), lo(spec.productId), hi(spec.productId), 0x00, 0x01, 1, 2, 3, 1,
    )

    private val interfaceCount = if (spec.sync == DacSync.ASYNC_IMPLICIT) 3 else 2

    val configuration: ByteArray = spec.vendor?.let(::vendorConfiguration) ?: run {
        val body = ByteArrayOutputStream()
        if (spec.uac2) body.write(bytes(8, 0x0B, 0, interfaceCount, 0x01, 0x00, 0x20, 0))
        body.write(control())
        body.write(streaming(DacSpec.STREAMING_INTERFACE, capture = false))
        if (spec.sync == DacSync.ASYNC_IMPLICIT) body.write(streaming(DacSpec.CAPTURE_INTERFACE, capture = true))
        val total = body.size() + 9
        bytes(9, 0x02, lo(total), hi(total), interfaceCount, 1, 0, 0x80, 50) + body.toByteArray()
    }

    private fun vendorConfiguration(vendor: VendorProfile): ByteArray {
        val body = ByteArrayOutputStream()
        val interfaces = maxOf(vendor.streamingInterface, vendor.captureInterface) + 1
        for (number in 0 until interfaces) {
            body.write(bytes(9, 0x04, number, 0, 0, 0xFF, 0x02, 0x02, 0))
            val plays = number == vendor.streamingInterface
            val records = number == vendor.captureInterface && spec.sync == DacSync.ASYNC_IMPLICIT
            if (!plays && !records) continue
            for (alternate in spec.alternates) {
                body.write(bytes(9, 0x04, number, alternate.number, if (plays && records) 2 else 1, 0xFF, 0x02, 0x02, 0))
                if (vendor.described) body.write(format1(1, alternate))
                if (plays) body.write(vendorEndpoint(vendor.playbackEndpoint, spec.packetPayload(alternate), capture = false))
                if (records) {
                    val payload = spec.packetPayload(alternate, alternate.captureChannels ?: spec.channels)
                    body.write(vendorEndpoint(vendor.captureEndpoint, payload, capture = true))
                }
            }
        }
        val total = body.size() + 9
        return bytes(9, 0x02, lo(total), hi(total), interfaces, 1, 0, 0x80, 50) + body.toByteArray()
    }

    private fun vendorEndpoint(address: Int, payload: Int, capture: Boolean): ByteArray {
        val asynchronous = capture || spec.sync == DacSync.ASYNC_IMPLICIT
        val endpoint = bytes(7, 0x05, address, if (asynchronous) 0x05 else 0x0D, lo(payload), hi(payload), spec.interval)
        return if (spec.vendor?.described == true) endpoint + bytes(7, 0x25, 0x01, 0x01, 0, 0, 0) else endpoint
    }

    val raw: ByteArray get() = device + configuration

    fun string(index: Int): ByteArray? {
        val text = when (index) {
            0 -> return bytes(4, 0x03, 0x09, 0x04)
            1 -> "Inami Lab"
            2 -> "Fake DAC"
            3 -> "lab"
            else -> return null
        }
        val encoded = text.toByteArray(Charsets.UTF_16LE)
        return bytes(encoded.size + 2, 0x03) + encoded
    }

    private fun control(): ByteArray {
        val units = if (spec.uac2) controlUnits2() else controlUnits1()
        val protocol = if (spec.uac2) 0x20 else 0
        val header = if (spec.uac2) {
            val total = units.size + 9
            bytes(9, 0x24, 0x01, 0x00, 0x02, 0x08, lo(total), hi(total), 0)
        } else {
            val total = units.size + 9
            bytes(9, 0x24, 0x01, 0x00, 0x01, lo(total), hi(total), 1, DacSpec.STREAMING_INTERFACE)
        }
        return bytes(9, 0x04, DacSpec.CONTROL_INTERFACE, 0, 0, 0x01, 0x01, protocol, 0) + header + units
    }

    private fun controlUnits2(): ByteArray {
        val clock = if (spec.dualCrystal) DacSpec.CLOCK_SELECTOR else DacSpec.CLOCK_A
        val attributes = if (spec.fixedClock) 0x01 else 0x03
        val controls = if (spec.fixedClock) 0x05 else 0x07
        val mask = channelMask()
        var units = bytes(8, 0x24, 0x0A, DacSpec.CLOCK_A, attributes, controls, 0, 0)
        if (spec.dualCrystal) {
            units += bytes(8, 0x24, 0x0A, DacSpec.CLOCK_B, attributes, controls, 0, 0)
            units += bytes(9, 0x24, 0x0B, DacSpec.CLOCK_SELECTOR, 2, DacSpec.CLOCK_A, DacSpec.CLOCK_B, 0x03, 0)
        }
        units += bytes(17, 0x24, 0x02, DacSpec.INPUT_TERMINAL, 0x01, 0x01, 0, clock, spec.channels, *mask, 0, 0, 0, 0)
        // Mute and volume on the master channel only.
        units += bytes(6 + (spec.channels + 1) * 4, 0x24, 0x06, DacSpec.FEATURE_UNIT, DacSpec.INPUT_TERMINAL, 0x0F, 0, 0, 0) +
            ByteArray(spec.channels * 4 + 1)
        units += bytes(12, 0x24, 0x03, DacSpec.OUTPUT_TERMINAL, 0x02, 0x03, 0, DacSpec.FEATURE_UNIT, clock, 0, 0, 0)
        if (spec.sync == DacSync.ASYNC_IMPLICIT) {
            units += bytes(17, 0x24, 0x02, DacSpec.CAPTURE_INPUT_TERMINAL, 0x03, 0x06, 0, clock, spec.channels, *mask, 0, 0, 0, 0)
            units += bytes(12, 0x24, 0x03, DacSpec.CAPTURE_OUTPUT_TERMINAL, 0x01, 0x01, 0, DacSpec.CAPTURE_INPUT_TERMINAL, clock, 0, 0, 0)
        }
        return units
    }

    private fun controlUnits1(): ByteArray =
        bytes(12, 0x24, 0x02, DacSpec.INPUT_TERMINAL, 0x01, 0x01, 0, spec.channels, 0x03, 0x00, 0, 0) +
            bytes(7 + spec.channels + 1, 0x24, 0x06, DacSpec.FEATURE_UNIT, DacSpec.INPUT_TERMINAL, 1, 0x03) +
            ByteArray(spec.channels + 1) +
            bytes(9, 0x24, 0x03, DacSpec.OUTPUT_TERMINAL, 0x02, 0x03, 0, DacSpec.FEATURE_UNIT, 0)

    private fun streaming(number: Int, capture: Boolean): ByteArray {
        val protocol = if (spec.uac2) 0x20 else 0
        var result = bytes(9, 0x04, number, 0, 0, 0x01, 0x02, protocol, 0)
        for (alternate in spec.alternates) {
            val feedback = !capture && spec.sync == DacSync.ASYNC_EXPLICIT
            result += bytes(9, 0x04, number, alternate.number, if (feedback) 2 else 1, 0x01, 0x02, protocol, 0)
            val terminal = if (capture) DacSpec.CAPTURE_OUTPUT_TERMINAL else DacSpec.INPUT_TERMINAL
            result += if (spec.uac2) format2(terminal, alternate) else format1(terminal, alternate)
            result += dataEndpoint(alternate, capture)
            if (feedback) {
                result += if (spec.highSpeed) {
                    bytes(7, 0x05, DacSpec.FEEDBACK_ENDPOINT, 0x11, 4, 0, FEEDBACK_INTERVAL)
                } else if (spec.uac2) {
                    bytes(7, 0x05, DacSpec.FEEDBACK_ENDPOINT, 0x11, 4, 0, 1)
                } else {
                    bytes(9, 0x05, DacSpec.FEEDBACK_ENDPOINT, 0x01, 3, 0, 1, 1, 0)
                }
            }
        }
        return result
    }

    private fun format2(terminal: Int, alternate: DacAlternate): ByteArray {
        val formats = when (alternate.kind) {
            AlternateKind.PCM -> intArrayOf(1, 0, 0, 0)
            AlternateKind.IEEE_FLOAT -> intArrayOf(4, 0, 0, 0)
            AlternateKind.RAW_DSD -> intArrayOf(0, 0, 0, 0x80)
        }
        return bytes(16, 0x24, 0x01, terminal, 0, 0x01, *formats, spec.channels, *channelMask(), 0) +
            bytes(6, 0x24, 0x02, 0x01, alternate.subslotBytes, alternate.bits)
    }

    private fun format1(terminal: Int, alternate: DacAlternate): ByteArray {
        val rates = spec.rates.filter { it <= alternate.maximumRate }
        return bytes(7, 0x24, 0x01, terminal, 1, 0x01, 0x00) +
            bytes(
                8 + rates.size * 3, 0x24, 0x02, 0x01, spec.channels, alternate.subslotBytes, alternate.bits, rates.size,
                *rates.flatMap { listOf(lo(it), hi(it), (it shr 16) and 0xff) }.toIntArray(),
            )
    }

    private fun dataEndpoint(alternate: DacAlternate, capture: Boolean): ByteArray {
        val address = if (capture) DacSpec.CAPTURE_ENDPOINT else DacSpec.PLAYBACK_ENDPOINT
        val attributes = when {
            capture -> 0x25
            spec.sync == DacSync.ADAPTIVE -> 0x09
            spec.sync == DacSync.SYNCHRONOUS -> 0x0D
            else -> 0x05
        }
        val payload = spec.packetPayload(alternate)
        val transactions = (payload + 1_023) / 1_024
        val size = (payload + transactions - 1) / transactions or ((transactions - 1) shl 11)
        return if (spec.uac2) {
            bytes(7, 0x05, address, attributes, lo(size), hi(size), spec.interval) + bytes(8, 0x25, 0x01, 0, 0, 0, 0, 0)
        } else {
            val feedback = if (spec.sync == DacSync.ASYNC_EXPLICIT) DacSpec.FEEDBACK_ENDPOINT else 0
            bytes(9, 0x05, address, attributes, lo(size), hi(size), spec.interval, 0, feedback) + bytes(7, 0x25, 0x01, 0x01, 0, 0, 0)
        }
    }

    private fun channelMask(): IntArray = intArrayOf(if (spec.channels == 2) 0x03 else 0, 0, 0, 0)

    companion object {
        const val FEEDBACK_INTERVAL = 4

        private fun lo(value: Int) = value and 0xff
        private fun hi(value: Int) = (value shr 8) and 0xff
        fun bytes(vararg values: Int): ByteArray = ByteArray(values.size) { values[it].toByte() }
    }
}
