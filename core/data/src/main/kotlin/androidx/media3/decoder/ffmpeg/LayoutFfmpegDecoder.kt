package androidx.media3.decoder.ffmpeg

import androidx.media3.common.Format
import androidx.media3.common.MimeTypes
import androidx.media3.decoder.DecoderInputBuffer
import androidx.media3.decoder.SimpleDecoderOutputBuffer
import com.tanos.inami.externalaudio.FfmpegChannelLayout
import java.nio.ByteBuffer

/**
 * Media3's FFmpeg audio decoder with the speaker layout it leaves out, driven on the caller's thread.
 *
 * FFmpeg 6.0 skips every packet of a TrueHD song that carries one substream (all stereo and mono ones) unless it knows
 * the channel count beforehand, and Media3 never tells it. The count is read from the song's first sync header. Media3
 * resets a TrueHD decoder by making a new one, which forgets that count, so here a fresh decoder replaces it instead.
 */
internal class LayoutFfmpegDecoder(
    private val format: Format,
    private val inputSize: Int,
    private val outputFloat: Boolean,
) {
    private val trueHd = format.sampleMimeType == MimeTypes.AUDIO_TRUEHD
    private var decoder = open()
    private var used = false
    private var declared = false

    val name: String = decoder.name
    val encoding: Int = decoder.encoding

    @Volatile var channelCount = 0
        private set

    @Volatile var sampleRate = 0
        private set

    /** FFmpeg's channel mask of the decoded audio, or 0 while unknown. */
    @Volatile var channelMask = 0L
        private set

    fun createInputBuffer(): DecoderInputBuffer = decoder.createInputBuffer()

    fun createOutputBuffer(): SimpleDecoderOutputBuffer = decoder.createOutputBuffer()

    fun decode(input: DecoderInputBuffer, output: SimpleDecoderOutputBuffer, reset: Boolean): FfmpegDecoderException? {
        if (trueHd && reset && used) {
            val fresh = try {
                open()
            } catch (error: FfmpegDecoderException) {
                return error
            }
            decoder.release()
            decoder = fresh
            declared = false
        }
        used = true
        if (trueHd && !declared) {
            val channels = input.data?.let(::trueHdChannels) ?: 0
            if (channels > 0) declared = FfmpegChannelLayout.declare(contextOf(decoder), channels)
        }
        val error = decoder.decode(input, output, reset && !trueHd)
        if (error == null && !output.shouldBeSkipped && output.data?.hasRemaining() == true) {
            channelCount = decoder.channelCount
            sampleRate = decoder.sampleRate
            if (channelMask == 0L) channelMask = FfmpegChannelLayout.mask(contextOf(decoder))
        }
        return error
    }

    fun release() = decoder.release()

    private fun open() = FfmpegAudioDecoder(format, 1, 1, inputSize, outputFloat)

    companion object {
        private const val TRUEHD_SYNC = 0xF8726FBA.toInt()
        private const val SYNC_OFFSET = 4
        private val channelsPerBit = intArrayOf(2, 1, 1, 2, 2)

        private val contextField = runCatching {
            FfmpegAudioDecoder::class.java.getDeclaredField("nativeContext").apply { isAccessible = true }
        }.getOrNull()

        private fun contextOf(decoder: FfmpegAudioDecoder): Long = contextField?.getLong(decoder) ?: 0L

        /** Channels of the first presentation in a TrueHD sync header, or 0 when [packet] does not start with one. */
        fun trueHdChannels(packet: ByteBuffer): Int {
            val at = packet.position() + SYNC_OFFSET
            if (packet.limit() < at + 8 || bigEndianInt(packet, at) != TRUEHD_SYNC) return 0
            val arrangement = bigEndianInt(packet, at + 4) shr 15
            return channelsPerBit.indices.sumOf { bit -> if ((arrangement shr bit) and 1 == 1) channelsPerBit[bit] else 0 }
        }

        private fun bigEndianInt(data: ByteBuffer, at: Int): Int =
            (0 until 4).fold(0) { value, index -> (value shl 8) or (data.get(at + index).toInt() and 0xff) }
    }
}
