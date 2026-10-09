package com.tanos.inami.feature.shell.settings

import android.text.format.DateUtils
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tanos.inami.data.AutoPlaylistStatus
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.designsystem.component.InamiConnectedChoiceGroup
import com.tanos.inami.model.AutoPlaylistKind
import com.tanos.inami.model.ONLINE_MIX_INTERVALS

@Composable
internal fun SkipAwareRankingRow(viewModel: ListeningHabitsSettingsViewModel = hiltViewModel()) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    SwitchRow(
        title = "Skip-aware ranking",
        subtitle = "Songs you skip in the first 30 seconds rank lower in Most played, Usually played now, " +
            "Smart Shuffle and auto playlists. Adds a Skip rate sort.",
        checked = state.habits.skipAwareRanking,
        enabled = state.loaded,
        onCheckedChange = viewModel::setSkipAwareRanking,
    )
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun AutoPlaylistsSettings(viewModel: ListeningHabitsSettingsViewModel = hiltViewModel()) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val haptic = LocalHapticController.current
    val motion = InamiMotion.current
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("Auto playlists", style = MaterialTheme.typography.titleSmall)
        Text(
            "Made from your plays and Last.fm history, updated daily. Edits to these playlists are replaced on refresh.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        AutoPlaylistKind.entries.forEach { kind ->
            val enabled = kind in state.habits.autoPlaylists
            val status = state.autoPlaylists[kind] ?: AutoPlaylistStatus()
            Column {
                SwitchRow(
                    title = kind.title,
                    subtitle = kind.description,
                    checked = enabled,
                    enabled = state.loaded,
                    onCheckedChange = { viewModel.setAutoPlaylistEnabled(kind, it) },
                )
                AnimatedVisibility(
                    visible = enabled,
                    enter = fadeIn(motion.effects()) + expandVertically(motion.spatial(), expandFrom = Alignment.Top),
                    exit = fadeOut(motion.fastEffects()) + shrinkVertically(motion.spatial(), shrinkTowards = Alignment.Top),
                ) {
                    AutoPlaylistStatusLine(kind, status)
                }
            }
        }
        AnimatedVisibility(
            visible = state.habits.autoPlaylists.isNotEmpty(),
            enter = fadeIn(motion.effects()) + expandVertically(motion.spatial(), expandFrom = Alignment.Top),
            exit = fadeOut(motion.fastEffects()) + shrinkVertically(motion.spatial(), shrinkTowards = Alignment.Top),
        ) {
            OutlinedButton(
                onClick = {
                    haptic.quickClick()
                    viewModel.refreshAutoPlaylists()
                },
                enabled = !state.anyAutoPlaylistRefreshing,
                shapes = ButtonDefaults.shapes(),
            ) {
                Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                Text("Refresh now", modifier = Modifier.padding(start = 8.dp))
            }
        }
    }
}

private val AutoPlaylistKind.emptyMessage: String
    get() = when (this) {
        AutoPlaylistKind.ON_REPEAT -> "Nothing on repeat right now. Songs appear once you play them far more than usual."
        AutoPlaylistKind.FORGOTTEN_FAVOURITES ->
            "No quiet favourites in your library yet. A song needs a few plays, then 3 months without one. " +
                "Downloaded Last.fm history counts while Last.fm's Listening habits option is on."
        AutoPlaylistKind.THIS_WEEK_PAST_YEARS -> "Nothing in your library was played this week in earlier years."
    }

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun AutoPlaylistStatusLine(kind: AutoPlaylistKind, status: AutoPlaylistStatus) {
    val updatedAtMs = status.updatedAtMs
    val text = when {
        status.refreshing -> "Updating…"
        status.failure != null -> "Couldn't update: ${status.failure}"
        updatedAtMs == null -> "Waiting for the first update"
        status.songCount == 0 -> kind.emptyMessage
        else -> "${status.songCount} songs · updated ${
            DateUtils.getRelativeTimeSpanString(
                updatedAtMs,
                System.currentTimeMillis(),
                DateUtils.MINUTE_IN_MILLIS,
            )
        }"
    }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 52.dp, end = 8.dp, bottom = 4.dp)
            .semantics { liveRegion = LiveRegionMode.Polite },
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        AnimatedContent(
            targetState = text,
            transitionSpec = { fadeIn() togetherWith fadeOut() using SizeTransform(clip = false) },
            label = "autoPlaylistStatus",
        ) { label ->
            Text(
                text = label,
                style = MaterialTheme.typography.bodySmall,
                color = if (status.failure != null && !status.refreshing) {
                    MaterialTheme.colorScheme.error
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
            )
        }
        AnimatedVisibility(visible = status.refreshing) {
            LinearWavyProgressIndicator(modifier = Modifier.fillMaxWidth())
        }
    }
}

