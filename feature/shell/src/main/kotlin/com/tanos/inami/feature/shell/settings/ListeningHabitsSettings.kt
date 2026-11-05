package com.tanos.inami.feature.shell.settings

import com.tanos.inami.designsystem.component.InamiSwitch
import com.tanos.inami.designsystem.component.InamiTooltip
import android.text.format.DateUtils
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateFloatAsState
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
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material.icons.rounded.Schedule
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
import androidx.compose.material3.TextButton
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.toShape
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tanos.inami.data.AutoPlaylistStatus
import com.tanos.inami.data.HabitDataReadiness
import com.tanos.inami.data.LastFmHabitSource
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.model.AutoPlaylistKind
import com.tanos.inami.model.ONLINE_MIX_INTERVALS
import kotlin.math.roundToInt
import com.tanos.inami.model.ONLINE_MIX_LOOKAHEAD_WASTEFUL_ABOVE
import com.tanos.inami.model.ONLINE_MIX_LOOKAHEAD_RANGE
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.material3.Slider
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.AssistChip
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.InputChip
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.ui.text.input.ImeAction
import kotlinx.coroutines.flow.StateFlow
import com.tanos.inami.designsystem.component.SegmentedListDefaults
import com.tanos.inami.designsystem.component.SegmentedListItem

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
                    "Sort by what you play at this time of day. One source is enough.",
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
            title = "Plays in Inami",
            detail = "${readiness.localPlays.coerceAtMost(HabitDataReadiness.MIN_LOCAL_PLAYS)} of " +
                "${HabitDataReadiness.MIN_LOCAL_PLAYS} plays · plays over 30 s count",
            progress = readiness.localPlays.toFloat() / HabitDataReadiness.MIN_LOCAL_PLAYS,
        )
        val lastFm = readiness.lastFm.guidance(readiness.lastFmLinkedSongs)
        HabitSourceRow(
            icon = Icons.Rounded.History,
            title = "Last.fm history",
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
        shape = RoundedCornerShape(50),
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
                if (ready) "Ready to sort" else "Not enough data yet",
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
        title = "Skip-aware ranking",
        subtitle = "Early skips rank songs lower. Adds a Skip rate sort.",
        checked = state.habits.skipAwareRanking,
        enabled = state.loaded,
        onCheckedChange = viewModel::setSkipAwareRanking,
    )
    if (state.habits.skipAwareRanking) {
        SettingsExplainer(
            "Songs you skip in the first 30 seconds rank lower in Most played, Usually played now, " +
                "Smart Shuffle and auto playlists.",
        )
    }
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
    val anyEnabled = state.habits.autoPlaylists.isNotEmpty()
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text("Auto playlists", style = MaterialTheme.typography.titleSmall)
                Text(
                    "Updated daily. Edits are overwritten.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            AnimatedVisibility(
                visible = anyEnabled,
                enter = fadeIn(motion.effects()) + scaleIn(motion.spatial()),
                exit = fadeOut(motion.fastEffects()) + scaleOut(motion.fastSpatial()),
            ) {
                InamiTooltip("Refresh auto playlists") {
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
                                Icon(Icons.Rounded.Refresh, contentDescription = "Refresh auto playlists")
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
                    enabled = kind in state.habits.autoPlaylists,
                    loaded = state.loaded,
                    status = state.autoPlaylists[kind] ?: AutoPlaylistStatus(),
                    suggestLastFm = kind.usesLastFmHistory && readiness != null && !lastFmHistoryActive,
                    onToggle = { enabled ->
                        haptic.toggleSwitch()
                        viewModel.setAutoPlaylistEnabled(kind, enabled)
                    },
                    onOpenLastFm = onOpenLastFm,
                    onRetry = { viewModel.refreshAutoPlaylist(kind) },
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

private val AutoPlaylistKind.usesLastFmHistory: Boolean
    get() = this != AutoPlaylistKind.ON_REPEAT

private val AutoPlaylistKind.icon: ImageVector
    get() = when (this) {
        AutoPlaylistKind.ON_REPEAT -> Icons.Rounded.Repeat
        AutoPlaylistKind.FORGOTTEN_FAVOURITES -> Icons.Rounded.Restore
        AutoPlaylistKind.THIS_WEEK_PAST_YEARS -> Icons.Rounded.CalendarMonth
    }

private val AutoPlaylistKind.emptyHint: String
    get() = when (this) {
        AutoPlaylistKind.ON_REPEAT -> "Fills up once you play a song far more than usual."
        AutoPlaylistKind.FORGOTTEN_FAVOURITES -> "Songs with a few plays come back here after 3 quiet months."
        AutoPlaylistKind.THIS_WEEK_PAST_YEARS -> "Songs you played this week in earlier years land here."
    }

private sealed interface AutoPlaylistLine {
    data object Off : AutoPlaylistLine
    data object Updating : AutoPlaylistLine
    data class Failed(val message: String) : AutoPlaylistLine
    data object Empty : AutoPlaylistLine
    data class Filled(val songCount: Int, val updatedAtMs: Long) : AutoPlaylistLine
}

private fun AutoPlaylistStatus.line(enabled: Boolean): AutoPlaylistLine {
    val updated = updatedAtMs
    return when {
        !enabled -> AutoPlaylistLine.Off
        refreshing || updated == null -> AutoPlaylistLine.Updating
        failure != null -> AutoPlaylistLine.Failed(failure.orEmpty())
        songCount == 0 -> AutoPlaylistLine.Empty
        else -> AutoPlaylistLine.Filled(songCount, updated)
    }
}

/** One auto playlist as a connected row: the switch, and a status line that replaces the description once it is on. */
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
    onToggle: (Boolean) -> Unit,
    onOpenLastFm: () -> Unit,
    onRetry: () -> Unit,
) {
    val motion = InamiMotion.current
    val haptic = LocalHapticController.current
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
        onClickLabel = if (enabled) "Turn off" else "Turn on",
    ) {
        Box(
            modifier = Modifier
                .size(44.dp)
                .background(iconContainer, MaterialShapes.Cookie9Sided.toShape()),
            contentAlignment = Alignment.Center,
        ) {
            Icon(kind.icon, contentDescription = null, tint = iconColor)
        }
        Column(Modifier.weight(1f)) {
            Text(kind.title, style = MaterialTheme.typography.titleMedium)
            AnimatedContent(
                targetState = status.line(enabled),
                contentKey = { it::class },
                transitionSpec = { fadeIn(motion.effects()) togetherWith fadeOut(motion.fastEffects()) using SizeTransform(clip = false) },
                label = "autoPlaylistStatus",
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
            ) { line ->
                when (line) {
                    AutoPlaylistLine.Off -> SupportingLine(kind.description)
                    AutoPlaylistLine.Updating -> Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        SupportingLine("Updating…")
                        LinearWavyProgressIndicator(modifier = Modifier.fillMaxWidth())
                    }
                    is AutoPlaylistLine.Failed -> Column {
                        SupportingLine("Couldn't update: ${line.message}", color = MaterialTheme.colorScheme.error)
                        TextButton(
                            onClick = {
                                haptic.quickClick()
                                onRetry()
                            },
                            shapes = ButtonDefaults.shapes(),
                            contentPadding = ButtonDefaults.TextButtonWithIconContentPadding,
                        ) {
                            Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                            Text("Try again", modifier = Modifier.padding(start = 6.dp))
                        }
                    }
                    AutoPlaylistLine.Empty -> Column {
                        SupportingLine(kind.emptyHint)
                        if (suggestLastFm) {
                            TextButton(
                                onClick = {
                                    haptic.quickClick()
                                    onOpenLastFm()
                                },
                                shapes = ButtonDefaults.shapes(),
                                contentPadding = ButtonDefaults.TextButtonWithIconContentPadding,
                            ) {
                                Icon(Icons.Rounded.History, contentDescription = null, modifier = Modifier.size(18.dp))
                                Text("Fill it from Last.fm history", modifier = Modifier.padding(start = 6.dp))
                            }
                        }
                    }
                    is AutoPlaylistLine.Filled -> SupportingLine(
                        "${line.songCount} songs · ${
                            DateUtils.getRelativeTimeSpanString(line.updatedAtMs, System.currentTimeMillis(), DateUtils.MINUTE_IN_MILLIS)
                        }",
                    )
                }
            }
        }
        InamiSwitch(checked = enabled, onCheckedChange = null, enabled = loaded)
    }
}

