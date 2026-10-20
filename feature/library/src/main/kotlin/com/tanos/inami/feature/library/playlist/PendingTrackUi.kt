package com.tanos.inami.feature.library.playlist

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CloudSync
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Replay
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import com.tanos.inami.data.CrossSyncRetry
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.designsystem.component.ArtworkImage
import com.tanos.inami.designsystem.component.InamiArtworkShapes
import com.tanos.inami.designsystem.component.InamiConnectedChoiceGroup
import com.tanos.inami.feature.library.browse.SelectionRun
import com.tanos.inami.feature.library.browse.animateSelectionRunCorners
import com.tanos.inami.model.DownloadState
import kotlin.math.roundToInt

/** A download that ended without a song: retry and remove apply; play, share and add to playlist don't. */
internal val PendingPlaylistTrackItem.isStopped: Boolean
    get() = when (downloadState) {
        is DownloadState.Failed, is DownloadState.WaitingForPermission, DownloadState.Cancelled -> true
        else -> false
    }

internal val PendingPlaylistTrackItem.failureReason: String
    get() = when (val state = downloadState) {
        is DownloadState.Failed -> state.reason
        is DownloadState.WaitingForPermission -> state.reason
        DownloadState.Cancelled -> "Download cancelled"
        else -> pending.errorReason ?: "Download failed"
    }

/** An upload YouTube removed or blocked will never download again; another copy is the useful first choice. */
internal fun PendingPlaylistTrackItem.sourceLooksGone(): Boolean {
    val reason = failureReason.lowercase()
    return listOf("unavailable", "not available", "private video", "has been removed", "no other copy").any(reason::contains)
}

