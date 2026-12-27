package com.tanos.inami.playback.audio

import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.Timeline
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.analytics.AnalyticsListener
import androidx.media3.exoplayer.audio.AudioSink
import com.tanos.inami.externalaudio.Dsd
import com.tanos.inami.playback.queue.MediaItemMapper
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

data class SourceStage(
    val codec: String? = null,
    val sampleRateHz: Int? = null,
    val channelCount: Int? = null,
    val bitsPerSample: Int? = null,
    val bitrate: Int? = null,
    val dsdRateHz: Int? = null,
    /** The song this describes. Around a crossfade the app already shows another one. */
    val songId: Long? = null,
)

data class DecoderStage(
    val name: String? = null,
    /** PCM layout the decoder hands to the sink: "32-bit float", "24-bit", ... */
    val outputEncoding: String? = null,
    val software: Boolean = false,
)

data class DspStage(
    val gainDb: Float = 0f,
    val normalization: Boolean = false,
    val equalizer: Boolean = false,
    val peakGuard: Boolean = false,
    val soundShape: Boolean = false,
) {
    val transparent: Boolean get() = gainDb == 0f && !normalization && !equalizer && !peakGuard && !soundShape
}

data class MixerStage(
    val encoding: String? = null,
    val sampleRateHz: Int? = null,
    val bufferMs: Int? = null,
    val underruns: Int = 0,
)

data class AudioPipelineSnapshot(
    val source: SourceStage = SourceStage(),
    val decoder: DecoderStage = DecoderStage(),
    val dsp: DspStage = DspStage(),
    val mixer: MixerStage = MixerStage(),
)

/** Per-channel linear levels (0..1+) of the audio currently leaving the speakers, plus overs. */
class AudioLevels(
    val peaks: FloatArray,
    val rms: FloatArray,
    val clippedSamples: Long,
    val timestampNanos: Long,
) {
    companion object {
        val Silent = AudioLevels(FloatArray(2), FloatArray(2), 0, 0)
    }
}

/**
 * Live view of the active player's audio pipeline for the External Audio screen: what is decoded,
 * how it is processed and how it is delivered, plus meters aligned to the playhead. Levels are only
 * computed while someone collects [levels], so the audio thread does no extra work otherwise.
 */
@UnstableApi
@Singleton
class AudioPipelineMonitor @Inject constructor() {
    private val mutableSnapshot = MutableStateFlow(AudioPipelineSnapshot())
    val snapshot: StateFlow<AudioPipelineSnapshot> = mutableSnapshot.asStateFlow()

    private val mutableLevels = MutableStateFlow(AudioLevels.Silent)
    val levels: StateFlow<AudioLevels> = mutableLevels.asStateFlow()

    val levelsObserved: Boolean get() = mutableLevels.subscriptionCount.value > 0

    @Volatile private var clippedSamples = 0L

    /** What one player does. It is kept up to date in the background too, and shown once that player is the active one. */
    internal inner class PlayerPipeline(private val isShown: () -> Boolean) : AnalyticsListener {
        private val own = MutableStateFlow(AudioPipelineSnapshot())

        fun show() {
            mutableSnapshot.value = own.value
            clippedSamples = 0
        }

        private inline fun update(change: (AudioPipelineSnapshot) -> AudioPipelineSnapshot) {
            own.update(change)
            if (isShown()) mutableSnapshot.value = own.value
        }

        /** The decoder starts on the next song while the end of the current one still plays. */
        private var upcoming: SourceStage? = null

        override fun onAudioInputFormatChanged(
            eventTime: AnalyticsListener.EventTime,
            format: Format,
            decoderReuseEvaluation: androidx.media3.exoplayer.DecoderReuseEvaluation?,
        ) {
            val source = SourceStage(
                codec = codecLabel(format),
                dsdRateHz = format.sampleRate.takeIf { format.sampleMimeType == Dsd.MIME_TYPE },
                sampleRateHz = format.sampleRate.takeIf { rate -> rate > 0 },
                channelCount = format.channelCount.takeIf { count -> count > 0 },
                bitsPerSample = if (format.sampleMimeType == Dsd.MIME_TYPE) 1 else bitsFor(format.pcmEncoding),
                bitrate = (format.averageBitrate.takeIf { rate -> rate > 0 } ?: format.bitrate)
                    .takeIf { rate -> rate > 0 },
                songId = eventTime.songId(),
            )
            val readsAhead = eventTime.mediaPeriodId != null && eventTime.currentMediaPeriodId != null &&
                eventTime.mediaPeriodId != eventTime.currentMediaPeriodId
            if (readsAhead) upcoming = source else play(source)
        }

        override fun onMediaItemTransition(eventTime: AnalyticsListener.EventTime, mediaItem: MediaItem?, reason: Int) {
            upcoming?.let(::play)
        }

        private fun play(source: SourceStage) {
            upcoming = null
            update { it.copy(source = source) }
            if (isShown()) clippedSamples = 0
        }

        private fun AnalyticsListener.EventTime.songId(): Long? =
            if (windowIndex !in 0 until timeline.windowCount) null
            else MediaItemMapper.songIdOf(timeline.getWindow(windowIndex, Timeline.Window()).mediaItem.mediaId)

        override fun onAudioDecoderInitialized(
            eventTime: AnalyticsListener.EventTime,
            decoderName: String,
            initializedTimestampMs: Long,
            initializationDurationMs: Long,
        ) {
            update {
                it.copy(decoder = it.decoder.copy(name = decoderLabel(decoderName), software = isSoftware(decoderName)))
            }
        }

        override fun onAudioTrackInitialized(
            eventTime: AnalyticsListener.EventTime,
            audioTrackConfig: AudioSink.AudioTrackConfig,
        ) {
            val frameBytes = bytesPerSample(audioTrackConfig.encoding) *
                Integer.bitCount(audioTrackConfig.channelConfig).coerceAtLeast(1)
            val bufferMs = if (audioTrackConfig.sampleRate > 0 && frameBytes > 0) {
                (audioTrackConfig.bufferSize.toLong() * 1_000 / (frameBytes.toLong() * audioTrackConfig.sampleRate)).toInt()
            } else {
                null
            }
            update {
                it.copy(
                    mixer = it.mixer.copy(
                        encoding = encodingLabel(audioTrackConfig.encoding),
                        sampleRateHz = audioTrackConfig.sampleRate,
                        bufferMs = bufferMs,
                    ),
                )
            }
        }

        override fun onAudioUnderrun(
            eventTime: AnalyticsListener.EventTime,
            bufferSize: Int,
            bufferSizeMs: Long,
            elapsedSinceLastFeedMs: Long,
        ) {
            update { it.copy(mixer = it.mixer.copy(underruns = it.mixer.underruns + 1)) }
        }

        fun onDecodedFormat(pcmEncoding: Int) {
            val label = encodingLabel(pcmEncoding)
            if (own.value.decoder.outputEncoding != label) {
                update { it.copy(decoder = it.decoder.copy(outputEncoding = label)) }
            }
        }

        fun onDsp(dsp: DspStage) {
            if (own.value.dsp != dsp) update { it.copy(dsp = dsp) }
        }
    }

