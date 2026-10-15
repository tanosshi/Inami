package com.tanos.inami.externalaudio

import java.io.ByteArrayOutputStream

class DescriptorBytes {
    private val out = ByteArrayOutputStream()
    private var configuration: ByteArrayOutputStream? = null

    private fun target() = configuration ?: out

    private fun put(vararg values: Int) {
        val body = values.map { it.toByte() }.toByteArray()
        target().write(body.size + 1)
        target().write(body)
    }

    fun device(vendorId: Int, productId: Int, bcdDevice: Int = 0x0100) = apply {
        put(0x01, 0x00, 0x02, 0xEF, 0x02, 0x01, 64, vendorId and 0xff, vendorId shr 8, productId and 0xff, productId shr 8, bcdDevice and 0xff, bcdDevice shr 8, 1, 2, 3, 1)
    }

    fun configuration(value: Int, block: DescriptorBytes.() -> Unit) = apply {
        val children = ByteArrayOutputStream()
        configuration = children
        block()
        configuration = null
        val total = children.size() + 9
        out.write(byteArrayOf(9, 0x02, (total and 0xff).toByte(), (total shr 8).toByte(), 4, value.toByte(), 0, 0x80.toByte(), 50))
        out.write(children.toByteArray())
    }

    fun iface(number: Int, alternate: Int, endpoints: Int, subclass: Int, protocol: Int, interfaceClass: Int = 0x01) =
        apply { put(0x04, number, alternate, endpoints, interfaceClass, subclass, protocol, 0) }

    fun acHeader(bcd: Int) = apply { put(0x24, 0x01, bcd and 0xff, bcd shr 8, 0x00, 0x40, 0x00) }

    fun clockSource(id: Int, attributes: Int = 0x03, controls: Int = 0x07) = apply { put(0x24, 0x0A, id, attributes, controls, 0, 0) }

    fun clockSelector(id: Int, inputs: List<Int>, controls: Int = 0x03) =
        apply { put(0x24, 0x0B, id, inputs.size, *inputs.toIntArray(), controls, 0) }

    fun inputTerminal2(id: Int, clock: Int) = apply { put(0x24, 0x02, id, 0x01, 0x01, 0x00, clock, 2, 0, 0, 0, 0, 0, 0, 0, 0, 0) }

    fun inputTerminal1(id: Int) = apply { put(0x24, 0x02, id, 0x01, 0x01, 0x00, 2, 3, 0, 0, 0) }

    fun asGeneral2(terminal: Int, formats: Long, channels: Int = 2) = apply {
        put(
            0x24, 0x01, terminal, 0x00, 0x01,
            (formats and 0xff).toInt(), ((formats shr 8) and 0xff).toInt(), ((formats shr 16) and 0xff).toInt(), ((formats shr 24) and 0xff).toInt(),
            channels, 0x03, 0, 0, 0, 0,
        )
    }

    fun formatType2(slot: Int, bits: Int) = apply { put(0x24, 0x02, 0x01, slot, bits) }

    fun asGeneral1(terminal: Int, tag: Int = 1) = apply { put(0x24, 0x01, terminal, 1, tag and 0xff, tag shr 8) }

    fun formatType1(channels: Int, slot: Int, bits: Int, rates: List<Int>) = apply {
        put(0x24, 0x02, 0x01, channels, slot, bits, rates.size, *rates.flatMap { listOf(it and 0xff, (it shr 8) and 0xff, it shr 16) }.toIntArray())
    }

    fun endpoint(address: Int, attributes: Int, maxPacket: Int, interval: Int, audioClass: Boolean = false) = apply {
        if (audioClass) {
            put(0x05, address, attributes, maxPacket and 0xff, maxPacket shr 8, interval, 0, 0)
        } else {
            put(0x05, address, attributes, maxPacket and 0xff, maxPacket shr 8, interval)
        }
    }

    fun csEndpoint(attributes: Int) = apply { put(0x25, 0x01, attributes, 0x00, 0x00, 0x00) }

    fun bytes(): ByteArray = out.toByteArray()
}

object UsbDescriptorFixtures {
    const val PCM = 0x00000001L
    const val IEEE_FLOAT = 0x00000004L
    const val RAW_DATA = 0x80000000L
    const val ASYNC_DATA = 0x05
    const val ADAPTIVE_DATA = 0x09
    const val SYNC_DATA = 0x0D
    const val FEEDBACK = 0x11
    const val IMPLICIT_ASYNC = 0x25

    /** XMOS lib_xua default with native DSD: alt 1 24- or 32-bit PCM in 4 bytes, alt 2 16-bit, alt 3 raw DSD (FiiO K7-like). */
    fun xmosWithDsd(alt1Bits: Int = 24) = DescriptorBytes()
        .device(0x2972, 0x0047)
        .configuration(1) {
            iface(0, 0, 0, 0x01, 0x20)
            acHeader(0x0200)
            clockSource(0x29)
            inputTerminal2(0x02, 0x29)
            iface(1, 0, 0, 0x02, 0x20)
            xmosAlternate(1, PCM, 4, alt1Bits)
            xmosAlternate(2, PCM, 2, 16)
            xmosAlternate(3, RAW_DATA, 4, 32)
        }.bytes()

    fun xmosWithoutDsd() = DescriptorBytes()
        .device(0x2972, 0x0010)
        .configuration(1) {
            iface(0, 0, 0, 0x01, 0x20)
            acHeader(0x0200)
            clockSource(0x29)
            inputTerminal2(0x02, 0x29)
            iface(1, 0, 0, 0x02, 0x20)
            xmosAlternate(1, PCM, 4, 24)
            xmosAlternate(2, PCM, 2, 16)
        }.bytes()

