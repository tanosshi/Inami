package com.tanos.inami.feature.shell.settings

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AudioFile
import androidx.compose.material.icons.automirrored.rounded.CallMerge
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Insights
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Speaker
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Usb
import androidx.compose.material.icons.rounded.UsbOff
import androidx.compose.material.icons.rounded.Waves
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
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
import com.tanos.inami.externalaudio.UsbOutputPlan
import com.tanos.inami.model.DsdPcmRate
import com.tanos.inami.model.ExternalAudioFailurePolicy
import com.tanos.inami.model.ExternalAudioMode
import com.tanos.inami.model.UnsupportedUsbFormatPolicy
import com.tanos.inami.model.UsbBufferProfile
import com.tanos.inami.model.UsbOutputMethod
import com.tanos.inami.model.UsbResamplerQuality
import com.tanos.inami.model.UsbSampleRateMode
import com.tanos.inami.model.UsbVolumeMode
import com.tanos.inami.playback.audio.AndroidAudioPath
import com.tanos.inami.playback.audio.AndroidOutputKind
import com.tanos.inami.playback.audio.AudioLevels
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.delay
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

    OutputHeroCard(
        outputSummary(state, selected, fallbackPlaying || driverPlaying),
        level = { levelState.value.loudness() },
    )

    ExternalAudioOutputSettings(state, selected, directMode, fallbackPlaying, actions)

    val phoneRowsShown = !directMode || fallbackPlaying
    SettingsAdvancedSection(
        stateKey = "audioOutput",
        titles = buildSet {
            if (directMode) addAll(UsbAdvancedTitles)
            if (phoneRowsShown) addAll(PhoneAdvancedTitles)
            add("Signal path")
        },
    ) {
        if (directMode) UsbDacAdvancedSettings(state, actions)
        if (phoneRowsShown) PhoneAudioAdvancedSettings(state, actions)
        SettingsSubheader("Diagnostics")
        DiagnosticsPanel(state, selected, directMode && !fallbackPlaying && !driverPlaying, levelState, actions)
    }

    state.message?.let { message ->
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(message, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
            TextButton(onClick = actions::clearMessage, shapes = ButtonDefaults.shapes()) { Text("Dismiss") }
        }
    }
}

@Composable
private fun ExternalAudioOutputSettings(
    state: ExternalAudioUiState,
    selected: UsbAudioDeviceInfo?,
    directMode: Boolean,
    fallbackPlaying: Boolean,
    actions: ExternalAudioActions,
) {
    val settings = state.settings
    val profile = state.profile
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
            profile.directUnavailableReason.takeIf { mode != ExternalAudioMode.ANDROID_AUDIO && mode != settings.mode }
        },
    )

    if (directMode) {
        UsbDacSettings(state, selected, actions)
        if (fallbackPlaying) {
            SettingsNote(
                "Playing through phone audio: ${state.live.diagnostics.fallbackReason}",
                color = MaterialTheme.colorScheme.error,
            )
            PhoneAudioSettings(state, actions, title = "Phone audio while the DAC is unavailable")
        }
    } else {
        PhoneAudioSettings(state, actions)
    }
}