    internal fun onLevels(peaks: FloatArray, rms: FloatArray, channels: Int, newClips: Long) {
        clippedSamples += newClips
        mutableLevels.value = AudioLevels(
            peaks = peaks.copyOf(channels),
            rms = rms.copyOf(channels),
            clippedSamples = clippedSamples,
            timestampNanos = System.nanoTime(),
        )
    }

    private fun codecLabel(format: Format): String? = when (format.sampleMimeType) {
        Dsd.MIME_TYPE -> "${Dsd.label(format.sampleRate)} (${format.codecs?.uppercase() ?: "DSD"})"
        MimeTypes.AUDIO_FLAC -> "FLAC"
        MimeTypes.AUDIO_ALAC -> "ALAC"
        MimeTypes.AUDIO_RAW, MimeTypes.AUDIO_WAV -> "PCM"
        MimeTypes.AUDIO_MPEG -> "MP3"
        MimeTypes.AUDIO_AAC -> "AAC"
        MimeTypes.AUDIO_OPUS -> "Opus"
        MimeTypes.AUDIO_VORBIS -> "Vorbis"
        MimeTypes.AUDIO_E_AC3_JOC -> "Dolby Atmos (E-AC-3 JOC)"
        MimeTypes.AUDIO_E_AC3 -> "Dolby Digital Plus"
        MimeTypes.AUDIO_AC3 -> "Dolby Digital"
        MimeTypes.AUDIO_AC4 -> "Dolby AC-4"
        MimeTypes.AUDIO_TRUEHD -> "Dolby TrueHD"
        MimeTypes.AUDIO_DTS, MimeTypes.AUDIO_DTS_HD, MimeTypes.AUDIO_DTS_EXPRESS, MimeTypes.AUDIO_DTS_X -> "DTS"
        else -> format.sampleMimeType?.substringAfter('/')?.uppercase()
    }

    private fun decoderLabel(name: String): String = when {
        name == "inami-dop" -> "Inami DoP packer"
        name == "inami-dsd2pcm" -> "Inami DSD → PCM"
        name.startsWith("ffmpeg", ignoreCase = true) -> "FFmpeg ${name.removePrefix("ffmpeg").substringBefore('-')}".trim()
        name.contains("dolby", ignoreCase = true) -> "Dolby ($name)"
        else -> name
    }

    private fun isSoftware(name: String): Boolean =
        name.startsWith("ffmpeg", ignoreCase = true) || name.startsWith("inami-") || name.startsWith("c2.android", ignoreCase = true) ||
            name.startsWith("OMX.google", ignoreCase = true)

    private fun bitsFor(encoding: Int): Int? = when (encoding) {
        C.ENCODING_PCM_8BIT -> 8
        C.ENCODING_PCM_16BIT, C.ENCODING_PCM_16BIT_BIG_ENDIAN -> 16
        C.ENCODING_PCM_24BIT, C.ENCODING_PCM_24BIT_BIG_ENDIAN -> 24
        C.ENCODING_PCM_32BIT, C.ENCODING_PCM_32BIT_BIG_ENDIAN, C.ENCODING_PCM_FLOAT -> 32
        else -> null
    }

    private fun bytesPerSample(encoding: Int): Int = when (encoding) {
        C.ENCODING_PCM_8BIT -> 1
        C.ENCODING_PCM_16BIT -> 2
        C.ENCODING_PCM_24BIT -> 3
        C.ENCODING_PCM_32BIT, C.ENCODING_PCM_FLOAT -> 4
        else -> 0
    }

    private fun encodingLabel(encoding: Int): String? = when (encoding) {
        DspAudioSink.DOP_ENCODING_MARKER -> "DoP (DSD in 24-bit frames)"
        C.ENCODING_PCM_16BIT -> "16-bit integer"
        C.ENCODING_PCM_24BIT -> "24-bit integer"
        C.ENCODING_PCM_32BIT -> "32-bit integer"
        C.ENCODING_PCM_FLOAT -> "32-bit float"
        C.ENCODING_PCM_8BIT -> "8-bit integer"
        C.ENCODING_INVALID -> null
        else -> "Bitstream passthrough"
    }
}
