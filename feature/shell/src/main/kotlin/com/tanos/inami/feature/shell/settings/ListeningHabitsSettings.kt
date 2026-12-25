package com.tanos.inami.feature.shell.settings

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tanos.inami.data.HabitDataReadiness
import com.tanos.inami.data.LastFmHabitSource
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.designsystem.theme.badgeShape
import com.tanos.inami.feature.shell.R

internal const val UsuallyPlayedNowTitle = "Usually played now"

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun UsuallyPlayedNowStatus(
    onOpenLastFm: () -> Unit,
    viewModel: ListeningHabitsSettingsViewModel = hiltViewModel(),
) {
    val readiness by viewModel.readiness.collectAsStateWithLifecycle()
    val motion = InamiMotion.current
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .then(searchTargetModifier(UsuallyPlayedNowTitle)),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            SettingsRowIcon(title = UsuallyPlayedNowTitle, icon = Icons.Rounded.Schedule)
            Column(Modifier.weight(1f)) {
                Text(UsuallyPlayedNowTitle, style = MaterialTheme.typography.bodyLarge)
                Text(
                    stringResource(R.string.settings_sort_by_what_you_play_at_this),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        AnimatedContent(
            targetState = readiness,
            contentKey = { it == null },
            transitionSpec = {
                fadeIn(motion.effects()) togetherWith fadeOut(motion.fastEffects()) using SizeTransform(clip = false)
            },
            label = "usuallyPlayedNowStatus",
        ) { state ->
            if (state == null) {
                LinearWavyProgressIndicator(modifier = Modifier.fillMaxWidth())
            } else {
                HabitReadinessDetails(
                    readiness = state,
                    onOpenLastFm = onOpenLastFm,
                    onEnableTracking = viewModel::enableLastFmTracking,
                    onShowListeningHabits = viewModel::showLastFmListeningHabits,
                )
            }
        }
    }
}

@Composable
private fun HabitReadinessDetails(
    readiness: HabitDataReadiness,
    onOpenLastFm: () -> Unit,
    onEnableTracking: () -> Unit,
    onShowListeningHabits: () -> Unit,
) {
    val haptic = LocalHapticController.current
    Column(
        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        ReadinessBadge(readiness.isEnough)
        HabitSourceRow(
            icon = Icons.Rounded.MusicNote,
            title = stringResource(R.string.settings_plays_in_inami),
            detail = stringResource(R.string.settings_of_plays_plays_over_30_s_count, readiness.localPlays.coerceAtMost(HabitDataReadiness.MIN_LOCAL_PLAYS), HabitDataReadiness.MIN_LOCAL_PLAYS),
            progress = readiness.localPlays.toFloat() / HabitDataReadiness.MIN_LOCAL_PLAYS,
        )
        val lastFm = readiness.lastFm.guidance(readiness.lastFmLinkedSongs)
        HabitSourceRow(
            icon = Icons.Rounded.History,
            title = stringResource(R.string.settings_last_fm_history),
            detail = lastFm.detail,
            progress = if (readiness.lastFm == LastFmHabitSource.READY) {
                readiness.lastFmLinkedSongs.toFloat() / HabitDataReadiness.MIN_LINKED_SONGS
            } else {
                null
            },
            working = readiness.lastFm == LastFmHabitSource.HISTORY_DOWNLOADING,
            actionLabel = lastFm.actionLabel,
            onAction = {
                haptic.quickClick()
                when (lastFm.action) {
                    LastFmFix.ENABLE_TRACKING -> onEnableTracking()
                    LastFmFix.SHOW_LISTENING_HABITS -> onShowListeningHabits()
                    LastFmFix.OPEN_SETTINGS -> onOpenLastFm()
                    null -> Unit
                }
            },
        )
    }
}

@Composable
private fun ReadinessBadge(ready: Boolean) {
    val colors = MaterialTheme.colorScheme
    Surface(
        color = if (ready) colors.primaryContainer else colors.tertiaryContainer,
        contentColor = if (ready) colors.onPrimaryContainer else colors.onTertiaryContainer,
        shape = badgeShape,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Icon(
                if (ready) Icons.Rounded.CheckCircle else Icons.Rounded.Info,
                contentDescription = null,
                modifier = Modifier.size(16.dp),
            )
            Text(
                if (ready) stringResource(R.string.settings_ready_to_sort) else stringResource(R.string.settings_not_enough_data_yet),
                style = MaterialTheme.typography.labelLarge,
            )
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun HabitSourceRow(
    icon: ImageVector,
    title: String,
    detail: String,
    progress: Float?,
    working: Boolean = false,
    actionLabel: String? = null,
    onAction: () -> Unit = {},
) {
    val done = progress != null && progress >= 1f
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Icon(
            if (done) Icons.Rounded.CheckCircle else icon,
            contentDescription = null,
            tint = if (done) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 2.dp).size(20.dp),
        )
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(title, style = MaterialTheme.typography.titleSmall)
            Text(detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            when {
                working -> LinearWavyProgressIndicator(modifier = Modifier.fillMaxWidth())
                progress != null -> {
                    val animated by animateFloatAsState(
                        targetValue = progress.coerceIn(0f, 1f),
                        animationSpec = InamiMotion.current.effects(),
                        label = "habitSourceProgress",
                    )
                    LinearWavyProgressIndicator(progress = { animated }, modifier = Modifier.fillMaxWidth())
                }
            }
            if (actionLabel != null) {
                OutlinedButton(onClick = onAction, shapes = ButtonDefaults.shapes()) {
                    Text(actionLabel)
                }
            }
        }
    }
}

private enum class LastFmFix { ENABLE_TRACKING, SHOW_LISTENING_HABITS, OPEN_SETTINGS }

private data class LastFmGuidance(val detail: String, val actionLabel: String? = null, val action: LastFmFix? = null)

private fun LastFmHabitSource.guidance(linkedSongs: Int): LastFmGuidance = when (this) {
    LastFmHabitSource.NOT_CONNECTED -> LastFmGuidance(
        "Connect Last.fm and download your history",
        "Connect Last.fm",
        LastFmFix.OPEN_SETTINGS,
    )
    LastFmHabitSource.TRACKING_OFF -> LastFmGuidance(
        "Use Last.fm data is off in Last.fm settings",
        "Turn on tracking",
        LastFmFix.ENABLE_TRACKING,
    )
    LastFmHabitSource.HABITS_HIDDEN -> LastFmGuidance(
        "Listening habits is switched off in Last.fm's data sources.",
        "Use for listening habits",
        LastFmFix.SHOW_LISTENING_HABITS,
    )
    LastFmHabitSource.HISTORY_MISSING -> LastFmGuidance(
        "Download your history in Last.fm settings",
        "Download history",
        LastFmFix.OPEN_SETTINGS,
    )
    LastFmHabitSource.HISTORY_DOWNLOADING -> LastFmGuidance(
        "Your Last.fm history is downloading. It counts as soon as it finishes.",
        "View progress",
        LastFmFix.OPEN_SETTINGS,
    )
    LastFmHabitSource.NO_MATCHES -> LastFmGuidance(
        "No scrobbles match your library yet",
    )
    LastFmHabitSource.READY -> LastFmGuidance(
        "${linkedSongs.coerceAtMost(HabitDataReadiness.MIN_LINKED_SONGS)} of " +
            "${HabitDataReadiness.MIN_LINKED_SONGS} songs matched to your scrobbles.",
    )
}

@Composable
internal fun SkipAwareRankingRow(viewModel: ListeningHabitsSettingsViewModel = hiltViewModel()) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    SwitchRow(
        title = stringResource(R.string.settings_skip_aware_ranking),
        subtitle = stringResource(R.string.settings_early_skips_rank_songs_lower_adds_a),
        checked = state.habits.skipAwareRanking,
        enabled = state.loaded,
        onCheckedChange = viewModel::setSkipAwareRanking,
    )
}
