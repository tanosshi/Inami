package com.tanos.inami.feature.shell.storage

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DeleteForever
import androidx.compose.material.icons.filled.Recycling
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material.icons.outlined.Celebration
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.designsystem.component.ArtworkImage
import com.tanos.inami.designsystem.component.InamiCheckRow
import com.tanos.inami.designsystem.component.InamiEmptyState
import com.tanos.inami.designsystem.component.InamiErrorState
import com.tanos.inami.designsystem.component.InamiTooltip
import com.tanos.inami.designsystem.component.tabularFigures
import com.tanos.inami.designsystem.theme.cardShape
import com.tanos.inami.designsystem.theme.partShape
import com.tanos.inami.feature.shell.R
import com.tanos.inami.model.CornerPart
import com.tanos.inami.model.ForgottenSort
import com.tanos.inami.model.ForgottenTrack
import com.tanos.inami.model.ForgottenTracksResult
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
            canFilterDownloads = LocalProviders.current.supports(ProviderCapability.DOWNLOAD),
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
                index = index,
                count = result.tracks.size,
                onToggle = { onToggle(track.songId) },
                modifier = Modifier.animateItem(),
            )
        }
    }
    if (result != null) {
        item(key = "forgotten-footer") { ForgottenFooter(result, onResetKept) }
    }
}

@Composable
private fun ForgottenTrackRow(
    track: ForgottenTrack,
    selected: Boolean,
    index: Int,
    count: Int,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val nowSec = remember { System.currentTimeMillis() / 1_000L }
    InamiCheckRow(
        index = index,
        count = count,
        title = track.title,
        detail = listOf(track.artist, track.reasons.first().text(nowSec)).filter(String::isNotBlank).joinToString(" · "),
        checked = selected,
        onCheckedChange = { onToggle() },
        containerColor = MaterialTheme.colorScheme.surfaceContainer,
        modifier = modifier.padding(bottom = if (index == count - 1) SectionGap else SegmentGap),
        leading = {
            ArtworkImage(
                model = track.artworkUri,
                contentDescription = null,
                shape = partShape(CornerPart.LIST_COVER, 12.dp),
                requestSizePx = 156,
                modifier = Modifier.size(48.dp),
            )
        },
        trailing = { Text(formatBytes(context, track.sizeBytes), style = MaterialTheme.typography.labelLarge.tabularFigures()) },
    )
}

@Composable
private fun ForgottenFooter(result: ForgottenTracksResult, onResetKept: () -> Unit) {
    val protectedCount = result.protectedCount
    val keptCount = result.keptCount
    val haptic = LocalHapticController.current
    Column(
        Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text(
            stringResource(
                when {
                    result.lastFmPartial -> R.string.storage_judged_by_last_fm_partly
                    result.lastFmLinked -> R.string.storage_judged_by_last_fm
                    else -> R.string.storage_judged_by_plays_here
                },
            ),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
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
            shape = cardShape(32.dp),
            color = colors.surfaceContainerHighest,
            shadowElevation = 6.dp,
            modifier = Modifier.widthIn(max = 640.dp).fillMaxWidth(),
        ) {
            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    val clearLabel = stringResource(R.string.storage_clear_selection)
                    InamiTooltip(clearLabel) {
                        IconButton(onClick = { haptic.quickClick(); onClear() }, shapes = IconButtonDefaults.shapes()) {
                            Icon(Icons.Filled.Close, contentDescription = clearLabel)
                        }
                    }
                    Text(
                        "${songCount(state.selected.size)} · ${formatBytes(context, state.selectedBytes)}",
                        style = MaterialTheme.typography.titleSmallEmphasized.tabularFigures(),
                        maxLines = 1,
                        modifier = Modifier.weight(1f),
                    )
                    if (binEnabled) {
                        val deleteLabel = stringResource(R.string.storage_delete_from_device)
                        InamiTooltip(deleteLabel) {
                            IconButton(
                                onClick = { haptic.quickClick(); onDelete() },
                                enabled = !state.busy,
                                shapes = IconButtonDefaults.shapes(),
                                colors = IconButtonDefaults.iconButtonColors(contentColor = colors.error),
                            ) { Icon(Icons.Filled.DeleteForever, contentDescription = deleteLabel) }
                        }
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Button(
                        onClick = { haptic.quickClick(); if (binEnabled) onRecycle() else onDelete() },
                        enabled = !state.busy,
                        shapes = ButtonDefaults.shapes(),
                        colors = if (binEnabled) {
                            ButtonDefaults.buttonColors()
                        } else {
                            ButtonDefaults.buttonColors(containerColor = colors.error, contentColor = colors.onError)
                        },
                        modifier = Modifier.weight(1f),
                    ) {
                        if (state.busy) {
                            LoadingIndicator(Modifier.size(24.dp))
                        } else {
                            Text(
                                stringResource(
                                    if (binEnabled) R.string.storage_move_n_to_recycling_bin else R.string.storage_delete_n,
                                    state.selected.size,
                                ),
                                textAlign = TextAlign.Center,
                            )
                        }
                    }
                    FilledTonalButton(onClick = { haptic.quickClick(); onKeep() }, enabled = !state.busy, shapes = ButtonDefaults.shapes()) {
                        Text(stringResource(R.string.shell_keep))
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

internal val SegmentGap = 3.dp
internal val SectionGap = 16.dp
private const val HEAVY_SCROBBLES = 20
