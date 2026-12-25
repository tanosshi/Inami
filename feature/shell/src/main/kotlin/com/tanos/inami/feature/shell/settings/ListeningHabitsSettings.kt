package com.tanos.inami.feature.shell.settings

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.ThumbDown
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.InputChip
import androidx.compose.material3.InputChipDefaults
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tanos.inami.common.timeAgo
import com.tanos.inami.data.AutoPlaylistStatus
import com.tanos.inami.data.HabitDataReadiness
import com.tanos.inami.data.LastFmHabitSource
import com.tanos.inami.data.SoundPlaylistsStatus
import com.tanos.inami.data.audio.AudioIndexStatus
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.designsystem.component.InamiSwitch
import com.tanos.inami.designsystem.component.InamiTooltip
import com.tanos.inami.designsystem.component.ModalBottomSheet
import com.tanos.inami.designsystem.component.RevealColumn
import com.tanos.inami.designsystem.component.SegmentedListDefaults
import com.tanos.inami.designsystem.component.SegmentedListItem
import com.tanos.inami.designsystem.component.Slider
import com.tanos.inami.designsystem.component.rememberLastShown
import com.tanos.inami.designsystem.component.rememberModalBottomSheetState
import com.tanos.inami.designsystem.theme.badgeShape
import com.tanos.inami.designsystem.theme.cardShapes
import com.tanos.inami.feature.shell.R
import com.tanos.inami.feature.shell.settings.songinfo.grouped
import com.tanos.inami.model.AutoPlaylistKind
import com.tanos.inami.model.ONLINE_MIX_INTERVALS
import com.tanos.inami.model.ONLINE_MIX_LOOKAHEAD_RANGE
import com.tanos.inami.model.ONLINE_MIX_LOOKAHEAD_WASTEFUL_ABOVE
import com.tanos.inami.model.SOUND_PLAYLIST_LIMIT_RANGE
import kotlin.math.roundToInt
import kotlinx.coroutines.flow.StateFlow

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

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun AutoPlaylistsSettings(
    onOpenLastFm: () -> Unit,
    viewModel: ListeningHabitsSettingsViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val readiness by viewModel.readiness.collectAsStateWithLifecycle()
    val haptic = LocalHapticController.current
    val motion = InamiMotion.current
    val lastFmHistoryActive = readiness?.lastFm == LastFmHabitSource.READY
    val enabledKinds = state.habits.autoPlaylists
    val anyEnabled = enabledKinds.isNotEmpty()
    val shortKinds = enabledKinds.count { kind -> state.autoPlaylists[kind]?.needsListening == true }
    val summary = when {
        !anyEnabled -> stringResource(R.string.settings_off_turn_one_on_and_inami_fills)
        state.anyAutoPlaylistRefreshing -> stringResource(R.string.settings_updating)
        shortKinds == 0 -> stringResource(R.string.settings_updated_daily_edits_are_overwritten)
        enabledKinds.size == 1 -> stringResource(R.string.settings_the_list_explains_what_it_is_waiting)
        shortKinds == enabledKinds.size -> stringResource(R.string.settings_every_list_explains_what_it_is_waiting)
        else -> stringResource(R.string.settings_of_explain_what_they_are_waiting_for, shortKinds, enabledKinds.size)
    }
    RevealColumn(modifier = Modifier.settingsRole(SettingsItemRole.PLAIN), spacing = 8.dp) {
        Row(
            modifier = Modifier.padding(start = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                summary,
                style = MaterialTheme.typography.bodySmall,
                color = if (shortKinds > 0) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f),
            )
            // The place stays taken, so neither the summary's line breaks nor the list below move with the button.
            Box(Modifier.size(48.dp), contentAlignment = Alignment.Center) {
                androidx.compose.animation.AnimatedVisibility(
                    visible = anyEnabled,
                    enter = fadeIn(motion.effects()) + scaleIn(motion.spatial()),
                    exit = fadeOut(motion.fastEffects()) + scaleOut(motion.fastSpatial()),
                ) {
                    InamiTooltip(stringResource(R.string.settings_refresh_auto_playlists)) {
                        FilledTonalIconButton(
                            onClick = {
                                haptic.quickClick()
                                viewModel.refreshAutoPlaylists()
                            },
                            enabled = !state.anyAutoPlaylistRefreshing,
                            shapes = IconButtonDefaults.shapes(),
                        ) {
                            AnimatedContent(
                                targetState = state.anyAutoPlaylistRefreshing,
                                transitionSpec = { fadeIn(motion.effects()) togetherWith fadeOut(motion.fastEffects()) },
                                label = "autoPlaylistRefreshAll",
                            ) { refreshing ->
                                if (refreshing) {
                                    LoadingIndicator(Modifier.size(24.dp))
                                } else {
                                    Icon(Icons.Rounded.Refresh, contentDescription = stringResource(R.string.settings_refresh_auto_playlists))
                                }
                            }
                        }
                    }
                }
            }
        }
        Column(verticalArrangement = Arrangement.spacedBy(SegmentedListDefaults.Gap)) {
            AutoPlaylistKind.entries.forEachIndexed { index, kind ->
                AutoPlaylistCard(
                    index = index,
                    count = AutoPlaylistKind.entries.size,
                    kind = kind,
                    enabled = kind in enabledKinds,
                    loaded = state.loaded,
                    status = state.autoPlaylists[kind] ?: AutoPlaylistStatus(),
                    suggestLastFm = kind.usesLastFmHistory && readiness != null && !lastFmHistoryActive,
                    onToggle = { enabled ->
                        haptic.toggleSwitch()
                        viewModel.setAutoPlaylistEnabled(kind, enabled)
                    },
                    skipRankingActive = state.habits.skipAwareRanking,
                    onOpenLastFm = onOpenLastFm,
                    onRetry = { viewModel.refreshAutoPlaylist(kind) },
                    onDisableSkipRanking = {
                        haptic.toggleSwitch()
                        viewModel.setSkipAwareRanking(false)
                    },
                )
            }
        }
        AnimatedVisibility(
            visible = anyEnabled,
            enter = fadeIn(motion.effects()) + expandVertically(motion.spatial(), expandFrom = Alignment.Top),
            exit = fadeOut(motion.fastEffects()) + shrinkVertically(motion.spatial(), shrinkTowards = Alignment.Top),
        ) {
            AutoPlaylistExclusions(
                artists = state.habits.autoPlaylistExcludedArtists,
                genres = state.habits.autoPlaylistExcludedGenres,
                viewModel = viewModel,
            )
        }
    }
}

