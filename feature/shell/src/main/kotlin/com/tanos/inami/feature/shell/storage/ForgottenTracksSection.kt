package com.tanos.inami.feature.shell.storage

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DeleteForever
import androidx.compose.material.icons.filled.HistoryToggleOff
import androidx.compose.material.icons.filled.Recycling
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material.icons.outlined.Celebration
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.designsystem.component.ArtworkImage
import com.tanos.inami.designsystem.component.InamiConnectedChoiceGroup
import com.tanos.inami.designsystem.component.InamiEmptyState
import com.tanos.inami.designsystem.component.InamiErrorState
import com.tanos.inami.designsystem.component.tabularFigures
import com.tanos.inami.designsystem.theme.badgeShape
import com.tanos.inami.designsystem.theme.cardShape
import com.tanos.inami.designsystem.theme.cardShapes
import com.tanos.inami.designsystem.theme.groupInnerCorner
import com.tanos.inami.designsystem.theme.groupRowShape
import com.tanos.inami.designsystem.theme.partShape
import com.tanos.inami.feature.shell.R
import com.tanos.inami.model.CornerPart
import com.tanos.inami.model.ForgottenReason
import com.tanos.inami.model.ForgottenSort
import com.tanos.inami.model.ForgottenTrack
import com.tanos.inami.model.ForgottenWindow
import com.tanos.inami.provider.ProviderCapability
import com.tanos.inami.provider.ui.LocalProviders

internal enum class ForgottenAction { RECYCLE, DELETE }

internal fun LazyListScope.forgottenTracksItems(
    state: ForgottenUiState,
    onWindow: (ForgottenWindow) -> Unit,
    onSort: (ForgottenSort) -> Unit,
    onIncludePlaylists: (Boolean) -> Unit,
    onOnlyDownloaded: (Boolean) -> Unit,
    onToggle: (Long) -> Unit,
    onSelectAll: () -> Unit,
    onClearSelection: () -> Unit,
    onResetKept: () -> Unit,
    onRetry: () -> Unit,
) {
    item(key = "forgotten-header") {
        ForgottenHeader(
            state = state,
            onWindow = onWindow,
            onSort = onSort,
            onIncludePlaylists = onIncludePlaylists,
            onOnlyDownloaded = onOnlyDownloaded,
            onSelectAll = onSelectAll,
            onClearSelection = onClearSelection,
            modifier = Modifier.padding(bottom = SegmentGap),
        )
    }
    val result = state.result
    when {
        result == null && state.failed -> item(key = "forgotten-error") {
            InamiErrorState(
                message = "Couldn't look through your listening history",
                actionLabel = "Try again",
                onAction = onRetry,
                compact = true,
                modifier = Modifier.fillMaxWidth().padding(vertical = 16.dp),
            )
        }
        result == null -> item(key = "forgotten-loading") {
            Box(Modifier.fillMaxWidth().height(160.dp), contentAlignment = Alignment.Center) { LoadingIndicator() }
        }
        result.tracks.isEmpty() -> item(key = "forgotten-empty") {
            InamiEmptyState(
                message = stringResource(R.string.storage_nothing_forgotten),
                hint = "Every track was heard in the last ${state.query.window.label}",
                icon = Icons.Outlined.Celebration,
                compact = true,
                modifier = Modifier.fillMaxWidth().padding(vertical = 16.dp),
            )
        }
        else -> itemsIndexed(result.tracks, key = { _, track -> "forgotten-${track.songId}" }) { index, track ->
            ForgottenTrackRow(
                track = track,
                selected = track.songId in state.selected,
                first = index == 0,
                last = index == result.tracks.lastIndex,
                onToggle = { onToggle(track.songId) },
                modifier = Modifier.animateItem(),
            )
        }
    }
    if (result != null && (result.protectedCount > 0 || result.keptCount > 0)) {
        item(key = "forgotten-footer") { ForgottenFooter(result.protectedCount, result.keptCount, onResetKept) }
    }
}

