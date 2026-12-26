package com.tanos.inami.feature.shell.settings.audio

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.CallMerge
import androidx.compose.material.icons.rounded.AudioFile
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Insights
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Speaker
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Usb
import androidx.compose.material.icons.rounded.Waves
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.externalaudio.Dsd
import com.tanos.inami.externalaudio.UsbAudioDeviceInfo
import com.tanos.inami.externalaudio.UsbOutputPlan
import com.tanos.inami.feature.shell.R
import com.tanos.inami.feature.shell.settings.DiagnosticLine
import com.tanos.inami.feature.shell.settings.ExternalAudioActions
import com.tanos.inami.feature.shell.settings.ExternalAudioUiState
import com.tanos.inami.feature.shell.settings.LiveLevelMeter
import com.tanos.inami.feature.shell.settings.LocalSettingsSearchTargetTitle
import com.tanos.inami.feature.shell.settings.OutputIconKind
import com.tanos.inami.feature.shell.settings.SettingsNavigationRow
import com.tanos.inami.feature.shell.settings.SignalChain
import com.tanos.inami.feature.shell.settings.SignalStage
import com.tanos.inami.feature.shell.settings.StageState
import com.tanos.inami.feature.shell.settings.kHzLabel
import com.tanos.inami.feature.shell.settings.label
import com.tanos.inami.feature.shell.settings.outputIcon
import com.tanos.inami.model.UsbSampleRateMode
import com.tanos.inami.playback.audio.AndroidOutputKind
import com.tanos.inami.playback.audio.AudioLevels
import kotlinx.coroutines.delay

internal const val SIGNAL_PATH_TITLE = "Signal path"

/** "FLAC 96/24 → USB → FiiO KA3 96/24 · bit-perfect": the whole way in one line, for people who want proof and not a table. */
internal fun signalLine(state: ExternalAudioUiState, selected: UsbAudioDeviceInfo?, directMode: Boolean): String {
    val source = state.pipeline.source
    val codec = source.codec
    if (!state.isPlaying(directMode) || codec == null) return "Play something to watch it live"
    val from = "$codec ${source.dsdRateHz?.let(Dsd::megahertz) ?: resolution(source.sampleRateHz, source.bitsPerSample)}".trim()
    if (directMode) {
        val diagnostics = state.live.diagnostics
        val plan = diagnostics.outputPlan
        val exclusive = diagnostics.exclusiveActive
        val name = if (exclusive) "this phone's output" else selected?.displayName ?: "DAC"
        val at = plan?.let { " ${resolution(it.outputRateHz, it.format.bitDepth)}" }.orEmpty()
        val verdict = when {
            diagnostics.bitPerfectActive && diagnostics.streamStats.inexactSampleCount == 0L -> " · bit-perfect"
            plan?.resampling == true -> " · resampled"
            else -> ""
        }
        return "$from → ${if (exclusive) "" else "USB → "}$name$at$verdict"
    }
    val path = state.androidPath
    val verdict = when {
        path.resampling || path.deliveredRateHz != path.route.mixerRateHz -> " · resampled"
        else -> ""
    }
    return "$from → Android → ${path.route.name} ${resolution(path.route.mixerRateHz, null)}$verdict"
}

private fun ExternalAudioUiState.isPlaying(directMode: Boolean): Boolean =
    if (directMode) live.diagnostics.directPcmActive else androidPath.sourceRateHz != null

/** 96/24, the way every DAC and shop writes it. */
private fun resolution(rateHz: Int?, bits: Int?): String {
    if (rateHz == null) return ""
    val khz = rateHz / 1_000.0
    val rate = if (khz % 1.0 == 0.0) khz.toInt().toString() else khz.toString()
    return if (bits == null) "$rate kHz" else "$rate/$bits"
}

@Composable
internal fun SignalPathPanel(
    state: ExternalAudioUiState,
    selected: UsbAudioDeviceInfo?,
    directMode: Boolean,
    levels: State<AudioLevels>,
    actions: ExternalAudioActions,
) {
    val haptic = LocalHapticController.current
    var expanded by rememberSaveable { mutableStateOf(false) }
    val export = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/plain")) { uri ->
        uri?.let(actions::exportDiagnostics)
    }
    val playing = state.isPlaying(directMode)
    val searched = LocalSettingsSearchTargetTitle.current.equals(SIGNAL_PATH_TITLE, ignoreCase = true)
    LaunchedEffect(searched) { if (searched) expanded = true }
    SettingsNavigationRow(
        icon = Icons.Rounded.Insights,
        title = SIGNAL_PATH_TITLE,
        subtitle = signalLine(state, selected, directMode),
        onClick = {
            if (expanded) haptic.sectionClose() else haptic.sectionOpen()
            expanded = !expanded
        },
        trailing = {
            Icon(
                if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                contentDescription = if (expanded) stringResource(R.string.settings_hide_signal_path) else stringResource(R.string.settings_show_signal_path),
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
                OutlinedButton(onClick = { export.launch("inami-audio-diagnostics.txt") }, shapes = ButtonDefaults.shapes()) { Text(stringResource(R.string.settings_export_report)) }
                if (directMode && selected != null) {
                    TextButton(onClick = actions::resetDeviceSelection, shapes = ButtonDefaults.shapes()) { Text(stringResource(R.string.settings_forget_dac)) }
                }
            }
            state.message?.let { message ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        message,
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.weight(1f).semantics { liveRegion = LiveRegionMode.Polite },
                    )
                    TextButton(onClick = actions::clearMessage, shapes = ButtonDefaults.shapes()) { Text(stringResource(R.string.settings_dismiss)) }
                }
            }
        }
    }
}

@Composable
private fun DacCapabilities(device: UsbAudioDeviceInfo) {
    val capabilities = device.capabilities ?: return
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(stringResource(R.string.settings_dac_capabilities), style = MaterialTheme.typography.titleSmallEmphasized)
        DiagnosticLine(
            stringResource(R.string.settings_usb_audio_class),
            capabilities.usbAudioClassVersion?.let { "%x.%02x".format(it ushr 8, it and 0xff) } ?: stringResource(R.string.shell_unknown),
        )
        if (capabilities.clockSourceRates.isNotEmpty()) {
            DiagnosticLine(
                stringResource(R.string.settings_clocks),
                capabilities.clockSourceRates.entries.sortedBy { it.key }.joinToString("\n") { (id, rates) ->
                    "#$id · ${rates.sorted().joinToString { (it / 1_000.0).toString() }} kHz"
                },
            )
            DiagnosticLine(
                stringResource(R.string.settings_rate_families),
                if (capabilities.hasDualClockFamilies) stringResource(R.string.settings_separate_44_1_and_48_khz_oscillators) else stringResource(R.string.settings_single_oscillator),
            )
        }
        capabilities.highSpeed?.let { DiagnosticLine(stringResource(R.string.settings_usb_bus), if (it) stringResource(R.string.settings_high_speed) else stringResource(R.string.settings_full_speed)) }
        DiagnosticLine(
            stringResource(R.string.shell_formats),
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
                stringResource(R.string.settings_not_used_for_pcm),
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
                if (dsp.soundShape) add("Sound effects")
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

private const val STATS_POLL_MS = 400L
