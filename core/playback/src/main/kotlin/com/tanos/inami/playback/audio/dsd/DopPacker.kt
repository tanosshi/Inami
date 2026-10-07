package com.tanos.inami.playback.audio.dsd

import com.tanos.inami.externalaudio.Dsd
import java.nio.ByteBuffer

// DoP v1.1: per channel a little-endian 24-bit `marker | older byte | newer byte`, marker
// alternating 0x05/0xFA per frame. An odd trailing frame carries over so no DSD bits are lost.
internal class DopPacker(private val channels: Int) {
    private val carry = ByteArray(channels)
    private var hasCarry = false
    private var nextMarker = Dsd.DOP_MARKER_A

    fun reset() {
        hasCarry = false
        nextMarker = Dsd.DOP_MARKER_A
    }

    fun outputBytes(frames: Int): Int = (frames + if (hasCarry) 1 else 0) / 2 * channels * BYTES_PER_SAMPLE

    fun pack(input: ByteBuffer, frames: Int, output: ByteBuffer) {
        val base = input.position()
        var index = 0
        // Byte for frame i of channel c, counting a carried frame as frame 0.
        fun byteAt(frame: Int, channel: Int): Int =
            if (hasCarry) {
                if (frame == 0) carry[channel].toInt() and 0xFF else input.get(base + (frame - 1) * channels + channel).toInt() and 0xFF
            } else {
                input.get(base + frame * channels + channel).toInt() and 0xFF
            }

        val total = frames + if (hasCarry) 1 else 0
        while (index + 1 < total) {
            val marker = nextMarker
            for (channel in 0 until channels) {
                output.put(byteAt(index + 1, channel).toByte())
                output.put(byteAt(index, channel).toByte())
                output.put(marker.toByte())
            }
            nextMarker = if (marker == Dsd.DOP_MARKER_A) Dsd.DOP_MARKER_B else Dsd.DOP_MARKER_A
            index += 2
        }
        if (index < total) {
            for (channel in 0 until channels) carry[channel] = byteAt(index, channel).toByte()
            hasCarry = true
        } else {
            hasCarry = false
        }
        input.position(input.limit())
    }

    private companion object {
        const val BYTES_PER_SAMPLE = 3
    }
}