private val AutoPlaylistKind.icon: ImageVector
    get() = when (this) {
        AutoPlaylistKind.ON_REPEAT -> Icons.Rounded.Repeat
        AutoPlaylistKind.FORGOTTEN_FAVOURITES -> Icons.Rounded.Restore
        AutoPlaylistKind.THIS_WEEK_PAST_YEARS -> Icons.Rounded.CalendarMonth
        AutoPlaylistKind.DISLIKED -> Icons.Rounded.ThumbDown
    }

private val AutoPlaylistKind.noMatchHeadline: String
    get() = when (this) {
        AutoPlaylistKind.ON_REPEAT -> "Nothing on repeat yet"
        AutoPlaylistKind.FORGOTTEN_FAVOURITES -> "Nothing has gone quiet yet"
        AutoPlaylistKind.THIS_WEEK_PAST_YEARS -> "No memories for this week yet"
        AutoPlaylistKind.DISLIKED -> "Nothing you keep skipping"
    }

private val AutoPlaylistKind.noMatchDetail: String
    get() = when (this) {
        AutoPlaylistKind.ON_REPEAT ->
            "No song has 3 plays in the last 14 days. Plays past 30 seconds count."
        AutoPlaylistKind.FORGOTTEN_FAVOURITES ->
            "Songs need a few plays, then 3 months without one, before they come back here."
        AutoPlaylistKind.THIS_WEEK_PAST_YEARS ->
            "Needs plays from this same week in an earlier year, at least a year back."
        AutoPlaylistKind.DISLIKED ->
            "A song lands here after 3 or more skips in its first 30 seconds, outnumbering its plays, in the last 60 days."
    }

private sealed interface AutoPlaylistLine {
    data object Off : AutoPlaylistLine
    data object Updating : AutoPlaylistLine
    data object Pending : AutoPlaylistLine
    data class Failed(val message: String) : AutoPlaylistLine
    data class Empty(val gap: AutoPlaylistGap) : AutoPlaylistLine
    data class Filled(val songCount: Int, val updatedAtMs: Long, val removal: String?) : AutoPlaylistLine
}

