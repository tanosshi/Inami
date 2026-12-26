package com.tanos.inami.feature.shell.settings

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tanos.inami.data.SoundPlaylistsStatus
import com.tanos.inami.data.audio.AudioIndexStatus
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.designsystem.component.InamiSwitch
import com.tanos.inami.designsystem.component.RevealColumn
import com.tanos.inami.designsystem.component.SegmentedListItem
import com.tanos.inami.feature.shell.R
import com.tanos.inami.feature.shell.settings.songinfo.grouped
import com.tanos.inami.model.SOUND_PLAYLIST_LIMIT_RANGE

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun SoundPlaylistsSettings(
    viewModel: ListeningHabitsSettingsViewModel = hiltViewModel(),
    analysisViewModel: AudioIndexViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val status by viewModel.soundPlaylists.collectAsStateWithLifecycle()
    val analysis by analysisViewModel.status.collectAsStateWithLifecycle()
    val haptic = LocalHapticController.current
    val motion = InamiMotion.current
    val enabled = state.habits.soundPlaylists
    val iconContainer by animateColorAsState(
        if (enabled) MaterialTheme.colorScheme.tertiaryContainer else MaterialTheme.colorScheme.surfaceContainerHighest,
        motion.effects(),
        label = "soundPlaylistIconContainer",
    )
    val iconColor by animateColorAsState(
        if (enabled) MaterialTheme.colorScheme.onTertiaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
        motion.effects(),
        label = "soundPlaylistIconColor",
    )
    val toggle = { checked: Boolean ->
        haptic.toggleSwitch()
        viewModel.setSoundPlaylistsEnabled(checked)
    }
    SegmentedListItem(
        index = 0,
        count = 1,
        modifier = Modifier.settingsRole(SettingsItemRole.PLAIN),
        enabled = state.loaded,
        onClick = { toggle(!enabled) },
        onClickLabel = if (enabled) stringResource(R.string.settings_turn_off) else stringResource(R.string.shell_turn_on),
    ) {
        RevealColumn(Modifier.weight(1f), spacing = 10.dp) {
            Row(
                modifier = Modifier.fillMaxWidth().then(searchTargetModifier(SoundPlaylistsTitle)),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .background(iconContainer, MaterialShapes.SoftBurst.toShape()),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(Icons.Rounded.GraphicEq, contentDescription = null, tint = iconColor)
                }
                Column(
                    Modifier.weight(1f).animateContentSize(motion.spatial()),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Text(SoundPlaylistsTitle, style = MaterialTheme.typography.titleMedium)
                    SoundPlaylistsLine(enabled = enabled, status = status)
                    AnalysisLine(analysis.takeIf { enabled }, onStart = analysisViewModel::start)
                }
                InamiSwitch(checked = enabled, onCheckedChange = null, enabled = state.loaded)
            }
            AnimatedVisibility(
                visible = enabled,
                enter = fadeIn(motion.effects()) + expandVertically(motion.spatial(), expandFrom = Alignment.Top),
                exit = fadeOut(motion.fastEffects()) + shrinkVertically(motion.spatial(), shrinkTowards = Alignment.Top),
            ) {
                Box(Modifier.pointerInput(Unit) { detectTapGestures { } }) {
                    MixStepSlider(
                        title = stringResource(R.string.settings_playlists),
                        value = state.habits.maxSoundPlaylists,
                        range = SOUND_PLAYLIST_LIMIT_RANGE,
                        valueLabel = { if (it == 1) "Up to 1" else "Up to $it" },
                        onCommit = viewModel::setSoundPlaylistLimit,
                        below = {
                            SupportingLine(stringResource(R.string.settings_the_most_distinct_lists_come_first))
                        },
                    )
                }
            }
            AnimatedVisibility(
                visible = enabled && status.refreshing,
                enter = fadeIn(motion.effects()) + expandVertically(motion.spatial(), expandFrom = Alignment.Top),
                exit = fadeOut(motion.fastEffects()) + shrinkVertically(motion.spatial(), shrinkTowards = Alignment.Top),
            ) {
                LinearWavyProgressIndicator(modifier = Modifier.fillMaxWidth())
            }
        }
    }
}

@Composable
private fun SoundPlaylistsLine(enabled: Boolean, status: SoundPlaylistsStatus) {
    when {
        !enabled -> SupportingLine(stringResource(R.string.settings_calm_full_energy_upbeat_and_more_cut))
        status.refreshing -> SupportingLine(stringResource(R.string.settings_building))
        status.playlists.isNotEmpty() -> {
            val named = status.playlists.take(SOUND_PLAYLISTS_NAMED).joinToString(" · ") { "${it.name} ${it.songCount}" }
            val more = status.playlists.size - SOUND_PLAYLISTS_NAMED
            SupportingLine(if (more > 0) stringResource(R.string.settings_playlists_and_more, named, more) else named)
        }
        status.analysedSongs < SOUND_PLAYLIST_MIN_ANALYSED -> SupportingLine(
            stringResource(R.string.settings_needs_at_least_measured_songs, SOUND_PLAYLIST_MIN_ANALYSED),
            color = MaterialTheme.colorScheme.tertiary,
        )
        else -> SupportingLine(
            stringResource(R.string.settings_no_group_of_songs_stands_out_enough),
            color = MaterialTheme.colorScheme.tertiary,
        )
    }
}

/** The playlists are cut from measured songs, so how far measuring is explains why one is short or missing. */
@Composable
private fun AnalysisLine(analysis: AudioIndexStatus?, onStart: () -> Unit) {
    if (analysis == null || analysis.remaining == 0) return
    val haptic = LocalHapticController.current
    SupportingLine(
        stringResource(R.string.settings_of, if (analysis.isWorking) "Measuring your songs" else "Measured so far", analysis.done.grouped(), analysis.total.grouped()),
    )
    if (!analysis.isWorking) {
        TextButton(
            onClick = {
                haptic.quickClick()
                onStart()
            },
            shapes = ButtonDefaults.shapes(),
            contentPadding = PaddingValues(horizontal = 0.dp),
        ) { Text(stringResource(R.string.settings_measure_the_rest)) }
    }
}

private const val SOUND_PLAYLIST_MIN_ANALYSED = 30
private const val SOUND_PLAYLISTS_NAMED = 5
private const val SoundPlaylistsTitle = "Sound playlists"
