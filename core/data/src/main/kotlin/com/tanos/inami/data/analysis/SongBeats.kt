package com.tanos.inami.data.analysis

import java.nio.ByteBuffer

object SongBeats {
    private const val BYTES_PER_ANCHOR = 4
    private const val MISSING = -1

    fun encode(anchorsMs: List<Long?>): ByteArray {
        val buffer = ByteBuffer.allocate(anchorsMs.size * BYTES_PER_ANCHOR)
        anchorsMs.forEach { anchor -> buffer.putInt(anchor?.toInt()?.takeIf { it >= 0 } ?: MISSING) }
        return buffer.array()
    }

    fun decode(bytes: ByteArray?): LongArray {
        if (bytes == null || bytes.size < BYTES_PER_ANCHOR) return LongArray(0)
        val buffer = ByteBuffer.wrap(bytes)
        return LongArray(bytes.size / BYTES_PER_ANCHOR) { buffer.getInt().toLong() }
            .filter { it >= 0L }
            .sorted()
            .toLongArray()
    }

    fun nextBeatMs(anchorsMs: LongArray, bpm: Double, positionMs: Long): Long? {
        val nearest = nearestBeatMs(anchorsMs, bpm, positionMs) ?: return null
        return if (nearest >= positionMs) nearest else (nearest + 60_000.0 / bpm).toLong()
    }

    fun nearestBeatMs(anchorsMs: LongArray, bpm: Double, positionMs: Long): Long? {
        if (anchorsMs.isEmpty() || bpm <= 0.0) return null
        val anchor = anchorsMs.minBy { kotlin.math.abs(it - positionMs) }
        val periodMs = 60_000.0 / bpm
        val beats = kotlin.math.round((positionMs - anchor) / periodMs)
        return (anchor + beats * periodMs).toLong()
    }
}
