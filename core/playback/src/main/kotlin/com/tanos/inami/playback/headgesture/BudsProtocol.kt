package com.tanos.inami.playback.headgesture

import com.tanos.inami.model.BudSide
import java.util.UUID

/**
 * Galaxy Buds control-channel framing (Buds+ and newer), as used by GalaxyBudsClient:
 * `FD | header(2, LE) | id | payload | CRC16(2, LE) | DD`. The header's low 10 bits hold the size of
 * id + payload + CRC; bits 14..15 carry a rolling sequence counter on frames from the buds.
 */
object BudsProtocol {
    val SERVICE_UUID: UUID = UUID.fromString("2e73a4ad-332d-41fc-90e2-16bef06523f2")
    val LEGACY_SERIAL_UUID: UUID = UUID.fromString("00001101-0000-1000-8000-00805f9b34fb")

    const val SOM: Int = 0xFD
    const val EOM: Int = 0xDD
    const val SIZE_MASK: Int = 0x3FF
    const val FRAGMENT_FLAG: Int = 0x2000
    const val MAX_SIZE: Int = SIZE_MASK

    const val MSG_SET_SPATIAL_AUDIO: Int = 0x7C
    const val MSG_SPATIAL_CONTROL: Int = 0xC3
    const val MSG_SPATIAL_DATA: Int = 0xC2
    const val MSG_EXTENDED_STATUS: Int = 0x61
    const val MSG_STATUS_UPDATED: Int = 0x60

    const val CONTROL_ATTACH: Int = 0x00
    const val CONTROL_DETACH: Int = 0x01
    const val CONTROL_ATTACH_ACK: Int = 0x02
    const val CONTROL_DETACH_ACK: Int = 0x03
    const val CONTROL_KEEP_ALIVE: Int = 0x04

    const val EVENT_GRV: Int = 0x20
    const val EVENT_WEAR_ON: Int = 0x21
    const val EVENT_WEAR_OFF: Int = 0x22
    const val EVENT_GYRO_CALIBRATION: Int = 0x23
    const val EVENT_SENSOR_STUCK: Int = 0x24
    const val EVENT_SENSOR_SUPPORTED: Int = 0x25
    const val EVENT_GYRO_BIAS: Int = 0x26
    const val EVENT_MANUAL_CALIBRATION_FIRST: Int = 0x27
    const val EVENT_MANUAL_CALIBRATION_LAST: Int = 0x29

    const val KEEP_ALIVE_INTERVAL_MS: Long = 2_000L

    /** CRC-16/XMODEM: poly 0x1021, init 0, no reflection. */
    fun crc16(data: ByteArray, offset: Int = 0, length: Int = data.size - offset): Int {
        var crc = 0
        for (i in offset until offset + length) {
            crc = crc xor ((data[i].toInt() and 0xFF) shl 8)
            repeat(8) {
                crc = if (crc and 0x8000 != 0) (crc shl 1) xor 0x1021 else crc shl 1
            }
            crc = crc and 0xFFFF
        }
        return crc
    }

    fun encodeFrame(id: Int, payload: ByteArray = ByteArray(0)): ByteArray {
        val size = 1 + payload.size + 2
        require(size <= MAX_SIZE) { "Payload too large: ${payload.size}" }
        val frame = ByteArray(size + 4)
        frame[0] = SOM.toByte()
        frame[1] = (size and 0xFF).toByte()
        frame[2] = (size ushr 8).toByte()
        frame[3] = id.toByte()
        payload.copyInto(frame, 4)
        val crc = crc16(frame, 3, 1 + payload.size)
        frame[4 + payload.size] = (crc and 0xFF).toByte()
        frame[5 + payload.size] = (crc ushr 8).toByte()
        frame[frame.lastIndex] = EOM.toByte()
        return frame
    }

    fun spatialControl(command: Int): ByteArray =
        encodeFrame(MSG_SPATIAL_CONTROL, byteArrayOf(command.toByte()))

    /**
     * Reads the GRV quaternion (four int16 LE / 10000 as x, y, z, w) from a SPATIAL_AUDIO_DATA payload.
     * Buds Pro sends 10 bytes, Buds4 Pro 38; anything from 9 bytes on carries the quaternion.
     */
    fun parseGrv(payload: ByteArray): Quaternion? {
        if (payload.size < 9 || (payload[0].toInt() and 0xFF) != EVENT_GRV) return null
        fun component(at: Int): Double =
            ((payload[at].toInt() and 0xFF) or (payload[at + 1].toInt() shl 8)).toShort() / 10_000.0
        return Quaternion(component(1), component(3), component(5), component(7)).normalized()
    }

