package com.tanos.inami.feature.shell.settings

import android.net.Uri
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Speaker
import androidx.compose.material.icons.rounded.Usb
import androidx.compose.material.icons.rounded.UsbOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.externalaudio.DacSupportProfile
import com.tanos.inami.externalaudio.Dsd
import com.tanos.inami.externalaudio.ExternalAudioConnectionState
import com.tanos.inami.externalaudio.ExternalAudioError
import com.tanos.inami.externalaudio.UsbAudioDeviceInfo
import com.tanos.inami.externalaudio.UsbAudioSupportLevel
import com.tanos.inami.feature.shell.R
import com.tanos.inami.feature.shell.settings.audio.AudioTermsRow
import com.tanos.inami.feature.shell.settings.audio.HiFiCard
import com.tanos.inami.feature.shell.settings.audio.SignalPathPanel
import com.tanos.inami.model.DsdPcmRate
import com.tanos.inami.model.ExternalAudioFailurePolicy
import com.tanos.inami.model.ExternalAudioMode
import com.tanos.inami.model.UnsupportedUsbFormatPolicy
import com.tanos.inami.model.UsbBufferProfile
import com.tanos.inami.model.UsbOutputMethod
import com.tanos.inami.model.UsbResamplerQuality
import com.tanos.inami.model.UsbSampleRateMode
import com.tanos.inami.model.UsbVolumeMode
import com.tanos.inami.playback.audio.AndroidOutputKind
import com.tanos.inami.playback.audio.AudioLevels
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.flow.StateFlow


interface ExternalAudioActions {
    fun refresh()
    fun selectDevice(deviceId: String)
    fun requestPermission(deviceId: String)
    fun probe(deviceId: String)
    fun checkOwnership()
    fun setMode(value: ExternalAudioMode)
    fun setMaxSampleRate(value: Int?)
    fun setUsbOutputMethod(value: UsbOutputMethod)
    fun setFloatLossyDecoding(value: Boolean)
    fun setFailurePolicy(value: ExternalAudioFailurePolicy)
    fun setUnsupportedPolicy(value: UnsupportedUsbFormatPolicy)
    fun setBitPerfect(value: Boolean)
    fun setSampleRateMode(value: UsbSampleRateMode)
    fun setPreferredSampleRate(value: Int?)
    fun setBufferProfile(value: UsbBufferProfile)
    fun setVolumeMode(value: UsbVolumeMode)
    fun acceptFixedOutput()
    fun turnOnHiFi()
    fun turnOffHiFi()
    fun setKeepConnectionWhilePaused(value: Boolean)
    fun setSoftwareDecoder(value: Boolean)
    fun setResampleUnsupportedRates(value: Boolean)
    fun setResamplerQuality(value: UsbResamplerQuality)
    fun setMatchOutputRate(value: Boolean)
    fun setSystemAudioEffects(value: Boolean)
    fun setPhoneSoftwareDecoder(value: Boolean)
    fun setPhoneResamplerQuality(value: UsbResamplerQuality)
    fun setDsdNativeDop(value: Boolean)
    fun setDsdPcmRate(value: DsdPcmRate)
    fun setDsdBoost(value: Boolean)
    fun setPhoneDsdPcmRate(value: DsdPcmRate)
    fun setPhoneDsdBoost(value: Boolean)
    fun resetDeviceSelection()
    fun exportDiagnostics(destination: Uri)
    fun clearMessage()
    fun pollStreamStats()
}

