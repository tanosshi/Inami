package com.tanos.inami.feature.shell.settings

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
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
import com.tanos.inami.externalaudio.ExternalAudioState
import com.tanos.inami.model.ExternalAudioFailurePolicy
import com.tanos.inami.model.ExternalAudioSettings
import com.tanos.inami.model.UnsupportedUsbFormatPolicy
import com.tanos.inami.model.UsbBufferProfile
import com.tanos.inami.model.UsbSampleRateMode
import com.tanos.inami.model.UsbVolumeMode

@Composable
internal fun ExternalAudioAdvancedSettings(
    settings: ExternalAudioSettings,
    live: ExternalAudioState,
    onFailurePolicy: (ExternalAudioFailurePolicy) -> Unit,
    onUnsupportedPolicy: (UnsupportedUsbFormatPolicy) -> Unit,
    onBitPerfect: (Boolean) -> Unit,
    onSampleRateMode: (UsbSampleRateMode) -> Unit,
    onPreferredSampleRate: (Int?) -> Unit,
    onBufferProfile: (UsbBufferProfile) -> Unit,
    onVolumeMode: (UsbVolumeMode) -> Unit,
    onPauseOnDisconnect: (Boolean) -> Unit,
    onResumeAfterReconnect: (Boolean) -> Unit,
    onKeepConnectionWhilePaused: (Boolean) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        ExternalAudioExpandableCard(
            title = "Failure and format policy",
            summary = settings.failurePolicy.label(),
        ) {
            Text("When direct output fails", style = MaterialTheme.typography.titleSmall)
            ExternalChoiceChips(
                values = ExternalAudioFailurePolicy.entries,
                selected = settings.failurePolicy,
                label = ExternalAudioFailurePolicy::label,
                onSelect = onFailurePolicy,
            )
            Text("Unsupported audio format", style = MaterialTheme.typography.titleSmall)
            ExternalChoiceChips(
                values = UnsupportedUsbFormatPolicy.entries,
                selected = settings.unsupportedFormatPolicy,
                label = UnsupportedUsbFormatPolicy::label,
                onSelect = onUnsupportedPolicy,
            )
            Text(
                "PCM conversion is limited to a same-rate stereo integer path. Otherwise the selected fallback policy applies.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        ExternalAudioExpandableCard(
            title = "Audio quality",
            summary = if (live.diagnostics.bitPerfectActive) "Bit-perfect active" else settings.bufferProfile.label(),
        ) {
            ExternalSwitchSetting(
                title = "Bit-perfect playback",
                subtitle = "Use unchanged PCM only when source and DAC formats match. ReplayGain, normalization, equalizer, skip silence, crossfade and software volume are bypassed while active.",
                checked = settings.bitPerfectEnabled,
                onCheckedChange = onBitPerfect,
            )
            if (settings.bitPerfectEnabled) {
                val status = when {
                    live.diagnostics.bitPerfectActive -> "Active"
                    live.diagnostics.bitPerfectInactiveReason != null ->
                        "Requested · Inactive: ${live.diagnostics.bitPerfectInactiveReason}"
                    else -> "Requested · Waiting for a compatible direct stream"
                }
                ExternalDetail("Bit-perfect status", status)
            }
            Text("Sample-rate behavior", style = MaterialTheme.typography.titleSmall)
            ExternalChoiceChips(
                values = UsbSampleRateMode.entries,
                selected = settings.sampleRateMode,
                label = UsbSampleRateMode::label,
                onSelect = onSampleRateMode,
            )
            if (settings.sampleRateMode == UsbSampleRateMode.PREFERRED_RATE) {
                ExternalChoiceChips(
                    values = PREFERRED_RATES,
                    selected = settings.preferredSampleRate,
                    label = { "${it / 1_000.0} kHz" },
                    onSelect = onPreferredSampleRate,
                )
                Text(
                    "A rate change that needs resampling applies the unsupported-format policy.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Text("Buffer profile", style = MaterialTheme.typography.titleSmall)
            ExternalChoiceChips(
                values = UsbBufferProfile.entries,
                selected = settings.bufferProfile,
                label = UsbBufferProfile::label,
                onSelect = onBufferProfile,
            )
        }

        ExternalVolumeCard(
            selected = settings.volumeMode,
            bitPerfectEnabled = settings.bitPerfectEnabled,
            fixedOutputWarningAccepted = settings.fixedOutputWarningAccepted,
            onSelect = onVolumeMode,
        )

        ExternalAudioExpandableCard(
            title = "Connection behavior",
            summary = connectionSummary(settings),
        ) {
            ExternalSwitchSetting(
                title = "Pause when disconnected",
                subtitle = "Pause before releasing a detached direct output.",
                checked = settings.pauseOnDisconnect,
                onCheckedChange = onPauseOnDisconnect,
            )
            ExternalSwitchSetting(
                title = "Resume after reconnect",
                subtitle = "Resume only after the selected DAC is permitted and re-probed.",
                checked = settings.resumeAfterReconnect,
                onCheckedChange = onResumeAfterReconnect,
            )
            ExternalSwitchSetting(
                title = "Keep direct connection while paused",
                subtitle = "Keep the claimed interface and native engine ready while paused.",
                checked = settings.keepConnectionWhilePaused,
                onCheckedChange = onKeepConnectionWhilePaused,
            )
        }

        ExternalAudioExpandableCard(
            title = "Streaming diagnostics",
            summary = live.diagnostics.lastEvent,
        ) {
            val diagnostics = live.diagnostics
            ExternalDetail("Media3 integration", "${diagnostics.media3IntegrationMode} · ${diagnostics.media3Version}")
            ExternalDetail("Ordinary claim", diagnostics.ordinaryClaimResult)
            ExternalDetail(
                "Forced claim",
                if (diagnostics.disconnectAndClaimAttempted) "Attempted" else "Never attempted",
            )
            diagnostics.sourceFormat?.let {
                ExternalDetail(
                    "Source PCM",
                    "${it.sampleRateHz} Hz · ${it.channelCount} ch · ${it.validBitsPerSample}-bit",
                )
            }
            diagnostics.outputFormat?.let {
                ExternalDetail(
                    "USB output",
                    "${it.channelCount} ch · ${it.bitDepth}-bit in ${it.subslotSizeBytes * 8}-bit slot",
                )
            }
            ExternalDetail(
                "Written / played frames",
                "${diagnostics.streamStats.writtenFrames} / ${diagnostics.streamStats.playedFrames}",
            )
            ExternalDetail("Buffered frames", diagnostics.streamStats.bufferedFrames.toString())
            ExternalDetail("Underruns", diagnostics.streamStats.underrunCount.toString())
            ExternalDetail("Packet errors", diagnostics.streamStats.packetErrorCount.toString())
            ExternalDetail("Feedback errors", diagnostics.streamStats.feedbackErrorCount.toString())
            if (diagnostics.streamStats.measuredRateMilliHz > 0) {
                ExternalDetail(
                    "Measured DAC rate",
                    "${diagnostics.streamStats.measuredRateMilliHz / 1_000.0} Hz · ${diagnostics.streamStats.driftPpm} ppm",
                )
            }
            ExternalDetail("Short transfers", diagnostics.streamStats.shortTransferCount.toString())
            ExternalDetail("Last native error", diagnostics.streamStats.lastNativeError.toString())
            diagnostics.fallbackReason?.let { ExternalDetail("Android fallback", it) }
        }
    }
}

@Composable
private fun ExternalVolumeCard(
    selected: UsbVolumeMode,
    bitPerfectEnabled: Boolean,
    fixedOutputWarningAccepted: Boolean,
    onSelect: (UsbVolumeMode) -> Unit,
) {
    var confirmFixed by rememberSaveable { mutableStateOf(false) }
    ExternalAudioExpandableCard("Volume", selected.label()) {
        ExternalChoiceChips(
            values = listOf(UsbVolumeMode.AUTO, UsbVolumeMode.SOFTWARE, UsbVolumeMode.FIXED),
            selected = selected,
            label = UsbVolumeMode::label,
            onSelect = { mode ->
                if (mode == UsbVolumeMode.FIXED) confirmFixed = true else onSelect(mode)
            },
        )
        Text(
            "DAC hardware volume stays hidden until feature-unit control is validated for the selected device.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        AnimatedVisibility(
            bitPerfectEnabled && selected == UsbVolumeMode.AUTO && !fixedOutputWarningAccepted,
        ) {
            Text(
                "Bit-perfect Automatic output needs full-level confirmation. Select Fixed output and confirm once before playback.",
                color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodySmall,
            )
        }
        AnimatedVisibility(confirmFixed) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    "Fixed output can be full scale. Lower amplifier or powered-speaker volume first.",
                    color = MaterialTheme.colorScheme.error,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = {
                            onSelect(UsbVolumeMode.FIXED)
                            confirmFixed = false
                        },
                    ) { Text("Confirm fixed output") }
                    TextButton(onClick = { confirmFixed = false }) { Text("Cancel") }
                }
            }
        }
    }
}

