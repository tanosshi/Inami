package com.tanos.inami.feature.shell.settings

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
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
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.ThumbDown
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tanos.inami.common.timeAgo
import com.tanos.inami.data.AutoPlaylistStatus
import com.tanos.inami.data.LastFmHabitSource
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.designsystem.component.InamiSwitch
import com.tanos.inami.designsystem.component.InamiTooltip
import com.tanos.inami.designsystem.component.RevealColumn
import com.tanos.inami.designsystem.component.SegmentedListDefaults
import com.tanos.inami.designsystem.component.SegmentedListItem
import com.tanos.inami.designsystem.component.rememberLastShown
import com.tanos.inami.designsystem.theme.cardShapes
import com.tanos.inami.feature.shell.R
import com.tanos.inami.model.AutoPlaylistKind
import com.tanos.inami.model.MIN_AUTO_PLAYLIST_SONGS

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
        shortKinds == 0 -> stringResource(R.string.settings_updated_daily_edits_are_kept)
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

internal val AutoPlaylistKind.icon: ImageVector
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
    data class TooFew(val usable: Int, val removal: String?) : AutoPlaylistGap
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
    report.usable in 1 until MIN_AUTO_PLAYLIST_SONGS -> AutoPlaylistGap.TooFew(report.usable, removalNote())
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
        is AutoPlaylistGap.NoMatches, is AutoPlaylistGap.TooFew -> AutoPlaylistNoticeTone.QUIET
        is AutoPlaylistGap.AllSkipped, is AutoPlaylistGap.AllExcluded -> AutoPlaylistNoticeTone.GUIDE
    }

private val AutoPlaylistGap.icon: ImageVector
    get() = when (this) {
        is AutoPlaylistGap.NoMatches, is AutoPlaylistGap.TooFew -> Icons.Rounded.Info
        is AutoPlaylistGap.AllSkipped -> Icons.Rounded.Warning
        is AutoPlaylistGap.AllExcluded -> Icons.Rounded.Close
    }

private fun AutoPlaylistGap.headline(kind: AutoPlaylistKind): String = when (this) {
    is AutoPlaylistGap.NoMatches -> kind.noMatchHeadline
    is AutoPlaylistGap.TooFew -> "$usable of $MIN_AUTO_PLAYLIST_SONGS songs so far"
    is AutoPlaylistGap.AllSkipped -> "Every match was skipped early"
    is AutoPlaylistGap.AllExcluded -> "Your leave-out lists hide every match"
}

private fun AutoPlaylistGap.detail(kind: AutoPlaylistKind, lastFmMissing: Boolean, lastFmHint: Boolean): String = when (this) {
    is AutoPlaylistGap.NoMatches -> when {
        lastFmMissing -> "${kind.noMatchDetail} Last.fm isn't connected, so plays outside Inami can't count."
        lastFmHint -> "${kind.noMatchDetail} Your Last.fm history isn't downloaded yet, so older scrobbles can't count."
        else -> kind.noMatchDetail
    }
    is AutoPlaylistGap.TooFew ->
        "The playlist appears by itself once $MIN_AUTO_PLAYLIST_SONGS songs fit." + removal?.let { " $it." }.orEmpty()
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
internal fun SupportingLine(text: String, color: androidx.compose.ui.graphics.Color = MaterialTheme.colorScheme.onSurfaceVariant) {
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