@Composable
internal fun ExternalAudioSettingsSection(
    state: ExternalAudioUiState,
    actions: ExternalAudioActions,
    levels: StateFlow<AudioLevels>,
) {
    val levelState = levels.collectAsStateWithLifecycle()
    val settings = state.settings
    val directMode = settings.mode != ExternalAudioMode.ANDROID_AUDIO
    val selected = state.live.devices.firstOrNull { it.id == state.live.selectedDeviceId }
    // In USB DAC mode a fallback still plays through Android; show that path, not idle USB stages.
    val androidPlaying = directMode && !state.live.diagnostics.directPcmActive && state.androidPath.sourceRateHz != null
    val driverPlaying = androidPlaying && state.live.diagnostics.androidUsbDriver
    val fallbackPlaying = androidPlaying && !driverPlaying && state.live.diagnostics.fallbackReason != null

    val signalFromUsb = directMode && !fallbackPlaying && !driverPlaying
    // What plays right now decides which settings are open; the others wait in a fold.
    val dacInUse = directMode && selected != null && !fallbackPlaying

    OutputHeroCard(
        outputSummary(state, selected, fallbackPlaying || driverPlaying),
        level = { levelState.value.loudness() },
    )
    SignalPathPanel(state, selected, signalFromUsb, levelState, actions)
    HiFiCard(
        settings = settings,
        unavailableReason = state.profile.directUnavailableReason,
        dacName = selected?.displayName,
        onTurnOn = actions::turnOnHiFi,
        onTurnOff = actions::turnOffHiFi,
    )

    OutputChoice(state, actions)
    if (directMode) {
        SettingsSubheader(stringResource(R.string.shell_usb_dac))
        DacConnection(state, selected, actions)
        if (fallbackPlaying) {
            SettingsNote(
                "Playing through phone audio: ${state.live.diagnostics.fallbackReason}",
                color = MaterialTheme.colorScheme.error,
            )
        }
    }
    if (dacInUse) UsbDacSettings(state, actions) else PhoneAudioSettings(state, actions)

    val shownTitles = if (dacInUse) UsbTitles + UsbAdvancedTitles else PhoneTitles + PhoneAdvancedTitles
    SettingsAdvancedSection(
        stateKey = "otherOutput",
        titles = (if (dacInUse) PhoneTitles + PhoneAdvancedTitles else UsbTitles + UsbAdvancedTitles) - shownTitles,
        title = if (dacInUse) stringResource(R.string.settings_speakers_bluetooth) else stringResource(R.string.settings_usb_dac_settings),
        subtitle = when {
            dacInUse -> stringResource(R.string.settings_used_while_no_dac_is_connected)
            directMode -> stringResource(R.string.settings_used_once_the_dac_plays)
            else -> stringResource(R.string.settings_used_when_the_output_is_usb_dac)
        },
        icon = if (dacInUse) Icons.Rounded.Speaker else Icons.Rounded.Usb,
    ) {
        if (dacInUse) {
            PhoneAudioSettings(state, actions, title = null)
            PhoneAudioAdvancedSettings(state, actions)
        } else {
            UsbDacSettings(state, actions)
            UsbDacAdvancedSettings(state, actions)
        }
    }
    AudioTermsRow()
    SettingsAdvancedSection(stateKey = "audioOutput", titles = if (dacInUse) UsbAdvancedTitles else PhoneAdvancedTitles) {
        if (dacInUse) UsbDacAdvancedSettings(state, actions) else PhoneAudioAdvancedSettings(state, actions)
    }

    state.message?.let { message ->
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(message, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
            TextButton(onClick = actions::clearMessage, shapes = ButtonDefaults.shapes()) { Text(stringResource(R.string.settings_dismiss)) }
        }
    }
}

@Composable
private fun OutputChoice(state: ExternalAudioUiState, actions: ExternalAudioActions) {
    val settings = state.settings
    ChoiceRow(
        title = stringResource(R.string.settings_output),
        subtitle = when (settings.mode) {
            ExternalAudioMode.DIRECT_WHEN_AVAILABLE ->
                stringResource(R.string.settings_straight_to_the_usb_dac_bypassing_android)
            ExternalAudioMode.ANDROID_AUDIO ->
                stringResource(R.string.settings_speakers_bluetooth_and_wired_through)
        },
        options = ExternalAudioMode.entries,
        selected = settings.mode,
        label = ExternalAudioMode::label,
        onSelect = actions::setMode,
        disabledReason = { mode ->
            state.profile.directUnavailableReason.takeIf { mode != ExternalAudioMode.ANDROID_AUDIO && mode != settings.mode }
        },
    )
}

@Composable
private fun PhoneAudioSettings(
    state: ExternalAudioUiState,
    actions: ExternalAudioActions,
    title: String? = stringResource(R.string.settings_speakers_bluetooth),
) {
    val settings = state.settings
    title?.let { SettingsSubheader(it) }
    SwitchRow(
        title = stringResource(R.string.settings_dolby_atmos_sound_effects),
        subtitle = stringResource(R.string.settings_let_system_effects_process_inami),
        checked = settings.systemAudioEffects,
        onCheckedChange = actions::setSystemAudioEffects,
    )
    if (state.androidPath.route.kind == AndroidOutputKind.BLUETOOTH) {
        SettingsNote(
            stringResource(R.string.settings_bluetooth_re_encodes_audio_pick_the_best),
        )
    }
}

private val PhoneTitles = setOf("Dolby Atmos & sound effects")

private val PhoneAdvancedTitles = setOf(
    "Match the output's sample rate",
    "Full-resolution decoding",
    "Float decoding for lossy formats",
    "Convert DSD to",
    "SACD reference level (+6 dB)",
)

@Composable
private fun PhoneAudioAdvancedSettings(
    state: ExternalAudioUiState,
    actions: ExternalAudioActions,
) {
    val settings = state.settings
    SettingsSubheader(stringResource(R.string.settings_phone_audio))
    SwitchRow(
        title = stringResource(R.string.settings_match_the_outputs_sample_rate),
        subtitle = stringResource(R.string.settings_resample_once_to_s_with_libsoxr, state.androidPath.route.name, state.androidPath.route.mixerRateHz.kHzLabel()),
        checked = settings.matchOutputRate,
        onCheckedChange = actions::setMatchOutputRate,
    )
    AnimatedVisibility(settings.matchOutputRate) {
        ResamplerQualityChoice(settings.phoneResamplerQuality, actions::setPhoneResamplerQuality)
    }
    DecodingRows(
        fullResolution = settings.phoneSoftwareDecoder,
        onFullResolutionChange = actions::setPhoneSoftwareDecoder,
        floatLossy = settings.floatLossyDecoding,
        onFloatLossyChange = actions::setFloatLossyDecoding,
    )
    SettingsSubheader(stringResource(R.string.settings_dsd))
    DsdConversionRows(
        rate = settings.phoneDsdPcmRate,
        boost = settings.phoneDsdBoost,
        onRate = actions::setPhoneDsdPcmRate,
        onBoost = actions::setPhoneDsdBoost,
    )
}

