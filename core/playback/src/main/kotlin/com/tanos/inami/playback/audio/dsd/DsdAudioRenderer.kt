package com.tanos.inami.playback.audio.dsd

import com.tanos.inami.data.analysis.PcmDecoder
import android.os.Handler
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.util.UnstableApi
import androidx.media3.common.util.Util
import androidx.media3.decoder.CryptoConfig
import androidx.media3.decoder.DecoderException
import androidx.media3.decoder.DecoderInputBuffer
import androidx.media3.decoder.SimpleDecoder
import androidx.media3.decoder.SimpleDecoderOutputBuffer
import androidx.media3.exoplayer.audio.AudioRendererEventListener
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DecoderAudioRenderer
import com.tanos.inami.externalaudio.Dsd
import com.tanos.inami.externalaudio.NativeDsdConverter
import com.tanos.inami.model.DsdPcmRate

internal sealed interface DsdOutputMode {
    data class Pcm(val rateHz: Int, val boost: Boolean) : DsdOutputMode

    data object Dop : DsdOutputMode
}

internal fun interface DsdOutputPolicy {
    fun modeFor(format: Format): DsdOutputMode
}

internal class DsdDecoderException(message: String, cause: Throwable? = null) : DecoderException(message, cause)

@UnstableApi
internal class DsdAudioRenderer(
    eventHandler: Handler?,
    eventListener: AudioRendererEventListener?,
    audioSink: AudioSink,
    private val policy: DsdOutputPolicy,
) : DecoderAudioRenderer<DsdDecoder>(eventHandler, eventListener, audioSink) {

    override fun getName(): String = "DsdAudioRenderer"

    override fun supportsFormatInternal(format: Format): Int {
        if (format.sampleMimeType != Dsd.MIME_TYPE) return C.FORMAT_UNSUPPORTED_TYPE
        if (!Dsd.nativeAvailable) return C.FORMAT_UNSUPPORTED_SUBTYPE
        val pcm = Util.getPcmFormat(C.ENCODING_PCM_FLOAT, format.channelCount, Dsd.pcmRateHz(format.sampleRate, DsdPcmRate.RATE_176_4))
        return if (sinkSupportsFormat(pcm)) C.FORMAT_HANDLED else C.FORMAT_UNSUPPORTED_SUBTYPE
    }

    override fun createDecoder(format: Format, cryptoConfig: CryptoConfig?): DsdDecoder =
        DsdDecoder(format, policy.modeFor(format))

    override fun getOutputFormat(decoder: DsdDecoder): Format = decoder.outputFormat
}

@UnstableApi
internal class DsdDecoder(
    format: Format,
    val mode: DsdOutputMode,
) : SimpleDecoder<DecoderInputBuffer, SimpleDecoderOutputBuffer, DsdDecoderException>(
    arrayOfNulls(BUFFER_COUNT),
    arrayOfNulls(BUFFER_COUNT),
) {
    private val channels = format.channelCount
    private val dsdRate = format.sampleRate
    private val converter: NativeDsdConverter? = (mode as? DsdOutputMode.Pcm)?.let {
        NativeDsdConverter.create(dsdRate, channels, it.rateHz, it.boost)
            ?: throw DsdDecoderException("DSD converter unavailable for ${Dsd.label(dsdRate)} → ${it.rateHz} Hz")
    }
    private val dop = DopPacker(channels)

    val outputFormat: Format = when (mode) {
        is DsdOutputMode.Pcm -> Util.getPcmFormat(C.ENCODING_PCM_FLOAT, channels, mode.rateHz)
        DsdOutputMode.Dop -> Util.getPcmFormat(C.ENCODING_PCM_24BIT, channels, Dsd.dopRateHz(dsdRate))
            .buildUpon()
            .setCodecs(Dsd.CODECS_DOP)
            .build()
    }

    init {
        if (format.maxInputSize > 0) setInitialInputBufferSize(format.maxInputSize)
    }

    override fun getName(): String = if (mode == DsdOutputMode.Dop) "inami-dop" else "inami-dsd2pcm"

    override fun createInputBuffer(): DecoderInputBuffer =
        DecoderInputBuffer(DecoderInputBuffer.BUFFER_REPLACEMENT_MODE_DIRECT)

    override fun createOutputBuffer(): SimpleDecoderOutputBuffer = SimpleDecoderOutputBuffer(::releaseOutputBuffer)

    override fun createUnexpectedDecodeException(error: Throwable): DsdDecoderException =
        DsdDecoderException("Unexpected DSD decode error", error)

    override fun decode(
        inputBuffer: DecoderInputBuffer,
        outputBuffer: SimpleDecoderOutputBuffer,
        reset: Boolean,
    ): DsdDecoderException? {
        if (reset) {
            converter?.reset()
            dop.reset()
        }
        val input = inputBuffer.data ?: return null
        val frames = input.remaining() / channels
        return try {
            when (mode) {
                is DsdOutputMode.Pcm -> {
                    val active = checkNotNull(converter)
                    val output = outputBuffer.init(inputBuffer.timeUs, active.outputCapacity(frames) * channels * FLOAT_BYTES)
                    val produced = active.convert(input, input.position(), frames, output)
                    output.position(0)
                    output.limit(produced * channels * FLOAT_BYTES)
                }
                DsdOutputMode.Dop -> {
                    val output = outputBuffer.init(inputBuffer.timeUs, dop.outputBytes(frames))
                    dop.pack(input, frames, output)
                    output.flip()
                }
            }
            null
        } catch (error: RuntimeException) {
            DsdDecoderException("DSD decode failed", error)
        }
    }

    override fun release() {
        super.release()
        converter?.close()
    }

    private companion object {
        const val BUFFER_COUNT = 16
        const val FLOAT_BYTES = 4
    }
}
