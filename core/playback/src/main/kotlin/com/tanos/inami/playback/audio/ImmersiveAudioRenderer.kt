package com.tanos.inami.playback.audio

import android.content.Context
import android.media.MediaFormat
import android.os.Handler
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.RendererCapabilities
import androidx.media3.exoplayer.audio.AudioRendererEventListener
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.MediaCodecAudioRenderer
import androidx.media3.exoplayer.mediacodec.MediaCodecSelector

/**
 * Device-codec renderer placed ahead of FFmpeg. It always claims Dolby and DTS streams for the
 * licensed decoders: FFmpeg only decodes the E-AC-3 core, dropping the Atmos (JOC) objects that
 * Samsung's Dolby decoder renders, and it cannot pass bitstreams through to an AV receiver. When
 * [preferDeviceDecoder] is true it claims every other format too, which turns software decoding off
 * at the next track selection without rebuilding the player. It is asked per format, so lossy codecs
 * can stay with FFmpeg's float decoder while lossless ones use the device codec.
 */
@UnstableApi
internal class ImmersiveAudioRenderer(
    context: Context,
    mediaCodecSelector: MediaCodecSelector,
    enableDecoderFallback: Boolean,
    eventHandler: Handler?,
    eventListener: AudioRendererEventListener?,
    private val layoutSink: ChannelLayoutSink,
    private val preferDeviceDecoder: (Format) -> Boolean,
) : MediaCodecAudioRenderer(
    context,
    mediaCodecSelector,
    enableDecoderFallback,
    eventHandler,
    eventListener,
    layoutSink,
) {
    override fun getName(): String = "ImmersiveAudioRenderer"

    override fun supportsFormat(mediaCodecSelector: MediaCodecSelector, format: Format): Int {
        if (format.sampleMimeType !in IMMERSIVE_MIME_TYPES && !preferDeviceDecoder(format)) {
            return RendererCapabilities.create(C.FORMAT_UNSUPPORTED_TYPE)
        }
        return super.supportsFormat(mediaCodecSelector, format)
    }

    override fun onOutputFormatChanged(format: Format, mediaFormat: MediaFormat?) {
        layoutSink.sourceMask = mediaFormat?.takeIf { it.containsKey(MediaFormat.KEY_CHANNEL_MASK) }
            ?.let { ChannelLayout.fromAndroidMask(it.getInteger(MediaFormat.KEY_CHANNEL_MASK)) } ?: 0L
        super.onOutputFormatChanged(format, mediaFormat)
    }

    companion object {
        val FLOAT_LOSSY_MIME_TYPES = setOf(
            MimeTypes.AUDIO_VORBIS,
            MimeTypes.AUDIO_OPUS,
            MimeTypes.AUDIO_MPEG,
            MimeTypes.AUDIO_MPEG_L1,
            MimeTypes.AUDIO_MPEG_L2,
            MimeTypes.AUDIO_AAC,
        )

        val IMMERSIVE_MIME_TYPES = setOf(
            MimeTypes.AUDIO_AC3,
            MimeTypes.AUDIO_E_AC3,
            MimeTypes.AUDIO_E_AC3_JOC,
            MimeTypes.AUDIO_AC4,
            MimeTypes.AUDIO_TRUEHD,
            MimeTypes.AUDIO_DTS,
            MimeTypes.AUDIO_DTS_HD,
            MimeTypes.AUDIO_DTS_EXPRESS,
            MimeTypes.AUDIO_DTS_X,
            MimeTypes.AUDIO_MPEGH_MHA1,
            MimeTypes.AUDIO_MPEGH_MHM1,
        )
    }
}