private enum class FullLevelRequest { BIT_PERFECT, FIXED_VOLUME, NATIVE_DSD }

/** Always in sight while the DAC is the chosen output: without access or a check nothing else on the page matters. */
@Composable
private fun DacConnection(
    state: ExternalAudioUiState,
    selected: UsbAudioDeviceInfo?,
    actions: ExternalAudioActions,
) {
    val profile = state.profile
    DacDeviceRow(state, selected, actions)
    if (state.live.devices.size > 1) {
        DacPicker(state.live.devices, state.live.selectedDeviceId, actions::selectDevice)
    }
    if (selected != null && !profile.checked) {
        SettingsNote(stringResource(R.string.settings_run_the_check_to_see_what_this))
    }
    val diagnostics = state.live.diagnostics
    if (diagnostics.halBusy) DacOwnershipCard(state, actions)
    if (diagnostics.androidUsbDriver) {
        val driver = state.androidDriver
        SettingsNote(
            buildString {
                append(stringResource(R.string.settings_playing_through_androids_usb_driver))
                diagnostics.androidUsbDriverReason?.let { append(" because ").append(it.replaceFirstChar(Char::lowercase)) }
                append(". ")
                append(
                    driver.mixerRateHz?.let { stringResource(R.string.settings_androids_mixer_runs_to_match_the_track, it.kHzLabel()) }
                        ?: stringResource(R.string.settings_androids_mixer_picks_the_rate_inami),
                )
            },
        )
    }
}

@Composable
private fun UsbDacSettings(
    state: ExternalAudioUiState,
    actions: ExternalAudioActions,
) {
    val settings = state.settings
    val profile = state.profile
    val name = profile.deviceName
    var fullLevelRequest by rememberSaveable { mutableStateOf<FullLevelRequest?>(null) }
    val volumeMode = if (settings.volumeMode == UsbVolumeMode.HARDWARE) UsbVolumeMode.SOFTWARE else settings.volumeMode
    val fullLevel = volumeMode == UsbVolumeMode.FIXED || (settings.bitPerfectEnabled && volumeMode == UsbVolumeMode.AUTO)
    val fixedRate = profile.effectivePreferredRate(
        settings.preferredSampleRate.takeIf { settings.sampleRateMode == UsbSampleRateMode.PREFERRED_RATE },
    )

    SettingsSubheader(stringResource(R.string.settings_sound))
    SwitchRow(
        title = stringResource(R.string.settings_bit_perfect_playback),
        subtitle = stringResource(R.string.settings_samples_reach_the_dac_unchanged),
        checked = settings.bitPerfectEnabled,
        onCheckedChange = actions::setBitPerfect,
    )
    if (settings.bitPerfectEnabled) {
        SettingsExplainer(stringResource(R.string.settings_replaygain_normalization_equalizer))
    }
    AnimatedVisibility(settings.bitPerfectEnabled) {
        val notes = listOfNotNull(
            profile.bitPerfectLimit,
            stringResource(R.string.settings_software_volume_keeps_bit_perfect_off)
                .takeIf { volumeMode == UsbVolumeMode.SOFTWARE },
            fixedRate?.let { stringResource(R.string.settings_a_fixed_rate_resamples_everything_else_so, it.kHzLabel()) },
        )
        if (notes.isNotEmpty()) SettingsNote(notes.joinToString("\n"))
    }
    AnimatedVisibility(fullLevel && !settings.fixedOutputWarningAccepted) {
        FullLevelWarning(
            text = stringResource(R.string.settings_this_setup_plays_at_full_level_confirm),
            onConfirm = { fullLevelRequest = FullLevelRequest.BIT_PERFECT },
        )
    }
    ChoiceRow(
        title = stringResource(R.string.settings_volume),
        subtitle = when (volumeMode) {
            UsbVolumeMode.AUTO -> if (settings.bitPerfectEnabled) {
                stringResource(R.string.settings_full_level_while_bit_perfect_otherwise)
            } else {
                stringResource(R.string.settings_volume_buttons_with_dither)
            }
            UsbVolumeMode.SOFTWARE -> stringResource(R.string.settings_always_software_with_dither_no_bit)
            else -> stringResource(R.string.settings_always_full_level_use_the_dac_or)
        },
        options = listOf(UsbVolumeMode.AUTO, UsbVolumeMode.SOFTWARE, UsbVolumeMode.FIXED),
        selected = volumeMode,
        label = UsbVolumeMode::label,
        onSelect = { mode ->
            if (mode == UsbVolumeMode.FIXED && !settings.fixedOutputWarningAccepted) {
                fullLevelRequest = FullLevelRequest.FIXED_VOLUME
            } else {
                actions.setVolumeMode(mode)
            }
        },
    )
    SettingsSubheader(stringResource(R.string.settings_dsd))
    val dopRates = DacSupportProfile.DOP_DSD_RATES.filter(profile::dopAvailable)
    SwitchRow(
        title = stringResource(R.string.settings_native_dsd_dop),
        subtitle = profile.dopUnavailableReason ?: if (profile.checked) {
            stringResource(R.string.settings_on, name) + DacSupportProfile.DOP_DSD_RATES.joinToString { dsd ->
                "${Dsd.label(dsd)} ${if (dsd in dopRates) "native" else "as PCM"}"
            }
        } else {
            stringResource(R.string.settings_the_dac_decodes_dsd_itself)
        },
        checked = settings.dsdNativeDop && profile.dopUnavailableReason == null,
        onCheckedChange = { enable ->
            if (enable && !settings.fixedOutputWarningAccepted) {
                fullLevelRequest = FullLevelRequest.NATIVE_DSD
            } else {
                actions.setDsdNativeDop(enable)
            }
        },
        enabled = profile.dopUnavailableReason == null,
    )
    if (settings.dsdNativeDop && !settings.fixedOutputWarningAccepted && profile.dopUnavailableReason == null) {
        FullLevelWarning(
            text = stringResource(R.string.settings_native_dsd_has_no_volume_control_so),
            onConfirm = { fullLevelRequest = FullLevelRequest.NATIVE_DSD },
        )
    }
    fullLevelRequest?.let { request ->
        AlertDialog(
            onDismissRequest = { fullLevelRequest = null },
            title = { Text(stringResource(R.string.settings_full_level_output)) },
            text = {
                Text(
                    when (request) {
                        FullLevelRequest.NATIVE_DSD ->
                            stringResource(R.string.settings_native_dsd_reaches_at_full_level_with, name)
                        else ->
                            stringResource(R.string.settings_will_receive_full_scale_audio_with_no, name)
                    },
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        actions.acceptFixedOutput()
                        when (request) {
                            FullLevelRequest.FIXED_VOLUME -> actions.setVolumeMode(UsbVolumeMode.FIXED)
                            FullLevelRequest.NATIVE_DSD -> actions.setDsdNativeDop(true)
                            FullLevelRequest.BIT_PERFECT -> Unit
                        }
                        fullLevelRequest = null
                    },
                    shapes = ButtonDefaults.shapes(),
                ) { Text(stringResource(R.string.settings_ive_turned_it_down)) }
            },
            dismissButton = {
                TextButton(onClick = { fullLevelRequest = null }, shapes = ButtonDefaults.shapes()) { Text(stringResource(R.string.shell_cancel)) }
            },
        )
    }
}