@Composable
private fun PhoneAudioSettings(
    state: ExternalAudioUiState,
    actions: ExternalAudioActions,
    title: String = "Speakers & Bluetooth",
) {
    val settings = state.settings
    SettingsSubheader(title)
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

@Composable
private fun UsbDacSettings(
    state: ExternalAudioUiState,
    selected: UsbAudioDeviceInfo?,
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

    SettingsSubheader("USB DAC")
    DacDeviceRow(state, selected, actions)
    if (state.live.devices.size > 1) {
        DacPicker(state.live.devices, state.live.selectedDeviceId, actions::selectDevice)
    }
    if (!profile.checked) {
        SettingsNote("Connect the DAC to check what it supports")
    }
    DacOwnershipCard(state, actions)
    val diagnostics = state.live.diagnostics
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
        options = listOf(UsbVolumeMode.AUTO, UsbVolumeMode.SOFTWARE, UsbVolumeMode.FIXED, UsbVolumeMode.HARDWARE),
        selected = settings.volumeMode,
        label = UsbVolumeMode::label,
        onSelect = { mode ->
            if (mode == UsbVolumeMode.FIXED && !settings.fixedOutputWarningAccepted) {
                fullLevelRequest = FullLevelRequest.FIXED_VOLUME
            } else {
                actions.setVolumeMode(mode)
            }
        },
        disabledReason = { mode ->
            "$name has no volume control Inami can use yet".takeIf { mode == UsbVolumeMode.HARDWARE }
        },
    )
    if (settings.volumeMode == UsbVolumeMode.HARDWARE) {
        SettingsNote("DAC volume isn't available, so Software volume is used instead.", MaterialTheme.colorScheme.error)
    }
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
    if (profile.dopUnavailableReason == null) {
        SettingsExplainer(
            "DoP sends DSD untouched so the DAC decodes it itself, always at full level. " +
                "DSD64, DSD128 and DSD256 need 176.4, 352.8 and 705.6 kHz; other DSD is converted to PCM.",
        )
    }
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
        SettingsExplainer(
            "FFmpeg replaces the phone's codecs; Dolby Atmos and DTS always use the phone's licensed decoders. " +
                "Float decoding eases peaks above full scale down instead of clipping into crackles.",
        )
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

@Composable
private fun DiagnosticsPanel(
    state: ExternalAudioUiState,
    selected: UsbAudioDeviceInfo?,
    directMode: Boolean,
    levels: State<AudioLevels>,
    actions: ExternalAudioActions,
) {
    val haptic = LocalHapticController.current
    var expanded by rememberSaveable { mutableStateOf(true) }
    val export = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/plain")) { uri ->
        uri?.let(actions::exportDiagnostics)
    }
    val playing = if (directMode) state.live.diagnostics.directPcmActive else state.androidPath.sourceRateHz != null
    SettingsNavigationRow(
        icon = Icons.Rounded.Insights,
        title = "Signal path",
        subtitle = if (playing) "Live · every stage from file to ${if (directMode) "DAC" else "output"}" else "Play something to watch it live",
        onClick = {
            if (expanded) haptic.sectionClose() else haptic.sectionOpen()
            expanded = !expanded
        },
        trailing = {
            Icon(
                if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                contentDescription = if (expanded) "Hide signal path" else "Show signal path",
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        },
    )
    AnimatedVisibility(expanded) {
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(20.dp)) {
            if (directMode) {
                LaunchedEffect(Unit) {
                    while (true) {
                        actions.pollStreamStats()
                        delay(STATS_POLL_MS)
                    }
                }
            }
            LiveLevelMeter(levels, playing)
            SignalChain(signalStages(state, selected, directMode))
            if (directMode) selected?.let { DacCapabilities(it) }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { export.launch("inami-audio-diagnostics.txt") }, shapes = ButtonDefaults.shapes()) { Text("Export report") }
                if (directMode && selected != null) {
                    TextButton(onClick = actions::resetDeviceSelection, shapes = ButtonDefaults.shapes()) { Text("Forget DAC") }
                }
            }
        }
    }
}

