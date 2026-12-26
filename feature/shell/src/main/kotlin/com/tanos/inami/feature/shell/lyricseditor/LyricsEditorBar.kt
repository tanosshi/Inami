package com.tanos.inami.feature.shell.lyricseditor

import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Replay5
import androidx.compose.material3.FloatingToolbarDefaults
import androidx.compose.material3.HorizontalFloatingToolbar
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.designsystem.component.InamiTooltip
import com.tanos.inami.designsystem.component.MorphingPlayPauseIcon
import com.tanos.inami.model.PlaybackPositionState
import java.util.Locale

/** The song's transport and the save button, the same in every mode. */
@Composable
internal fun LyricsEditorBar(
    state: LyricsEditorState,
    player: EditorPlayback,
    position: State<PlaybackPositionState>,
    actions: LyricsEditorActions,
    bottomInset: Dp,
    modifier: Modifier = Modifier,
) {
    val haptic = LocalHapticController.current
    val colors = FloatingToolbarDefaults.vibrantFloatingToolbarColors()
    val active = state.canSave || state.saving
    HorizontalFloatingToolbar(
        expanded = true,
        colors = colors,
        modifier = modifier
            .windowInsetsPadding(WindowInsets.ime.union(WindowInsets(bottom = bottomInset)))
            .padding(bottom = 16.dp),
        floatingActionButton = {
            FloatingToolbarDefaults.VibrantFloatingActionButton(
                onClick = {
                    if (state.canSave) {
                        haptic.sectionOpen()
                        actions.openSave()
                    }
                },
                containerColor = if (active) colors.fabContainerColor else MaterialTheme.colorScheme.surfaceContainerHighest,
                contentColor = if (active) colors.fabContentColor else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                modifier = Modifier.semantics { if (!state.canSave) disabled() },
            ) {
                if (state.saving) {
                    LoadingIndicator(Modifier.size(32.dp), color = LocalContentColor.current)
                } else {
                    Icon(Icons.Rounded.Check, contentDescription = "Save lyrics")
                }
            }
        },
    ) {
        InamiTooltip("Back 5 seconds") {
            IconButton(
                onClick = {
                    haptic.quickClick()
                    actions.rewind()
                },
                enabled = player.current,
                shapes = IconButtonDefaults.shapes(),
            ) { Icon(Icons.Rounded.Replay5, contentDescription = "Back 5 seconds") }
        }
        IconButton(
            onClick = {
                haptic.quickClick()
                actions.togglePlay()
            },
            shapes = IconButtonDefaults.shapes(),
        ) {
            if (player.buffering && player.playing) {
                LoadingIndicator(Modifier.size(32.dp), color = LocalContentColor.current)
            } else {
                MorphingPlayPauseIcon(isPlaying = player.playing, modifier = Modifier.size(30.dp))
            }
        }
        PlayedTime(position)
    }
}

/** On its own, so the running clock redraws nothing but itself. */
@Composable
private fun PlayedTime(position: State<PlaybackPositionState>) {
    val seconds by remember(position) { derivedStateOf { position.value.positionMs / 1_000L } }
    Text(
        text = String.format(Locale.ROOT, "%d:%02d", seconds / 60, seconds % 60),
        style = MaterialTheme.typography.labelLargeEmphasized.copy(fontFeatureSettings = "tnum"),
        textAlign = TextAlign.Center,
        modifier = Modifier
            .widthIn(min = 48.dp)
            .padding(horizontal = 8.dp)
            .clearAndSetSemantics { contentDescription = "Song position" },
    )
}

/** Minutes, seconds and hundredths, as precise as lyrics files are. */
internal fun lyricsTimeLabel(ms: Long): String =
    String.format(Locale.ROOT, "%d:%02d.%02d", ms / 60_000L, ms % 60_000L / 1_000L, ms % 1_000L / 10L)
