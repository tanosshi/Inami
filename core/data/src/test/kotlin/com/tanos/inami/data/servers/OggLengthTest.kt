package com.tanos.inami.data.servers

import java.nio.ByteBuffer
import java.nio.ByteOrder
import org.junit.Assert.assertEquals
import org.junit.Test

class OggLengthTest {
    private fun page(samples: Long, content: ByteArray = ByteArray(40)): ByteArray =
        ByteBuffer.allocate(28 + content.size).order(ByteOrder.LITTLE_ENDIAN)
            .put("OggS".toByteArray()).put(0).put(4).putLong(samples).put(ByteArray(14)).put(content).array()

    private fun opusHead(skipped: Int) = page(
        0,
        ByteBuffer.allocate(19).order(ByteOrder.LITTLE_ENDIAN).put("OpusHead".toByteArray()).put(1).put(2).putShort(skipped.toShort()).array(),
    )

    private fun vorbisHead(rate: Int) = page(
        0,
        ByteBuffer.allocate(30).order(ByteOrder.LITTLE_ENDIAN).put(1).put("vorbis".toByteArray()).putInt(0).put(2).putInt(rate).array(),
    )

    @Test
    fun `the last page tells the length`() {
        assertEquals(200_000L, OggLength.durationMs(opusHead(312), page(48_000) + page(48_000L * 200 + 312)))
        assertEquals(10_000L, OggLength.durationMs(vorbisHead(44_100), page(441_000)))
    }

    @Test
    fun `a file that isn't Ogg has no length`() {
        assertEquals(0L, OggLength.durationMs(ByteArray(512), page(48_000)))
        assertEquals(0L, OggLength.durationMs(opusHead(312), ByteArray(100)))
        assertEquals(0L, OggLength.durationMs(ByteArray(3), ByteArray(0)))
    }
}
