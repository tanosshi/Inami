package com.tanos.inami.playback.audio

import kotlin.math.roundToInt

/**
 * Turns speaker layouts that share a channel count with a more common one into that common kind. Everything after the
 * decoder knows only the count, and takes four channels for two front and two back speakers although Dolby's 4.0 is
 * left, right, centre and one back speaker. Masks use FFmpeg's bits, and channels follow the order of those bits.
 */
internal object ChannelLayout {
    const val FRONT_LEFT = 0x1L
    const val FRONT_RIGHT = 0x2L
    const val FRONT_CENTER = 0x4L
    const val LOW_FREQUENCY = 0x8L
    const val BACK_LEFT = 0x10L
    const val BACK_RIGHT = 0x20L
    const val BACK_CENTER = 0x100L
    const val SIDE_LEFT = 0x200L
    const val SIDE_RIGHT = 0x400L

    private const val FRONT = FRONT_LEFT or FRONT_RIGHT
    private const val BACKS = BACK_LEFT or BACK_RIGHT
    private const val SIDES = SIDE_LEFT or SIDE_RIGHT
    private const val MOVABLE = FRONT or FRONT_CENTER or LOW_FREQUENCY or BACKS or BACK_CENTER or SIDES

    private const val SURROUND_5_1 = FRONT or FRONT_CENTER or LOW_FREQUENCY or SIDES
    private const val SURROUND_6_1 = SURROUND_5_1 or BACK_CENTER
    private const val SURROUND_7_1 = SURROUND_5_1 or BACKS

    private val understood = setOf(
        FRONT or FRONT_CENTER,
        FRONT or BACKS,
        FRONT or SIDES,
        FRONT or FRONT_CENTER or BACKS,
        FRONT or FRONT_CENTER or SIDES,
        FRONT or FRONT_CENTER or LOW_FREQUENCY or BACKS,
        SURROUND_5_1,
        SURROUND_6_1,
        SURROUND_7_1,
    )

    /** Android numbers the same speakers two bits higher. */
    fun fromAndroidMask(mask: Int): Long = (mask.toLong() and 0xffffffffL) shr 2

    /** How to rebuild [mask], or null when its [channelCount] channels already mean the right speakers. */
    fun remapFor(mask: Long, channelCount: Int): ChannelRemap? {
        if (channelCount <= 2 || mask.countOneBits() != channelCount || mask in understood) return null
        if ((mask and FRONT) != FRONT || (mask and MOVABLE.inv()) != 0L) return null
        val backs = (mask and BACKS) == BACKS
        val sides = (mask and SIDES) == SIDES
        if ((!backs && (mask and BACKS) != 0L) || (!sides && (mask and SIDES) != 0L)) return null
        val backCenter = (mask and BACK_CENTER) != 0L
        val target = when {
            backs && sides -> if (backCenter) return null else SURROUND_7_1
            backCenter && (backs || sides) -> SURROUND_6_1
            else -> SURROUND_5_1
        }
        val speakers = speakersOf(target)
        val sources = IntArray(speakers.size) { index ->
            val speaker = speakers[index]
            val source = when {
                (mask and speaker) != 0L -> speaker
                speaker == SIDE_LEFT && backs -> BACK_LEFT
                speaker == SIDE_RIGHT && backs -> BACK_RIGHT
                (speaker and SIDES) != 0L && backCenter -> BACK_CENTER
                else -> 0L
            }
            if (source == 0L) ChannelRemap.SILENT else (mask and (source - 1)).countOneBits()
        }
        val split = BooleanArray(speakers.size) { backCenter && !backs && !sides && (speakers[it] and SIDES) != 0L }
        return ChannelRemap(channelCount, sources, split)
    }

    private fun speakersOf(mask: Long): List<Long> = (0 until Long.SIZE_BITS).map { 1L shl it }.filter { (mask and it) != 0L }
}

/** For every output channel the input channel it takes, and whether it gets half of that channel's power. */
internal class ChannelRemap(val inputChannels: Int, private val sources: IntArray, private val split: BooleanArray) {
    val outputChannels: Int get() = sources.size

    /** Little-endian PCM of two, three or four [sampleBytes]; [float] tells the two kinds of four apart. */
    fun remap(input: ByteArray, output: ByteArray, frames: Int, sampleBytes: Int, float: Boolean) {
        var to = 0
        for (frame in 0 until frames) {
            val from = frame * inputChannels * sampleBytes
            for (channel in sources.indices) {
                val source = sources[channel]
                if (source == SILENT) {
                    output.fill(0, to, to + sampleBytes)
                } else {
                    val at = from + source * sampleBytes
                    if (split[channel]) {
                        writeHalfPower(input, at, output, to, sampleBytes, float)
                    } else {
                        for (index in 0 until sampleBytes) output[to + index] = input[at + index]
                    }
                }
                to += sampleBytes
            }
        }
    }

    private fun writeHalfPower(input: ByteArray, at: Int, output: ByteArray, to: Int, sampleBytes: Int, float: Boolean) {
        var bits = input[at + sampleBytes - 1].toInt()
        for (index in sampleBytes - 2 downTo 0) bits = (bits shl 8) or (input[at + index].toInt() and 0xff)
        val scaled = if (float) {
            (Float.fromBits(bits) * HALF_POWER.toFloat()).toRawBits()
        } else {
            (bits * HALF_POWER).roundToInt()
        }
        for (index in 0 until sampleBytes) output[to + index] = (scaled shr (index * 8)).toByte()
    }

    companion object {
        const val SILENT = -1
        private const val HALF_POWER = 0.7071067811865476
    }
}
