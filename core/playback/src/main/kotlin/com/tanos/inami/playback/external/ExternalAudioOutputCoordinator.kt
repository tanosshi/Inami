package com.tanos.inami.playback.external

import com.tanos.inami.common.ApplicationScope
import com.tanos.inami.data.SettingsRepository
import com.tanos.inami.externalaudio.ExternalAudioManager
import com.tanos.inami.externalaudio.ExternalAudioState
import com.tanos.inami.externalaudio.Dsd
import com.tanos.inami.externalaudio.UsbAudioSupportLevel
import com.tanos.inami.externalaudio.UsbPcmEncoding
import com.tanos.inami.externalaudio.UsbOutputPlan
import com.tanos.inami.externalaudio.UsbDirectStreamRequest
import com.tanos.inami.externalaudio.UsbPcmRequest
import com.tanos.inami.model.AppSettings
import com.tanos.inami.model.ExternalAudioFailurePolicy
import com.tanos.inami.model.ExternalAudioMode
import com.tanos.inami.model.UnsupportedUsbFormatPolicy
import com.tanos.inami.model.UsbSampleRateMode
import com.tanos.inami.model.UsbVolumeMode
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn

data class ExternalAudioRuntimeSnapshot(
    val appSettings: AppSettings = AppSettings(),
    val externalState: ExternalAudioState = ExternalAudioState(),
)

sealed interface ExternalAudioRouteDecision {
    data class Android(val reason: String? = null) : ExternalAudioRouteDecision
    data class Stop(val reason: String) : ExternalAudioRouteDecision
    data class Direct(
        val streamRequest: UsbDirectStreamRequest,
        val bitPerfectActive: Boolean,
        val bitPerfectInactiveReason: String?,
        val softwareVolume: Boolean,
    ) : ExternalAudioRouteDecision {
        val plan: UsbOutputPlan get() = streamRequest.plan
    }
}