@Composable
private fun DacCapabilities(device: UsbAudioDeviceInfo) {
    val capabilities = device.capabilities ?: return
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("DAC capabilities", style = MaterialTheme.typography.titleSmallEmphasized)
        DiagnosticLine(
            "USB Audio Class",
            capabilities.usbAudioClassVersion?.let { "%x.%02x".format(it ushr 8, it and 0xff) } ?: "Unknown",
        )
        if (capabilities.clockSourceRates.isNotEmpty()) {
            DiagnosticLine(
                "Clocks",
                capabilities.clockSourceRates.entries.sortedBy { it.key }.joinToString("\n") { (id, rates) ->
                    "#$id · ${rates.sorted().joinToString { (it / 1_000.0).toString() }} kHz"
                },
            )
            DiagnosticLine(
                "Rate families",
                if (capabilities.hasDualClockFamilies) "Separate 44.1 and 48 kHz oscillators" else "Single oscillator",
            )
        }
        capabilities.highSpeed?.let { DiagnosticLine("USB bus", if (it) "High speed" else "Full speed") }
        DiagnosticLine(
            "Formats",
            capabilities.formats.joinToString("\n") { format ->
                val probes = capabilities.alternateProbes.filter {
                    it.interfaceNumber == format.interfaceNumber && it.alternateSetting == format.alternateSetting
                }
                val verdict = when {
                    probes.isEmpty() -> ""
                    probes.all { it.passed } -> " · verified"
                    probes.any { it.passed } -> " · verified at ${probes.filter { it.passed }.joinToString { it.sampleRateHz.kHzLabel() }}"
                    else -> " · failed its check"
                }
                "${format.bitDepth}-bit · ${format.channelCount} ch · alt ${format.alternateSetting}$verdict"
            },
        )
        if (capabilities.nonPcmAlternates.isNotEmpty()) {
            DiagnosticLine(
                "Not used for PCM",
                capabilities.nonPcmAlternates.joinToString("\n") { "${it.kind.label} · alt ${it.alternateSetting}" },
            )
        }
    }
}

