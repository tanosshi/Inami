package com.tanos.inami.playback.external

import android.content.Context
import androidx.media3.common.C
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.Clock
import androidx.media3.common.util.UnstableApi
import androidx.media3.common.util.Util
import androidx.media3.exoplayer.audio.AudioOutput
import androidx.media3.exoplayer.audio.AudioOutputProvider
import androidx.media3.exoplayer.audio.AudioTrackAudioOutputProvider
import com.tanos.inami.externalaudio.ExternalAudioManager
import com.tanos.inami.externalaudio.ExternalAudioStreamException
import com.tanos.inami.externalaudio.Dsd
import com.tanos.inami.externalaudio.UsbPcmEncoding
import com.tanos.inami.externalaudio.UsbPcmRequest
import com.tanos.inami.model.ExternalAudioFailurePolicy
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
    private val systemVolume: UsbSystemVolume,
    private val allowDirectOutput: Boolean,
    private val isDspTransparent: () -> Boolean,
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
            // Every linear PCM layout is packed natively, so decoders may hand over float or 24-bit PCM.
            is ExternalAudioRouteDecision.Direct -> AudioOutputProvider.FormatSupport.Builder()
                .setFormatSupportLevel(AudioOutputProvider.FORMAT_SUPPORTED_DIRECTLY)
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
                val pcm = decision.streamRequest.pcm
                val config = AudioOutputProvider.OutputConfig.Builder()
                    .setEncoding(formatConfig.format.pcmEncoding)
                    .setSampleRate(pcm.sampleRateHz)
                    .setChannelMask(Util.getAudioTrackChannelConfig(pcm.channelCount))
                    .setIsTunneling(false)
                    .setIsOffload(false)
                    .setBufferSize(bufferFrames(decision) * pcm.bytesPerFrame)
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
        val failure = try {
            val stream = externalAudioManager.openDirectStream(decision.streamRequest)
            return UsbDirectAudioOutput(stream, decision, systemVolume.gain, scope)
        } catch (error: ExternalAudioStreamException) {
            error
        } catch (error: RuntimeException) {
            error
        }
        return fallBackAfterFailedStart(config, decision, failure)
    }

    // A DAC that refuses to start must not leave the player silent: later streams follow the failure policy,
    // and this one moves to Android at once when that is allowed. DoP never does, because it would play as noise.
    private fun fallBackAfterFailedStart(
        config: AudioOutputProvider.OutputConfig,
        decision: ExternalAudioRouteDecision.Direct,
        failure: Exception,
    ): AudioOutput {
        val snapshot = coordinator.snapshot.value
        val deviceId = snapshot.externalState.selectedDeviceId
        val reason = "The DAC didn't start: ${(failure as? ExternalAudioStreamException)?.error ?: failure.message}"
        if (deviceId != null) coordinator.reportDirectStartFailure(deviceId, reason)
        listeners.forEach(AudioOutputProvider.Listener::onFormatSupportChanged)
        val fallback = !decision.streamRequest.pcm.dop &&
            snapshot.appSettings.externalAudio.failurePolicy == ExternalAudioFailurePolicy.FALLBACK_TO_ANDROID
        if (fallback) {
            try {
                return androidProvider.getAudioOutput(config)
            } catch (androidFailure: AudioOutputProvider.InitializationException) {
                failure.addSuppressed(androidFailure)
            }
        }
        throw AudioOutputProvider.InitializationException(failure)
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
        val format = config.format
        val dopStream = format.codecs == Dsd.CODECS_DOP
        val snapshot = coordinator.snapshot.value
        val directWanted = ExternalAudioRouting.directWanted(
            snapshot.appSettings.externalAudio,
            snapshot.externalState,
            snapshot.session,
        )
        // DoP played through Android's mixer is full-scale noise: it may only ever go to the DAC.
        if (dopStream && (!allowDirectOutput || !directWanted)) {
            return ExternalAudioRouteDecision.Stop("DoP can only play through a USB DAC")
        }
        if (!allowDirectOutput || !directWanted) return null
        if (format.sampleMimeType != MimeTypes.AUDIO_RAW || format.sampleRate <= 0 || format.channelCount !in 1..8) {
            return if (dopStream) ExternalAudioRouteDecision.Stop("Direct USB requires decoded PCM") else null
        }
        val encoding = when (format.pcmEncoding) {
            C.ENCODING_PCM_16BIT -> UsbPcmEncoding.PCM_16
            C.ENCODING_PCM_24BIT -> UsbPcmEncoding.PCM_24
            C.ENCODING_PCM_32BIT -> UsbPcmEncoding.PCM_32
            C.ENCODING_PCM_FLOAT -> UsbPcmEncoding.PCM_FLOAT
            else -> return if (dopStream) {
                ExternalAudioRouteDecision.Stop("DoP needs integer PCM")
            } else {
                ExternalAudioRouteDecision.Android("Unsupported decoded PCM encoding")
            }
        }

        return coordinator.decide(
            UsbPcmRequest(format.sampleRate, format.channelCount, encoding, dop = dopStream),
            dspTransparent = isDspTransparent(),
        )
    }

    private fun bufferFrames(decision: ExternalAudioRouteDecision.Direct): Int =
        when (decision.streamRequest.bufferProfile) {
            com.tanos.inami.model.UsbBufferProfile.SAFE -> decision.streamRequest.pcm.sampleRateHz / 2
            com.tanos.inami.model.UsbBufferProfile.BALANCED -> decision.streamRequest.pcm.sampleRateHz / 4
            com.tanos.inami.model.UsbBufferProfile.LOW_LATENCY -> decision.streamRequest.pcm.sampleRateHz / 10
        }.coerceAtLeast(256)
}
