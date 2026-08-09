package com.tanos.inami.playback.external

import android.content.Context
import android.media.AudioFormat
import androidx.media3.common.C
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.Clock
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.audio.AudioOutput
import androidx.media3.exoplayer.audio.AudioOutputProvider
import androidx.media3.exoplayer.audio.AudioTrackAudioOutputProvider
import com.tanos.inami.externalaudio.ExternalAudioManager
import com.tanos.inami.externalaudio.ExternalAudioStreamException
import com.tanos.inami.externalaudio.UsbPcmRequest
import com.tanos.inami.model.ExternalAudioMode
import java.util.Collections
import java.util.IdentityHashMap
import java.util.concurrent.CopyOnWriteArraySet
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

@UnstableApi
internal class InamiAudioOutputProvider(
    context: Context,
    private val coordinator: ExternalAudioOutputCoordinator,
    private val externalAudioManager: ExternalAudioManager,
    private val allowDirectOutput: Boolean,
) : AudioOutputProvider {
    private val androidProvider = AudioTrackAudioOutputProvider.Builder(context).build()
    private val listeners = CopyOnWriteArraySet<AudioOutputProvider.Listener>()
    private val routes = Collections.synchronizedMap(
        IdentityHashMap<AudioOutputProvider.OutputConfig, ExternalAudioRouteDecision.Direct>(),
    )
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var supportObserver: Job? = null

    override fun getFormatSupport(
        formatConfig: AudioOutputProvider.FormatConfig,
    ): AudioOutputProvider.FormatSupport {
        val decision = directDecision(formatConfig) ?: return androidProvider.getFormatSupport(formatConfig)
        return when (decision) {
            is ExternalAudioRouteDecision.Android -> androidProvider.getFormatSupport(formatConfig)
            is ExternalAudioRouteDecision.Stop -> AudioOutputProvider.FormatSupport.UNSUPPORTED
            is ExternalAudioRouteDecision.Direct -> AudioOutputProvider.FormatSupport.Builder()
                .setFormatSupportLevel(
                    if (decision.supportWithTranscoding) {
                        AudioOutputProvider.FORMAT_SUPPORTED_WITH_TRANSCODING
                    } else {
                        AudioOutputProvider.FORMAT_SUPPORTED_DIRECTLY
                    },
                )
                .build()
        }
    }

    override fun getOutputConfig(
        formatConfig: AudioOutputProvider.FormatConfig,
    ): AudioOutputProvider.OutputConfig {
        val decision = directDecision(formatConfig) ?: return androidProvider.getOutputConfig(formatConfig)
        return when (decision) {
            is ExternalAudioRouteDecision.Android -> androidProvider.getOutputConfig(formatConfig)
            is ExternalAudioRouteDecision.Stop -> throw AudioOutputProvider.ConfigurationException(decision.reason)
            is ExternalAudioRouteDecision.Direct -> {
                val outputEncoding = if (decision.repackPacked24To32) {
                    C.ENCODING_PCM_24BIT
                } else {
                    encodingFor(decision.streamRequest.pcm.bytesPerSampleSlot)
                }
                val outputFrameBytes = decision.streamRequest.pcm.channelCount * bytesPerSample(outputEncoding)
                val config = AudioOutputProvider.OutputConfig.Builder()
                    .setEncoding(outputEncoding)
                    .setSampleRate(decision.streamRequest.pcm.sampleRateHz)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_STEREO)
                    .setIsTunneling(false)
                    .setIsOffload(false)
                    .setBufferSize(bufferFrames(decision) * outputFrameBytes)
                    .setAudioAttributes(formatConfig.audioAttributes)
                    .setAudioSessionId(C.AUDIO_SESSION_ID_UNSET)
                    .setVirtualDeviceId(C.INDEX_UNSET)
                    .setUsePlaybackParameters(false)
                    .setUseOffloadGapless(false)
                    .build()
                routes[config] = decision
                config
            }
        }
    }

    override fun getAudioOutput(config: AudioOutputProvider.OutputConfig): AudioOutput {
        val decision = routes.remove(config) ?: return androidProvider.getAudioOutput(config)
        return try {
            val stream = externalAudioManager.openDirectStream(decision.streamRequest)
            UsbDirectAudioOutput(
                stream = stream,
                inputEncoding = config.encoding,
                decision = decision,
            )
        } catch (error: ExternalAudioStreamException) {
            throw AudioOutputProvider.InitializationException(error)
        } catch (error: RuntimeException) {
            throw AudioOutputProvider.InitializationException(error)
        }
    }

    override fun addListener(listener: AudioOutputProvider.Listener) {
        listeners += listener
        if (supportObserver == null) {
            supportObserver = scope.launch {
                coordinator.snapshot
                    .map { snapshot ->
                        val selected = snapshot.externalState.devices.firstOrNull {
                            it.id == snapshot.externalState.selectedDeviceId
                        }
                        snapshot.appSettings.externalAudio to selected
                    }
                    .distinctUntilChanged()
                    .drop(1)
                    .collect { listeners.forEach(AudioOutputProvider.Listener::onFormatSupportChanged) }
            }
        }
    }

    override fun removeListener(listener: AudioOutputProvider.Listener) {
        listeners -= listener
    }

    override fun setClock(clock: Clock) {
        androidProvider.setClock(clock)
    }

    override fun release() {
        supportObserver?.cancel()
        supportObserver = null
        scope.cancel()
        routes.clear()
        listeners.clear()
        externalAudioManager.closeActiveStream()
        androidProvider.release()
    }

    private fun directDecision(
        config: AudioOutputProvider.FormatConfig,
    ): ExternalAudioRouteDecision? {
        if (!allowDirectOutput) return null
        if (coordinator.snapshot.value.appSettings.externalAudio.mode != ExternalAudioMode.DIRECT_WHEN_AVAILABLE) {
            return null
        }
        val format = config.format
        if (format.sampleMimeType != MimeTypes.AUDIO_RAW || format.sampleRate <= 0 || format.channelCount != 2) {
            return ExternalAudioRouteDecision.Stop("Direct USB requires decoded stereo PCM")
        }
        val request = when (format.pcmEncoding) {
            C.ENCODING_PCM_16BIT -> UsbPcmRequest(format.sampleRate, 2, 2, 16)
            C.ENCODING_PCM_24BIT -> UsbPcmRequest(format.sampleRate, 2, 3, 24)
            C.ENCODING_PCM_32BIT -> UsbPcmRequest(format.sampleRate, 2, 4, 32)
            C.ENCODING_PCM_FLOAT,
            C.ENCODING_PCM_8BIT -> UsbPcmRequest(format.sampleRate, 2, 2, 16)
            else -> return ExternalAudioRouteDecision.Stop("Unsupported decoded PCM encoding")
        }
        val decision = coordinator.decide(request)
        if (format.pcmEncoding !in setOf(C.ENCODING_PCM_FLOAT, C.ENCODING_PCM_8BIT)) return decision
        return if (decision is ExternalAudioRouteDecision.Direct) {
            decision.copy(
                supportWithTranscoding = true,
                bitPerfectActive = false,
                bitPerfectInactiveReason = "Format conversion required",
            )
        } else {
            decision
        }
    }

    private fun bufferFrames(decision: ExternalAudioRouteDecision.Direct): Int =
        when (decision.streamRequest.bufferProfile) {
            com.tanos.inami.model.UsbBufferProfile.SAFE -> decision.streamRequest.pcm.sampleRateHz / 2
            com.tanos.inami.model.UsbBufferProfile.BALANCED -> decision.streamRequest.pcm.sampleRateHz / 4
            com.tanos.inami.model.UsbBufferProfile.LOW_LATENCY -> decision.streamRequest.pcm.sampleRateHz / 10
        }.coerceAtLeast(256)

    private fun encodingFor(bytesPerSample: Int): Int = when (bytesPerSample) {
        2 -> C.ENCODING_PCM_16BIT
        3 -> C.ENCODING_PCM_24BIT
        4 -> C.ENCODING_PCM_32BIT
        else -> C.ENCODING_INVALID
    }

    private fun bytesPerSample(encoding: Int): Int = when (encoding) {
        C.ENCODING_PCM_16BIT -> 2
        C.ENCODING_PCM_24BIT -> 3
        C.ENCODING_PCM_32BIT -> 4
        else -> 2
    }
}
