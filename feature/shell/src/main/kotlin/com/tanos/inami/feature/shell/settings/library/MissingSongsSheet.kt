package com.tanos.inami.feature.shell.settings.library

import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.PlaylistRemove
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularWavyProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.tanos.inami.data.MissingSong
import com.tanos.inami.data.MissingSongRecoveryState
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.designsystem.component.InamiTooltip
import com.tanos.inami.designsystem.component.ModalBottomSheet
import com.tanos.inami.designsystem.component.SegmentedListDefaults
import com.tanos.inami.designsystem.component.SegmentedListItem
import com.tanos.inami.designsystem.component.rememberModalBottomSheetState
import com.tanos.inami.feature.shell.R
import com.tanos.inami.feature.shell.settings.songinfo.CardActions
import com.tanos.inami.feature.shell.settings.songinfo.PrimaryButton
import com.tanos.inami.feature.shell.settings.songinfo.SongCover
import com.tanos.inami.feature.shell.settings.songinfo.TonalButton
import com.tanos.inami.feature.shell.settings.songinfo.grouped
import com.tanos.inami.model.Song

/** Playlist songs without a file. A scan finds the ones that came back; the rest can be fetched again or let go. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun MissingSongsSheet(
    total: Int,
    songs: List<MissingSong>?,
    recoveries: Map<Long, MissingSongRecoveryState>,
    onScan: () -> Unit,
    onFindAgain: (Song) -> Unit,
    onRemoveAll: () -> Unit,
    onDismiss: () -> Unit,
) {
    LaunchedEffect(total) { if (total == 0) onDismiss() }
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        MissingSongs(total, songs, recoveries, onScan = { onScan(); onDismiss() }, onFindAgain, onRemoveAll)
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun MissingSongs(
    total: Int,
    songs: List<MissingSong>?,
    recoveries: Map<Long, MissingSongRecoveryState>,
    onScan: () -> Unit,
    onFindAgain: (Song) -> Unit,
    onRemoveAll: () -> Unit,
) {
    var confirming by rememberSaveable { mutableStateOf(false) }
    LazyColumn(
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 32.dp),
        verticalArrangement = Arrangement.spacedBy(SegmentedListDefaults.Gap),
    ) {
        item(key = "head") {
            Column(Modifier.padding(start = 8.dp, end = 8.dp, bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    pluralStringResource(R.plurals.library_missing_title, total, total.grouped()),
                    style = MaterialTheme.typography.headlineSmallEmphasized,
                    modifier = Modifier.semantics { heading() },
                )
                Text(
                    stringResource(R.string.library_missing_help),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                CardActions {
                    PrimaryButton(stringResource(R.string.library_scan_now), onScan)
                    TonalButton(stringResource(R.string.library_take_all_out), { confirming = true }, Icons.Rounded.PlaylistRemove)
                }
            }
        }
        if (songs == null) {
            item(key = "loading") { Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) { LoadingIndicator() } }
        } else {
            itemsIndexed(songs, key = { _, it -> it.song.id }) { index, missing ->
                MissingRow(missing, recoveries[missing.song.id], index, songs.size, Modifier.animateItem()) { onFindAgain(missing.song) }
            }
            if (total > songs.size) {
                item(key = "more") {
                    val more = total - songs.size
                    Text(
                        pluralStringResource(R.plurals.library_and_more, more, more.grouped()),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 12.dp),
                    )
                }
            }
        }
    }
    if (confirming) {
        RemoveDialog(total, onConfirm = { confirming = false; onRemoveAll() }, onDismiss = { confirming = false })
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun MissingRow(
    missing: MissingSong,
    recovery: MissingSongRecoveryState?,
    index: Int,
    count: Int,
    modifier: Modifier,
    onFindAgain: () -> Unit,
) {
    val haptic = LocalHapticController.current
    val colors = MaterialTheme.colorScheme
    SegmentedListItem(index, count, modifier, containerColor = colors.surfaceContainerHigh) {
        SongCover(missing.song)
        Column(Modifier.weight(1f).semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite }) {
            Text(missing.song.title, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                recovery?.told() ?: stringResource(R.string.library_missing_row, missing.song.artist, missing.playlists),
                style = MaterialTheme.typography.bodyMedium,
                color = if (recovery is MissingSongRecoveryState.Failed) colors.error else colors.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
        AnimatedContent(
            targetState = recovery != null && recovery !is MissingSongRecoveryState.Failed,
            transitionSpec = InamiMotion.current.crossfade(),
            label = "missingAction",
        ) { busy ->
            Box(Modifier.size(48.dp), contentAlignment = Alignment.Center) {
                val progress = (recovery as? MissingSongRecoveryState.Downloading)?.progress
                when {
                    busy && progress != null -> CircularWavyProgressIndicator(progress = { progress }, modifier = Modifier.size(32.dp))
                    busy -> LoadingIndicator(Modifier.size(40.dp))
                    else -> {
                        val label = stringResource(R.string.library_find_again)
                        InamiTooltip(label) {
                            IconButton(onClick = { haptic.quickClick(); onFindAgain() }, shapes = IconButtonDefaults.shapes()) {
                                Icon(Icons.Rounded.Search, contentDescription = label)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MissingSongRecoveryState.told(): String = when (this) {
    MissingSongRecoveryState.Searching -> stringResource(R.string.library_recovery_looking)
    is MissingSongRecoveryState.Downloading -> stringResource(R.string.library_recovery_downloading)
    MissingSongRecoveryState.Adding -> stringResource(R.string.library_recovery_adding)
    is MissingSongRecoveryState.Failed -> reason
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun RemoveDialog(total: Int, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    val haptic = LocalHapticController.current
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.Rounded.PlaylistRemove, contentDescription = null) },
        title = { Text(stringResource(R.string.library_take_out_title)) },
        text = { Text(pluralStringResource(R.plurals.library_take_out_text, total, total.grouped())) },
        confirmButton = {
            Button(onClick = { haptic.quickClick(); onConfirm() }, shapes = ButtonDefaults.shapes()) { Text(stringResource(R.string.library_take_out)) }
        },
        dismissButton = {
            TextButton(onClick = { haptic.quickClick(); onDismiss() }, shapes = ButtonDefaults.shapes()) { Text(stringResource(R.string.storage_keep_them)) }
        },
    )
}