@Composable
private fun ForgottenHeader(
    state: ForgottenUiState,
    onWindow: (ForgottenWindow) -> Unit,
    onSort: (ForgottenSort) -> Unit,
    onIncludePlaylists: (Boolean) -> Unit,
    onOnlyDownloaded: (Boolean) -> Unit,
    onSelectAll: () -> Unit,
    onClearSelection: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val haptic = LocalHapticController.current
    val result = state.result
    SectionCard(
        title = stringResource(R.string.storage_forgotten_tracks),
        subtitle = stringResource(R.string.storage_songs_with_no_plays_streams_scrobbles_or, state.query.window.label),
        icon = Icons.Filled.HistoryToggleOff,
        iconShape = MaterialShapes.Ghostish.toShape(),
        iconContainer = MaterialTheme.colorScheme.tertiaryContainer,
        iconTint = MaterialTheme.colorScheme.onTertiaryContainer,
        modifier = modifier,
    ) {
        InamiConnectedChoiceGroup(
            options = ForgottenWindow.entries,
            selected = state.query.window,
            onSelect = onWindow,
            label = { it.label },
            modifier = Modifier.fillMaxWidth(),
        )
        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            ForgottenSort.entries.forEach { sort ->
                FilterChip(
                    selected = state.query.sort == sort,
                    onClick = { haptic.quickClick(); onSort(sort) },
                    label = { Text(sort.label()) },
                    shape = cardShapes.extraLargeIncreased,
                )
            }
            FilterChip(
                selected = state.query.includePlaylistTracks,
                onClick = { haptic.toggleSwitch(); onIncludePlaylists(!state.query.includePlaylistTracks) },
                label = { Text(stringResource(R.string.storage_playlist_songs)) },
                leadingIcon = checkIcon(state.query.includePlaylistTracks),
                shape = cardShapes.extraLargeIncreased,
            )
            if (LocalProviders.current.supports(ProviderCapability.DOWNLOAD)) {
                FilterChip(
                    selected = state.query.onlyDownloadedByInami,
                    onClick = { haptic.toggleSwitch(); onOnlyDownloaded(!state.query.onlyDownloadedByInami) },
                    label = { Text(stringResource(R.string.storage_only_inami_downloads)) },
                    leadingIcon = checkIcon(state.query.onlyDownloadedByInami),
                    shape = cardShapes.extraLargeIncreased,
                )
            }
        }
        if (result != null) {
            SignalSources(lastFm = result.lastFmLinked, lastFmPartial = result.lastFmPartial, telemetry = result.telemetryUsed)
        }
        if (result != null && result.tracks.isNotEmpty()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(
                        "${songCount(result.tracks.size)} · ${formatBytes(context, result.totalBytes)}",
                        style = MaterialTheme.typography.titleMediumEmphasized.tabularFigures(),
                    )
                    Text(
                        stringResource(R.string.storage_could_leave_your_phone),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (state.loading) LoadingIndicator(Modifier.size(32.dp))
                val allSelected = state.selected.size == result.tracks.size
                TextButton(
                    onClick = {
                        haptic.quickClick()
                        if (allSelected) onClearSelection() else onSelectAll()
                    },
                    shapes = ButtonDefaults.shapes(),
                ) { Text(if (allSelected) stringResource(R.string.shell_select_none) else stringResource(R.string.shell_select_all)) }
            }
        }
    }
}

@Composable
private fun checkIcon(selected: Boolean): (@Composable () -> Unit)? =
    if (selected) {
        { Icon(Icons.Filled.Check, contentDescription = null, modifier = Modifier.size(FilterChipDefaults.IconSize)) }
    } else {
        null
    }

