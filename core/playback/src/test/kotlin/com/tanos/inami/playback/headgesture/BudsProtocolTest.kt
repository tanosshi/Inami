package com.tanos.inami.playback.headgesture

import com.tanos.inami.model.BudSide
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class BudsProtocolTest {

    @Test
    fun `attach keep-alive and detach encode to the recorded bytes`() {
        assertArrayEquals(hex("fd 04 00 7c 01 15 5d dd"), BudsProtocol.encodeFrame(BudsProtocol.MSG_SET_SPATIAL_AUDIO, byteArrayOf(1)))
        assertArrayEquals(hex("fd 04 00 c3 00 07 43 dd"), BudsProtocol.spatialControl(BudsProtocol.CONTROL_ATTACH))
        assertArrayEquals(hex("fd 04 00 c3 04 83 03 dd"), BudsProtocol.spatialControl(BudsProtocol.CONTROL_KEEP_ALIVE))
        assertArrayEquals(hex("fd 04 00 c3 01 26 53 dd"), BudsProtocol.spatialControl(BudsProtocol.CONTROL_DETACH))
        assertArrayEquals(hex("fd 04 00 7c 00 34 4d dd"), BudsProtocol.encodeFrame(BudsProtocol.MSG_SET_SPATIAL_AUDIO, byteArrayOf(0)))
    }

    @Test
    fun `GRV frame decodes to the recorded quaternion`() {
        val frames = read(hex(GRV))
        assertEquals(1, frames.size)
        val frame = frames.single()
        assertEquals(BudsProtocol.MSG_SPATIAL_DATA, frame.id)
        assertEquals(38, frame.payload.size)
        assertEquals(1, frame.sequence)
        val q = requireNotNull(BudsProtocol.parseGrv(frame.payload))
        assertEquals(0.5681, q.x, 1e-3)
        assertEquals(-0.7498, q.y, 1e-3)
        assertEquals(0.3389, q.z, 1e-3)
        assertEquals(0.0005, q.w, 1e-3)
    }

    @Test
    fun `gyro bias event decodes`() {
        val frame = read(hex("fd 06 94 c2 26 01 01 ba 49 dd")).single()
        assertEquals(BudsProtocol.MSG_SPATIAL_DATA, frame.id)
        assertArrayEquals(hex("26 01 01"), frame.payload)
    }

    @Test
    fun `reader survives random splits, junk, a bad CRC and an oversized unrelated frame`() {
        val big = BudsProtocol.encodeFrame(BudsProtocol.MSG_EXTENDED_STATUS, ByteArray(525) { it.toByte() })
        val corrupted = hex(GRV).also { it[10] = (it[10] + 1).toByte() }
        val stream = hex(GRV) + hex("00 13 fd 37 dd") + big + corrupted + hex(GRV) + hex("fd fd") +
            BudsProtocol.spatialControl(BudsProtocol.CONTROL_KEEP_ALIVE)
        val random = Random(7)
        repeat(50) {
            val reader = FrameReader()
            val frames = mutableListOf<BudsFrame>()
            var offset = 0
            while (offset < stream.size) {
                val chunk = random.nextInt(1, 64).coerceAtMost(stream.size - offset)
                reader.feed(stream.copyOfRange(offset, offset + chunk)) { frames += it }
                offset += chunk
            }
            assertEquals(
                listOf(BudsProtocol.MSG_SPATIAL_DATA, BudsProtocol.MSG_EXTENDED_STATUS, BudsProtocol.MSG_SPATIAL_DATA, BudsProtocol.MSG_SPATIAL_CONTROL),
                frames.map { it.id },
            )
            assertEquals(525, frames[1].payload.size)
            assertTrue(reader.crcErrors >= 1)
        }
    }

    @Test
    fun `fragmented frames are skipped`() {
        val frame = BudsProtocol.encodeFrame(0x42, byteArrayOf(1, 2))
        frame[2] = (frame[2].toInt() or 0x20).toByte()
        assertEquals(0, read(frame).size)
    }

    private fun read(bytes: ByteArray): List<BudsFrame> {
        val frames = mutableListOf<BudsFrame>()
        FrameReader().feed(bytes) { frames += it }
        return frames
    }

    private fun hex(text: String): ByteArray =
        text.split(' ').filter(String::isNotBlank).map { it.toInt(16).toByte() }.toByteArray()

    private companion object {
        const val GRV = "fd 29 50 c2 20 31 16 b6 e2 3d 0d 05 00 24 a6 f1 00 29 e7 fd ff 80 8c 9c 01 78 91 84 f8 " +
            "a0 e0 04 ef 50 10 f9 f8 47 01 00 00 01 29 26 dd"
    }

    @Test
    fun `primary bud is read from both status messages`() {
        // Payloads from the user's Buds4 Pro log of 2026-11-01, right bud primary.
        val status = hex("01 61 64 01 00 11 56 00")
        val extended = hex("04 0d 61 64 01 00 11 00")
        assertEquals(BudSide.RIGHT, BudsProtocol.parsePrimaryBud(BudsProtocol.MSG_STATUS_UPDATED, status))
        assertEquals(BudSide.RIGHT, BudsProtocol.parsePrimaryBud(BudsProtocol.MSG_EXTENDED_STATUS, extended))
        status[4] = 1
        assertEquals(BudSide.LEFT, BudsProtocol.parsePrimaryBud(BudsProtocol.MSG_STATUS_UPDATED, status))
        assertEquals(null, BudsProtocol.parsePrimaryBud(BudsProtocol.MSG_SPATIAL_DATA, status))
        assertEquals(null, BudsProtocol.parsePrimaryBud(BudsProtocol.MSG_STATUS_UPDATED, hex("01 61")))
    }

    private fun bytes(hex: String): ByteArray = hex.split(' ').map { it.toInt(16).toByte() }.toByteArray()
}
