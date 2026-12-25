package com.tanos.inami.feature.player

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bedtime
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.designsystem.component.ModalBottomSheet
import com.tanos.inami.designsystem.component.rememberModalBottomSheetState
import com.tanos.inami.designsystem.theme.cardShapes
import com.tanos.inami.playback.SleepTimerState
import kotlin.time.Duration.Companion.minutes

private val sleepTimerPresetMinutes = listOf(5, 15, 30, 45, 60, 90)

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun SleepTimerSheet(
    state: SleepTimerState,
    onStartDuration: (durationMs: Long) -> Unit,
    onStartEndOfTrack: () -> Unit,
    onExtend: (extraMs: Long) -> Unit,
    onCancel: () -> Unit,
    onDismiss: () -> Unit,
    suggestedMinutes: Int? = null,
    onPause: () -> Unit = {},
    onResume: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(),
        modifier = modifier,
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 24.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Filled.Bedtime, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(24.dp))
                Text("Sleep timer", style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(start = 12.dp))
            }
            Text(
                text = when (state) {
                    SleepTimerState.Inactive -> "Pause playback after a set time, or at the end of the current track."
                    SleepTimerState.EndOfTrack -> "Pauses at the end of the current track"
                    is SleepTimerState.Running -> "Pauses in ${formatRemaining(state.remainingMs)}"
                    is SleepTimerState.Paused -> "Paused with ${formatRemaining(state.remainingMs)} remaining"
                },
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            val haptics = LocalHapticController.current
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                sleepTimerPresetMinutes.forEach { minutes ->
                    AssistChip(
                        shape = cardShapes.extraLargeIncreased,
                        onClick = { haptics.successPulse(); onStartDuration(minutes.minutes.inWholeMilliseconds) },
                        label = { Text("$minutes min") },
                        colors = if (minutes == suggestedMinutes) {
                            AssistChipDefaults.assistChipColors(
                                containerColor = MaterialTheme.colorScheme.secondaryContainer,
                                labelColor = MaterialTheme.colorScheme.onSecondaryContainer,
                            )
                        } else {
                            AssistChipDefaults.assistChipColors()
                        },
                    )
                }
            }
            FilterChip(
                shape = cardShapes.extraLargeIncreased,
                selected = state is SleepTimerState.EndOfTrack,
                onClick = { haptics.successPulse(); onStartEndOfTrack() },
                label = { Text("End of current track") },
                modifier = Modifier.wrapContentWidth(),
            )
            if (state is SleepTimerState.Running || state is SleepTimerState.Paused) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilledTonalButton(
                        onClick = { haptics.quickClick(); onExtend(5.minutes.inWholeMilliseconds) },
                        modifier = Modifier.weight(1f),
                        shapes = ButtonDefaults.shapes(),
                    ) { Text("+5 min") }
                    FilledTonalButton(
                        onClick = { haptics.quickClick(); onExtend(15.minutes.inWholeMilliseconds) },
                        modifier = Modifier.weight(1f),
                        shapes = ButtonDefaults.shapes(),
                    ) { Text("+15 min") }
                }
                FilledTonalButton(
                    onClick = if (state is SleepTimerState.Paused) onResume else onPause,
                    modifier = Modifier.fillMaxWidth(),
                    shapes = ButtonDefaults.shapes(),
                ) {
                    Icon(if (state is SleepTimerState.Paused) Icons.Filled.PlayArrow else Icons.Filled.Pause, null, Modifier.size(18.dp))
                    Text(if (state is SleepTimerState.Paused) "Resume timer" else "Pause timer", Modifier.padding(start = 8.dp))
                }
            }
            if (state !is SleepTimerState.Inactive) {
                OutlinedButton(
                    onClick = { haptics.quickClick(); onCancel() },
                    modifier = Modifier.fillMaxWidth(),
                    shapes = ButtonDefaults.shapes(),
                ) {
                    Icon(Icons.Filled.Close, null, Modifier.size(18.dp))
                    Text("Cancel timer", modifier = Modifier.padding(start = 8.dp))
                }
            }
        }
    }
}

private fun formatRemaining(remainingMs: Long): String {
    val totalSeconds = (remainingMs.coerceAtLeast(0L) + 999L) / 1_000L
    val hours = totalSeconds / 3_600L
    val minutes = totalSeconds % 3_600L / 60L
    val seconds = totalSeconds % 60L
    return when {
        hours > 0L -> "${hours}h ${minutes}m"
        minutes > 0L -> "${minutes}m ${seconds}s"
        else -> "${seconds}s"
    }
}