private val UsbTitles = setOf("Bit-perfect playback", "Volume", "Native DSD (DoP)")

private val UsbAdvancedTitles = setOf(
    "Output method",
    "Sample rate",
    "Highest rate",
    "Resample rates the DAC can't play",
    "Resampler quality",
    "Full-resolution decoding",
    "Float decoding for lossy formats",
    "Convert DSD to",
    "SACD reference level (+6 dB)",
    "Buffer",
    "Stay connected while paused",
    "If the DAC stops working",
    "Formats the DAC can't play",
)

/** USB DAC tuning that most people never touch; the safety rows and warnings stay outside the fold. */
@Composable
private fun UsbDacAdvancedSettings(
    state: ExternalAudioUiState,
    actions: ExternalAudioActions,
) {
    val settings = state.settings
    val profile = state.profile
    val name = profile.deviceName
    val fixedRate = profile.effectivePreferredRate(
        settings.preferredSampleRate.takeIf { settings.sampleRateMode == UsbSampleRateMode.PREFERRED_RATE },
    )
    SettingsSubheader(stringResource(R.string.settings_usb_engine))
    ChoiceRow(
        title = stringResource(R.string.settings_output_method),
        subtitle = when (settings.usbOutputMethod) {
            UsbOutputMethod.AUTOMATIC ->
                stringResource(R.string.settings_inamis_usb_engine_androids_driver_as)
            UsbOutputMethod.INAMI_ENGINE ->
                stringResource(R.string.settings_inamis_usb_engine_only)
            UsbOutputMethod.ANDROID_DRIVER ->
                stringResource(R.string.settings_androids_usb_driver_volume_and_effects)
        },
        options = UsbOutputMethod.entries,
        selected = settings.usbOutputMethod,
        label = UsbOutputMethod::label,
        onSelect = actions::setUsbOutputMethod,
    )
    if (!state.live.diagnostics.halBusy) DacOwnershipCard(state, actions)
    ChoiceRow(
        title = stringResource(R.string.settings_sample_rate),
        subtitle = null,
        options = UsbSampleRateMode.entries,
        selected = settings.sampleRateMode,
        label = UsbSampleRateMode::label,
        onSelect = actions::setSampleRateMode,
    )
    AnimatedVisibility(settings.sampleRateMode == UsbSampleRateMode.PREFERRED_RATE) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            ChipChoiceRow(
                title = stringResource(R.string.settings_fixed_rate),
                options = FIXED_RATES,
                selected = settings.preferredSampleRate,
                label = { it.kHzLabel() },
                onSelect = actions::setPreferredSampleRate,
                disabledReason = profile::rateUnavailableReason,
            )
            val saved = settings.preferredSampleRate
            if (saved != null && fixedRate == null) {
                SettingsNote(
                    stringResource(R.string.settings_isnt_available_on_so_each_track_plays, saved.kHzLabel(), name),
                    MaterialTheme.colorScheme.error,
                )
            }
        }
    }
    ChipChoiceRow(
        title = stringResource(R.string.settings_highest_rate),
        subtitle = stringResource(R.string.settings_cap_the_rate_for_dacs_that_click),
        options = RATE_LIMITS,
        selected = settings.maxSampleRateHz,
        label = { it?.kHzLabel() ?: "No limit" },
        onSelect = actions::setMaxSampleRate,
        disabledReason = { limit ->
            val top = profile.nativeRates.keys.maxOrNull()
            if (limit != null && profile.checked && profile.ratesKnown && top != null && limit >= top && limit != settings.maxSampleRateHz) {
                "$name already tops out at ${top.kHzLabel()}"
            } else {
                null
            }
        },
    )
    SwitchRow(
        title = stringResource(R.string.settings_resample_rates_the_dac_cant_play),
        subtitle = if (profile.resamplingEverNeeded) {
            stringResource(R.string.settings_convert_instead_of_falling_back_to_phone)
        } else {
            stringResource(R.string.settings_not_needed_runs_every_common_rate, name)
        },
        checked = settings.resampleUnsupportedRates,
        onCheckedChange = actions::setResampleUnsupportedRates,
        enabled = profile.resamplingEverNeeded,
    )
    val resamplingPossible = (settings.resampleUnsupportedRates && profile.resamplingEverNeeded) ||
        fixedRate != null || settings.maxSampleRateHz != null ||
        settings.unsupportedFormatPolicy == UnsupportedUsbFormatPolicy.CONVERT_TO_PCM
    ResamplerQualityChoice(
        selected = settings.resamplerQuality,
        onSelect = actions::setResamplerQuality,
        unavailableReason = stringResource(R.string.settings_nothing_is_resampled_with_these_settings).takeUnless { resamplingPossible },
    )

    DecodingRows(
        fullResolution = settings.softwareDecoder,
        onFullResolutionChange = actions::setSoftwareDecoder,
        floatLossy = settings.floatLossyDecoding,
        onFloatLossyChange = actions::setFloatLossyDecoding,
    )

    SettingsSubheader(stringResource(R.string.settings_dsd_conversion))
    DsdConversionRows(
        rate = settings.dsdPcmRate,
        boost = settings.dsdBoost,
        onRate = actions::setDsdPcmRate,
        onBoost = actions::setDsdBoost,
        disabledReason = { option -> profile.rateUnavailableReason(option.rateHz) },
        usedInstead = profile.effectiveDsdPcmRate(settings.dsdPcmRate).takeIf { it != settings.dsdPcmRate },
    )

    SettingsSubheader(stringResource(R.string.settings_connection))
    ChoiceRow(
        title = stringResource(R.string.settings_buffer),
        subtitle = stringResource(R.string.settings_larger_is_steadier_smaller_seeks_faster),
        options = UsbBufferProfile.entries,
        selected = settings.bufferProfile,
        label = UsbBufferProfile::label,
        onSelect = actions::setBufferProfile,
    )
    SwitchRow(
        title = stringResource(R.string.settings_stay_connected_while_paused),
        subtitle = stringResource(R.string.settings_instant_pop_free_resume),
        checked = settings.keepConnectionWhilePaused,
        onCheckedChange = actions::setKeepConnectionWhilePaused,
    )
    ChoiceRow(
        title = stringResource(R.string.settings_if_the_dac_stops_working),
        subtitle = null,
        options = ExternalAudioFailurePolicy.entries,
        selected = settings.failurePolicy,
        label = ExternalAudioFailurePolicy::label,
        onSelect = actions::setFailurePolicy,
    )
    ChoiceRow(
        title = stringResource(R.string.settings_formats_the_dac_cant_play),
        subtitle = when (settings.unsupportedFormatPolicy) {
            UnsupportedUsbFormatPolicy.FALLBACK_TO_ANDROID -> stringResource(R.string.settings_play_through_phone_audio)
            UnsupportedUsbFormatPolicy.CONVERT_TO_PCM -> stringResource(R.string.settings_resample_to_a_supported_rate)
            UnsupportedUsbFormatPolicy.STOP_PLAYBACK -> stringResource(R.string.settings_stop_instead_of_leaving_the_dac)
        },
        options = UnsupportedUsbFormatPolicy.entries,
        selected = settings.unsupportedFormatPolicy,
        label = UnsupportedUsbFormatPolicy::label,
        onSelect = actions::setUnsupportedPolicy,
    )
}

