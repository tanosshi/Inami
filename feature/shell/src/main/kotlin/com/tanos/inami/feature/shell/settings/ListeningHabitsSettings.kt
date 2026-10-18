package com.tanos.inami.feature.shell.settings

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
                    "Sorts by what you usually play at this time of day. Either source below is enough.",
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
                "${HabitDataReadiness.MIN_LOCAL_PLAYS} plays. Local files and YouTube Music streams both count " +
                "once you listen past 30 seconds.",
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
        "Connect Last.fm, then download your history so years of scrobbles count right away.",
        "Connect Last.fm",
        LastFmFix.OPEN_SETTINGS,
    )
    LastFmHabitSource.TRACKING_OFF -> LastFmGuidance(
        "Last.fm tracking is turned off in Networking, so your scrobble history isn't used.",
        "Turn on tracking",
        LastFmFix.ENABLE_TRACKING,
    )
    LastFmHabitSource.HABITS_HIDDEN -> LastFmGuidance(
        "Listening habits is switched off in Last.fm's data sources.",
        "Use for listening habits",
        LastFmFix.SHOW_LISTENING_HABITS,
    )
    LastFmHabitSource.HISTORY_MISSING -> LastFmGuidance(
        "Your full Last.fm history isn't downloaded yet. Download it in Last.fm settings.",
        "Download history",
        LastFmFix.OPEN_SETTINGS,
    )
    LastFmHabitSource.HISTORY_DOWNLOADING -> LastFmGuidance(
        "Your Last.fm history is downloading. It counts as soon as it finishes.",
        "View progress",
        LastFmFix.OPEN_SETTINGS,
    )
    LastFmHabitSource.NO_MATCHES -> LastFmGuidance(
        "None of your scrobbled songs match songs in your library yet. Add the music you listen to most.",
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
        subtitle = "Songs you skip in the first 30 seconds rank lower in Most played, Usually played now, " +
            "Smart Shuffle and auto playlists. Adds a Skip rate sort.",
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
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("Auto playlists", style = MaterialTheme.typography.titleSmall)
        Text(
            "Made from your plays and Last.fm history, updated daily.",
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
                    AutoPlaylistStatusLine(
                        kind = kind,
                        status = status,
                        suggestLastFm = kind.usesLastFmHistory && readiness != null && !lastFmHistoryActive,
                        onOpenLastFm = onOpenLastFm,
                        onRetry = { viewModel.refreshAutoPlaylist(kind) },
                    )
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
        Text(
            "Edits to these playlists are replaced on each update.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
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
    data object Updating : AutoPlaylistLine
    data class Failed(val message: String) : AutoPlaylistLine
    data object Empty : AutoPlaylistLine
    data class Filled(val songCount: Int, val updatedAtMs: Long) : AutoPlaylistLine
}

private fun AutoPlaylistStatus.line(): AutoPlaylistLine {
    val updated = updatedAtMs
    return when {
        refreshing || updated == null -> AutoPlaylistLine.Updating
        failure != null -> AutoPlaylistLine.Failed(failure.orEmpty())
        songCount == 0 -> AutoPlaylistLine.Empty
        else -> AutoPlaylistLine.Filled(songCount, updated)
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun AutoPlaylistStatusLine(
    kind: AutoPlaylistKind,
    status: AutoPlaylistStatus,
    suggestLastFm: Boolean,
    onOpenLastFm: () -> Unit,
    onRetry: () -> Unit,
) {
    val motion = InamiMotion.current
    val haptic = LocalHapticController.current
    AnimatedContent(
        targetState = status.line(),
        contentKey = { it::class },
        transitionSpec = { fadeIn(motion.effects()) togetherWith fadeOut(motion.fastEffects()) using SizeTransform(clip = false) },
        label = "autoPlaylistStatus",
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 6.dp, bottom = 4.dp)
            .semantics { liveRegion = LiveRegionMode.Polite },
    ) { line ->
        when (line) {
            AutoPlaylistLine.Updating -> Column(
                modifier = Modifier.padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text("Updating…", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                LinearWavyProgressIndicator(modifier = Modifier.fillMaxWidth())
            }
            is AutoPlaylistLine.Failed -> Row(
                modifier = Modifier.padding(horizontal = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(
                    "Couldn't update: ${line.message}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.weight(1f),
                )
                OutlinedButton(
                    onClick = {
                        haptic.quickClick()
                        onRetry()
                    },
                    shapes = ButtonDefaults.shapes(),
                ) { Text("Retry") }
            }
            AutoPlaylistLine.Empty -> AutoPlaylistEmptyCard(kind, suggestLastFm, onOpenLastFm)
            is AutoPlaylistLine.Filled -> Row(
                modifier = Modifier.padding(horizontal = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(
                    Icons.Rounded.CheckCircle,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(16.dp),
                )
                Text(
                    "${line.songCount} songs · updated ${
                        DateUtils.getRelativeTimeSpanString(line.updatedAtMs, System.currentTimeMillis(), DateUtils.MINUTE_IN_MILLIS)
                    }",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun AutoPlaylistEmptyCard(kind: AutoPlaylistKind, suggestLastFm: Boolean, onOpenLastFm: () -> Unit) {
    val haptic = LocalHapticController.current
    Surface(
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .background(MaterialTheme.colorScheme.secondaryContainer, MaterialShapes.Cookie9Sided.toShape()),
                contentAlignment = Alignment.Center,
            ) {
                Icon(kind.icon, contentDescription = null, tint = MaterialTheme.colorScheme.onSecondaryContainer)
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text("Nothing here yet", style = MaterialTheme.typography.titleSmall)
                Text(kind.emptyHint, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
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
                subtitle = "Lines up online songs that fit what you're playing",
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
    val motion = InamiMotion.current
    val mix = state.habits.onlineMix
    Column(
        modifier = Modifier.padding(start = 52.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        AnimatedVisibility(visible = state.offlineMode) {
            MixNotice(Icons.Rounded.CloudOff, "Paused while offline mode is on")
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
                    text = "More than $ONLINE_MIX_LOOKAHEAD_WASTEFUL_ABOVE wastes network calls on songs you may skip past",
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
        shape = RoundedCornerShape(16.dp),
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
        shape = RoundedCornerShape(32.dp),
        label = { Text(label) },
        leadingIcon = if (selected) {
            { Icon(Icons.Rounded.Check, contentDescription = null, modifier = Modifier.size(FilterChipDefaults.IconSize)) }
        } else {
            null
        },
    )
}
