package com.tanos.inami.feature.player

import android.text.format.DateFormat
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedIconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.unit.dp
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.designsystem.component.InamiConnectedChoiceGroup
import com.tanos.inami.designsystem.component.InamiRowIcon
import com.tanos.inami.designsystem.component.InamiRowText
import com.tanos.inami.designsystem.component.InamiSheet
import com.tanos.inami.designsystem.component.InamiSwitch
import com.tanos.inami.designsystem.component.InamiTooltip
import com.tanos.inami.designsystem.component.SegmentedListHeader
import com.tanos.inami.designsystem.component.SegmentedListItem
import com.tanos.inami.designsystem.theme.cardShapes
import com.tanos.inami.playback.SleepTimerState
import java.util.Date
import kotlin.time.Duration.Companion.minutes

private val sleepTimerPresetMinutes = listOf(5, 15, 30, 45, 60, 90)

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
    val counting = state is SleepTimerState.Running || state is SleepTimerState.Paused
    InamiSheet(
        title = "Sleep timer",
        subtitle = if (counting) null else "Stops the music for you",
        onDismiss = onDismiss,
        modifier = modifier,
    ) {
        if (counting) {
            Countdown(state, onPause, onResume, onCancel)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ExtendButton(5, onExtend, Modifier.weight(1f))
                ExtendButton(15, onExtend, Modifier.weight(1f))
            }
        }
        Column {
            SegmentedListHeader(if (counting) "Start again with" else "Stop after")
            InamiConnectedChoiceGroup<Int?>(
                options = sleepTimerPresetMinutes,
                selected = null,
                onSelect = { minutes -> minutes?.let { onStartDuration(it.minutes.inWholeMilliseconds) } },
                label = { "$it min" },
                containerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                maxPerLine = 3,
            )
            if (suggestedMinutes != null && suggestedMinutes in sleepTimerPresetMinutes) {
                Text(
                    "You often pick $suggestedMinutes minutes",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(start = 4.dp, top = 8.dp),
                )
            }
        }
        EndOfSongRow(on = state is SleepTimerState.EndOfTrack, onStart = onStartEndOfTrack, onStop = onCancel)
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun Countdown(state: SleepTimerState, onPause: () -> Unit, onResume: () -> Unit, onCancel: () -> Unit) {
    val paused = state is SleepTimerState.Paused
    val remainingMs = when (state) {
        is SleepTimerState.Running -> state.remainingMs
        is SleepTimerState.Paused -> state.remainingMs
        else -> return
    }
    Surface(
        shape = cardShapes.extraLarge,
        color = MaterialTheme.colorScheme.primaryContainer,
        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.padding(20.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(formatClock(remainingMs), style = MaterialTheme.typography.displayMediumEmphasized, maxLines = 1, softWrap = false)
                Text(
                    if (state is SleepTimerState.Running) "Music stops at ${stopTime(state)}" else "Timer is paused",
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
            TimerButton(
                icon = if (paused) Icons.Rounded.PlayArrow else Icons.Rounded.Pause,
                label = if (paused) "Resume timer" else "Pause timer",
                filled = true,
                onClick = if (paused) onResume else onPause,
            )
            TimerButton(Icons.Rounded.Close, "Cancel timer", filled = false, onClick = onCancel)
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun TimerButton(icon: ImageVector, label: String, filled: Boolean, onClick: () -> Unit) {
    val haptics = LocalHapticController.current
    val click = {
        haptics.quickClick()
        onClick()
    }
    InamiTooltip(label) {
        if (filled) {
            FilledIconButton(click, modifier = Modifier.size(56.dp), shapes = IconButtonDefaults.shapes()) {
                Icon(icon, contentDescription = label)
            }
        } else {
            OutlinedIconButton(
                onClick = click,
                modifier = Modifier.size(56.dp),
                shapes = IconButtonDefaults.shapes(),
                colors = IconButtonDefaults.outlinedIconButtonColors(contentColor = LocalContentColor.current),
            ) { Icon(icon, contentDescription = label) }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun ExtendButton(minutes: Int, onExtend: (Long) -> Unit, modifier: Modifier) {
    val haptics = LocalHapticController.current
    FilledTonalButton(
        onClick = {
            haptics.quickClick()
            onExtend(minutes.minutes.inWholeMilliseconds)
        },
        modifier = modifier,
        shapes = ButtonDefaults.shapes(),
    ) { Text("+$minutes min") }
}

@Composable
private fun EndOfSongRow(on: Boolean, onStart: () -> Unit, onStop: () -> Unit) {
    val haptics = LocalHapticController.current
    SegmentedListItem(
        index = 0,
        count = 1,
        onClick = {
            haptics.toggleSwitch()
            if (on) onStop() else onStart()
        },
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = Modifier.semantics {
            role = Role.Switch
            toggleableState = ToggleableState(on)
        },
    ) {
        InamiRowIcon(Icons.Rounded.MusicNote)
        InamiRowText("Stop when this song ends", detail = null)
        InamiSwitch(checked = on, onCheckedChange = null)
    }
}

/** The clock time stays put while the timer runs; only a longer or restarted timer moves it. */
@Composable
private fun stopTime(state: SleepTimerState.Running): String {
    val context = LocalContext.current
    return remember(context, state.endUptimeMs) {
        DateFormat.getTimeFormat(context).format(Date(System.currentTimeMillis() + state.remainingMs))
    }
}

internal fun formatClock(remainingMs: Long): String {
    val totalSeconds = (remainingMs.coerceAtLeast(0L) + 999L) / 1_000L
    val hours = totalSeconds / 3_600L
    val minutes = totalSeconds % 3_600L / 60L
    val seconds = (totalSeconds % 60L).toString().padStart(2, '0')
    return if (hours > 0L) "$hours:${minutes.toString().padStart(2, '0')}:$seconds" else "$minutes:$seconds"
}