@Composable
private fun DsdConversionRows(
    rate: DsdPcmRate,
    boost: Boolean,
    onRate: (DsdPcmRate) -> Unit,
    onBoost: (Boolean) -> Unit,
    disabledReason: (DsdPcmRate) -> String? = { null },
    usedInstead: DsdPcmRate? = null,
) {
    ChoiceRow(
        title = stringResource(R.string.settings_convert_dsd_to),
        subtitle = stringResource(R.string.settings_pcm_rate_for_dsd_not_sent_natively),
        options = DsdPcmRate.entries,
        selected = rate,
        label = { it.rateHz.kHzLabel() },
        onSelect = onRate,
        disabledReason = disabledReason,
    )
    usedInstead?.let {
        SettingsNote(
            stringResource(R.string.settings_isnt_available_on_this_dac_so_dsd, rate.rateHz.kHzLabel(), it.rateHz.kHzLabel()),
            MaterialTheme.colorScheme.error,
        )
    }
    SwitchRow(
        title = stringResource(R.string.settings_sacd_reference_level_6_db),
        subtitle = stringResource(R.string.settings_match_dsd_loudness_to_pcm_limited_to),
        checked = boost,
        onCheckedChange = onBoost,
    )
}

@Composable
private fun DecodingRows(
    fullResolution: Boolean,
    onFullResolutionChange: (Boolean) -> Unit,
    floatLossy: Boolean,
    onFloatLossyChange: (Boolean) -> Unit,
) {
    SwitchRow(
        title = stringResource(R.string.settings_full_resolution_decoding),
        subtitle = stringResource(R.string.settings_keep_24_bit_files_intact_with_ffmpeg),
        checked = fullResolution,
        onCheckedChange = onFullResolutionChange,
    )
    SwitchRow(
        title = stringResource(R.string.settings_float_decoding_for_lossy_formats),
        subtitle = stringResource(R.string.settings_decode_mp3_aac_opus_and_vorbis_in),
        checked = floatLossy,
        onCheckedChange = onFloatLossyChange,
    )
    if (fullResolution || floatLossy) {
        SettingsExplainer(stringResource(R.string.settings_ffmpeg_replaces_the_phones_codecs_dolby))
    }
}

