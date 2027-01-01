package androidx.media3.decoder.ffmpeg

import androidx.media3.common.Format
import androidx.media3.decoder.DecoderInputBuffer
import androidx.media3.decoder.SimpleDecoder
import androidx.media3.decoder.SimpleDecoderOutputBuffer

// Media3 declares the arrays as never holding null and then fills them itself.
@Suppress("UNCHECKED_CAST")
private inline fun <reified T> emptyBuffers(count: Int): Array<T> = arrayOfNulls<T>(count) as Array<T>

/** [LayoutFfmpegDecoder] on a thread of its own, for playback. */
class LayoutAudioDecoder(
    format: Format,
    buffers: Int,
    inputSize: Int,
    outputFloat: Boolean,
) : SimpleDecoder<DecoderInputBuffer, SimpleDecoderOutputBuffer, FfmpegDecoderException>(
    emptyBuffers<DecoderInputBuffer>(buffers),
    emptyBuffers<SimpleDecoderOutputBuffer>(buffers),
) {
    private val decoder = try {
        LayoutFfmpegDecoder(format, inputSize, outputFloat)
    } catch (error: FfmpegDecoderException) {
        // The superclass has started its thread by now.
        super.release()
        throw error
    }

    val channelCount: Int get() = decoder.channelCount
    val sampleRate: Int get() = decoder.sampleRate
    val encoding: Int get() = decoder.encoding
    val channelMask: Long get() = decoder.channelMask

    init {
        setInitialInputBufferSize(inputSize)
    }

    override fun getName(): String = decoder.name

    // The superclass constructor calls these three, before any field here exists.
    override fun createInputBuffer() =
        DecoderInputBuffer(DecoderInputBuffer.BUFFER_REPLACEMENT_MODE_DIRECT, FfmpegLibrary.getInputBufferPaddingSize())

    override fun createOutputBuffer() = SimpleDecoderOutputBuffer { releaseOutputBuffer(it as SimpleDecoderOutputBuffer) }

    override fun createUnexpectedDecodeException(error: Throwable) =
        FfmpegDecoderException("Unexpected decode error", error)

    override fun decode(
        inputBuffer: DecoderInputBuffer,
        outputBuffer: SimpleDecoderOutputBuffer,
        reset: Boolean,
    ): FfmpegDecoderException? = decoder.decode(inputBuffer, outputBuffer, reset)

    override fun release() {
        super.release()
        decoder.release()
    }
}
