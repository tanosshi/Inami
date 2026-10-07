package com.tanos.inami.playback.audio.dsd

import java.nio.ByteBuffer
import org.junit.Assert.assertEquals
import org.junit.Test

class DopPackerTest {
    @Test
    fun packsTwoBytesPerChannelUnderAlternatingMarkers() {
        val packer = DopPacker(channels = 2)
        // Frames: (L, R) = (0x11, 0x21), (0x12, 0x22), (0x13, 0x23), (0x14, 0x24)
        val input = ByteBuffer.wrap(byteArrayOf(0x11, 0x21, 0x12, 0x22, 0x13, 0x23, 0x14, 0x24))
        val output = ByteBuffer.allocate(packer.outputBytes(4))
        packer.pack(input, 4, output)
        output.flip()

        val words = ByteArray(output.remaining()).also(output::get)
        // Little-endian 24-bit: newer byte, older byte, marker.
        assertEquals(listOf(0x12, 0x11, 0x05, 0x22, 0x21, 0x05, 0x14, 0x13, 0xFA, 0x24, 0x23, 0xFA), words.map { it.toInt() and 0xFF })
    }

    @Test
    fun oddFrameIsCarriedIntoNextBuffer() {
        val packer = DopPacker(channels = 1)
        val first = ByteBuffer.wrap(byteArrayOf(0x01, 0x02, 0x03))
        val out1 = ByteBuffer.allocate(packer.outputBytes(3))
        packer.pack(first, 3, out1)
        assertEquals(3, out1.position())

        val second = ByteBuffer.wrap(byteArrayOf(0x04))
        val out2 = ByteBuffer.allocate(packer.outputBytes(1))
        packer.pack(second, 1, out2)
        out2.flip()
        assertEquals(listOf(0x04, 0x03, 0xFA), ByteArray(3).also(out2::get).map { it.toInt() and 0xFF })
    }

    @Test
    fun resetRestartsMarkerSequence() {
        val packer = DopPacker(channels = 1)
        packer.pack(ByteBuffer.wrap(byteArrayOf(1, 2)), 2, ByteBuffer.allocate(3))
        packer.reset()
        val out = ByteBuffer.allocate(3)
        packer.pack(ByteBuffer.wrap(byteArrayOf(3, 4)), 2, out)
        assertEquals(0x05, out.get(2).toInt() and 0xFF)
    }
}