/** Why an enabled playlist stayed empty, so the row never answers "nothing" without a reason. */
private sealed interface AutoPlaylistGap {
    data class NoMatches(val lastFmMissing: Boolean) : AutoPlaylistGap
    data class AllSkipped(val found: Int) : AutoPlaylistGap
    data class AllExcluded(val found: Int) : AutoPlaylistGap
}

private val AutoPlaylistStatus.needsListening: Boolean
    get() = !refreshing && (failure != null || updatedAtMs == null || songCount == 0)

private fun AutoPlaylistStatus.line(enabled: Boolean): AutoPlaylistLine {
    val updated = updatedAtMs
    return when {
        !enabled -> AutoPlaylistLine.Off
        refreshing -> AutoPlaylistLine.Updating
        failure != null -> AutoPlaylistLine.Failed(failure.orEmpty())
        updated == null -> AutoPlaylistLine.Pending
        songCount == 0 -> AutoPlaylistLine.Empty(gap())
        else -> AutoPlaylistLine.Filled(songCount, updated, removalNote())
    }
}

/** The last run's counts name the filter that emptied the list, so the copy never has to guess. */
private fun AutoPlaylistStatus.gap(): AutoPlaylistGap = when {
    report.found <= 0 -> AutoPlaylistGap.NoMatches(report.lastFmMissing)
    report.skipped >= report.found -> AutoPlaylistGap.AllSkipped(report.found)
    report.excluded >= report.found - report.skipped -> AutoPlaylistGap.AllExcluded(report.found)
    else -> AutoPlaylistGap.NoMatches(report.lastFmMissing)
}

/** A short list says what it left behind, so it never reads as the whole picture. */
private fun AutoPlaylistStatus.removalNote(): String? = when {
    report.excluded > 0 && report.skipped > 0 -> "${report.excluded} left out · ${report.skipped} skipped"
    report.excluded > 0 -> "${report.excluded} left out by your lists"
    report.skipped > 0 -> "${report.skipped} dropped for early skips"
    else -> null
}

private val AutoPlaylistGap.tone: AutoPlaylistNoticeTone
    get() = when (this) {
        is AutoPlaylistGap.NoMatches -> AutoPlaylistNoticeTone.QUIET
        is AutoPlaylistGap.AllSkipped, is AutoPlaylistGap.AllExcluded -> AutoPlaylistNoticeTone.GUIDE
    }

private val AutoPlaylistGap.icon: ImageVector
    get() = when (this) {
        is AutoPlaylistGap.NoMatches -> Icons.Rounded.Info
        is AutoPlaylistGap.AllSkipped -> Icons.Rounded.Warning
        is AutoPlaylistGap.AllExcluded -> Icons.Rounded.Close
    }

private fun AutoPlaylistGap.headline(kind: AutoPlaylistKind): String = when (this) {
    is AutoPlaylistGap.NoMatches -> kind.noMatchHeadline
    is AutoPlaylistGap.AllSkipped -> "Every match was skipped early"
    is AutoPlaylistGap.AllExcluded -> "Your leave-out lists hide every match"
}

