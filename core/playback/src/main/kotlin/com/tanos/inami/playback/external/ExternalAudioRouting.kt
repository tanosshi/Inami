package com.tanos.inami.playback.external

import com.tanos.inami.externalaudio.DacSupportProfile
import com.tanos.inami.externalaudio.ExternalAudioState
import com.tanos.inami.externalaudio.UsbAudioDeviceInfo
import com.tanos.inami.externalaudio.UsbAudioSupportLevel
import com.tanos.inami.externalaudio.UsbDirectStreamRequest
import com.tanos.inami.externalaudio.UsbOutputPlan
import com.tanos.inami.externalaudio.UsbOutputPlanner
import com.tanos.inami.externalaudio.UsbPcmEncoding
import com.tanos.inami.externalaudio.UsbPcmRequest
import com.tanos.inami.model.ExternalAudioFailurePolicy
import com.tanos.inami.model.ExternalAudioMode
import com.tanos.inami.model.ExternalAudioSettings
import com.tanos.inami.model.UnsupportedUsbFormatPolicy
import com.tanos.inami.model.UsbOutputMethod
import com.tanos.inami.model.UsbSampleRateMode
import com.tanos.inami.model.UsbVolumeMode

data class RoutingSession(
    val failedDevices: Map<String, String> = emptyMap(),
    /** Why Android refused the exclusive phone output; set after a grant read-back failed. */
    val exclusiveDenied: String? = null,
)

object ExternalAudioRouting {
    fun selectedDevice(state: ExternalAudioState): UsbAudioDeviceInfo? =
        state.devices.firstOrNull { it.id == state.selectedDeviceId }

    fun profile(settings: ExternalAudioSettings, state: ExternalAudioState): DacSupportProfile =
        DacSupportProfile.from(selectedDevice(state), settings.maxSampleRateHz)

    /** DAC hardware volume isn't implemented, so a saved "DAC" choice runs as software volume. */
    fun effectiveVolumeMode(settings: ExternalAudioSettings): UsbVolumeMode =
        if (settings.volumeMode == UsbVolumeMode.HARDWARE) UsbVolumeMode.SOFTWARE else settings.volumeMode

    fun directWanted(settings: ExternalAudioSettings): Boolean =
        settings.mode == ExternalAudioMode.DIRECT_WHEN_AVAILABLE

    fun directExpected(settings: ExternalAudioSettings, state: ExternalAudioState, session: RoutingSession): Boolean {
        if (!directWanted(settings)) return false
        if (settings.usbOutputMethod == UsbOutputMethod.ANDROID_DRIVER) return false
        val selected = selectedDevice(state) ?: return false
        return selected.hasPermission &&
            selected.supportLevel in VERIFIED_LEVELS &&
            selected.id !in session.failedDevices
    }

    /** Whether bit-perfect output takes the equalizer, volume levelling and skipped silence out of the path. */
    fun bypassesProcessing(
        settings: ExternalAudioSettings,
        state: ExternalAudioState,
        session: RoutingSession = RoutingSession(),
    ): Boolean = settings.bitPerfectEnabled &&
        // Software volume rules bit-perfect out anyway, so it must not cost ReplayGain, normalization and EQ.
        effectiveVolumeMode(settings) != UsbVolumeMode.SOFTWARE &&
        state.diagnostics.fallbackReason == null &&
        directExpected(settings, state, session)

    /**
     * DoP plays at full scale with no volume control, so it is only chosen once the full-level warning was accepted;
     * otherwise DSD is converted to PCM, which keeps volume control.
     */
    fun supportsDop(
        settings: ExternalAudioSettings,
        state: ExternalAudioState,
        session: RoutingSession,
        dsdRateHz: Int,
        channelCount: Int,
    ): Boolean {
        if (!settings.dsdNativeDop || !settings.fixedOutputWarningAccepted) return false
        if (!directExpected(settings, state, session)) return false
        val capabilities = selectedDevice(state)?.capabilities ?: return false
        val carrier = dsdRateHz / 16
        val plan = UsbOutputPlanner.plan(
            capabilities,
            UsbPcmRequest(carrier, channelCount, UsbPcmEncoding.PCM_24, dop = true),
            targetRateHz = carrier,
            allowResampling = false,
        ) ?: return false
        return !plan.resampling && plan.format.bitDepth >= 24
    }