private fun signalStages(
    state: ExternalAudioUiState,
    selected: UsbAudioDeviceInfo?,
    directMode: Boolean,
): List<SignalStage> {
    val pipeline = state.pipeline
    val path = state.androidPath
    val diagnostics = state.live.diagnostics
    val playing = if (directMode) diagnostics.directPcmActive else path.sourceRateHz != null
    val source = pipeline.source
    val stages = mutableListOf<SignalStage>()

    stages += SignalStage(
        icon = Icons.Rounded.AudioFile,
        title = "Source",
        value = if (playing && source.codec != null) {
            listOfNotNull(
                source.codec,
                source.dsdRateHz?.let(Dsd::megahertz) ?: source.sampleRateHz?.kHzLabel(),
                source.bitsPerSample?.let { "$it-bit" },
            )
                .joinToString(" · ")
        } else {
            "Nothing playing"
        },
        detail = if (playing) {
            listOfNotNull(
                source.channelCount?.let { channelsLabel(it) },
                source.bitrate?.let { "${it / 1_000} kbps" },
            ).joinToString(" · ").ifBlank { null }
        } else {
            null
        },
        state = if (playing) StageState.ACTIVE else StageState.IDLE,
    )

    val decoder = pipeline.decoder
    stages += SignalStage(
        icon = Icons.Rounded.Memory,
        title = "Decoder",
        value = decoder.name ?: "Waiting for a track",
        detail = decoder.outputEncoding?.let {
            "Outputs $it · ${if (decoder.software) "software" else "hardware codec"}"
        },
        state = if (playing && decoder.name != null) StageState.ACTIVE else StageState.IDLE,
    )

    val dsp = pipeline.dsp
    stages += SignalStage(
        icon = Icons.Rounded.Tune,
        title = "Processing",
        value = if (dsp.transparent) {
            "Bypassed"
        } else {
            buildList {
                if (dsp.gainDb != 0f) add("ReplayGain ${"%+.1f".format(dsp.gainDb)} dB")
                if (dsp.normalization) add("Normalization")
                if (dsp.peakGuard) add("Peak guard")
                if (dsp.equalizer) add("Equalizer")
            }.joinToString(" · ")
        },
        detail = when {
            diagnostics.sourceFormat?.dop == true && directMode -> "Bypassed · DoP carries DSD that must stay untouched"
            dsp.transparent -> "Samples pass through untouched"
            else -> "Recalculated in floating point with TPDF dither"
        },
        state = when {
            !playing -> StageState.IDLE
            dsp.transparent -> StageState.UNTOUCHED
            else -> StageState.PROCESSING
        },
    )

    if (directMode) {
        val plan = diagnostics.outputPlan
        val stats = diagnostics.streamStats
        stages += SignalStage(
            icon = Icons.Rounded.Waves,
            title = "Resampler",
            value = when {
                plan == null -> "Not running"
                plan.resampling -> "libsoxr · ${state.settings.resamplerQuality.label()}"
                else -> "Not needed"
            },
            detail = plan?.let {
                if (it.resampling) {
                    "${it.sourceRateHz.kHzLabel()} → ${it.outputRateHz.kHzLabel()} ${resampleCause(state, it)}"
                } else {
                    "The DAC runs ${it.outputRateHz.kHzLabel()} natively"
                }
            },
            state = when {
                plan == null || !playing -> StageState.IDLE
                plan.resampling -> StageState.PROCESSING
                else -> StageState.UNTOUCHED
            },
        )
        val bufferedMs = plan?.let { stats.bufferedFrames * 1_000 / it.outputRateHz }
        stages += SignalStage(
            icon = Icons.Rounded.Usb,
            title = "Inami USB engine",
            value = plan?.let {
                "${it.outputRateHz.kHzLabel()} · ${it.format.bitDepth}-bit in ${it.format.subslotSizeBytes * 8}-bit slot"
            } ?: "Idle",
            detail = plan?.let {
                "Buffered $bufferedMs ms · ${stats.underrunCount} underruns · ${stats.packetErrorCount} packet errors"
            },
            state = when {
                !playing -> StageState.IDLE
                stats.underrunCount > 0 || stats.packetErrorCount > 0 -> StageState.WARNING
                else -> StageState.ACTIVE
            },
        )
        stages += SignalStage(
            icon = Icons.Rounded.Schedule,
            title = "Hardware clock",
            value = plan?.let(::clockLabel) ?: "Not configured",
            detail = listOfNotNull(
                stats.feedbackMode.label.takeIf { plan != null },
                if (stats.measuredRateMilliHz > 0) {
                    "Measured ${"%.3f".format(stats.measuredRateMilliHz / 1_000.0)} Hz · ${stats.driftPpm} ppm"
                } else {
                    null
                },
            ).joinToString(" · ").ifBlank { null },
            state = if (playing) StageState.ACTIVE else StageState.IDLE,
        )
        stages += SignalStage(
            icon = Icons.Rounded.Speaker,
            title = if (diagnostics.exclusiveActive) "This phone's output" else "DAC",
            value = when {
                diagnostics.exclusiveActive -> "AAudio exclusive"
                else -> selected?.displayName ?: "Not connected"
            },
            detail = when {
                !playing -> null
                diagnostics.exclusiveActive && diagnostics.bitPerfectActive ->
                    "Bit-perfect · every sample verified unchanged"
                diagnostics.exclusiveActive -> diagnostics.bitPerfectInactiveReason
                diagnostics.bitPerfectActive && stats.inexactSampleCount == 0L -> "Bit-perfect · every sample verified unchanged"
                stats.inexactSampleCount > 0 -> "${stats.inexactSampleCount} samples altered on the way"
                else -> diagnostics.bitPerfectInactiveReason
            },
            state = when {
                !playing -> StageState.IDLE
                diagnostics.bitPerfectActive && stats.inexactSampleCount == 0L -> StageState.ACTIVE
                else -> StageState.UNTOUCHED
            },
        )
        return stages
    }

    val delivered = path.deliveredRateHz
    val mixer = pipeline.mixer
    stages += SignalStage(
        icon = Icons.Rounded.Waves,
        title = "Resampler",
        value = when {
            !playing -> "Waiting"
            path.resampling -> "libsoxr · ${state.settings.phoneResamplerQuality.label()}"
            delivered == path.route.mixerRateHz -> "Not needed"
            else -> "Off"
        },
        detail = when {
            !playing || delivered == null -> null
            path.resampling -> "${path.sourceRateHz?.kHzLabel()} → ${delivered.kHzLabel()}, peak-limited"
            delivered == path.route.mixerRateHz -> "Source already matches the output"
            else -> "Android's mixer converts ${delivered.kHzLabel()} → ${path.route.mixerRateHz.kHzLabel()}"
        },
        state = when {
            !playing -> StageState.IDLE
            path.resampling -> StageState.PROCESSING
            delivered == path.route.mixerRateHz -> StageState.UNTOUCHED
            else -> StageState.WARNING
        },
    )
    stages += SignalStage(
        icon = Icons.AutoMirrored.Rounded.CallMerge,
        title = "Android mixer",
        value = listOfNotNull(mixer.encoding, mixer.sampleRateHz?.kHzLabel()).joinToString(" · ").ifBlank { "Idle" },
        detail = listOfNotNull(
            mixer.bufferMs?.let { "Buffer $it ms" },
            "${mixer.underruns} underruns",
            if (state.settings.systemAudioEffects) "system effects may attach" else "system effects off",
        ).joinToString(" · "),
        state = when {
            !playing -> StageState.IDLE
            mixer.underruns > 0 -> StageState.WARNING
            else -> StageState.ACTIVE
        },
    )
    stages += SignalStage(
        icon = outputIcon(
            when (path.route.kind) {
                AndroidOutputKind.BLUETOOTH -> OutputIconKind.BLUETOOTH
                AndroidOutputKind.WIRED -> OutputIconKind.WIRED
                AndroidOutputKind.SPEAKER -> OutputIconKind.SPEAKER
                AndroidOutputKind.USB -> OutputIconKind.USB
                AndroidOutputKind.OTHER -> OutputIconKind.OTHER
            },
        ),
        title = "Output",
        value = path.route.name,
        detail = "${path.route.kind.label().replaceFirstChar(Char::uppercase)} · runs at ${path.route.mixerRateHz.kHzLabel()}" +
            if (path.route.kind == AndroidOutputKind.BLUETOOTH) " · re-encoded by the Bluetooth codec" else "",
        state = if (playing) StageState.ACTIVE else StageState.IDLE,
    )
    return stages
}