private fun AutoPlaylistGap.detail(kind: AutoPlaylistKind, lastFmMissing: Boolean, lastFmHint: Boolean): String = when (this) {
    is AutoPlaylistGap.NoMatches -> when {
        lastFmMissing -> "${kind.noMatchDetail} Last.fm isn't connected, so plays outside Inami can't count."
        lastFmHint -> "${kind.noMatchDetail} Your Last.fm history isn't downloaded yet, so older scrobbles can't count."
        else -> kind.noMatchDetail
    }
    is AutoPlaylistGap.AllSkipped ->
        "$found songs qualified, then skip-aware ranking dropped them all. Turn it off in Listening habits to keep them."
    is AutoPlaylistGap.AllExcluded ->
        "All $found songs it found are left out by the artists or genres below. Remove one to fill this list."
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun AutoPlaylistCard(
    index: Int,
    count: Int,
    kind: AutoPlaylistKind,
    enabled: Boolean,
    loaded: Boolean,
    status: AutoPlaylistStatus,
    suggestLastFm: Boolean,
    skipRankingActive: Boolean,
    onToggle: (Boolean) -> Unit,
    onOpenLastFm: () -> Unit,
    onRetry: () -> Unit,
    onDisableSkipRanking: () -> Unit,
) {
    val motion = InamiMotion.current
    val line = status.line(enabled)
    val explained = line == AutoPlaylistLine.Pending || line is AutoPlaylistLine.Empty || line is AutoPlaylistLine.Failed
    val explainedLine = rememberLastShown(line.takeIf { explained })
    val iconContainer by animateColorAsState(
        if (enabled) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerHighest,
        motion.effects(),
        label = "autoPlaylistIconContainer",
    )
    val iconColor by animateColorAsState(
        if (enabled) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
        motion.effects(),
        label = "autoPlaylistIconColor",
    )
    SegmentedListItem(
        index = index,
        count = count,
        enabled = loaded,
        onClick = { onToggle(!enabled) },
        onClickLabel = if (enabled) stringResource(R.string.settings_turn_off) else stringResource(R.string.shell_turn_on),
    ) {
        RevealColumn(Modifier.weight(1f), spacing = 10.dp) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .background(iconContainer, MaterialShapes.Cookie9Sided.toShape()),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(kind.icon, contentDescription = null, tint = iconColor)
                }
                Column(
                    Modifier.weight(1f).animateContentSize(motion.spatial()),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Text(kind.title, style = MaterialTheme.typography.titleMedium)
                    when (val shown = line) {
                        AutoPlaylistLine.Off -> SupportingLine(kind.description)
                        AutoPlaylistLine.Updating -> SupportingLine(stringResource(R.string.settings_updating))
                        is AutoPlaylistLine.Filled -> {
                            SupportingLine(
                                stringResource(R.string.settings_songs, shown.songCount, timeAgo(shown.updatedAtMs)),
                            )
                            shown.removal?.let { SupportingLine(it) }
                        }
                        else -> Unit
                    }
                }
                InamiSwitch(checked = enabled, onCheckedChange = null, enabled = loaded)
            }
            AnimatedVisibility(
                visible = explained,
                enter = fadeIn(motion.effects()) + expandVertically(motion.spatial(), expandFrom = Alignment.Top),
                exit = fadeOut(motion.fastEffects()) + shrinkVertically(motion.spatial(), shrinkTowards = Alignment.Top),
            ) {
                Box(
                    Modifier
                        .semantics { liveRegion = LiveRegionMode.Polite }
                        .pointerInput(Unit) { detectTapGestures { } },
                ) {
                    AutoPlaylistExplanation(
                        line = explainedLine ?: line,
                        kind = kind,
                        suggestLastFm = suggestLastFm,
                        skipRankingActive = skipRankingActive,
                        onRetry = onRetry,
                        onOpenLastFm = onOpenLastFm,
                        onDisableSkipRanking = onDisableSkipRanking,
                    )
                }
            }
            AnimatedVisibility(
                visible = line == AutoPlaylistLine.Updating,
                enter = fadeIn(motion.effects()) + expandVertically(motion.spatial(), expandFrom = Alignment.Top),
                exit = fadeOut(motion.fastEffects()) + shrinkVertically(motion.spatial(), shrinkTowards = Alignment.Top),
            ) {
                LinearWavyProgressIndicator(modifier = Modifier.fillMaxWidth())
            }
        }
    }
}

/** The reason a row is short, with the one action that fills it. */
@Composable
private fun AutoPlaylistExplanation(
    line: AutoPlaylistLine,
    kind: AutoPlaylistKind,
    suggestLastFm: Boolean,
    skipRankingActive: Boolean,
    onRetry: () -> Unit,
    onOpenLastFm: () -> Unit,
    onDisableSkipRanking: () -> Unit,
) {
    when (val shown = line) {
        AutoPlaylistLine.Pending -> AutoPlaylistNotice(
            icon = Icons.Rounded.Schedule,
            tone = AutoPlaylistNoticeTone.CAUTION,
            headline = stringResource(R.string.settings_not_filled_yet),
            detail = stringResource(R.string.settings_inami_builds_this_once_a_day_on),
            actionLabel = stringResource(R.string.settings_fill_it_now),
            onAction = onRetry,
        )
        is AutoPlaylistLine.Failed -> AutoPlaylistNotice(
            icon = Icons.Rounded.Warning,
            tone = AutoPlaylistNoticeTone.ERROR,
            headline = stringResource(R.string.settings_couldnt_update),
            detail = shown.message.ifBlank { stringResource(R.string.settings_inami_couldnt_build_this_list) },
            actionLabel = stringResource(R.string.shell_try_again),
            onAction = onRetry,
        )
        is AutoPlaylistLine.Empty -> {
            val gap = shown.gap
            val lastFmMissing = (gap as? AutoPlaylistGap.NoMatches)?.lastFmMissing == true
            val skipDropped = gap is AutoPlaylistGap.AllSkipped && skipRankingActive
            AutoPlaylistNotice(
                icon = gap.icon,
                tone = gap.tone,
                headline = gap.headline(kind),
                detail = gap.detail(kind, lastFmMissing = lastFmMissing, lastFmHint = suggestLastFm),
                actionLabel = when {
                    skipDropped -> stringResource(R.string.settings_turn_off_skip_aware_ranking)
                    gap !is AutoPlaylistGap.NoMatches -> null
                    lastFmMissing -> stringResource(R.string.settings_connect_last_fm)
                    suggestLastFm -> stringResource(R.string.settings_last_fm_settings)
                    else -> null
                },
                actionIcon = if (skipDropped) Icons.Rounded.Tune else Icons.Rounded.History,
                onAction = if (skipDropped) onDisableSkipRanking else onOpenLastFm,
            )
        }
        else -> Unit
    }
}

