package com.tanos.inami.externalaudio.lab

import java.io.DataInputStream
import java.net.Socket
import java.nio.ByteBuffer
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test

/** Speaks the kernel's side of USB/IP to the fake DAC, so a broken fake is not blamed on the engine. */
class UsbIpDacServerTest {
    private val spec = DacSpec(
        vendorId = 0x1209, productId = 0x1000, highSpeed = true, uac2 = true, sync = DacSync.ASYNC_EXPLICIT, interval = 1,
        channels = 2, alternates = listOf(DacAlternate(1, 3, 24)), rates = listOf(44_100, 48_000), dualCrystal = false,
        driftPpm = 0, fault = null,
    )

    @Test
    fun audioSentOverUsbIpIsRecordedUnchanged() {
        val dac = FakeDac(spec)
        UsbIpDacServer(dac).use { server ->
            server.start()
            Socket("127.0.0.1", server.port).use { socket ->
                val input = DataInputStream(socket.getInputStream())
                val send = { message: ByteBuffer -> socket.getOutputStream().write(message.array()) }

                send(control(1, intArrayOf(0x80, 6, 0, 1, 0, 0, 18, 0), readLength = 18))
                val device = input.reply(1, bytes = 18)
                assertArrayEquals(dac.descriptors.device, device.data)

                send(control(2, intArrayOf(0x21, 1, 0, 1, 0, DacSpec.CLOCK_A, 4, 0), DacDescriptors.bytes(0x80, 0xBB, 0, 0)))
                assertEquals(0, input.reply(2, bytes = 0).status)
                assertEquals(48_000, dac.currentRate())

                send(control(3, intArrayOf(0x21, 1, 0, 1, 0, DacSpec.CLOCK_A, 4, 0), DacDescriptors.bytes(1, 0, 0, 0)))
                assertEquals("unsupported rate stalls", -32, input.reply(3, bytes = 0).status)

                send(control(4, intArrayOf(0x01, 0x0B, 1, 0, 1, 0, 0, 0)))
                assertEquals(0, input.reply(4, bytes = 0).status)

                val audio = ByteArray(72) { (it + 1).toByte() }
                send(isochronous(5, audio, packets = 2))
                val played = input.reply(5, bytes = 32)
                assertEquals(0, played.status)
                assertEquals(72, played.actualLength)
            }
            val recording = dac.recordings().single()
            assertEquals(48_000, recording.rateHz)
            assertEquals(0, recording.malformedPackets)
            assertEquals(72, recording.size)
            assertEquals(0x03020100, recording.samples().first())
            assertEquals(null, server.failure)
        }
    }

    private class Reply(val status: Int, val actualLength: Int, val data: ByteArray)

    private fun DataInputStream.reply(sequence: Int, bytes: Int): Reply {
        assertEquals(UsbIpDacServer.RET_SUBMIT, readInt())
        assertEquals(sequence, readInt())
        readFully(ByteArray(12))
        val status = readInt()
        val actual = readInt()
        readFully(ByteArray(20))
        return Reply(status, actual, ByteArray(bytes).also(::readFully))
    }

    private fun control(sequence: Int, setup: IntArray, data: ByteArray = ByteArray(0), readLength: Int = 0): ByteBuffer {
        val message = ByteBuffer.allocate(UsbIpDacServer.HEADER_BYTES + data.size)
        message.putInt(UsbIpDacServer.CMD_SUBMIT).putInt(sequence).putInt(1).putInt(if (readLength > 0) 1 else 0).putInt(0)
        message.putInt(0).putInt(maxOf(readLength, data.size)).putInt(0).putInt(0).putInt(0)
        message.put(DacDescriptors.bytes(*setup)).put(data)
        return message
    }

    private fun isochronous(sequence: Int, data: ByteArray, packets: Int): ByteBuffer {
        val size = data.size / packets
        val message = ByteBuffer.allocate(UsbIpDacServer.HEADER_BYTES + data.size + packets * 16)
        message.putInt(UsbIpDacServer.CMD_SUBMIT).putInt(sequence).putInt(1).putInt(0).putInt(DacSpec.PLAYBACK_ENDPOINT)
        message.putInt(0).putInt(data.size).putInt(0).putInt(packets).putInt(1)
        message.put(ByteArray(8)).put(data)
        for (index in 0 until packets) message.putInt(index * size).putInt(size).putInt(0).putInt(0)
        return message
    }
}