@Composable
internal fun SmartShuffleOnlineMixSettings(viewModel: ListeningHabitsSettingsViewModel = hiltViewModel()) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val motion = InamiMotion.current
    val mix = state.habits.onlineMix
    AnimatedVisibility(
        visible = state.smartShuffleEnabled,
        enter = fadeIn(motion.effects()) + expandVertically(motion.spatial(), expandFrom = Alignment.Top),
        exit = fadeOut(motion.fastEffects()) + shrinkVertically(motion.spatial(), shrinkTowards = Alignment.Top),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            SwitchRow(
                title = "Mix in online songs",
                subtitle = "Every few songs, Smart Shuffle adds an online song similar to what's playing and " +
                    "downloads it in full before it starts.",
                checked = mix.enabled,
                enabled = state.loaded,
                onCheckedChange = viewModel::setOnlineMixEnabled,
            )
            AnimatedVisibility(
                visible = mix.enabled,
                enter = fadeIn(motion.effects()) + expandVertically(motion.spatial(), expandFrom = Alignment.Top),
                exit = fadeOut(motion.fastEffects()) + shrinkVertically(motion.spatial(), shrinkTowards = Alignment.Top),
            ) {
                OnlineMixOptions(state, viewModel)
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun OnlineMixOptions(state: ListeningHabitsUiState, viewModel: ListeningHabitsSettingsViewModel) {
    val haptic = LocalHapticController.current
    val mix = state.habits.onlineMix
    Column(
        modifier = Modifier.padding(start = 52.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        AnimatedVisibility(visible = state.offlineMode) {
            Surface(
                color = MaterialTheme.colorScheme.secondaryContainer,
                shape = RoundedCornerShape(16.dp),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Icon(Icons.Rounded.CloudOff, contentDescription = null, modifier = Modifier.size(18.dp))
                    Text(
                        "Paused while offline mode is on",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                    )
                }
            }
        }
        Text("Online songs to add", style = MaterialTheme.typography.labelLarge)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            MixChip(label = "Similar", selected = true, enabled = false, onClick = {})
            MixChip(
                label = "Underplayed",
                selected = mix.includeUnderplayed,
                onClick = {
                    haptic.toggleSwitch()
                    viewModel.setOnlineMixUnderplayed(!mix.includeUnderplayed)
                },
            )
            MixChip(
                label = "Forgotten",
                selected = mix.includeForgotten,
                onClick = {
                    haptic.toggleSwitch()
                    viewModel.setOnlineMixForgotten(!mix.includeForgotten)
                },
            )
        }
        Text(
            text = buildString {
                append("Similar songs are always included.")
                if (mix.includeUnderplayed) append(" Underplayed: popular songs by artists you play a lot that you don't have.")
                if (mix.includeForgotten) append(" Forgotten: old Last.fm favourites you no longer have; needs your downloaded Last.fm history.")
            },
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text("Add an online song after", style = MaterialTheme.typography.labelLarge)
        InamiConnectedChoiceGroup(
            options = ONLINE_MIX_INTERVALS,
            selected = mix.interval.takeIf { it in ONLINE_MIX_INTERVALS } ?: ONLINE_MIX_INTERVALS.first(),
            onSelect = { songs ->
                haptic.toggleSwitch()
                viewModel.setOnlineMixInterval(songs)
            },
            label = { songs -> "$songs songs" },
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@Composable
private fun MixChip(label: String, selected: Boolean, onClick: () -> Unit, enabled: Boolean = true) {
    FilterChip(
        selected = selected,
        onClick = onClick,
        enabled = enabled,
        shape = RoundedCornerShape(32.dp),
        label = { Text(label) },
        leadingIcon = if (selected) {
            { Icon(Icons.Rounded.Check, contentDescription = null, modifier = Modifier.size(FilterChipDefaults.IconSize)) }
        } else {
            null
        },
    )
}
