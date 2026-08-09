package com.tanos.inami.playback.external

import com.tanos.inami.common.ApplicationScope
import com.tanos.inami.data.SettingsRepository
import com.tanos.inami.externalaudio.ExternalAudioManager
import com.tanos.inami.externalaudio.ExternalAudioState
import com.tanos.inami.externalaudio.UsbAudioFormat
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
        val format: UsbAudioFormat,
        val supportWithTranscoding: Boolean,
        val bitPerfectActive: Boolean,
        val bitPerfectInactiveReason: String?,
        val softwareVolume: Boolean,
        val repackPacked24To32: Boolean,
    ) : ExternalAudioRouteDecision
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

    fun decide(request: UsbPcmRequest): ExternalAudioRouteDecision {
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
        if (settings.sampleRateMode == UsbSampleRateMode.PREFERRED_RATE &&
            settings.preferredSampleRate != null &&
            settings.preferredSampleRate != request.sampleRateHz
        ) {
            return report(
                unsupportedDecision("Sample-rate conversion is unavailable", settings.unsupportedFormatPolicy),
                settings.bitPerfectEnabled,
            )
        }

        val exactFormat = externalAudioManager.findDirectFormat(request)
        val repackRequest = if (exactFormat == null && request.bytesPerSampleSlot == 3 && request.validBitsPerSample == 24) {
            request.copy(bytesPerSampleSlot = 4)
        } else {
            null
        }
        val repackFormat = repackRequest?.let(externalAudioManager::findDirectFormat)
        val conversionRequest = if (
            exactFormat == null &&
            repackFormat == null &&
            settings.unsupportedFormatPolicy == UnsupportedUsbFormatPolicy.CONVERT_TO_PCM
        ) {
            request.copy(bytesPerSampleSlot = 2, validBitsPerSample = 16)
        } else {
            null
        }
        val conversionFormat = conversionRequest?.let(externalAudioManager::findDirectFormat)
        val selectedRequest = when {
            exactFormat != null -> request
            repackFormat != null -> repackRequest
            conversionFormat != null -> conversionRequest
            else -> null
        }
        val selectedFormat = exactFormat ?: repackFormat ?: conversionFormat
        if (selectedRequest == null || selectedFormat == null) {
            return report(
                unsupportedDecision("Requested PCM format is unavailable", settings.unsupportedFormatPolicy),
                settings.bitPerfectEnabled,
            )
        }

        val converted = conversionFormat != null && selectedFormat == conversionFormat
        val repacked = repackFormat != null && selectedFormat == repackFormat
        val processingReason = bitPerfectInactiveReason(current.appSettings, converted)
        val bitPerfectActive = settings.bitPerfectEnabled && processingReason == null
        val decision = ExternalAudioRouteDecision.Direct(
            streamRequest = UsbDirectStreamRequest(selectedRequest, settings.bufferProfile),
            format = selectedFormat,
            supportWithTranscoding = converted,
            bitPerfectActive = bitPerfectActive,
            bitPerfectInactiveReason = if (settings.bitPerfectEnabled) processingReason else null,
            softwareVolume = !bitPerfectActive && settings.volumeMode in setOf(UsbVolumeMode.AUTO, UsbVolumeMode.SOFTWARE),
            repackPacked24To32 = repacked,
        )
        return report(decision, settings.bitPerfectEnabled)
    }

    private fun bitPerfectInactiveReason(settings: AppSettings, converted: Boolean): String? = when {
        converted -> "Format conversion required"
        settings.externalAudio.volumeMode == UsbVolumeMode.SOFTWARE -> "Software volume active"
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
}
