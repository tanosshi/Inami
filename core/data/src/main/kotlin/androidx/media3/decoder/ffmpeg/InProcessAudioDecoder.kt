package androidx.media3.decoder.ffmpeg

import android.media.MediaFormat
import androidx.media3.common.util.MediaFormatUtil
import androidx.media3.decoder.DecoderInputBuffer
import androidx.media3.decoder.SimpleDecoderOutputBuffer
import java.nio.ByteBuffer

/**
 * Media3's FFmpeg audio decoder driven synchronously on the caller's thread. MediaCodec's software decoders live in
 * the media.swcodec process, and the binder round trips per compressed frame cost several times the decoding itself
 * for MP3 and Vorbis. Lives in this package because Media3 keeps its decoder package-private.
 */
class InProcessAudioDecoder private constructor(private val decoder: LayoutFfmpegDecoder) {
    private val input: DecoderInputBuffer = decoder.createInputBuffer()
    private val output: SimpleDecoderOutputBuffer = decoder.createOutputBuffer()
    private var reset = true

    val channelCount: Int get() = decoder.channelCount

    val sampleRate: Int get() = decoder.sampleRate

    /** Drops decoder state after a seek, so packets from the old position never blend into the new one. */
    fun flush() {
        reset = true
    }

    fun decode(packet: ByteBuffer, timeUs: Long): ByteBuffer? {
        input.clear()
        input.ensureSpaceForWrite(packet.remaining())
        val data = input.data ?: return null
        data.put(packet).flip()
        input.timeUs = timeUs
        output.clear()
        val error = decoder.decode(input, output, reset)
        reset = false
        if (error != null) throw error
        if (output.shouldBeSkipped) return null
        return output.data?.takeIf { it.hasRemaining() }
    }

    fun release() {
        decoder.release()
    }

    companion object {
        private const val DEFAULT_INPUT_SIZE = 8_192

        fun create(format: MediaFormat): InProcessAudioDecoder? = runCatching {
            if (!FfmpegLibrary.isAvailable()) return null
            val media3Format = MediaFormatUtil.createFormatFromMediaFormat(format)
            val mime = media3Format.sampleMimeType ?: return null
            if (!FfmpegLibrary.supportsFormat(mime)) return null
            val inputSize = media3Format.maxInputSize.takeIf { it > 0 } ?: DEFAULT_INPUT_SIZE
            InProcessAudioDecoder(LayoutFfmpegDecoder(media3Format, inputSize, outputFloat = false))
        }.getOrNull()
    }
}