    fun decide(
        settings: ExternalAudioSettings,
        state: ExternalAudioState,
        session: RoutingSession,
        request: UsbPcmRequest,
        dspTransparent: Boolean,
    ): ExternalAudioRouteDecision {
        val selected = selectedDevice(state)
        val driverFallback = settings.usbOutputMethod == UsbOutputMethod.AUTOMATIC && selected != null && !request.dop
        // DoP through Android's mixer is full-scale noise: anything but a direct route stops playback.
        val fail = { reason: String ->
            when {
                request.dop -> ExternalAudioRouteDecision.Stop(reason)
                else -> failureDecision(reason, settings.failurePolicy, driverFallback)
            }
        }
        if (!directWanted(settings)) {
            if (request.dop) return ExternalAudioRouteDecision.Stop("DoP can only play through a USB DAC")
            return ExternalAudioRouteDecision.Android()
        }
        if (selected == null) {
            if (request.dop) return ExternalAudioRouteDecision.Stop("DoP can only play through a USB DAC")
            if (settings.usbOutputMethod == UsbOutputMethod.ANDROID_DRIVER) {
                return ExternalAudioRouteDecision.Android()
            }
            // An unplugged DAC hands playback to the phone; the route returns once it is plugged back in.
            return exclusivePhoneOutput(settings, request, dspTransparent, session)
        }
        if (settings.usbOutputMethod == UsbOutputMethod.ANDROID_DRIVER) {
            if (request.dop) return ExternalAudioRouteDecision.Stop("Native DSD needs Inami's USB engine")
            return ExternalAudioRouteDecision.Android(reason = null, usbDriver = true)
        }
        if (!selected.hasPermission) return fail("USB access is needed")
        val capabilities = selected.capabilities
        if (selected.supportLevel !in VERIFIED_LEVELS || capabilities == null) {
            return fail(profile(settings, state).directUnavailableReason ?: "${selected.displayName} hasn't been checked yet")
        }
        session.failedDevices[selected.id]?.let { return fail(it) }

        val volumeMode = effectiveVolumeMode(settings)
        if (request.dop) {
            if (!settings.fixedOutputWarningAccepted) {
                return ExternalAudioRouteDecision.Stop("Native DSD plays at full level; accept the full-level warning first")
            }
            val plan = UsbOutputPlanner.plan(capabilities, request, request.sampleRateHz, allowResampling = false)
                ?.takeIf { !it.resampling && it.format.bitDepth >= 24 }
                ?: return ExternalAudioRouteDecision.Stop("${selected.displayName} can't take this DSD rate as DoP")
            return direct(settings, request, plan, bitPerfectActive = true, reason = null, softwareVolume = false)
        }

        val fullLevel = volumeMode == UsbVolumeMode.FIXED ||
            (settings.bitPerfectEnabled && volumeMode == UsbVolumeMode.AUTO)
        if (fullLevel && !settings.fixedOutputWarningAccepted) {
            return fail("Full-level output needs the warning accepted first")
        }

        val profile = profile(settings, state)
        val preferredRate = profile.effectivePreferredRate(
            settings.preferredSampleRate.takeIf { settings.sampleRateMode == UsbSampleRateMode.PREFERRED_RATE },
        )
        val targetRate = preferredRate ?: request.sampleRateHz
        val allowResampling = settings.resampleUnsupportedRates ||
            targetRate != request.sampleRateHz ||
            settings.unsupportedFormatPolicy == UnsupportedUsbFormatPolicy.CONVERT_TO_PCM
        val plan = UsbOutputPlanner.plan(
            capabilities,
            request,
            targetRateHz = targetRate,
            allowResampling = allowResampling,
            maxRateHz = settings.maxSampleRateHz,
            allowChannelMixing = true,
        ) ?: return unsupportedDecision(
            when {
                capabilities.formats.none { it.channelCount == request.channelCount } ->
                    "${selected.displayName} has no ${request.channelCount}-channel output"
                allowResampling -> "${selected.displayName} has no matching stream format"
                else -> "${selected.displayName} can't run ${DacSupportProfile.rateLabel(request.sampleRateHz)} and resampling is off"
            },
            settings.unsupportedFormatPolicy,
            driverFallback,
        )

        val reason = bitPerfectInactiveReason(volumeMode, request, plan, dspTransparent)
        val bitPerfectActive = settings.bitPerfectEnabled && reason == null
        return direct(
            settings,
            request,
            plan,
            bitPerfectActive = bitPerfectActive,
            reason = if (settings.bitPerfectEnabled) reason else null,
            softwareVolume = !bitPerfectActive && volumeMode in setOf(UsbVolumeMode.AUTO, UsbVolumeMode.SOFTWARE),
        )
    }

