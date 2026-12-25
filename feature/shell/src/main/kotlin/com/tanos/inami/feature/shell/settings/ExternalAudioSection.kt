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
import androidx.compose.ui.unit.dp
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.externalaudio.DacSupportProfile
import com.tanos.inami.externalaudio.Dsd
import com.tanos.inami.externalaudio.ExternalAudioConnectionState
import com.tanos.inami.externalaudio.ExternalAudioError
import com.tanos.inami.externalaudio.UsbAudioDeviceInfo
import com.tanos.inami.externalaudio.UsbAudioSupportLevel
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
        SettingsSubheader("USB DAC")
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
        title = if (dacInUse) "Speakers & Bluetooth" else "USB DAC settings",
        subtitle = when {
            dacInUse -> "Used while no DAC is connected"
            directMode -> "Used once the DAC plays"
            else -> "Used when the output is USB DAC"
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
            TextButton(onClick = actions::clearMessage, shapes = ButtonDefaults.shapes()) { Text("Dismiss") }
        }
    }
}

@Composable
private fun OutputChoice(state: ExternalAudioUiState, actions: ExternalAudioActions) {
    val settings = state.settings
    ChoiceRow(
        title = "Output",
        subtitle = when (settings.mode) {
            ExternalAudioMode.DIRECT_WHEN_AVAILABLE ->
                "Straight to the USB DAC, bypassing Android"
            ExternalAudioMode.ANDROID_AUDIO ->
                "Speakers, Bluetooth and wired, through Android"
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
    title: String? = "Speakers & Bluetooth",
) {
    val settings = state.settings
    title?.let { SettingsSubheader(it) }
    SwitchRow(
        title = "Dolby Atmos & sound effects",
        subtitle = "Let system effects process Inami",
        checked = settings.systemAudioEffects,
        onCheckedChange = actions::setSystemAudioEffects,
    )
    if (state.androidPath.route.kind == AndroidOutputKind.BLUETOOTH) {
        SettingsNote(
            "Bluetooth re-encodes audio. Pick the best codec in your earbuds' app.",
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
    SettingsSubheader("Phone audio")
    SwitchRow(
        title = "Match the output's sample rate",
        subtitle = "Resample once to ${state.androidPath.route.name}'s ${state.androidPath.route.mixerRateHz.kHzLabel()} with libsoxr",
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
    SettingsSubheader("DSD")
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
        SettingsNote("Run the check to see what this DAC supports")
    }
    val diagnostics = state.live.diagnostics
    if (diagnostics.halBusy) DacOwnershipCard(state, actions)
    if (diagnostics.androidUsbDriver) {
        val driver = state.androidDriver
        SettingsNote(
            buildString {
                append("Playing through Android's USB driver")
                diagnostics.androidUsbDriverReason?.let { append(" because ").append(it.replaceFirstChar(Char::lowercase)) }
                append(". ")
                append(
                    driver.mixerRateHz?.let { "Android's mixer runs ${it.kHzLabel()} to match the track." }
                        ?: "Android's mixer picks the rate; Inami matches it with libsoxr.",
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

    SettingsSubheader("Sound")
    SwitchRow(
        title = "Bit-perfect playback",
        subtitle = "Samples reach the DAC unchanged",
        checked = settings.bitPerfectEnabled,
        onCheckedChange = actions::setBitPerfect,
    )
    if (settings.bitPerfectEnabled) {
        SettingsExplainer("ReplayGain, normalization, equalizer, crossfade and software volume pause while bit-perfect is active.")
    }
    AnimatedVisibility(settings.bitPerfectEnabled) {
        val notes = listOfNotNull(
            profile.bitPerfectLimit,
            "Software volume keeps bit-perfect off. Choose Automatic or Fixed volume."
                .takeIf { volumeMode == UsbVolumeMode.SOFTWARE },
            fixedRate?.let { "A fixed rate resamples everything else, so only ${it.kHzLabel()} sources stay bit-perfect." },
        )
        if (notes.isNotEmpty()) SettingsNote(notes.joinToString("\n"))
    }
    AnimatedVisibility(fullLevel && !settings.fixedOutputWarningAccepted) {
        FullLevelWarning(
            text = "This setup plays at full level. Confirm once before Inami sends audio to the DAC; until then phone audio is used.",
            onConfirm = { fullLevelRequest = FullLevelRequest.BIT_PERFECT },
        )
    }
    ChoiceRow(
        title = "Volume",
        subtitle = when (volumeMode) {
            UsbVolumeMode.AUTO -> if (settings.bitPerfectEnabled) {
                "Full level while bit-perfect, otherwise software"
            } else {
                "Volume buttons, with dither"
            }
            UsbVolumeMode.SOFTWARE -> "Always software, with dither. No bit-perfect."
            else -> "Always full level. Use the DAC or amplifier knob."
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
    SettingsSubheader("DSD")
    val dopRates = DacSupportProfile.DOP_DSD_RATES.filter(profile::dopAvailable)
    SwitchRow(
        title = "Native DSD (DoP)",
        subtitle = profile.dopUnavailableReason ?: if (profile.checked) {
            "On $name: " + DacSupportProfile.DOP_DSD_RATES.joinToString { dsd ->
                "${Dsd.label(dsd)} ${if (dsd in dopRates) "native" else "as PCM"}"
            }
        } else {
            "The DAC decodes DSD itself"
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
            text = "Native DSD has no volume control, so DSD is converted to PCM until full-level output is confirmed.",
            onConfirm = { fullLevelRequest = FullLevelRequest.NATIVE_DSD },
        )
    }
    fullLevelRequest?.let { request ->
        AlertDialog(
            onDismissRequest = { fullLevelRequest = null },
            title = { Text("Full-level output") },
            text = {
                Text(
                    when (request) {
                        FullLevelRequest.NATIVE_DSD ->
                            "Native DSD reaches $name at full level with no volume control in Inami. Turn your amplifier or headphones down before playing."
                        else ->
                            "$name will receive full-scale audio with no volume control in Inami. Turn your amplifier or headphones down before playing."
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
                ) { Text("I've turned it down") }
            },
            dismissButton = {
                TextButton(onClick = { fullLevelRequest = null }, shapes = ButtonDefaults.shapes()) { Text("Cancel") }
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
    SettingsSubheader("USB engine")
    ChoiceRow(
        title = "Output method",
        subtitle = when (settings.usbOutputMethod) {
            UsbOutputMethod.AUTOMATIC ->
                "Inami's USB engine, Android's driver as backup"
            UsbOutputMethod.INAMI_ENGINE ->
                "Inami's USB engine only"
            UsbOutputMethod.ANDROID_DRIVER ->
                "Android's USB driver. Volume and effects work as usual."
        },
        options = UsbOutputMethod.entries,
        selected = settings.usbOutputMethod,
        label = UsbOutputMethod::label,
        onSelect = actions::setUsbOutputMethod,
    )
    if (!state.live.diagnostics.halBusy) DacOwnershipCard(state, actions)
    ChoiceRow(
        title = "Sample rate",
        subtitle = null,
        options = UsbSampleRateMode.entries,
        selected = settings.sampleRateMode,
        label = UsbSampleRateMode::label,
        onSelect = actions::setSampleRateMode,
    )
    AnimatedVisibility(settings.sampleRateMode == UsbSampleRateMode.PREFERRED_RATE) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            ChipChoiceRow(
                title = "Fixed rate",
                options = FIXED_RATES,
                selected = settings.preferredSampleRate,
                label = { it.kHzLabel() },
                onSelect = actions::setPreferredSampleRate,
                disabledReason = profile::rateUnavailableReason,
            )
            val saved = settings.preferredSampleRate
            if (saved != null && fixedRate == null) {
                SettingsNote(
                    "${saved.kHzLabel()} isn't available on $name, so each track plays at its own rate instead.",
                    MaterialTheme.colorScheme.error,
                )
            }
        }
    }
    ChipChoiceRow(
        title = "Highest rate",
        subtitle = "Cap the rate for DACs that click at their top rates",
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
        title = "Resample rates the DAC can't play",
        subtitle = if (profile.resamplingEverNeeded) {
            "Convert instead of falling back to phone audio"
        } else {
            "Not needed: $name runs every common rate natively."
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
        unavailableReason = "Nothing is resampled with these settings".takeUnless { resamplingPossible },
    )

    DecodingRows(
        fullResolution = settings.softwareDecoder,
        onFullResolutionChange = actions::setSoftwareDecoder,
        floatLossy = settings.floatLossyDecoding,
        onFloatLossyChange = actions::setFloatLossyDecoding,
    )

    SettingsSubheader("DSD conversion")
    DsdConversionRows(
        rate = settings.dsdPcmRate,
        boost = settings.dsdBoost,
        onRate = actions::setDsdPcmRate,
        onBoost = actions::setDsdBoost,
        disabledReason = { option -> profile.rateUnavailableReason(option.rateHz) },
        usedInstead = profile.effectiveDsdPcmRate(settings.dsdPcmRate).takeIf { it != settings.dsdPcmRate },
    )

    SettingsSubheader("Connection")
    ChoiceRow(
        title = "Buffer",
        subtitle = "Larger is steadier, smaller seeks faster",
        options = UsbBufferProfile.entries,
        selected = settings.bufferProfile,
        label = UsbBufferProfile::label,
        onSelect = actions::setBufferProfile,
    )
    SwitchRow(
        title = "Stay connected while paused",
        subtitle = "Instant, pop-free resume",
        checked = settings.keepConnectionWhilePaused,
        onCheckedChange = actions::setKeepConnectionWhilePaused,
    )
    ChoiceRow(
        title = "If the DAC stops working",
        subtitle = null,
        options = ExternalAudioFailurePolicy.entries,
        selected = settings.failurePolicy,
        label = ExternalAudioFailurePolicy::label,
        onSelect = actions::setFailurePolicy,
    )
    ChoiceRow(
        title = "Formats the DAC can't play",
        subtitle = when (settings.unsupportedFormatPolicy) {
            UnsupportedUsbFormatPolicy.FALLBACK_TO_ANDROID -> "Play through phone audio"
            UnsupportedUsbFormatPolicy.CONVERT_TO_PCM -> "Resample to a supported rate"
            UnsupportedUsbFormatPolicy.STOP_PLAYBACK -> "Stop instead of leaving the DAC"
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
        title = "Convert DSD to",
        subtitle = "PCM rate for DSD not sent natively",
        options = DsdPcmRate.entries,
        selected = rate,
        label = { it.rateHz.kHzLabel() },
        onSelect = onRate,
        disabledReason = disabledReason,
    )
    usedInstead?.let {
        SettingsNote(
            "${rate.rateHz.kHzLabel()} isn't available on this DAC, so DSD is converted to ${it.rateHz.kHzLabel()} instead.",
            MaterialTheme.colorScheme.error,
        )
    }
    SwitchRow(
        title = "SACD reference level (+6 dB)",
        subtitle = "Match DSD loudness to PCM, limited to prevent clipping",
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
        title = "Full-resolution decoding",
        subtitle = "Keep 24-bit files intact with FFmpeg",
        checked = fullResolution,
        onCheckedChange = onFullResolutionChange,
    )
    SwitchRow(
        title = "Float decoding for lossy formats",
        subtitle = "Decode MP3, AAC, Opus and Vorbis in float to prevent clipping",
        checked = floatLossy,
        onCheckedChange = onFloatLossyChange,
    )
    if (fullResolution || floatLossy) {
        SettingsExplainer("FFmpeg replaces the phone's codecs. Dolby Atmos and DTS always use the phone's licensed decoders.")
    }
}

@Composable
private fun ResamplerQualityChoice(
    selected: UsbResamplerQuality,
    onSelect: (UsbResamplerQuality) -> Unit,
    unavailableReason: String? = null,
) {
    ChoiceRow(
        title = "Resampler quality",
        subtitle = "Very high: cleaner, slightly more battery",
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
        FilledTonalButton(onClick = onConfirm, shapes = ButtonDefaults.shapes()) { Text("Review full-level output") }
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
    SettingsSubheader("DAC ownership")
    SettingsNote(
        diagnostics.ownershipReport
            ?: "Check which driver holds the DAC. Android's USB audio can hold it while Dolby Atmos or surround processing is on.",
    )
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        androidx.compose.material3.FilledTonalButton(
            onClick = actions::checkOwnership,
            shapes = ButtonDefaults.shapes(),
        ) { Text("Check DAC") }
        TextButton(
            onClick = { actions.setUsbOutputMethod(UsbOutputMethod.ANDROID_DRIVER) },
            shapes = ButtonDefaults.shapes(),
        ) { Text("Use Android's driver") }
    }
    if (diagnostics.halBusy) {
        SettingsNote(
            "Android's USB audio is using the DAC. Retry the check, use Android's driver, " +
                "or turn off USB audio routing in Developer options.",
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
        ) { Text("Open Developer options") }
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
                    selected?.displayName ?: "No DAC connected",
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
            selected == null -> OutlinedButton(onClick = actions::refresh, shapes = ButtonDefaults.shapes()) { Text("Look again") }
            !selected.hasPermission -> Button(
                onClick = { actions.requestPermission(selected.id) },
                enabled = state.live.permissionPendingDeviceId != selected.id,
                shapes = ButtonDefaults.shapes(),
            ) { Text("Allow USB access") }
            !verified && !probing -> Button(onClick = { actions.probe(selected.id) }, shapes = ButtonDefaults.shapes()) {
                Text(if (selected.error != null) "Check again" else "Check compatibility")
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