@Singleton
class ExternalAudioOutputCoordinator @Inject constructor(
    settingsRepository: SettingsRepository,
    private val externalAudioManager: ExternalAudioManager,
    @ApplicationScope applicationScope: CoroutineScope,
) {
    val snapshot: StateFlow<ExternalAudioRuntimeSnapshot> = combine(
        settingsRepository.observeSettings(),
        externalAudioManager.state,
        ::ExternalAudioRuntimeSnapshot,
    ).stateIn(
        applicationScope,
        SharingStarted.Eagerly,
        ExternalAudioRuntimeSnapshot(),
    )

    /** True when a permitted, verified DAC is set to take streams directly, bypassing Android's mixer. */
    fun directOutputExpected(): Boolean {
        val current = snapshot.value
        if (current.appSettings.externalAudio.mode != ExternalAudioMode.DIRECT_WHEN_AVAILABLE) return false
        val selected = current.externalState.devices.firstOrNull { it.id == current.externalState.selectedDeviceId }
        return selected != null && selected.hasPermission && selected.supportLevel in DIRECT_SUPPORT_LEVELS
    }

    fun supportsDop(dsdRateHz: Int, channelCount: Int): Boolean {
        val dopRate = Dsd.dopRateHz(dsdRateHz)
        val plan = externalAudioManager.planOutput(
            request = UsbPcmRequest(dopRate, channelCount, UsbPcmEncoding.PCM_24, dop = true),
            targetRateHz = dopRate,
            allowResampling = false,
        ) ?: return false
        return !plan.resampling && plan.format.bitDepth >= 24
    }

    /**
     * Routes a decoded stream. [dspTransparent] reports whether ReplayGain, normalisation and the
     * equaliser currently leave samples untouched, which bit-perfect delivery requires.
     */
    fun decide(request: UsbPcmRequest, dspTransparent: Boolean): ExternalAudioRouteDecision {
        val current = snapshot.value
        val settings = current.appSettings.externalAudio
        if (settings.mode != ExternalAudioMode.DIRECT_WHEN_AVAILABLE) {
            return report(
                ExternalAudioRouteDecision.Android(
                    if (settings.mode == ExternalAudioMode.ASK_WHEN_CONNECTED) "Waiting for user routing choice" else null,
                ),
                settings.bitPerfectEnabled,
            )
        }

        val selected = current.externalState.devices.firstOrNull {
            it.id == current.externalState.selectedDeviceId
        }
        if (selected == null) {
            return report(failureDecision("No selected USB DAC", settings.failurePolicy), settings.bitPerfectEnabled)
        }
        if (!selected.hasPermission) {
            return report(failureDecision("USB permission required", settings.failurePolicy), settings.bitPerfectEnabled)
        }
        if (settings.volumeMode == UsbVolumeMode.HARDWARE) {
            return report(
                failureDecision("Hardware volume is not validated for this DAC", settings.failurePolicy),
                settings.bitPerfectEnabled,
            )
        }
        if (settings.bitPerfectEnabled &&
            settings.volumeMode in setOf(UsbVolumeMode.AUTO, UsbVolumeMode.FIXED) &&
            !settings.fixedOutputWarningAccepted
        ) {
            return report(
                failureDecision("Full-level fixed output warning has not been accepted", settings.failurePolicy),
                bitPerfectRequested = true,
            )
        }

        if (request.dop) return report(dopDecision(request, settings), bitPerfectRequested = true)

        val preferredRate = settings.preferredSampleRate
            ?.takeIf { settings.sampleRateMode == UsbSampleRateMode.PREFERRED_RATE }
        val targetRate = preferredRate ?: request.sampleRateHz
        val plan = externalAudioManager.planOutput(
            request = request,
            targetRateHz = targetRate,
            allowResampling = settings.resampleUnsupportedRates || targetRate != request.sampleRateHz,
        ) ?: return report(
            unsupportedDecision(
                if (settings.resampleUnsupportedRates) {
                    "The DAC has no matching stream format"
                } else {
                    "The DAC cannot run ${request.sampleRateHz} Hz and resampling is off"
                },
                settings.unsupportedFormatPolicy,
            ),
            settings.bitPerfectEnabled,
        )

        val processingReason = bitPerfectInactiveReason(settings.volumeMode, request, plan, dspTransparent)
        val bitPerfectActive = settings.bitPerfectEnabled && processingReason == null
        val decision = ExternalAudioRouteDecision.Direct(
            streamRequest = UsbDirectStreamRequest(
                pcm = request,
                plan = plan,
                bufferProfile = settings.bufferProfile,
                resamplerQuality = settings.resamplerQuality,
                keepAliveWhilePaused = settings.keepConnectionWhilePaused,
            ),
            bitPerfectActive = bitPerfectActive,
            bitPerfectInactiveReason = if (settings.bitPerfectEnabled) processingReason else null,
            softwareVolume = !bitPerfectActive && settings.volumeMode in setOf(UsbVolumeMode.AUTO, UsbVolumeMode.SOFTWARE),
        )
        return report(decision, settings.bitPerfectEnabled)
    }

    // DoP through Android plays as full-scale noise: exact DAC rate only, never a fallback.
    private fun dopDecision(request: UsbPcmRequest, settings: com.tanos.inami.model.ExternalAudioSettings): ExternalAudioRouteDecision {
        val plan = externalAudioManager.planOutput(request, request.sampleRateHz, allowResampling = false)
            ?.takeIf { !it.resampling && it.format.bitDepth >= 24 }
            ?: return ExternalAudioRouteDecision.Stop("The DAC can't take this DSD rate as DoP")
        return ExternalAudioRouteDecision.Direct(
            streamRequest = UsbDirectStreamRequest(
                pcm = request,
                plan = plan,
                bufferProfile = settings.bufferProfile,
                resamplerQuality = settings.resamplerQuality,
                keepAliveWhilePaused = settings.keepConnectionWhilePaused,
            ),
            bitPerfectActive = true,
            bitPerfectInactiveReason = null,
            softwareVolume = false,
        )
    }

    private fun bitPerfectInactiveReason(
        volumeMode: UsbVolumeMode,
        request: UsbPcmRequest,
        plan: UsbOutputPlan,
        dspTransparent: Boolean,
    ): String? = when {
        plan.resampling -> "Resampling ${plan.sourceRateHz} Hz to ${plan.outputRateHz} Hz"
        plan.format.bitDepth < request.encoding.significantBits -> "DAC resolution is below the source"
        !dspTransparent -> "ReplayGain, normalization or equalizer is active"
        volumeMode == UsbVolumeMode.SOFTWARE -> "Software volume active"
        else -> null
    }

    private fun failureDecision(
        reason: String,
        policy: ExternalAudioFailurePolicy,
    ): ExternalAudioRouteDecision = when (policy) {
        ExternalAudioFailurePolicy.FALLBACK_TO_ANDROID -> ExternalAudioRouteDecision.Android(reason)
        ExternalAudioFailurePolicy.STOP_PLAYBACK -> ExternalAudioRouteDecision.Stop(reason)
    }

    private fun unsupportedDecision(
        reason: String,
        policy: UnsupportedUsbFormatPolicy,
    ): ExternalAudioRouteDecision = when (policy) {
        UnsupportedUsbFormatPolicy.FALLBACK_TO_ANDROID,
        UnsupportedUsbFormatPolicy.CONVERT_TO_PCM -> ExternalAudioRouteDecision.Android(reason)
        UnsupportedUsbFormatPolicy.STOP_PLAYBACK -> ExternalAudioRouteDecision.Stop(reason)
    }

    private fun report(
        decision: ExternalAudioRouteDecision,
        bitPerfectRequested: Boolean,
    ): ExternalAudioRouteDecision {
        val direct = decision as? ExternalAudioRouteDecision.Direct
        externalAudioManager.updateRoutingDiagnostics(
            bitPerfectRequested = bitPerfectRequested,
            bitPerfectActive = direct?.bitPerfectActive == true,
            bitPerfectInactiveReason = direct?.bitPerfectInactiveReason
                ?: if (bitPerfectRequested && decision !is ExternalAudioRouteDecision.Direct) "Using Android audio" else null,
            fallbackReason = (decision as? ExternalAudioRouteDecision.Android)?.reason,
        )
        return decision
    }

    private companion object {
        val DIRECT_SUPPORT_LEVELS = setOf(
            UsbAudioSupportLevel.PROBE_WORKS,
            UsbAudioSupportLevel.DIRECT_PCM_EXPERIMENTAL,
            UsbAudioSupportLevel.DIRECT_PCM_VALIDATED,
            UsbAudioSupportLevel.HARDWARE_VOLUME_VALIDATED,
        )
    }
}