    /**
     * The phone's own jack or USB-C dongle, opened as an exclusive AAudio stream so it never meets the mixer.
     * Only a bit-perfect request may attempt it; a refusal is reported, never silently claimed as bit-perfect.
     */
    private fun exclusivePhoneOutput(
        settings: ExternalAudioSettings,
        request: UsbPcmRequest,
        dspTransparent: Boolean,
        session: RoutingSession,
    ): ExternalAudioRouteDecision {
        val wanted = settings.bitPerfectEnabled && dspTransparent && !request.dop
        if (!wanted) return ExternalAudioRouteDecision.Android("No USB DAC connected")
        session.exclusiveDenied?.let { return ExternalAudioRouteDecision.Android(it) }
        val volumeMode = effectiveVolumeMode(settings)
        val softwareVolume = volumeMode in setOf(UsbVolumeMode.AUTO, UsbVolumeMode.SOFTWARE)
        val reason = when {
            volumeMode == UsbVolumeMode.SOFTWARE -> "Software volume active"
            !dspTransparent -> "ReplayGain, normalization or equalizer is active"
            else -> null
        }
        return ExternalAudioRouteDecision.Exclusive(
            request = request,
            bitPerfectActive = reason == null,
            bitPerfectInactiveReason = reason,
            softwareVolume = softwareVolume,
        )
    }

    private fun direct(
        settings: ExternalAudioSettings,
        request: UsbPcmRequest,
        plan: UsbOutputPlan,
        bitPerfectActive: Boolean,
        reason: String?,
        softwareVolume: Boolean,
    ) = ExternalAudioRouteDecision.Direct(
        streamRequest = UsbDirectStreamRequest(
            pcm = request,
            plan = plan,
            bufferProfile = settings.bufferProfile,
            resamplerQuality = settings.resamplerQuality,
            keepAliveWhilePaused = settings.keepConnectionWhilePaused,
        ),
        bitPerfectActive = bitPerfectActive,
        bitPerfectInactiveReason = reason,
        softwareVolume = softwareVolume,
    )

    private fun bitPerfectInactiveReason(
        volumeMode: UsbVolumeMode,
        request: UsbPcmRequest,
        plan: UsbOutputPlan,
        dspTransparent: Boolean,
    ): String? = when {
        plan.channelMixing -> "Mixing ${request.channelCount} channels to ${plan.format.channelCount}"
        plan.resampling -> "Resampling ${DacSupportProfile.rateLabel(plan.sourceRateHz)} to ${DacSupportProfile.rateLabel(plan.outputRateHz)}"
        plan.format.bitDepth < request.encoding.significantBits -> "DAC resolution is below the source"
        volumeMode == UsbVolumeMode.SOFTWARE -> "Software volume active"
        !dspTransparent -> "ReplayGain, normalization or equalizer is active"
        else -> null
    }

    private fun failureDecision(
        reason: String,
        policy: ExternalAudioFailurePolicy,
        driverFallback: Boolean,
    ): ExternalAudioRouteDecision = when (policy) {
        ExternalAudioFailurePolicy.FALLBACK_TO_ANDROID -> ExternalAudioRouteDecision.Android(reason, usbDriver = driverFallback)
        ExternalAudioFailurePolicy.STOP_PLAYBACK -> ExternalAudioRouteDecision.Stop(reason)
    }

    private fun unsupportedDecision(
        reason: String,
        policy: UnsupportedUsbFormatPolicy,
        driverFallback: Boolean,
    ): ExternalAudioRouteDecision = when (policy) {
        UnsupportedUsbFormatPolicy.FALLBACK_TO_ANDROID,
        UnsupportedUsbFormatPolicy.CONVERT_TO_PCM -> ExternalAudioRouteDecision.Android(reason, usbDriver = driverFallback)
        UnsupportedUsbFormatPolicy.STOP_PLAYBACK -> ExternalAudioRouteDecision.Stop(reason)
    }

    val VERIFIED_LEVELS = setOf(
        UsbAudioSupportLevel.PROBE_WORKS,
        UsbAudioSupportLevel.DIRECT_PCM_EXPERIMENTAL,
        UsbAudioSupportLevel.DIRECT_PCM_VALIDATED,
        UsbAudioSupportLevel.HARDWARE_VOLUME_VALIDATED,
    )
}
