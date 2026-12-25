package com.tanos.inami.feature.shell.settings.lyrics

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.designsystem.component.InamiTooltip
import com.tanos.inami.designsystem.component.Slider
import com.tanos.inami.feature.shell.R
import com.tanos.inami.feature.shell.settings.SettingsTitleRow
import com.tanos.inami.model.LYRICS_TIMING_OFFSET_LIMIT_MS
import com.tanos.inami.model.LYRICS_TIMING_OFFSET_STEP_MS
import com.tanos.inami.model.normalizeLyricsTimingOffsetMs
import java.util.Locale
import kotlin.math.abs

@Composable
internal fun LyricsTimingOffsetRow(offsetMs: Int, onOffsetChange: (Int) -> Unit) {
    val haptic = LocalHapticController.current
    var draft by remember(offsetMs) { mutableIntStateOf(offsetMs) }
    fun commit(value: Int) {
        val normalized = normalizeLyricsTimingOffsetMs(value)
        draft = normalized
        if (normalized != offsetMs) onOffsetChange(normalized)
    }
    Column(Modifier.fillMaxWidth()) {
        SettingsTitleRow(
            title = stringResource(R.string.settings_timing_offset),
            subtitle = stringResource(R.string.settings_shift_lyrics_earlier_or_later),
        )
        Row(
            modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = timingOffsetLabel(draft),
                style = MaterialTheme.typography.labelLarge,
                color = if (draft == 0) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.primary,
                modifier = Modifier.weight(1f),
            )
            AnimatedVisibility(
                visible = draft != 0,
                enter = fadeIn(InamiMotion.current.effects()) + expandVertically(InamiMotion.current.spatial()),
                exit = fadeOut(InamiMotion.current.effects()) + shrinkVertically(InamiMotion.current.spatial()),
            ) {
                TextButton(
                    onClick = {
                        haptic.quickClick()
                        commit(0)
                    },
                    shapes = ButtonDefaults.shapes(),
                ) { Text(stringResource(R.string.settings_reset)) }
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            InamiTooltip(stringResource(R.string.settings_show_lyrics_later)) {
                FilledTonalIconButton(
                    onClick = {
                        haptic.microDialPrecision()
                        commit(draft - LYRICS_TIMING_OFFSET_STEP_MS)
                    },
                    enabled = draft > -LYRICS_TIMING_OFFSET_LIMIT_MS,
                    shapes = IconButtonDefaults.shapes(),
                ) { Icon(Icons.Filled.Remove, contentDescription = stringResource(R.string.settings_show_lyrics_later)) }
            }
            Slider(
                value = draft.toFloat(),
                onValueChange = { raw ->
                    val snapped = normalizeLyricsTimingOffsetMs(raw.toInt())
                    if (snapped != draft) {
                        haptic.infiniteScrollTick()
                        draft = snapped
                    }
                },
                onValueChangeFinished = { commit(draft) },
                valueRange = -LYRICS_TIMING_OFFSET_LIMIT_MS.toFloat()..LYRICS_TIMING_OFFSET_LIMIT_MS.toFloat(),
                modifier = Modifier
                    .weight(1f)
                    .semantics {
                        contentDescription = "Timing offset"
                        stateDescription = timingOffsetLabel(draft)
                    },
            )
            InamiTooltip(stringResource(R.string.settings_show_lyrics_earlier)) {
                FilledTonalIconButton(
                    onClick = {
                        haptic.microDialPrecision()
                        commit(draft + LYRICS_TIMING_OFFSET_STEP_MS)
                    },
                    enabled = draft < LYRICS_TIMING_OFFSET_LIMIT_MS,
                    shapes = IconButtonDefaults.shapes(),
                ) { Icon(Icons.Filled.Add, contentDescription = stringResource(R.string.settings_show_lyrics_earlier)) }
            }
        }
    }
}

private fun timingOffsetLabel(offsetMs: Int): String {
    if (offsetMs == 0) return "In sync with the song"
    val seconds = String.format(Locale.ROOT, "%.2f", abs(offsetMs) / 1000f)
    return if (offsetMs > 0) "$seconds s earlier" else "$seconds s later"
}