@Composable
private fun SupportingLine(text: String, color: androidx.compose.ui.graphics.Color = MaterialTheme.colorScheme.onSurfaceVariant) {
    Text(text, style = MaterialTheme.typography.bodySmall, color = color)
}

private enum class AutoPlaylistNoticeTone { QUIET, GUIDE, CAUTION, ERROR }

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun AutoPlaylistNotice(
    icon: ImageVector,
    tone: AutoPlaylistNoticeTone,
    headline: String,
    detail: String,
    actionLabel: String? = null,
    actionIcon: ImageVector = Icons.Rounded.Refresh,
    onAction: () -> Unit = {},
) {
    val colors = MaterialTheme.colorScheme
    val container = when (tone) {
        AutoPlaylistNoticeTone.QUIET -> colors.surfaceContainerHighest
        AutoPlaylistNoticeTone.GUIDE -> colors.tertiaryContainer
        AutoPlaylistNoticeTone.CAUTION -> colors.secondaryContainer
        AutoPlaylistNoticeTone.ERROR -> colors.errorContainer
    }
    val content = when (tone) {
        AutoPlaylistNoticeTone.QUIET -> colors.onSurfaceVariant
        AutoPlaylistNoticeTone.GUIDE -> colors.onTertiaryContainer
        AutoPlaylistNoticeTone.CAUTION -> colors.onSecondaryContainer
        AutoPlaylistNoticeTone.ERROR -> colors.onErrorContainer
    }
    val haptic = LocalHapticController.current
    Surface(
        modifier = Modifier.fillMaxWidth(),
        color = container,
        contentColor = content,
        shape = cardShapes.medium,
    ) {
        Column(
            modifier = Modifier.padding(
                start = 14.dp,
                end = 8.dp,
                top = 12.dp,
                bottom = if (actionLabel == null) 12.dp else 2.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.Top) {
                Icon(icon, contentDescription = null, modifier = Modifier.padding(top = 2.dp).size(18.dp))
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(headline, style = MaterialTheme.typography.titleSmallEmphasized)
                    Text(detail, style = MaterialTheme.typography.bodySmall)
                }
            }
            if (actionLabel != null) {
                TextButton(
                    onClick = {
                        haptic.quickClick()
                        onAction()
                    },
                    shapes = ButtonDefaults.shapes(),
                    contentPadding = ButtonDefaults.TextButtonWithIconContentPadding,
                    colors = ButtonDefaults.textButtonColors(contentColor = content),
                ) {
                    Icon(actionIcon, contentDescription = null, modifier = Modifier.size(18.dp))
                    Text(actionLabel, modifier = Modifier.padding(start = 6.dp))
                }
            }
        }
    }
}

private enum class ExclusionKind(val title: String, val addLabel: String, val emptyLabel: String, val icon: ImageVector) {
    ARTISTS("Artists", "Add artist", "No artists left out", Icons.Rounded.Person),
    GENRES("Genres", "Add genre", "No genres left out", Icons.Rounded.MusicNote),
}

interface ExclusionSource {
    val artistSuggestions: StateFlow<List<String>>
    val genreSuggestions: StateFlow<List<String>>

    fun addExclusion(artist: Boolean, value: String)

    fun removeExclusion(artist: Boolean, value: String)
}