@Composable
private fun SignalSources(lastFm: Boolean, lastFmPartial: Boolean, telemetry: Boolean) {
    val colors = MaterialTheme.colorScheme
    Row(
        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(stringResource(R.string.storage_signals), style = MaterialTheme.typography.labelMedium, color = colors.onSurfaceVariant)
        SignalPill(stringResource(R.string.storage_plays), true)
        SignalPill(stringResource(R.string.storage_streams), true)
        SignalPill(if (lastFm && lastFmPartial) stringResource(R.string.storage_last_fm_partial) else stringResource(R.string.shell_last_fm), lastFm)
        SignalPill(stringResource(R.string.shell_listening_stats), telemetry)
    }
}

@Composable
private fun SignalPill(label: String, active: Boolean) {
    val colors = MaterialTheme.colorScheme
    Surface(
        shape = badgeShape,
        color = if (active) colors.secondaryContainer else colors.surfaceContainerHighest,
        contentColor = if (active) colors.onSecondaryContainer else colors.onSurfaceVariant,
        modifier = Modifier.semantics { stateDescription = if (active) "Used" else "Not available" },
    ) {
        Row(
            Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Icon(if (active) Icons.Filled.Check else Icons.Filled.Close, contentDescription = null, modifier = Modifier.size(14.dp))
            Text(label, style = MaterialTheme.typography.labelMedium)
        }
    }
}