@Composable
private fun ResamplerQualityChoice(
    selected: UsbResamplerQuality,
    onSelect: (UsbResamplerQuality) -> Unit,
    unavailableReason: String? = null,
) {
    ChoiceRow(
        title = stringResource(R.string.settings_resampler_quality),
        subtitle = stringResource(R.string.settings_very_high_cleaner_slightly_more_battery),
        options = UsbResamplerQuality.entries,
        selected = selected,
        label = UsbResamplerQuality::label,
        onSelect = onSelect,
        disabledReason = { unavailableReason },
    )
}

@Composable
private fun FullLevelWarning(text: String, onConfirm: () -> Unit) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(
            text,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.error,
        )
        FilledTonalButton(onClick = onConfirm, shapes = ButtonDefaults.shapes()) { Text(stringResource(R.string.settings_review_full_level_output)) }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun DacOwnershipCard(
    state: ExternalAudioUiState,
    actions: ExternalAudioActions,
) {
    val diagnostics = state.live.diagnostics
    val context = androidx.compose.ui.platform.LocalContext.current
    SettingsSubheader(stringResource(R.string.settings_dac_ownership))
    SettingsNote(
        diagnostics.ownershipReport
            ?: stringResource(R.string.settings_check_which_driver_holds_the_dac_androids),
    )
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        androidx.compose.material3.FilledTonalButton(
            onClick = actions::checkOwnership,
            shapes = ButtonDefaults.shapes(),
        ) { Text(stringResource(R.string.settings_check_dac)) }
        TextButton(
            onClick = { actions.setUsbOutputMethod(UsbOutputMethod.ANDROID_DRIVER) },
            shapes = ButtonDefaults.shapes(),
        ) { Text(stringResource(R.string.settings_use_androids_driver)) }
    }
    if (diagnostics.halBusy) {
        SettingsNote(
            stringResource(R.string.settings_androids_usb_audio_is_using_the_dac),
            MaterialTheme.colorScheme.error,
        )
        TextButton(
            onClick = {
                runCatching {
                    context.startActivity(
                        android.content.Intent(android.provider.Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS),
                    )
                }
            },
            shapes = ButtonDefaults.shapes(),
        ) { Text(stringResource(R.string.settings_open_developer_options)) }
    }
    diagnostics.halReport?.let { SettingsNote(it) }
}

