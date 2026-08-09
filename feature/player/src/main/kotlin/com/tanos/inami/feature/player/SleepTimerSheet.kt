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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AssistChip
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SheetState
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.tanos.inami.designsystem.InamiTheme
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.playback.SleepTimerState
import kotlin.time.Duration.Companion.minutes

private val PRESET_MINUTES = listOf(5, 15, 30, 45, 60, 90)

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun SleepTimerSheet(
    state: SleepTimerState,
    onStartDuration: (durationMs: Long) -> Unit,
    onStartEndOfTrack: () -> Unit,
    onExtend: (extraMs: Long) -> Unit,
    onCancel: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    sheetState: SheetState = rememberModalBottomSheetState(),
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        modifier = modifier,
    ) {
        SleepTimerSheetContent(
            state = state,
            onStartDuration = onStartDuration,
            onStartEndOfTrack = onStartEndOfTrack,
            onExtend = onExtend,
            onCancel = onCancel,
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SleepTimerSheetContent(
    state: SleepTimerState,
    onStartDuration: (Long) -> Unit,
    onStartEndOfTrack: () -> Unit,
    onExtend: (Long) -> Unit,
    onCancel: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(horizontal = 24.dp, vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                imageVector = Icons.Filled.Bedtime,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(24.dp),
            )
            Text(
                text = "Sleep timer",
                style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.padding(start = 12.dp),
            )
        }

        val remaining = state.remainingLabel()
        if (remaining != null) {
            Text(
                text = when (state) {
                    is SleepTimerState.EndOfTrack -> "Pauses at the end of the current track"
                    else -> "Pauses in $remaining"
                },
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else {
            Text(
                text = "Pause playback after a set time, or at the end of the current track.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        val haptics = LocalHapticController.current
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            for (minutes in PRESET_MINUTES) {
                AssistChip(
                    shape = RoundedCornerShape(32.dp),
                    onClick = { haptics.successPulse(); onStartDuration(minutes.minutes.inWholeMilliseconds) },
                    label = { Text("$minutes min") },
                )
            }
        }

        FilterChip(
            shape = RoundedCornerShape(32.dp),
            selected = state is SleepTimerState.EndOfTrack,
            onClick = { haptics.successPulse(); onStartEndOfTrack() },
            label = { Text("End of current track") },
            modifier = Modifier.wrapContentWidth(),
        )

        if (state is SleepTimerState.Running) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                FilledTonalButton(
                    onClick = { haptics.quickClick(); onExtend(5.minutes.inWholeMilliseconds) },
                    modifier = Modifier.weight(1f),
                ) {
                    Text("+5 min")
                }
                FilledTonalButton(
                    onClick = { haptics.quickClick(); onExtend(15.minutes.inWholeMilliseconds) },
                    modifier = Modifier.weight(1f),
                ) {
                    Text("+15 min")
                }
            }
        }

        if (state !is SleepTimerState.Inactive) {
            OutlinedButton(
                onClick = { haptics.quickClick(); onCancel() },
                modifier = Modifier.fillMaxWidth(),
            ) {
                Icon(
                    imageVector = Icons.Filled.Close,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                )
                Text(
                    text = "Cancel timer",
                    modifier = Modifier.padding(start = 8.dp),
                )
            }
        }
    }
}

@Preview(showBackground = true)
@Composable
private fun SleepTimerSheetPreview() {
    InamiTheme {
        SleepTimerSheetContent(
            state = SleepTimerState.Inactive,
            onStartDuration = {},
            onStartEndOfTrack = {},
            onExtend = {},
            onCancel = {}
        )
    }
}

@Preview(showBackground = true)
@Composable
private fun SleepTimerSheetRunningPreview() {
    InamiTheme {
        SleepTimerSheetContent(
            state = SleepTimerState.Running(0L, 60_000L * 15),
            onStartDuration = {},
            onStartEndOfTrack = {},
            onExtend = {},
            onCancel = {}
        )
    }
}