    /**
     * The primary ("main connection") bud from STATUS_UPDATED (payload[4]) or EXTENDED_STATUS_UPDATED
     * (payload[5]), as GalaxyBudsClient decodes them for Buds+ and newer: 1 = left, 0 = right.
     */
    fun parsePrimaryBud(id: Int, payload: ByteArray): BudSide? {
        val index = when (id) {
            MSG_STATUS_UPDATED -> 4
            MSG_EXTENDED_STATUS -> 5
            else -> return null
        }
        return when (payload.getOrNull(index)?.toInt()?.and(0xFF)) {
            1 -> BudSide.LEFT
            0 -> BudSide.RIGHT
            else -> null
        }
    }
}

class BudsFrame(
    val id: Int,
    val payload: ByteArray,
    /** Rolling 0..3 counter from header bits 14..15. */
    val sequence: Int,
    /** The complete frame, SOM to EOM, for the raw log. */
    val raw: ByteArray,
)

/**
 * Turns the RFCOMM byte stream into frames. Reads may split or join frames arbitrarily; a bad EOM or
 * CRC drops one byte and resyncs on the next SOM. An incomplete candidate is skipped
 * as soon as a later SOM starts a complete, valid frame, so a stray 0xFD claiming a huge size can't
 * stall the stream while the buds send slowly. Fragmented frames are skipped.
 */
class FrameReader(capacity: Int = 4_096) {
    private val buffer = ByteArray(capacity)
    private var length = 0

    var crcErrors: Int = 0
        private set
    var skippedBytes: Int = 0
        private set

    fun feed(data: ByteArray, count: Int = data.size, onFrame: (BudsFrame) -> Unit) {
        var offset = 0
        while (offset < count) {
            val chunk = minOf(count - offset, buffer.size - length)
            data.copyInto(buffer, length, offset, offset + chunk)
            length += chunk
            offset += chunk
            drain(onFrame)
            if (length == buffer.size) discard(1)
        }
    }

    private fun drain(onFrame: (BudsFrame) -> Unit) {
        var start = 0
        while (true) {
            while (start < length && (buffer[start].toInt() and 0xFF) != BudsProtocol.SOM) {
                start++
                skippedBytes++
            }
            if (length - start < 3) break
            val header = (buffer[start + 1].toInt() and 0xFF) or ((buffer[start + 2].toInt() and 0xFF) shl 8)
            val size = header and BudsProtocol.SIZE_MASK
            if (size < 3) {
                start++
                skippedBytes++
                continue
            }
            val total = size + 4
            if (length - start < total) {
                val next = nextValidFrame(start + 1)
                if (next < 0) break
                skippedBytes += next - start
                start = next
                continue
            }
            val crcAt = start + 3 + size - 2
            if (!isValid(start, size)) {
                if ((buffer[start + total - 1].toInt() and 0xFF) == BudsProtocol.EOM) crcErrors++
                start++
                skippedBytes++
                continue
            }
            if (header and BudsProtocol.FRAGMENT_FLAG == 0) {
                onFrame(
                    BudsFrame(
                        id = buffer[start + 3].toInt() and 0xFF,
                        payload = buffer.copyOfRange(start + 4, crcAt),
                        sequence = (header ushr 14) and 0x3,
                        raw = buffer.copyOfRange(start, start + total),
                    ),
                )
            }
            start += total
        }
        discard(start)
    }

    private fun isValid(start: Int, size: Int): Boolean {
        val crcAt = start + 1 + size
        return (buffer[start + size + 3].toInt() and 0xFF) == BudsProtocol.EOM &&
            BudsProtocol.crc16(buffer, start + 3, size - 2) ==
            ((buffer[crcAt].toInt() and 0xFF) or ((buffer[crcAt + 1].toInt() and 0xFF) shl 8))
    }

    private fun nextValidFrame(from: Int): Int {
        for (at in from until length - 2) {
            if ((buffer[at].toInt() and 0xFF) != BudsProtocol.SOM) continue
            val size = ((buffer[at + 1].toInt() and 0xFF) or ((buffer[at + 2].toInt() and 0xFF) shl 8)) and
                BudsProtocol.SIZE_MASK
            if (size >= 3 && at + size + 4 <= length && isValid(at, size)) return at
        }
        return -1
    }

    private fun discard(count: Int) {
        if (count <= 0) return
        buffer.copyInto(buffer, 0, count, length)
        length -= count
    }
}