@Composable
private fun DacDeviceRow(
    state: ExternalAudioUiState,
    selected: UsbAudioDeviceInfo?,
    actions: ExternalAudioActions,
) {
    val connection = state.live.connectionState
    val probing = connection == ExternalAudioConnectionState.PROBING
    val verified = selected?.supportLevel in VERIFIED_LEVELS
    Column(
        Modifier.fillMaxWidth().animateContentSize(InamiMotion.current.spatial()),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            when {
                probing -> LoadingIndicator(Modifier.size(48.dp))
                else -> SettingsIconTile(
                    icon = if (selected == null) Icons.Rounded.UsbOff else Icons.Rounded.Usb,
                    container = if (verified) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerHighest,
                    tint = if (verified) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Column(Modifier.weight(1f)) {
                Text(
                    selected?.displayName ?: stringResource(R.string.settings_no_dac_connected),
                    style = MaterialTheme.typography.titleMediumEmphasized,
                )
                Text(
                    deviceStatus(selected, connection),
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (selected?.error != null) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        when {
            selected == null -> OutlinedButton(onClick = actions::refresh, shapes = ButtonDefaults.shapes()) { Text(stringResource(R.string.settings_look_again)) }
            !selected.hasPermission -> Button(
                onClick = { actions.requestPermission(selected.id) },
                enabled = state.live.permissionPendingDeviceId != selected.id,
                shapes = ButtonDefaults.shapes(),
            ) { Text(stringResource(R.string.settings_allow_usb_access)) }
            !verified && !probing -> Button(onClick = { actions.probe(selected.id) }, shapes = ButtonDefaults.shapes()) {
                Text(if (selected.error != null) stringResource(R.string.shell_check_again) else stringResource(R.string.settings_check_compatibility))
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DacPicker(devices: List<UsbAudioDeviceInfo>, selectedId: String?, onSelect: (String) -> Unit) {
    val haptic = LocalHapticController.current
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        devices.forEach { device ->
            FilterChip(
                selected = device.id == selectedId,
                onClick = {
                    haptic.quickClick()
                    onSelect(device.id)
                },
                label = { Text(device.displayName) },
            )
        }
    }
}

internal fun AudioLevels.loudness(): Float {
    val loudest = rms.maxOrNull() ?: 0f
    if (loudest <= 0f) return 0f
    return ((20f * kotlin.math.log10(loudest) + 48f) / 48f).coerceIn(0f, 1f)
}

private fun outputSummary(
    state: ExternalAudioUiState,
    selected: UsbAudioDeviceInfo?,
    fallbackPlaying: Boolean,
): OutputSummary {
    val settings = state.settings
    val diagnostics = state.live.diagnostics
    if (settings.mode != ExternalAudioMode.ANDROID_AUDIO && !fallbackPlaying) {
        if (diagnostics.exclusiveActive) {
            return OutputSummary(
                icon = outputIcon(OutputIconKind.WIRED),
                overline = "Playing exclusively",
                title = "This phone's output",
                headline = "AAudio exclusive",
                supporting = when {
                    diagnostics.bitPerfectActive -> "Bit-perfect · bypassing Android's mixer"
                    else -> diagnostics.bitPerfectInactiveReason ?: "Exclusive AAudio with processing"
                },
                badges = listOf("Exclusive"),
                emphasized = true,
                mood = BadgeMood.DIRECT,
                active = true,
            )
        }
        val plan = diagnostics.outputPlan
        val streaming = diagnostics.directPcmActive && plan != null
        val verifiedExact = streaming && diagnostics.streamStats.inexactSampleCount == 0L
        return OutputSummary(
            icon = outputIcon(OutputIconKind.USB),
            overline = if (streaming) "Playing directly to" else "USB DAC",
            title = selected?.displayName ?: "No DAC connected",
            headline = when {
                streaming && diagnostics.sourceFormat?.dop == true -> "${Dsd.label(plan.outputRateHz * 16)} · native DSD"
                streaming -> "${plan.outputRateHz.kHzLabel()} · ${plan.format.bitDepth}-bit"
                selected == null -> "Plug in a DAC"
                !selected.hasPermission -> "Needs USB access"
                selected.supportLevel !in VERIFIED_LEVELS -> "Not checked yet"
                else -> "Ready"
            },
            supporting = when {
                streaming && diagnostics.bitPerfectActive -> "Bit-perfect · bypassing Android's mixer"
                streaming -> diagnostics.bitPerfectInactiveReason ?: "Direct USB · bypassing Android's mixer"
                diagnostics.fallbackReason != null -> "Using phone audio: ${diagnostics.fallbackReason}"
                else -> "Music goes to the DAC as soon as it plays"
            },
            badges = buildList {
                if (diagnostics.bitPerfectActive && streaming) add("Bit-perfect")
                if (verifiedExact) add("Verified")
                if (plan?.resampling == true && streaming) add("libsoxr")
                if (streaming && diagnostics.sourceFormat?.dop == true) add("DoP")
                if (settings.softwareDecoder) add("FFmpeg")
            },
            emphasized = streaming,
            mood = if (streaming) BadgeMood.DIRECT else BadgeMood.IDLE,
            active = streaming,
        )
    }
    val path = state.androidPath
    val kind = when (path.route.kind) {
        AndroidOutputKind.BLUETOOTH -> OutputIconKind.BLUETOOTH
        AndroidOutputKind.WIRED -> OutputIconKind.WIRED
        AndroidOutputKind.SPEAKER -> OutputIconKind.SPEAKER
        AndroidOutputKind.USB -> OutputIconKind.USB
        AndroidOutputKind.OTHER -> OutputIconKind.OTHER
    }
    val source = path.sourceRateHz
    val delivered = path.deliveredRateHz
    val mixer = path.route.mixerRateHz
    return OutputSummary(
        icon = outputIcon(kind),
        overline = if (source != null) "Playing through" else "Output",
        title = path.route.name,
        headline = when {
            source == null || delivered == null -> "${mixer.kHzLabel()} output"
            path.resampling -> "${source.kHzLabel()} → ${delivered.kHzLabel()}"
            else -> "${delivered.kHzLabel()} native"
        },
        supporting = when {
            source == null || delivered == null -> "Play something to see its signal path"
            path.resampling -> "Converted once by libsoxr; Android's mixer passes it straight through"
            delivered == mixer -> "Matches the output; nothing is resampled"
            else -> "Android's mixer converts it to ${mixer.kHzLabel()}"
        },
        badges = buildList {
            if (diagnostics.androidUsbDriver && settings.mode != ExternalAudioMode.ANDROID_AUDIO) add("Android USB driver")
            if (settings.phoneSoftwareDecoder) add("FFmpeg")
            if (settings.matchOutputRate) add("Rate matched")
            if (settings.systemAudioEffects) add("Dolby Atmos ready")
        },
        emphasized = source != null && (path.resampling || delivered == mixer),
        mood = if (source != null) BadgeMood.PHONE else BadgeMood.IDLE,
        active = source != null,
    )
}

private fun deviceStatus(device: UsbAudioDeviceInfo?, connection: ExternalAudioConnectionState): String {
    device?.error?.let { return it.userMessage() }
    return when {
        device == null -> "Connect a USB DAC or dongle to this phone"
        !device.hasPermission -> "Inami needs permission to use this device"
        connection == ExternalAudioConnectionState.PROBING -> "Checking compatibility silently…"
        connection == ExternalAudioConnectionState.STREAMING -> "Playing"
        device.supportLevel in VERIFIED_LEVELS -> "Verified for direct playback"
        else -> "Run a silent check before direct playback"
    }
}

internal fun UsbResamplerQuality.label(): String = when (this) {
    UsbResamplerQuality.HIGH -> "High"
    UsbResamplerQuality.VERY_HIGH -> "Very high"
}

private fun UsbVolumeMode.label(): String = when (this) {
    UsbVolumeMode.AUTO -> "Automatic"
    UsbVolumeMode.HARDWARE -> "DAC"
    UsbVolumeMode.SOFTWARE -> "Software"
    UsbVolumeMode.FIXED -> "Fixed"
}

private fun UsbSampleRateMode.label(): String = when (this) {
    UsbSampleRateMode.FOLLOW_SOURCE -> "Follow source"
    UsbSampleRateMode.PREFERRED_RATE -> "Fixed rate"
}

private fun UsbBufferProfile.label(): String = when (this) {
    UsbBufferProfile.SAFE -> "Safe"
    UsbBufferProfile.BALANCED -> "Balanced"
    UsbBufferProfile.LOW_LATENCY -> "Low latency"
}

private fun UsbOutputMethod.label(): String = when (this) {
    UsbOutputMethod.AUTOMATIC -> "Automatic"
    UsbOutputMethod.INAMI_ENGINE -> "Inami engine"
    UsbOutputMethod.ANDROID_DRIVER -> "Android driver"
}

private fun ExternalAudioMode.label(): String = when (this) {
    ExternalAudioMode.ANDROID_AUDIO -> "Phone audio"
    ExternalAudioMode.DIRECT_WHEN_AVAILABLE -> "USB DAC"
}

private fun UnsupportedUsbFormatPolicy.label(): String = when (this) {
    UnsupportedUsbFormatPolicy.FALLBACK_TO_ANDROID -> "Phone audio"
    UnsupportedUsbFormatPolicy.CONVERT_TO_PCM -> "Convert"
    UnsupportedUsbFormatPolicy.STOP_PLAYBACK -> "Stop"
}

private fun ExternalAudioFailurePolicy.label(): String = when (this) {
    ExternalAudioFailurePolicy.FALLBACK_TO_ANDROID -> "Use phone audio"
    ExternalAudioFailurePolicy.STOP_PLAYBACK -> "Stop"
}

internal fun ExternalAudioError.userMessage(): String = when (this) {
    ExternalAudioError.NoDevice -> "No USB audio device is connected."
    ExternalAudioError.PermissionDenied -> "USB access was denied. Phone audio stays available."
    ExternalAudioError.PermissionLost -> "USB access was lost. Reconnect the DAC and allow access again."
    ExternalAudioError.DeviceDetached -> "The DAC was disconnected."
    ExternalAudioError.DeviceBusy -> "Another app is using the DAC. Close it and check again."
    ExternalAudioError.UsbHostUnsupported -> "This phone doesn't support USB audio devices."
    ExternalAudioError.DescriptorMalformed -> "The DAC describes itself in a way Inami can't read safely."
    ExternalAudioError.AudioStreamingInterfaceMissing -> "This device has no USB audio output."
    ExternalAudioError.IsochronousEndpointMissing -> "This device has no compatible audio output endpoint."
    ExternalAudioError.InterfaceClaimFailed -> "Inami couldn't take control of the DAC."
    ExternalAudioError.AlternateSettingFailed -> "The DAC rejected its streaming setup."
    ExternalAudioError.NativeBackendUnavailable -> "Direct USB isn't available in this build."
    ExternalAudioError.DirectOutputNotVerified -> "Run the compatibility check before direct playback."
    ExternalAudioError.UnsupportedPcmFormat -> "The DAC can't play this format."
    ExternalAudioError.HardwareVolumeUnavailable -> "DAC hardware volume isn't available."
    ExternalAudioError.TransferStalled -> "The USB audio stream stalled."
    ExternalAudioError.ReconnectTimedOut -> "The DAC didn't reconnect in time."
    ExternalAudioError.MultipleDevicesRequireSelection -> "Choose which DAC to use."
    is ExternalAudioError.NativeFailure -> "Direct USB failed during $operation (code $code)."
    is ExternalAudioError.ExclusiveDenied -> reason
}

private val VERIFIED_LEVELS = setOf(
    UsbAudioSupportLevel.PROBE_WORKS,
    UsbAudioSupportLevel.DIRECT_PCM_EXPERIMENTAL,
    UsbAudioSupportLevel.DIRECT_PCM_VALIDATED,
    UsbAudioSupportLevel.HARDWARE_VOLUME_VALIDATED,
)

private val FIXED_RATES = listOf(44_100, 48_000, 88_200, 96_000, 176_400, 192_000, 352_800, 384_000)

private val RATE_LIMITS = listOf<Int?>(null, 96_000, 192_000, 384_000)