@Composable
private fun ExternalAudioExpandableCard(
    title: String,
    summary: String,
    content: @Composable ColumnScope.() -> Unit,
) {
    var expanded by rememberSaveable(title) { mutableStateOf(false) }
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
        shape = RoundedCornerShape(24.dp),
        modifier = Modifier.fillMaxWidth().animateContentSize(tween(160)),
    ) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(title, style = MaterialTheme.typography.titleLarge)
                    Text(
                        summary,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                IconButton(onClick = { expanded = !expanded }) {
                    Icon(
                        if (expanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                        contentDescription = if (expanded) "Collapse ${title}" else "Expand ${title}",
                    )
                }
            }
            AnimatedVisibility(expanded) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp), content = content)
            }
        }
    }
}

@Composable
private fun <T> ExternalChoiceChips(
    values: List<T>,
    selected: T?,
    label: (T) -> String,
    onSelect: (T) -> Unit,
) {
    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        items(values) { value ->
            FilterChip(
                shape = RoundedCornerShape(32.dp),
                selected = value == selected,
                onClick = { onSelect(value) },
                label = { Text(label(value)) },
            )
        }
    }
}

@Composable
private fun ExternalSwitchSetting(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleSmall)
            Text(
                subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@Composable
private fun ExternalDetail(label: String, value: String) {
    Column {
        Text(label, style = MaterialTheme.typography.labelMedium)
        Text(value, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

private fun ExternalAudioFailurePolicy.label(): String = when (this) {
    ExternalAudioFailurePolicy.FALLBACK_TO_ANDROID -> "Use Android audio"
    ExternalAudioFailurePolicy.STOP_PLAYBACK -> "Stop playback"
}

private fun UnsupportedUsbFormatPolicy.label(): String = when (this) {
    UnsupportedUsbFormatPolicy.FALLBACK_TO_ANDROID -> "Use Android audio"
    UnsupportedUsbFormatPolicy.CONVERT_TO_PCM -> "Convert to PCM"
    UnsupportedUsbFormatPolicy.STOP_PLAYBACK -> "Stop playback"
}

private fun UsbSampleRateMode.label(): String = when (this) {
    UsbSampleRateMode.FOLLOW_SOURCE -> "Follow source"
    UsbSampleRateMode.PREFERRED_RATE -> "Preferred rate"
}

private fun UsbBufferProfile.label(): String = when (this) {
    UsbBufferProfile.SAFE -> "Safe"
    UsbBufferProfile.BALANCED -> "Balanced"
    UsbBufferProfile.LOW_LATENCY -> "Low latency"
}

private fun UsbVolumeMode.label(): String = when (this) {
    UsbVolumeMode.AUTO -> "Automatic"
    UsbVolumeMode.HARDWARE -> "DAC hardware"
    UsbVolumeMode.SOFTWARE -> "Software"
    UsbVolumeMode.FIXED -> "Fixed output"
}

private fun connectionSummary(settings: ExternalAudioSettings): String = buildList {
    if (settings.pauseOnDisconnect) add("pause on detach")
    if (settings.resumeAfterReconnect) add("resume")
    if (settings.keepConnectionWhilePaused) add("keep while paused")
}.joinToString().ifBlank { "Manual" }

private val PREFERRED_RATES = listOf(44_100, 48_000, 88_200, 96_000, 176_400, 192_000)
