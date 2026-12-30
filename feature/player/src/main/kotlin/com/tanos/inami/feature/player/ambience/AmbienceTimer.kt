package com.tanos.inami.feature.player.ambience

import android.text.format.DateFormat
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedIconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.designsystem.component.InamiConnectedChoiceGroup
import com.tanos.inami.designsystem.component.InamiTooltip
import com.tanos.inami.designsystem.component.RevealColumn
import com.tanos.inami.designsystem.component.rememberLastShown
import com.tanos.inami.designsystem.component.tabularFigures
import com.tanos.inami.designsystem.theme.cardShape
import com.tanos.inami.feature.player.formatClock
import java.util.Date
import kotlinx.coroutines.delay

private val TimerMinutes: List<Int?> = listOf(15, 30, 45, 60, 90)

/** Stops the ambience by itself: the time left while a timer runs, and the lengths to pick from. */
@Composable
internal fun AmbienceTimer(
    soundLabel: String?,
    endsAtMs: Long?,
    on: Boolean,
    onStart: (Int) -> Unit,
    onCancel: () -> Unit,
) {
    var picked by rememberSaveable { mutableStateOf<Int?>(null) }
    RevealColumn(spacing = 12.dp) {
        Text("Stop after", style = MaterialTheme.typography.titleSmallEmphasized)
        val shownEnd = rememberLastShown(endsAtMs)
        AnimatedVisibility(visible = endsAtMs != null) {
            if (shownEnd != null) {
                AmbienceCountdown(soundLabel ?: "Ambience", shownEnd) {
                    picked = null
                    onCancel()
                }
            }
        }
        InamiConnectedChoiceGroup(
            options = TimerMinutes,
            selected = picked.takeIf { endsAtMs != null },
            onSelect = { minutes ->
                if (minutes != null) {
                    picked = minutes
                    onStart(minutes)
                }
            },
            label = { minutes -> if (minutes == null) "" else timerLabel(minutes) },
            disabledReason = { if (on) null else "Turn Ambience on first" },
            containerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
            maxPerLine = TimerMinutes.size,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

internal fun timerLabel(minutes: Int): String = when {
    minutes < 60 -> "$minutes m"
    minutes % 60 == 30 -> "${minutes / 60}½ h"
    else -> "${minutes / 60} h"
}

@Composable
private fun AmbienceCountdown(sound: String, endsAtMs: Long, onCancel: () -> Unit) {
    val haptic = LocalHapticController.current
    val context = LocalContext.current
    val remainingMs by produceState(endsAtMs - System.currentTimeMillis(), endsAtMs) {
        while (true) {
            value = (endsAtMs - System.currentTimeMillis()).coerceAtLeast(0L)
            if (value == 0L) break
            delay((value % 1_000L).coerceAtLeast(50L))
        }
    }
    val stopsAt = remember(context, endsAtMs) { DateFormat.getTimeFormat(context).format(Date(endsAtMs)) }
    Surface(
        shape = cardShape(32.dp),
        color = MaterialTheme.colorScheme.primaryContainer,
        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(Modifier.padding(20.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(
                    formatClock(remainingMs),
                    style = MaterialTheme.typography.displayMediumEmphasized.tabularFigures(),
                    maxLines = 1,
                    softWrap = false,
                )
                Text("$sound stops at $stopsAt", style = MaterialTheme.typography.bodyMedium)
            }
            InamiTooltip("Cancel timer") {
                OutlinedIconButton(
                    onClick = {
                        haptic.quickClick()
                        onCancel()
                    },
                    modifier = Modifier.size(56.dp),
                    shapes = IconButtonDefaults.shapes(),
                    colors = IconButtonDefaults.outlinedIconButtonColors(contentColor = LocalContentColor.current),
                ) { Icon(Icons.Rounded.Close, contentDescription = "Cancel timer") }
            }
        }
    }
}