private fun resampleCause(state: ExternalAudioUiState, plan: UsbOutputPlan): String {
    val settings = state.settings
    val fixed = state.profile.effectivePreferredRate(
        settings.preferredSampleRate.takeIf { settings.sampleRateMode == UsbSampleRateMode.PREFERRED_RATE },
    )
    val cap = settings.maxSampleRateHz
    return when {
        fixed != null && plan.outputRateHz == fixed -> "to the fixed rate you chose"
        cap != null && plan.sourceRateHz > cap -> "to stay at or under your ${cap.kHzLabel()} limit"
        else -> "because the DAC can't run the source rate"
    }
}

private fun channelsLabel(count: Int): String = when (count) {
    1 -> "Mono"
    2 -> "Stereo"
    6 -> "5.1 surround"
    8 -> "7.1 surround"
    else -> "$count channels"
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

private fun clockLabel(plan: UsbOutputPlan): String {
    val path = plan.clockPath ?: return if ((plan.format.usbAudioClassVersion ?: 0) >= 0x0200) "Fixed clock" else "Endpoint control (UAC1)"
    return if (path.selectorId > 0) {
        "Source #${path.clockSourceId} via selector #${path.selectorId}, input ${path.selectorPin}"
    } else {
        "Source #${path.clockSourceId}"
    }
}

private fun AndroidOutputKind.label(): String = when (this) {
    AndroidOutputKind.SPEAKER -> "built-in"
    AndroidOutputKind.BLUETOOTH -> "Bluetooth"
    AndroidOutputKind.WIRED -> "wired"
    AndroidOutputKind.USB -> "USB through Android"
    AndroidOutputKind.OTHER -> "other"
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

private const val STATS_POLL_MS = 400L

private val FIXED_RATES = listOf(44_100, 48_000, 88_200, 96_000, 176_400, 192_000, 352_800, 384_000)

private val RATE_LIMITS = listOf<Int?>(null, 96_000, 192_000, 384_000)