@Composable
internal fun PendingTrackRow(
    index: Int,
    item: PendingPlaylistTrackItem,
    showCover: Boolean,
    selected: Boolean,
    selectionRun: SelectionRun,
    onClick: () -> Unit,
    onOptions: () -> Unit,
    onRetry: () -> Unit,
    onRemove: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val track = item.pending.remoteTrack
    val stopped = item.isStopped
    val corners = animateSelectionRunCorners(
        run = if (selected && selectionRun == SelectionRun.NONE) SelectionRun.SINGLE else selectionRun,
        restingCorner = PlaylistRowCorner,
    )
    val highlightColor by animateColorAsState(
        targetValue = if (selected) MaterialTheme.colorScheme.secondaryContainer else Color.Transparent,
        animationSpec = InamiMotion.current.effects(),
        label = "pending row highlight",
    )
    val errorColor = MaterialTheme.colorScheme.error
    val actionColor = MaterialTheme.colorScheme.primary
    val progressColor = MaterialTheme.colorScheme.primary
    val subtitle = buildAnnotatedString {
        append(track.artist ?: "YouTube Music")
        append(" · ")
        when (val state = item.downloadState) {
            DownloadState.Queued -> withStyle(SpanStyle(color = progressColor)) { append("Waiting") }
            is DownloadState.Running -> withStyle(SpanStyle(color = progressColor)) {
                append("Downloading ${(state.progress.coerceIn(0f, 1f) * 100).roundToInt()}%")
            }
            is DownloadState.Completed -> withStyle(SpanStyle(color = progressColor)) { append("Adding") }
            else -> withStyle(SpanStyle(color = errorColor, fontWeight = FontWeight.SemiBold)) { append("ERROR") }
        }
    }
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp, vertical = 1.dp)
            .graphicsLayer {
                shape = corners.shape()
                clip = true
            }
            .background(highlightColor)
            .semantics {
                this.selected = selected
                stateDescription = if (stopped) "Download failed: ${item.failureReason}" else "Downloading"
            }
            .combinedClickable(role = Role.Button, onClick = onClick, onLongClick = onOptions)
            .padding(start = 8.dp, end = 6.dp, top = 9.dp, bottom = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.width(if (showCover) 62.dp else 44.dp), contentAlignment = Alignment.CenterStart) {
            if (showCover) {
                ArtworkImage(
                    model = track.thumbnailUrl,
                    contentDescription = null,
                    modifier = Modifier
                        .size(50.dp)
                        .graphicsLayer { alpha = if (stopped) 0.55f else 1f },
                    shape = InamiArtworkShapes.thumbnail,
                )
            } else {
                Box(Modifier.width(44.dp), contentAlignment = Alignment.Center) {
                    Text(text = (index + 1).toString(), color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
        Column(Modifier.weight(1f)) {
            Text(
                text = track.title,
                style = MaterialTheme.typography.titleMedium,
                color = if (stopped) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                if (stopped) {
                    Text(
                        text = " · ",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        text = "REMOVE",
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.SemiBold,
                        color = actionColor,
                        maxLines = 1,
                        modifier = Modifier
                            .semantics { stateDescription = "Remove ${track.title} from this playlist" }
                            .combinedClickable(role = Role.Button, onClick = onRemove),
                    )
                }
            }
        }
        when (val state = item.downloadState) {
            is DownloadState.Running -> CircularProgressIndicator(
                progress = { state.progress.coerceIn(0f, 1f) },
                modifier = Modifier.padding(12.dp).size(24.dp),
                strokeWidth = 2.dp,
            )
            DownloadState.Queued, is DownloadState.Completed -> CircularProgressIndicator(
                modifier = Modifier.padding(12.dp).size(24.dp),
                strokeWidth = 2.dp,
            )
            else -> IconButton(onClick = onRetry, shapes = IconButtonDefaults.shapes()) {
                Icon(Icons.Rounded.Refresh, contentDescription = "Retry ${track.title}")
            }
        }
    }
}

private enum class RetryCopy { SAME, ANOTHER }

/**
 * Asks how failed downloads are tried again: the same upload, or another upload of each song, keeping the
 * playlist's details for it or taking the new copy's own.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun PendingRetrySheet(
    items: List<PendingPlaylistTrackItem>,
    onRetry: (CrossSyncRetry) -> Unit,
    onDismiss: () -> Unit,
) {
    val haptic = LocalHapticController.current
    var copy by rememberSaveable { mutableStateOf(if (items.any { it.sourceLooksGone() }) RetryCopy.ANOTHER else RetryCopy.SAME) }
    var keepDetails by rememberSaveable { mutableStateOf(true) }
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("Try again", style = MaterialTheme.typography.headlineSmallEmphasized)
                Text(
                    text = items.singleOrNull()?.pending?.remoteTrack?.title ?: "${items.size} songs",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            InamiConnectedChoiceGroup(
                options = RetryCopy.entries,
                selected = copy,
                onSelect = {
                    haptic.quickClick()
                    copy = it
                },
                label = { if (it == RetryCopy.SAME) "Same upload" else "Another copy" },
                icon = { if (it == RetryCopy.SAME) Icons.Rounded.Replay else Icons.Rounded.CloudSync },
                modifier = Modifier.fillMaxWidth(),
            )
            Text(
                text = if (copy == RetryCopy.SAME) {
                    "Downloads the same YouTube upload again. Best when the connection dropped."
                } else {
                    "Searches for another upload of the same song with about the same length."
                },
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            AnimatedVisibility(visible = copy == RetryCopy.ANOTHER) {
                ListItem(
                    headlineContent = { Text("Keep this song's details") },
                    supportingContent = {
                        Text(
                            if (keepDetails) {
                                "The new copy gets this playlist's title, artist, album and cover."
                            } else {
                                "The new copy keeps its own title, artist, album and cover."
                            },
                        )
                    },
                    trailingContent = {
                        Switch(
                            checked = keepDetails,
                            onCheckedChange = {
                                haptic.quickClick()
                                keepDetails = it
                            },
                        )
                    },
                    colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
                    modifier = Modifier.graphicsLayer {
                        shape = androidx.compose.foundation.shape.RoundedCornerShape(20.dp)
                        clip = true
                    },
                )
            }
            val height = ButtonDefaults.MediumContainerHeight
            Button(
                onClick = {
                    haptic.screenTransition()
                    onRetry(if (copy == RetryCopy.SAME) CrossSyncRetry.SameCopy else CrossSyncRetry.AnotherCopy(keepDetails))
                },
                modifier = Modifier.fillMaxWidth().heightIn(min = height),
                shapes = ButtonDefaults.shapesFor(height),
            ) {
                Text(
                    if (items.size == 1) "Retry" else "Retry ${items.size} songs",
                    style = ButtonDefaults.textStyleFor(height),
                )
            }
        }
    }
}