@Composable
private fun SupportingLine(text: String, color: androidx.compose.ui.graphics.Color = MaterialTheme.colorScheme.onSurfaceVariant) {
    Text(text, style = MaterialTheme.typography.bodySmall, color = color)
}

private enum class ExclusionKind(val title: String, val addLabel: String, val emptyLabel: String) {
    ARTISTS("Artists", "Add artist", "No artists left out"),
    GENRES("Genres", "Add genre", "No genres left out"),
}

/** Where an artist and genre exclusion list reads its suggestions and saves its picks. */
interface ExclusionSource {
    val artistSuggestions: StateFlow<List<String>>
    val genreSuggestions: StateFlow<List<String>>

    fun addExclusion(artist: Boolean, value: String)

    fun removeExclusion(artist: Boolean, value: String)
}

@Composable
private fun AutoPlaylistExclusions(artists: Set<String>, genres: Set<String>, viewModel: ExclusionSource) {
    ExclusionChips(
        title = "Leave out",
        description = "Never in auto playlists",
        artists = artists,
        genres = genres,
        source = viewModel,
    )
}

/** Artists and genres to leave out, as removable chips with an add button that opens a searchable picker. */
@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun ExclusionChips(
    title: String,
    description: String,
    artists: Set<String>,
    genres: Set<String>,
    source: ExclusionSource,
) {
    val viewModel = source
    val haptic = LocalHapticController.current
    var picking by remember { mutableStateOf<ExclusionKind?>(null) }
    Column(
        modifier = Modifier.padding(top = 8.dp),
        verticalArrangement = Arrangement.spacedBy(SegmentedListDefaults.Gap),
    ) {
        Text(title, style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(bottom = 2.dp))
        Text(
            description,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(bottom = 6.dp),
        )
        ExclusionKind.entries.forEachIndexed { index, kind ->
            val values = if (kind == ExclusionKind.ARTISTS) artists else genres
            SegmentedListItem(index = index, count = ExclusionKind.entries.size) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(kind.title, style = MaterialTheme.typography.titleMedium)
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        values.sortedBy { it.lowercase() }.forEach { value ->
                            InputChip(
                                selected = true,
                                onClick = {
                                    haptic.quickClick()
                                    viewModel.removeExclusion(kind == ExclusionKind.ARTISTS, value)
                                },
                                label = { Text(value) },
                                trailingIcon = {
                                    Icon(Icons.Rounded.Close, contentDescription = "Stop leaving out $value", modifier = Modifier.size(18.dp))
                                },
                                shape = MaterialTheme.shapes.extraLargeIncreased,
                            )
                        }
                        AssistChip(
                            onClick = {
                                haptic.sectionOpen()
                                picking = kind
                            },
                            label = { Text(kind.addLabel) },
                            leadingIcon = { Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp)) },
                            shape = MaterialTheme.shapes.extraLargeIncreased,
                        )
                    }
                    if (values.isEmpty()) SupportingLine(kind.emptyLabel)
                }
            }
        }
    }
    picking?.let { kind ->
        ExclusionPickerSheet(
            kind = kind,
            excluded = if (kind == ExclusionKind.ARTISTS) artists else genres,
            viewModel = viewModel,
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
                placeholder = { Text(if (artists) "Type an artist" else "Type a genre") },
                leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { if (canAddTyped) pick(typed) }),
                shape = MaterialTheme.shapes.extraLarge,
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
                            if (suggestions.isEmpty()) "Nothing in your library yet, type a name instead." else "No match, keep typing.",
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
                            if (index == 0 && canAddTyped) "Leave out “$value”" else value,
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
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            SwitchRow(
                title = "Mix in online songs",
                subtitle = if (mix.onlineOnly) "Off while Online radio shuffle is on" else "Add fitting online songs",
                checked = mix.enabled && !mix.onlineOnly,
                enabled = state.loaded && !mix.onlineOnly,
                onCheckedChange = viewModel::setOnlineMixEnabled,
            )
            SwitchRow(
                title = "Online radio shuffle",
                subtitle = "Turn the queue into a radio of songs you don't have",
                checked = mix.onlineOnly,
                enabled = state.loaded,
                onCheckedChange = viewModel::setOnlineMixOnlineOnly,
            )
            AnimatedVisibility(
                visible = mix.onlineOnly,
                enter = fadeIn(motion.effects()) + expandVertically(motion.spatial(), expandFrom = Alignment.Top),
                exit = fadeOut(motion.fastEffects()) + shrinkVertically(motion.spatial(), shrinkTowards = Alignment.Top),
            ) {
                SwitchRow(
                    title = "Hold shuffle for Radio",
                    subtitle = "Tap shuffle for Smart shuffle, hold it for the radio",
                    checked = mix.holdToStart,
                    enabled = state.loaded,
                    onCheckedChange = viewModel::setOnlineRadioHoldToStart,
                )
            }
            AnimatedVisibility(
                visible = mix.enabled && !mix.onlineOnly,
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
    Column(
        modifier = Modifier.padding(start = 52.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        AnimatedVisibility(visible = state.offlineMode) {
            MixNotice(Icons.Rounded.CloudOff, "Paused while offline")
        }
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
        MixStepSlider(
            title = "How often",
            value = mix.interval.coerceIn(ONLINE_MIX_INTERVALS.first(), ONLINE_MIX_INTERVALS.last()),
            range = ONLINE_MIX_INTERVALS.first()..ONLINE_MIX_INTERVALS.last(),
            valueLabel = { "Every $it songs" },
            onCommit = viewModel::setOnlineMixInterval,
        )
        MixStepSlider(
            title = "Lined up ahead",
            value = mix.lookahead.coerceIn(ONLINE_MIX_LOOKAHEAD_RANGE),
            range = ONLINE_MIX_LOOKAHEAD_RANGE,
            valueLabel = { if (it == 1) "1 song" else "$it songs" },
            onCommit = viewModel::setOnlineMixLookahead,
        ) { shown ->
            AnimatedVisibility(
                visible = shown > ONLINE_MIX_LOOKAHEAD_WASTEFUL_ABOVE,
                enter = fadeIn(motion.effects()) + expandVertically(motion.spatial(), expandFrom = Alignment.Top),
                exit = fadeOut(motion.fastEffects()) + shrinkVertically(motion.spatial(), shrinkTowards = Alignment.Top),
            ) {
                MixNotice(
                    icon = Icons.Rounded.Warning,
                    text = "Above $ONLINE_MIX_LOOKAHEAD_WASTEFUL_ABOVE wastes requests",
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
        shape = MaterialTheme.shapes.large,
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

/** A stepped slider with its value on the right; the draft holds the thumb until the stored value catches up. */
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
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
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
        shape = MaterialTheme.shapes.extraLargeIncreased,
        label = { Text(label) },
        leadingIcon = if (selected) {
            { Icon(Icons.Rounded.Check, contentDescription = null, modifier = Modifier.size(FilterChipDefaults.IconSize)) }
        } else {
            null
        },
    )
}