@Composable
private fun AutoPlaylistExclusions(artists: Set<String>, genres: Set<String>, viewModel: ExclusionSource) {
    ExclusionChips(
        title = stringResource(R.string.settings_leave_out),
        description = stringResource(R.string.settings_never_in_auto_playlists),
        artists = artists,
        genres = genres,
        source = viewModel,
    )
}

/**
 * Artists and genres to leave out: one connected row per list with a tonal add button, and the picks as 8dp input
 * chips under it. The square chips sit against the row's 28dp outer corners on purpose; tapping a chip removes it.
 */
@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun ExclusionChips(
    title: String,
    description: String,
    artists: Set<String>,
    genres: Set<String>,
    source: ExclusionSource,
) {
    val haptic = LocalHapticController.current
    val motion = InamiMotion.current
    var picking by remember { mutableStateOf<ExclusionKind?>(null) }
    Column(verticalArrangement = Arrangement.spacedBy(SegmentedListDefaults.Gap)) {
        Column(
            modifier = Modifier.padding(start = 8.dp, end = 8.dp, top = SegmentedListDefaults.SectionSpacing, bottom = 8.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(title, style = MaterialTheme.typography.titleMediumEmphasized)
            Text(description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        ExclusionKind.entries.forEachIndexed { index, kind ->
            val values = if (kind == ExclusionKind.ARTISTS) artists else genres
            val sorted = remember(values) { values.sortedBy { it.lowercase() } }
            SegmentedListItem(
                index = index,
                count = ExclusionKind.entries.size,
                contentPadding = PaddingValues(start = 12.dp, end = 8.dp, top = 10.dp, bottom = 10.dp),
            ) {
                Column(
                    modifier = Modifier.weight(1f).animateContentSize(motion.spatial()),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                        Box(
                            modifier = Modifier
                                .size(40.dp)
                                .background(MaterialTheme.colorScheme.surfaceContainerHighest, badgeShape),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                kind.icon,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(20.dp),
                            )
                        }
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(kind.title, style = MaterialTheme.typography.titleMedium)
                            SupportingLine(if (values.isEmpty()) kind.emptyLabel else stringResource(R.string.settings_left_out, values.size))
                        }
                        FilledTonalIconButton(
                            onClick = {
                                haptic.sectionOpen()
                                picking = kind
                            },
                            shapes = IconButtonDefaults.shapes(),
                        ) {
                            Icon(Icons.Rounded.Add, contentDescription = kind.addLabel)
                        }
                    }
                    if (sorted.isNotEmpty()) {
                        FlowRow(
                            modifier = Modifier.padding(start = 54.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            sorted.forEach { value ->
                                InputChip(
                                    selected = false,
                                    onClick = {
                                        haptic.quickClick()
                                        source.removeExclusion(kind == ExclusionKind.ARTISTS, value)
                                    },
                                    label = { Text(value, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                                    trailingIcon = {
                                        Icon(
                                            Icons.Rounded.Close,
                                            contentDescription = stringResource(R.string.settings_stop_leaving_out, value),
                                            modifier = Modifier.size(InputChipDefaults.IconSize),
                                        )
                                    },
                                )
                            }
                        }
                    }
                }
            }
        }
    }
    picking?.let { kind ->
        ExclusionPickerSheet(
            kind = kind,
            excluded = if (kind == ExclusionKind.ARTISTS) artists else genres,
            viewModel = source,
            onDismiss = { picking = null },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ExclusionPickerSheet(
    kind: ExclusionKind,
    excluded: Set<String>,
    viewModel: ExclusionSource,
    onDismiss: () -> Unit,
) {
    val haptic = LocalHapticController.current
    val artists = kind == ExclusionKind.ARTISTS
    val suggestions by (if (artists) viewModel.artistSuggestions else viewModel.genreSuggestions).collectAsStateWithLifecycle()
    var query by remember { mutableStateOf("") }
    val excludedKeys = remember(excluded) { excluded.mapTo(HashSet()) { it.lowercase() } }
    val shown = remember(suggestions, query, excludedKeys) {
        val needle = query.trim().lowercase()
        suggestions.asSequence()
            .filter { it.lowercase() !in excludedKeys && (needle.isEmpty() || needle in it.lowercase()) }
            .take(MAX_EXCLUSION_SUGGESTIONS)
            .toList()
    }
    val typed = query.trim()
    val canAddTyped = typed.isNotEmpty() && typed.lowercase() !in excludedKeys && shown.none { it.equals(typed, ignoreCase = true) }
    fun pick(value: String) {
        haptic.successPulse()
        viewModel.addExclusion(artists, value)
        onDismiss()
    }
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.padding(horizontal = 20.dp).padding(bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(kind.addLabel, style = MaterialTheme.typography.titleLarge)
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                singleLine = true,
                placeholder = { Text(if (artists) stringResource(R.string.settings_type_an_artist) else stringResource(R.string.settings_type_a_genre)) },
                leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { if (canAddTyped) pick(typed) }),
                shape = cardShapes.extraLarge,
                modifier = Modifier.fillMaxWidth(),
            )
            LazyColumn(
                modifier = Modifier.fillMaxWidth().heightIn(max = 420.dp),
                verticalArrangement = Arrangement.spacedBy(SegmentedListDefaults.Gap),
            ) {
                val rows = (if (canAddTyped) listOf(typed) else emptyList()) + shown
                if (rows.isEmpty()) {
                    item(key = "empty") {
                        SupportingLine(
                            if (suggestions.isEmpty()) stringResource(R.string.settings_nothing_in_your_library_yet_type_a) else stringResource(R.string.settings_no_match_keep_typing),
                        )
                    }
                }
                itemsIndexed(rows, key = { index, value -> if (index == 0 && canAddTyped) "typed" else value }) { index, value ->
                    SegmentedListItem(
                        index = index,
                        count = rows.size,
                        onClick = { pick(value) },
                        modifier = Modifier.animateItem(fadeInSpec = InamiMotion.current.effects(), placementSpec = InamiMotion.current.spatial(), fadeOutSpec = InamiMotion.current.effects()),
                    ) {
                        Icon(
                            if (index == 0 && canAddTyped) Icons.Rounded.Add else if (artists) Icons.Rounded.Person else Icons.Rounded.MusicNote,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Text(
                            if (index == 0 && canAddTyped) stringResource(R.string.settings_leave_out_2, value) else value,
                            style = MaterialTheme.typography.bodyLarge,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }
        }
    }
}

private const val MAX_EXCLUSION_SUGGESTIONS = 60

@Composable
internal fun SmartShuffleOnlineMixSettings(viewModel: ListeningHabitsSettingsViewModel = hiltViewModel()) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val motion = InamiMotion.current
    val mix = state.habits.onlineMix
    AnimatedVisibility(
        visible = state.smartShuffleEnabled && state.onlineMixAvailable,
        enter = fadeIn(motion.effects()) + expandVertically(motion.spatial(), expandFrom = Alignment.Top),
        exit = fadeOut(motion.fastEffects()) + shrinkVertically(motion.spatial(), shrinkTowards = Alignment.Top),
    ) {
        RevealColumn(spacing = 8.dp) {
            SwitchRow(
                title = stringResource(R.string.settings_mix_in_online_songs),
                subtitle = stringResource(R.string.settings_add_fitting_online_songs),
                checked = mix.enabled,
                enabled = state.loaded,
                onCheckedChange = viewModel::setOnlineMixEnabled,
            )
            SwitchRow(
                title = stringResource(R.string.settings_hold_shuffle_for_radio),
                subtitle = stringResource(R.string.settings_tap_shuffle_for_smart_shuffle_hold_it),
                checked = mix.holdToStart,
                enabled = state.loaded,
                onCheckedChange = viewModel::setOnlineRadioHoldToStart,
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
    val motion = InamiMotion.current
    val mix = state.habits.onlineMix
    RevealColumn(
        modifier = Modifier.padding(start = 52.dp),
        spacing = 12.dp,
    ) {
        AnimatedVisibility(visible = state.offlineMode) {
            MixNotice(Icons.Rounded.CloudOff, stringResource(R.string.settings_paused_while_offline))
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            MixChip(label = stringResource(R.string.settings_similar), selected = true, enabled = false, onClick = {})
            MixChip(
                label = stringResource(R.string.settings_underplayed),
                selected = mix.includeUnderplayed,
                onClick = {
                    haptic.toggleSwitch()
                    viewModel.setOnlineMixUnderplayed(!mix.includeUnderplayed)
                },
            )
            MixChip(
                label = stringResource(R.string.settings_forgotten),
                selected = mix.includeForgotten,
                onClick = {
                    haptic.toggleSwitch()
                    viewModel.setOnlineMixForgotten(!mix.includeForgotten)
                },
            )
        }
        MixStepSlider(
            title = stringResource(R.string.settings_how_often),
            value = mix.interval.coerceIn(ONLINE_MIX_INTERVALS.first(), ONLINE_MIX_INTERVALS.last()),
            range = ONLINE_MIX_INTERVALS.first()..ONLINE_MIX_INTERVALS.last(),
            valueLabel = { "Every $it songs" },
            onCommit = viewModel::setOnlineMixInterval,
        ) { shown -> SupportingLine(stringResource(R.string.settings_one_online_song_after_every_of_yours, shown)) }
        MixStepSlider(
            title = stringResource(R.string.settings_lined_up_ahead),
            value = mix.lookahead.coerceIn(ONLINE_MIX_LOOKAHEAD_RANGE),
            range = ONLINE_MIX_LOOKAHEAD_RANGE,
            valueLabel = { if (it == 1) "1 song" else "$it songs" },
            onCommit = viewModel::setOnlineMixLookahead,
        ) { shown ->
            SupportingLine(stringResource(R.string.settings_online_songs_found_before_their_turn_so))
            AnimatedVisibility(
                visible = shown > ONLINE_MIX_LOOKAHEAD_WASTEFUL_ABOVE,
                enter = fadeIn(motion.effects()) + expandVertically(motion.spatial(), expandFrom = Alignment.Top),
                exit = fadeOut(motion.fastEffects()) + shrinkVertically(motion.spatial(), shrinkTowards = Alignment.Top),
            ) {
                MixNotice(
                    icon = Icons.Rounded.Warning,
                    text = stringResource(R.string.settings_above_wastes_requests, ONLINE_MIX_LOOKAHEAD_WASTEFUL_ABOVE),
                    warning = true,
                )
            }
        }
    }
}

@Composable
private fun MixNotice(icon: ImageVector, text: String, warning: Boolean = false) {
    val colors = MaterialTheme.colorScheme
    Surface(
        color = if (warning) colors.errorContainer else colors.secondaryContainer,
        contentColor = if (warning) colors.onErrorContainer else colors.onSecondaryContainer,
        shape = cardShapes.large,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Icon(icon, contentDescription = null, modifier = Modifier.size(18.dp))
            Text(text, style = MaterialTheme.typography.bodySmall)
        }
    }
}

@Composable
private fun MixStepSlider(
    title: String,
    value: Int,
    range: IntRange,
    valueLabel: (Int) -> String,
    onCommit: (Int) -> Unit,
    below: @Composable (shown: Int) -> Unit = {},
) {
    val haptic = LocalHapticController.current
    var dragging by remember { mutableStateOf<Int?>(null) }
    LaunchedEffect(value) { dragging = null }
    val shown = dragging ?: value
    RevealColumn(spacing = 2.dp) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(title, style = MaterialTheme.typography.labelLarge, modifier = Modifier.weight(1f))
            Text(valueLabel(shown), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
        }
        Slider(
            value = shown.toFloat(),
            onValueChange = {
                val step = it.roundToInt().coerceIn(range)
                if (step != shown) {
                    haptic.infiniteScrollTick()
                    dragging = step
                }
            },
            onValueChangeFinished = { dragging?.let(onCommit) },
            valueRange = range.first.toFloat()..range.last.toFloat(),
            steps = (range.last - range.first - 1).coerceAtLeast(0),
            modifier = Modifier.semantics {
                contentDescription = title
                stateDescription = valueLabel(shown)
            },
        )
        below(shown)
    }
}

@Composable
private fun MixChip(label: String, selected: Boolean, onClick: () -> Unit, enabled: Boolean = true) {
    FilterChip(
        selected = selected,
        onClick = onClick,
        enabled = enabled,
        shape = cardShapes.extraLargeIncreased,
        label = { Text(label) },
        leadingIcon = if (selected) {
            { Icon(Icons.Rounded.Check, contentDescription = null, modifier = Modifier.size(FilterChipDefaults.IconSize)) }
        } else {
            null
        },
    )
}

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
                        value = state.habits.soundPlaylistLimit.coerceIn(SOUND_PLAYLIST_LIMIT_RANGE),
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
        status.playlists.isNotEmpty() -> SupportingLine(
            status.playlists.joinToString(" · ") { "${it.name} ${it.songCount}" },
        )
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
private const val SoundPlaylistsTitle = "Sound playlists"
