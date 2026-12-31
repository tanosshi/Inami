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
import com.tanos.inami.externalaudio.AaudioExclusiveOutput
import com.tanos.inami.externalaudio.ExternalAudioError
import com.tanos.inami.externalaudio.ExternalAudioManager
import com.tanos.inami.externalaudio.ExternalAudioStreamException
import com.tanos.inami.externalaudio.Dsd
import com.tanos.inami.externalaudio.UsbPcmEncoding
import com.tanos.inami.externalaudio.UsbPcmRequest
import com.tanos.inami.model.ExternalAudioFailurePolicy
import com.tanos.inami.model.UsbBufferProfile
import com.tanos.inami.model.UsbOutputMethod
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
    private val androidUsbDriver: AndroidUsbDriver,
    private val allowDirectOutput: () -> Boolean,
    private val isDspTransparent: () -> Boolean,
) : AudioOutputProvider {
    private val androidProvider = AudioTrackAudioOutputProvider.Builder(context).build()
    private val listeners = CopyOnWriteArraySet<AudioOutputProvider.Listener>()
    // direct route must stay known for as long as its config is in use, not only for the first output.
    private val routes = ArrayDeque<Route>()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var supportObserver: Job? = null

    override fun getFormatSupport(
        formatConfig: AudioOutputProvider.FormatConfig,
    ): AudioOutputProvider.FormatSupport {
        // With an HDMI receiver attached, Android would take undecoded Dolby or DTS there instead of to the DAC.
        // Refused here, the song is decoded and reaches the DAC as PCM.
        if (formatConfig.format.sampleMimeType != MimeTypes.AUDIO_RAW && allowDirectOutput() && coordinator.directOutputExpected()) {
            return AudioOutputProvider.FormatSupport.UNSUPPORTED
        }
        val decision = directDecision(formatConfig) ?: return androidProvider.getFormatSupport(formatConfig)
        return when (decision) {
            is ExternalAudioRouteDecision.Android -> androidProvider.getFormatSupport(formatConfig)
            is ExternalAudioRouteDecision.Stop -> AudioOutputProvider.FormatSupport.UNSUPPORTED
            // Every linear PCM layout is packed natively, so decoders may hand over float or 24-bit PCM.
            is ExternalAudioRouteDecision.Direct, is ExternalAudioRouteDecision.Exclusive ->
                AudioOutputProvider.FormatSupport.Builder()
                .setFormatSupportLevel(AudioOutputProvider.FORMAT_SUPPORTED_DIRECTLY)
                .build()
        }
    }

    override fun getOutputConfig(
        formatConfig: AudioOutputProvider.FormatConfig,
    ): AudioOutputProvider.OutputConfig {
        val decision = directDecision(formatConfig) ?: return androidProvider.getOutputConfig(formatConfig)
        return when (decision) {
            is ExternalAudioRouteDecision.Android -> {
                if (decision.usbDriver) handOverToAndroidDriver() else androidUsbDriver.release()
                androidProvider.getOutputConfig(formatConfig)
            }
            is ExternalAudioRouteDecision.Stop -> throw AudioOutputProvider.ConfigurationException(decision.reason)
            is ExternalAudioRouteDecision.Direct -> {
                androidUsbDriver.release()
                val pcm = decision.streamRequest.pcm
                val config = AudioOutputProvider.OutputConfig.Builder()
                    .setEncoding(formatConfig.format.pcmEncoding)
                    .setSampleRate(pcm.sampleRateHz)
                    .setChannelMask(Util.getAudioTrackChannelConfig(pcm.channelCount))
                    .setIsTunneling(false)
                    .setIsOffload(false)
                    .setBufferSize(bufferFrames(decision.streamRequest.bufferProfile, pcm) * pcm.bytesPerFrame)
                    .setAudioAttributes(directAudioAttributes(formatConfig.audioAttributes))
                    .setAudioSessionId(C.AUDIO_SESSION_ID_UNSET)
                    .setVirtualDeviceId(C.INDEX_UNSET)
                    .setUsePlaybackParameters(false)
                    .setUseOffloadGapless(false)
                    .build()
                remember(Route(config, decision, formatConfig))
                config
            }
            is ExternalAudioRouteDecision.Exclusive -> {
                androidUsbDriver.release()
                val pcm = decision.request
                val config = AudioOutputProvider.OutputConfig.Builder()
                    .setEncoding(formatConfig.format.pcmEncoding)
                    .setSampleRate(pcm.sampleRateHz)
                    .setChannelMask(Util.getAudioTrackChannelConfig(pcm.channelCount))
                    .setIsTunneling(false)
                    .setIsOffload(false)
                    .setBufferSize(bufferFrames(UsbBufferProfile.LOW_LATENCY, pcm) * pcm.bytesPerFrame)
                    .setAudioAttributes(directAudioAttributes(formatConfig.audioAttributes))
                    .setAudioSessionId(C.AUDIO_SESSION_ID_UNSET)
                    .setVirtualDeviceId(C.INDEX_UNSET)
                    .setUsePlaybackParameters(false)
                    .setUseOffloadGapless(false)
                    .build()
                remember(Route(config, decision, formatConfig))
                config
            }
        }
    }

    override fun getAudioOutput(config: AudioOutputProvider.OutputConfig): AudioOutput {
        val route = routeFor(config) ?: return androidProvider.getAudioOutput(config)
        val decision = route.decision
        if (decision is ExternalAudioRouteDecision.Exclusive) return openExclusive(route, decision)
        val direct = decision as ExternalAudioRouteDecision.Direct
        if (coordinator.selectedDeviceFailed() && !direct.streamRequest.pcm.dop) {
            return fallBackAfterFailedStart(route, direct, null)
        }
        val failure = try {
            val stream = externalAudioManager.openDirectStream(direct.streamRequest)
            return UsbDirectAudioOutput(
                stream = stream,
                bitPerfectActive = direct.bitPerfectActive,
                softwareVolume = direct.softwareVolume,
                systemGain = systemVolume.gain,
                scope = scope,
                onEngineFailure = ::onEngineFailure,
            )
        } catch (error: ExternalAudioStreamException) {
            error
        } catch (error: RuntimeException) {
            error
        }
        return fallBackAfterFailedStart(route, direct, failure)
    }

    // Android may keep the shared mixer even when asked for exclusive: the read-back catches it, and the route
    // returns to Android audio saying why rather than claiming bit-perfect delivery.
    private fun openExclusive(
        route: Route,
        decision: ExternalAudioRouteDecision.Exclusive,
    ): AudioOutput {
        val request = decision.request
        val failure = try {
            val stream = AaudioExclusiveOutput.open(request, request.sampleRateHz / 100)
            return UsbDirectAudioOutput(
                stream = stream,
                bitPerfectActive = decision.bitPerfectActive,
                softwareVolume = decision.softwareVolume,
                systemGain = systemVolume.gain,
                scope = scope,
            )
        } catch (error: ExternalAudioStreamException) {
            error
        } catch (error: RuntimeException) {
            error
        }
        val reason = (failure as? ExternalAudioStreamException)?.error
            ?.let { it as? ExternalAudioError.ExclusiveDenied }?.reason
            ?: failure.message
            ?: "Exclusive audio couldn't start"
        coordinator.reportExclusiveDenied(reason)
        forget(route.config)
        listeners.forEach(AudioOutputProvider.Listener::onFormatSupportChanged)
        androidUsbDriver.release()
        return androidProvider.getAudioOutput(androidConfigFor(route))
    }

    // A DAC that refuses to start must not leave the player silent: later streams follow the failure policy,
    // and this one moves to Android (its USB driver in Automatic mode) at once when that is allowed. DoP never
    // does, because it would play as noise.
    private fun fallBackAfterFailedStart(
        route: Route,
        decision: ExternalAudioRouteDecision.Direct,
        failure: Exception?,
    ): AudioOutput {
        val config = route.config
        val snapshot = coordinator.snapshot.value
        val settings = snapshot.appSettings.externalAudio
        val attached = snapshot.externalState.devices.any {
            it.id == snapshot.externalState.selectedDeviceId
        }
        val detached = !attached ||
            (failure as? ExternalAudioStreamException)?.error == ExternalAudioError.DeviceDetached
        if (failure != null && !detached) {
            val deviceId = snapshot.externalState.selectedDeviceId
            val reason = "Inami's USB engine couldn't start the DAC (${(failure as? ExternalAudioStreamException)?.error ?: failure.message})"
            if (deviceId != null) coordinator.reportDirectStartFailure(deviceId, reason)
            listeners.forEach(AudioOutputProvider.Listener::onFormatSupportChanged)
        }
        forget(config)
        val fallback = !decision.streamRequest.pcm.dop &&
            (detached || settings.failurePolicy == ExternalAudioFailurePolicy.FALLBACK_TO_ANDROID)
        if (fallback) {
            if (settings.usbOutputMethod == UsbOutputMethod.AUTOMATIC) handOverToAndroidDriver()
            try {
                return androidProvider.getAudioOutput(androidConfigFor(route))
            } catch (androidFailure: AudioOutputProvider.InitializationException) {
                failure?.addSuppressed(androidFailure)
                if (failure == null) throw androidFailure
            }
        }
        throw AudioOutputProvider.InitializationException(failure ?: IllegalStateException("USB DAC unavailable"))
    }

    private fun onEngineFailure(reason: String): Boolean {
        val snapshot = coordinator.snapshot.value
        if (snapshot.appSettings.externalAudio.usbOutputMethod != UsbOutputMethod.AUTOMATIC) return false
        val deviceId = snapshot.externalState.selectedDeviceId ?: return false
        coordinator.reportDirectStartFailure(deviceId, "Inami's USB engine stopped: $reason")
        listeners.forEach(AudioOutputProvider.Listener::onFormatSupportChanged)
        return true
    }

    // Android's USB driver needs the DAC's interfaces back from Inami and a moment to bring the card up; music must
    private fun handOverToAndroidDriver() {
        externalAudioManager.releaseToAndroid()
        val state = externalAudioManager.state.value
        // An unplugged DAC won't come back as an Android output, so don't hold playback waiting for it.
        if (state.devices.any { it.id == state.selectedDeviceId }) androidUsbDriver.awaitUsbOutput(DRIVER_WAIT_MS)
    }

    // The direct engine's config asks for its own large buffer, which Android's AudioTrack can refuse (seen as
    // repeated float AudioTrack init failures on a CX31993). Android sizes its own track; the PCM format the sink
    // already produces must stay the same, so Android's config is only taken when it matches.
    private fun androidConfigFor(route: Route): AudioOutputProvider.OutputConfig {
        val direct = route.config
        val android = runCatching { androidProvider.getOutputConfig(route.formatConfig) }.getOrNull()
        return if (
            android != null && android.encoding == direct.encoding &&
            android.sampleRate == direct.sampleRate && android.channelMask == direct.channelMask
        ) {
            android
        } else {
            direct
        }
    }

    private fun remember(route: Route) =
        synchronized(routes) {
            routes.removeAll { it.config === route.config }
            routes.addLast(route)
            while (routes.size > MAX_ROUTES) routes.removeFirst()
        }

    private fun routeFor(config: AudioOutputProvider.OutputConfig): Route? =
        synchronized(routes) { routes.lastOrNull { it.config === config } }

    private fun forget(config: AudioOutputProvider.OutputConfig) = synchronized(routes) {
        routes.removeAll { it.config === config }
    }

    private data class Route(
        val config: AudioOutputProvider.OutputConfig,
        val decision: ExternalAudioRouteDecision,
        val formatConfig: AudioOutputProvider.FormatConfig,
    )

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
        synchronized(routes) { routes.clear() }
        androidUsbDriver.release()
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
        val directWanted = ExternalAudioRouting.directWanted(snapshot.appSettings.externalAudio)
        // DoP played through Android's mixer is full-scale noise: it may only ever go to the DAC.
        if (dopStream && (!allowDirectOutput() || !directWanted)) {
            return ExternalAudioRouteDecision.Stop("DoP can only play through a USB DAC")
        }
        if (!allowDirectOutput() || !directWanted) return null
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

    /** Direct USB owns the samples: never let the platform spatializer mix or widen the stream. */
    private fun directAudioAttributes(attributes: androidx.media3.common.AudioAttributes) =
        androidx.media3.common.AudioAttributes.Builder()
            .setUsage(attributes.usage)
            .setContentType(attributes.contentType)
            .setFlags(attributes.flags)
            .setSpatializationBehavior(C.SPATIALIZATION_BEHAVIOR_NEVER)
            .build()

    private fun bufferFrames(profile: UsbBufferProfile, pcm: UsbPcmRequest): Int =
        when (profile) {
            UsbBufferProfile.SAFE -> pcm.sampleRateHz / 2
            UsbBufferProfile.BALANCED -> pcm.sampleRateHz / 4
            UsbBufferProfile.LOW_LATENCY -> pcm.sampleRateHz / 10
        }.coerceAtLeast(256)

    private companion object {
        const val MAX_ROUTES = 8
        const val DRIVER_WAIT_MS = 3_000L
    }
}