@Composable
private fun ForgottenTrackRow(
    track: ForgottenTrack,
    selected: Boolean,
    first: Boolean,
    last: Boolean,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val haptic = LocalHapticController.current
    val colors = MaterialTheme.colorScheme
    val motion = InamiMotion.current
    val nowSec = remember { System.currentTimeMillis() / 1_000L }
    val inner by animateDpAsState(groupInnerCorner(selected, pressedStandard = 18.dp), motion.fastSpatial(), label = "forgottenRowCorner")
    val rowShape = groupRowShape(first, last, inner)
    val reason = track.reasons.first()
    val sourceSuffix = track.lastActiveSource?.takeIf { reason is ForgottenReason.LastActive }?.let { " · ${it.label()}" }.orEmpty()
    Surface(
        shape = rowShape,
        color = if (selected) colors.secondaryContainer else colors.surfaceContainer,
        modifier = modifier
            .fillMaxWidth()
            .padding(bottom = if (last) SectionGap else SegmentGap)
            .clip(rowShape)
            .toggleable(value = selected, role = Role.Checkbox) {
                haptic.quickClick()
                onToggle()
            },
    ) {
        Row(
            Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(Modifier.size(52.dp), contentAlignment = Alignment.Center) {
                ArtworkImage(
                    model = track.artworkUri,
                    contentDescription = null,
                    shape = partShape(CornerPart.LIST_COVER, 12.dp),
                    requestSizePx = 156,
                    modifier = Modifier.fillMaxSize(),
                )
                SelectedBadge(selected)
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(track.title, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    track.artist,
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    reason.text(nowSec) + sourceSuffix,
                    style = MaterialTheme.typography.labelMedium,
                    color = colors.tertiary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                val tags = buildList {
                    track.reasons.drop(1).forEach { add(it.text(nowSec)) }
                    if (track.playlistCount > 0) add(if (track.playlistCount == 1) stringResource(R.string.storage_in_a_playlist) else stringResource(R.string.storage_in_playlists, track.playlistCount))
                    if (track.downloadedByInami) add(stringResource(R.string.storage_downloaded_by_inami))
                    if (track.scrobbles > 0) add("${track.scrobbles} scrobbles")
                }
                if (tags.isNotEmpty()) {
                    Text(
                        tags.joinToString(" · "),
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            Column(horizontalAlignment = Alignment.End) {
                Text(formatBytes(context, track.sizeBytes), style = MaterialTheme.typography.labelLarge.tabularFigures())
                Text(mimeLabel(track.mimeType), style = MaterialTheme.typography.labelSmall, color = colors.onSurfaceVariant)
            }
            Checkbox(checked = selected, onCheckedChange = null)
        }
    }
}

@Composable
private fun SelectedBadge(selected: Boolean) {
    val motion = InamiMotion.current
    val colors = MaterialTheme.colorScheme
    AnimatedVisibility(
        visible = selected,
        enter = fadeIn(motion.fastEffects()) + scaleIn(motion.fastSpatial(), initialScale = 0.6f),
        exit = fadeOut(motion.fastEffects()) + scaleOut(motion.fastSpatial(), targetScale = 0.6f),
    ) {
        Surface(
            shape = MaterialShapes.Cookie9Sided.toShape(),
            color = colors.primary,
            contentColor = colors.onPrimary,
            modifier = Modifier.size(40.dp),
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(Icons.Filled.Check, contentDescription = null, modifier = Modifier.size(22.dp))
            }
        }
    }
}

@Composable
private fun ForgottenFooter(protectedCount: Int, keptCount: Int, onResetKept: () -> Unit) {
    val haptic = LocalHapticController.current
    Column(
        Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        if (protectedCount > 0) {
            Text(
                stringResource(R.string.storage_you_liked_here_or_loved_on_last, songCount(protectedCount)),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (keptCount > 0) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    stringResource(R.string.storage_kept_on_purpose, songCount(keptCount)),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f),
                )
                TextButton(onClick = { haptic.quickClick(); onResetKept() }, shapes = ButtonDefaults.shapes()) {
                    Text(stringResource(R.string.storage_show_them_again))
                }
            }
        }
    }
}

@Composable
internal fun ForgottenSelectionBar(
    visible: Boolean,
    state: ForgottenUiState,
    binEnabled: Boolean,
    onKeep: () -> Unit,
    onRecycle: () -> Unit,
    onDelete: () -> Unit,
    onClear: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val haptic = LocalHapticController.current
    val motion = InamiMotion.current
    val colors = MaterialTheme.colorScheme
    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(motion.effects()) + slideInVertically(motion.spatial()) { it },
        exit = fadeOut(motion.fastEffects()) + slideOutVertically(motion.fastSpatial()) { it },
        modifier = modifier,
    ) {
        Surface(
            shape = cardShape(28.dp),
            color = colors.surfaceContainerHighest,
            shadowElevation = 6.dp,
            modifier = Modifier.widthIn(max = 640.dp).fillMaxWidth(),
        ) {
            Row(
                Modifier.padding(start = 4.dp, end = 10.dp, top = 8.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                IconButton(onClick = { haptic.quickClick(); onClear() }, shapes = IconButtonDefaults.shapes()) {
                    Icon(Icons.Filled.Close, contentDescription = stringResource(R.string.storage_clear_selection))
                }
                Column(Modifier.weight(1f)) {
                    Text(
                        "${state.selected.size} selected",
                        style = MaterialTheme.typography.titleSmallEmphasized.tabularFigures(),
                        maxLines = 1,
                    )
                    Text(
                        formatBytes(context, state.selectedBytes),
                        style = MaterialTheme.typography.labelMedium.tabularFigures(),
                        color = colors.onSurfaceVariant,
                    )
                }
                if (state.busy) {
                    LoadingIndicator(Modifier.size(40.dp))
                } else {
                    TextButton(onClick = { haptic.quickClick(); onKeep() }, shapes = ButtonDefaults.shapes()) { Text(stringResource(R.string.shell_keep)) }
                    if (binEnabled) {
                        FilledTonalButton(onClick = { haptic.quickClick(); onRecycle() }, shapes = ButtonDefaults.shapes()) {
                            Icon(Icons.Filled.Recycling, contentDescription = null, modifier = Modifier.size(ButtonDefaults.IconSize))
                        }
                    }
                    Button(
                        onClick = { haptic.quickClick(); onDelete() },
                        shapes = ButtonDefaults.shapes(),
                        colors = ButtonDefaults.buttonColors(containerColor = colors.error, contentColor = colors.onError),
                    ) {
                        Icon(Icons.Filled.DeleteForever, contentDescription = stringResource(R.string.storage_delete_from_device), modifier = Modifier.size(ButtonDefaults.IconSize))
                    }
                }
            }
        }
    }
}

@Composable
internal fun ForgottenActionDialog(
    action: ForgottenAction,
    state: ForgottenUiState,
    binEnabled: Boolean,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val haptic = LocalHapticController.current
    val colors = MaterialTheme.colorScheme
    val tracks = remember(state.result, state.selected) {
        state.result?.tracks?.filter { it.songId in state.selected }.orEmpty()
    }
    val permanent = action == ForgottenAction.DELETE || !binEnabled
    var acknowledged by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(permanent) { if (permanent) haptic.elasticBounce() else haptic.sectionOpen() }
    val size = formatBytes(context, tracks.sumOf { it.sizeBytes })
    val inPlaylists = tracks.count { it.playlistCount > 0 }
    val downloaded = tracks.count { it.downloadedByInami }
    val wellLoved = tracks.count { it.scrobbles >= HEAVY_SCROBBLES || it.completedPlays >= HEAVY_SCROBBLES }
    val warnings = buildList {
        if (inPlaylists > 0) add(stringResource(R.string.storage_in_playlists_and_will_leave_them, inPlaylists, if (inPlaylists == 1) "is" else "are"))
        if (downloaded > 0) add(stringResource(R.string.storage_came_from_inami_downloads_getting_them, downloaded))
        if (wellLoved > 0) add(stringResource(R.string.storage_used_to_be_heavy_rotation_with_or, wellLoved, HEAVY_SCROBBLES))
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = {
            Icon(
                if (permanent) Icons.Filled.Warning else Icons.Filled.Recycling,
                contentDescription = null,
                tint = if (permanent) colors.error else colors.secondary,
            )
        },
        title = {
            Text(
                if (permanent) stringResource(R.string.storage_delete_from_your_phone, songCount(tracks.size))
                else stringResource(R.string.storage_move_to_the_recycling_bin, songCount(tracks.size)),
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    if (permanent) {
                        stringResource(R.string.storage_of_music_will_be_deleted_for_good, size)
                    } else {
                        stringResource(R.string.storage_they_leave_your_library_now_and_stay, size)
                    },
                    style = MaterialTheme.typography.bodyMedium,
                )
                warnings.forEach { warning ->
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Filled.Warning, contentDescription = null, tint = colors.tertiary, modifier = Modifier.size(18.dp))
                        Text(warning, style = MaterialTheme.typography.bodySmall)
                    }
                }
                if (permanent) {
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clip(SectionTileShape)
                            .toggleable(value = acknowledged, role = Role.Checkbox) {
                                haptic.toggleSwitch()
                                acknowledged = it
                            },
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Checkbox(checked = acknowledged, onCheckedChange = null)
                        Text(stringResource(R.string.storage_i_understand_this_cant_be_undone), style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { haptic.successPulse(); onConfirm() },
                enabled = tracks.isNotEmpty() && (!permanent || acknowledged),
                shapes = ButtonDefaults.shapes(),
                colors = if (permanent) {
                    ButtonDefaults.buttonColors(containerColor = colors.error, contentColor = colors.onError)
                } else {
                    ButtonDefaults.buttonColors()
                },
            ) { Text(if (permanent) stringResource(R.string.shell_delete) else stringResource(R.string.storage_move_to_bin)) }
        },
        dismissButton = {
            TextButton(onClick = { haptic.quickClick(); onDismiss() }, shapes = ButtonDefaults.shapes()) { Text(stringResource(R.string.shell_cancel)) }
        },
    )
}

private fun ForgottenSort.label(): String = when (this) {
    ForgottenSort.LARGEST -> "Largest"
    ForgottenSort.OLDEST -> "Longest ago"
    ForgottenSort.NAME -> "A–Z"
}

internal val SegmentGap = 3.dp
internal val SectionGap = 16.dp
private const val HEAVY_SCROBBLES = 20
