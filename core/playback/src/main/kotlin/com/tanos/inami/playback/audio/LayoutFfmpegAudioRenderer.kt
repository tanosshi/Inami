package com.tanos.inami.playback.audio

import android.os.Handler
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.UnstableApi
import androidx.media3.common.util.Util
import androidx.media3.decoder.CryptoConfig
import androidx.media3.decoder.ffmpeg.FfmpegLibrary
import androidx.media3.decoder.ffmpeg.LayoutAudioDecoder
import androidx.media3.exoplayer.RendererCapabilities
import androidx.media3.exoplayer.audio.AudioRendererEventListener
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DecoderAudioRenderer

/**
 * Media3's FfmpegAudioRenderer for surround, Dolby and DTS, with the speaker layout kept and stereo TrueHD playing.
 * Everything else stays with Media3's own renderer behind it.
 */
@UnstableApi
internal class LayoutFfmpegAudioRenderer(
    eventHandler: Handler?,
    eventListener: AudioRendererEventListener?,
    private val layoutSink: ChannelLayoutSink,
) : DecoderAudioRenderer<LayoutAudioDecoder>(eventHandler, eventListener, layoutSink) {
    override fun getName(): String = "LayoutFfmpegAudioRenderer"

    override fun supportsFormatInternal(format: Format): Int {
        val mime = format.sampleMimeType
        val surround = mime in ImmersiveAudioRenderer.IMMERSIVE_MIME_TYPES || format.channelCount > 2
        return when {
            mime == null || !surround || !MimeTypes.isAudio(mime) || !FfmpegLibrary.isAvailable() -> C.FORMAT_UNSUPPORTED_TYPE
            !FfmpegLibrary.supportsFormat(mime) ||
                (!sinkTakes(format, C.ENCODING_PCM_16BIT) && !sinkTakes(format, C.ENCODING_PCM_FLOAT)) -> C.FORMAT_UNSUPPORTED_SUBTYPE
            format.cryptoType != C.CRYPTO_TYPE_NONE -> C.FORMAT_UNSUPPORTED_DRM
            else -> C.FORMAT_HANDLED
        }
    }

    override fun supportsMixedMimeTypeAdaptation(): Int = RendererCapabilities.ADAPTIVE_NOT_SEAMLESS

    override fun createDecoder(format: Format, cryptoConfig: CryptoConfig?): LayoutAudioDecoder = LayoutAudioDecoder(
        format = format,
        buffers = BUFFERS,
        inputSize = format.maxInputSize.takeIf { it != Format.NO_VALUE } ?: DEFAULT_INPUT_BYTES,
        outputFloat = outputsFloat(format),
    )

    override fun getOutputFormat(decoder: LayoutAudioDecoder): Format {
        layoutSink.sourceMask = decoder.channelMask
        return Util.getPcmFormat(decoder.encoding, decoder.channelCount, decoder.sampleRate)
    }

    private fun sinkTakes(format: Format, encoding: Int): Boolean =
        sinkSupportsFormat(Util.getPcmFormat(encoding, format.channelCount, format.sampleRate))

    // AC-3 carries no more than 16 bits' worth of detail, and Media3 decodes it that way too.
    private fun outputsFloat(format: Format): Boolean {
        if (!sinkTakes(format, C.ENCODING_PCM_16BIT)) return true
        val float = getSinkFormatSupport(Util.getPcmFormat(C.ENCODING_PCM_FLOAT, format.channelCount, format.sampleRate))
        return float == AudioSink.SINK_FORMAT_SUPPORTED_DIRECTLY && format.sampleMimeType != MimeTypes.AUDIO_AC3
    }

    private companion object {
        const val BUFFERS = 16
        const val DEFAULT_INPUT_BYTES = 960 * 6
    }
}