    private fun DescriptorBytes.xmosAlternate(alternate: Int, formats: Long, slot: Int, bits: Int) {
        iface(1, alternate, 2, 0x02, 0x20)
        asGeneral2(0x02, formats)
        formatType2(slot, bits)
        endpoint(0x01, ASYNC_DATA, (384_000 / 8_000 + 1) * 2 * slot, 1)
        csEndpoint(0x00)
        endpoint(0x81, FEEDBACK, 4, 4)
    }

    /** XMOS with USB inputs: playback has no feedback endpoint and is paced by interface 2's capture stream. */
    fun xmosWithInputs() = DescriptorBytes()
        .device(0x20b1, 0x3008)
        .configuration(1) {
            iface(0, 0, 0, 0x01, 0x20)
            acHeader(0x0200)
            clockSource(0x29)
            inputTerminal2(0x02, 0x29)
            inputTerminal2(0x05, 0x29)
            iface(1, 0, 0, 0x02, 0x20)
            iface(1, 1, 1, 0x02, 0x20)
            asGeneral2(0x02, PCM)
            formatType2(4, 24)
            endpoint(0x01, IMPLICIT_ASYNC, 392, 1)
            csEndpoint(0x00)
            iface(2, 0, 0, 0x02, 0x20)
            iface(2, 1, 1, 0x02, 0x20)
            asGeneral2(0x05, PCM)
            formatType2(4, 24)
            endpoint(0x82, IMPLICIT_ASYNC, 392, 1)
            csEndpoint(0x00)
        }.bytes()

    /** UAC1 full speed, adaptive (TE7022 / original FiiO E10K-like): 16-bit in 2 bytes and 24-bit in 3 bytes. */
    fun uac1FullSpeed() = DescriptorBytes()
        .device(0x1852, 0x7022)
        .configuration(1) {
            iface(0, 0, 0, 0x01, 0x00)
            acHeader(0x0100)
            inputTerminal1(0x01)
            iface(1, 0, 0, 0x02, 0x00)
            iface(1, 1, 1, 0x02, 0x00)
            asGeneral1(0x01)
            formatType1(2, 2, 16, listOf(44_100, 48_000, 96_000))
            endpoint(0x01, ADAPTIVE_DATA, 388, 1, audioClass = true)
            csEndpoint(0x01)
            iface(1, 2, 1, 0x02, 0x00)
            asGeneral1(0x01)
            formatType1(2, 3, 24, listOf(44_100, 48_000, 96_000))
            endpoint(0x01, ADAPTIVE_DATA, 582, 1, audioClass = true)
            csEndpoint(0x01)
        }.bytes()

    /** UAC2 dual crystal: sources 0x0A (44.1 kHz family) and 0x0B (48 kHz family) behind a 2-pin selector 0x0C. */
    fun dualCrystal() = DescriptorBytes()
        .device(0x152a, 0x8750)
        .configuration(1) {
            iface(0, 0, 0, 0x01, 0x20)
            acHeader(0x0200)
            clockSource(0x0A)
            clockSource(0x0B)
            clockSelector(0x0C, listOf(0x0A, 0x0B))
            inputTerminal2(0x02, 0x0C)
            iface(1, 0, 0, 0x02, 0x20)
            iface(1, 1, 2, 0x02, 0x20)
            asGeneral2(0x02, PCM)
            formatType2(4, 32)
            endpoint(0x01, ASYNC_DATA, 392, 1)
            csEndpoint(0x00)
            endpoint(0x81, FEEDBACK, 4, 4)
        }.bytes()

    fun withFloatAlternate() = uac2Single(listOf(IEEE_FLOAT to (4 to 32), PCM to (3 to 24)))

    /** bmFormats left at 0, which Linux treats as PCM. */
    fun zeroFormats() = uac2Single(listOf(0L to (4 to 24)))

    private fun uac2Single(alternates: List<Pair<Long, Pair<Int, Int>>>) = DescriptorBytes()
        .device(0x1234, 0x5678)
        .configuration(1) {
            iface(0, 0, 0, 0x01, 0x20)
            acHeader(0x0200)
            clockSource(0x05)
            inputTerminal2(0x02, 0x05)
            iface(1, 0, 0, 0x02, 0x20)
            alternates.forEachIndexed { index, (formats, layout) ->
                iface(1, index + 1, 1, 0x02, 0x20)
                asGeneral2(0x02, formats)
                formatType2(layout.first, layout.second)
                endpoint(0x01, SYNC_DATA, (192_000 / 8_000) * 2 * layout.first, 1)
                csEndpoint(0x00)
            }
        }.bytes()

    /** Configuration 1 has no audio; configuration 2 (the active one) is a UAC2 DAC. */
    fun multiConfiguration() = DescriptorBytes()
        .device(0x0d8c, 0x0016)
        .configuration(1) {
            iface(0, 0, 1, 0x00, 0x00, interfaceClass = 0xFF)
            endpoint(0x81, 0x02, 64, 0)
        }
        .configuration(2) {
            iface(0, 0, 0, 0x01, 0x20)
            acHeader(0x0200)
            clockSource(0x05)
            inputTerminal2(0x02, 0x05)
            iface(1, 0, 0, 0x02, 0x20)
            iface(1, 1, 1, 0x02, 0x20)
            asGeneral2(0x02, PCM)
            formatType2(3, 24)
            endpoint(0x01, SYNC_DATA, 144, 1)
            csEndpoint(0x00)
        }.bytes()
}
