package com.tanos.inami.playback.external

import com.tanos.inami.common.ApplicationScope
import com.tanos.inami.data.SettingsRepository
import com.tanos.inami.externalaudio.DacSupportProfile
import com.tanos.inami.externalaudio.ExternalAudioConnectionState
import com.tanos.inami.externalaudio.ExternalAudioManager
import com.tanos.inami.externalaudio.ExternalAudioState
import com.tanos.inami.externalaudio.UsbDirectStreamRequest
import com.tanos.inami.externalaudio.UsbOutputPlan
import com.tanos.inami.externalaudio.UsbPcmEncoding
import com.tanos.inami.externalaudio.UsbPcmRequest
import com.tanos.inami.model.AppSettings
import com.tanos.inami.model.ExternalAudioMode
import com.tanos.inami.model.UsbOutputMethod
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class ExternalAudioRuntimeSnapshot(
    val appSettings: AppSettings = AppSettings(),
    val externalState: ExternalAudioState = ExternalAudioState(),
    val session: RoutingSession = RoutingSession(),
)

sealed interface ExternalAudioRouteDecision {
    data class Android(val reason: String? = null, val usbDriver: Boolean = false) : ExternalAudioRouteDecision
    data class Stop(val reason: String) : ExternalAudioRouteDecision
    /** The phone's own output as an exclusive AAudio stream; [grant] is confirmed before use. */
    data class Exclusive(
        val request: UsbPcmRequest,
        val bitPerfectActive: Boolean,
        val bitPerfectInactiveReason: String?,
        val softwareVolume: Boolean,
    ) : ExternalAudioRouteDecision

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
    private val settingsRepository: SettingsRepository,
    private val externalAudioManager: ExternalAudioManager,
    @ApplicationScope applicationScope: CoroutineScope,
) {
    private val session = MutableStateFlow(RoutingSession())

    val snapshot: StateFlow<ExternalAudioRuntimeSnapshot> = combine(
        settingsRepository.observeSettings(),
        externalAudioManager.state,
        session,
        ::ExternalAudioRuntimeSnapshot,
    ).stateIn(
        applicationScope,
        SharingStarted.Eagerly,
        ExternalAudioRuntimeSnapshot(),
    )

    val supportProfile: StateFlow<DacSupportProfile> = snapshot
        .map { ExternalAudioRouting.profile(it.appSettings.externalAudio, it.externalState) }
        .stateIn(applicationScope, SharingStarted.Eagerly, DacSupportProfile.notChecked())

    init {
        rememberSettingsPerDac(applicationScope)
        // An exclusive refusal belongs to the request Android was given; a changed request deserves a new attempt.
        applicationScope.launch {
            settingsRepository.observeSettings()
                .map { it.externalAudio.let { audio -> audio.mode to audio.bitPerfectEnabled } }
                .distinctUntilChanged()
                .drop(1)
                .collect { session.update { current -> current.copy(exclusiveDenied = null) } }
        }
        // A failed start is retried once the DAC is re-checked or reconnected.
        applicationScope.launch {
            externalAudioManager.state.collect { state ->
                val present = state.devices.mapTo(HashSet()) { it.id }
                session.update { current ->
                    val failed = if (state.connectionState == ExternalAudioConnectionState.PROBING) {
                        current.failedDevices - setOfNotNull(state.selectedDeviceId)
                    } else {
                        current.failedDevices.filterKeys(present::contains)
                    }
                    if (failed == current.failedDevices) current else current.copy(failedDevices = failed)
                }
            }
        }
    }

    private fun rememberSettingsPerDac(scope: CoroutineScope) {
        scope.launch {
            var lastDevice: String? = null
            combine(settingsRepository.observeSettings(), externalAudioManager.state) { settings, state ->
                settings.externalAudio to state.selectedDeviceId
            }.collect { (settings, deviceId) ->
                if (deviceId == null) return@collect
                val switched = deviceId != lastDevice
                lastDevice = deviceId
                val remembered = settings.dacPreferences[deviceId]
                val current = settings.currentDacPreferences()
                when {
                    switched && remembered != null && remembered != current ->
                        settingsRepository.updateExternalAudio { it.withDacPreferences(remembered) }
                    remembered != current && !(switched && remembered != null) ->
                        settingsRepository.updateExternalAudio {
                            it.copy(dacPreferences = it.dacPreferences + (deviceId to it.currentDacPreferences()))
                        }
                }
            }
        }
    }

    /** True when a permitted, verified DAC is set to take streams directly, bypassing Android's mixer. */
    fun directOutputExpected(): Boolean {
        val current = snapshot.value
        return ExternalAudioRouting.directExpected(current.appSettings.externalAudio, current.externalState, current.session)
    }

    fun preview(sampleRateHz: Int, channelCount: Int): ExternalAudioRouteDecision {
        val current = snapshot.value
        return ExternalAudioRouting.decide(
            current.appSettings.externalAudio,
            current.externalState,
            current.session,
            UsbPcmRequest(sampleRateHz, channelCount, UsbPcmEncoding.PCM_FLOAT),
            dspTransparent = true,
        )
    }

    fun selectedDeviceFailed(): Boolean {
        val current = snapshot.value
        return current.externalState.selectedDeviceId?.let(current.session.failedDevices::containsKey) == true
    }

    /**
     * Identifies the output path a running stream should use: Inami's DAC engine, Android's USB driver or the
     * phone's mixer. The audio sink rebuilds whenever it changes, so unplugging a DAC hands playback to the phone
     * and plugging it back in returns playback to the DAC without the user acting.
     */
    fun routeSignature(): Long {
        val current = snapshot.value
        val settings = current.appSettings.externalAudio
        val state = current.externalState
        return when {
            ExternalAudioRouting.directExpected(settings, state, current.session) ->
                DIRECT_SIGNATURE or (state.selectedDeviceId?.hashCode() ?: 0).toLong()
            settings.mode != ExternalAudioMode.ANDROID_AUDIO &&
                settings.usbOutputMethod == UsbOutputMethod.ANDROID_DRIVER -> DRIVER_SIGNATURE
            settings.mode == ExternalAudioMode.DIRECT_WHEN_AVAILABLE &&
                settings.bitPerfectEnabled && current.session.exclusiveDenied == null -> EXCLUSIVE_SIGNATURE
            else -> PHONE_SIGNATURE
        }
    }

    fun supportsDop(dsdRateHz: Int, channelCount: Int): Boolean {
        val current = snapshot.value
        return ExternalAudioRouting.supportsDop(
            current.appSettings.externalAudio,
            current.externalState,
            current.session,
            dsdRateHz,
            channelCount,
        )
    }

    /**
     * Routes a decoded stream. [dspTransparent] reports whether ReplayGain, normalisation and the
     * equaliser currently leave samples untouched, which bit-perfect delivery requires.
     */
    fun decide(request: UsbPcmRequest, dspTransparent: Boolean): ExternalAudioRouteDecision {
        val current = snapshot.value
        val settings = current.appSettings.externalAudio
        val decision = ExternalAudioRouting.decide(settings, current.externalState, current.session, request, dspTransparent)
        return report(decision, settings.bitPerfectEnabled)
    }

    fun reportDirectStartFailure(deviceId: String, reason: String) {
        session.update { it.copy(failedDevices = it.failedDevices + (deviceId to reason)) }
    }

    /**
     * Records why Android refused exclusive access after the grant read-back, so the next route goes through the
     * mixer and the UI states the real cause instead of claiming bit-perfect delivery.
     */
    fun reportExclusiveDenied(reason: String) {
        session.update { it.copy(exclusiveDenied = reason) }
        externalAudioManager.updateRoutingDiagnostics(
            bitPerfectRequested = true,
            bitPerfectActive = false,
            bitPerfectInactiveReason = reason,
            fallbackReason = reason,
            exclusiveActive = false,
            exclusiveReason = reason,
        )
    }

    private fun report(
        decision: ExternalAudioRouteDecision,
        bitPerfectRequested: Boolean,
    ): ExternalAudioRouteDecision {
        val direct = decision as? ExternalAudioRouteDecision.Direct
        val exclusive = decision as? ExternalAudioRouteDecision.Exclusive
        val android = decision as? ExternalAudioRouteDecision.Android
        externalAudioManager.updateRoutingDiagnostics(
            bitPerfectRequested = bitPerfectRequested,
            bitPerfectActive = direct?.bitPerfectActive == true || exclusive?.bitPerfectActive == true,
            bitPerfectInactiveReason = direct?.bitPerfectInactiveReason
                ?: exclusive?.bitPerfectInactiveReason
                ?: android?.reason
                ?: if (bitPerfectRequested) "Using Android audio" else null,
            fallbackReason = android?.reason?.takeUnless { android.usbDriver },
            exclusiveActive = exclusive != null,
            exclusiveReason = exclusive?.bitPerfectInactiveReason,
            androidUsbDriver = android?.usbDriver == true,
            androidUsbDriverReason = android?.reason?.takeIf { android.usbDriver },
        )
        return decision
    }

    private companion object {
        const val PHONE_SIGNATURE = 0L
        const val DRIVER_SIGNATURE = 1L shl 40
        const val DIRECT_SIGNATURE = 2L shl 40
        const val EXCLUSIVE_SIGNATURE = 3L shl 40
    }
}
