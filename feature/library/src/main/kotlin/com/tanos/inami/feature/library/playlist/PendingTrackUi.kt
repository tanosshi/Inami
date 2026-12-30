package com.tanos.inami.feature.library.playlist

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.CircularWavyProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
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
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.feature.library.browse.SelectionRun
import com.tanos.inami.feature.library.browse.animateSelectionRunCorners
import com.tanos.inami.model.DownloadState
import com.tanos.inami.model.service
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
    isCurrent: Boolean,
    selected: Boolean,
    selectionRun: SelectionRun,
    onClick: () -> Unit,
    onOptions: () -> Unit,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
    reorderModifier: Modifier = Modifier,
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
    val progressColor = MaterialTheme.colorScheme.primary
    val subtitle = buildAnnotatedString {
        append(track.artist ?: track.service.label)
        append(" · ")
        when (val state = item.downloadState) {
            DownloadState.Queued -> withStyle(SpanStyle(color = progressColor)) { append("Queued") }
            DownloadState.Paused -> append("Paused")
            is DownloadState.Running -> withStyle(SpanStyle(color = progressColor)) {
                append("Downloading ${(state.progress.coerceIn(0f, 1f) * 100).roundToInt()}%")
            }
            is DownloadState.Completed -> withStyle(SpanStyle(color = progressColor)) { append("Adding") }
            else -> withStyle(SpanStyle(color = errorColor, fontWeight = FontWeight.SemiBold)) { append("Download failed") }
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
        PlaylistRowLeading(
            index = index,
            artwork = track.thumbnailUrl,
            showCover = showCover,
            isCurrent = isCurrent,
        )
        Column(Modifier.weight(1f)) {
            Text(
                text = track.title,
                style = MaterialTheme.typography.titleMedium,
                color = if (isCurrent) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                fontWeight = playlistTrackFontWeight(isCurrent),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Box(reorderModifier) {
            when (val state = item.downloadState) {
                is DownloadState.Running -> CircularWavyProgressIndicator(
                    progress = { state.progress.coerceIn(0f, 1f) },
                    modifier = Modifier.padding(12.dp).size(24.dp),
                )
                DownloadState.Queued, is DownloadState.Completed -> LoadingIndicator(
                    modifier = Modifier.padding(12.dp).size(24.dp),
                )
                DownloadState.Paused -> Icon(
                    Icons.Rounded.Pause,
                    contentDescription = "Download paused",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(12.dp).size(24.dp),
                )
                else -> IconButton(onClick = onRetry, shapes = IconButtonDefaults.shapes()) {
                    Icon(Icons.Rounded.Refresh, contentDescription = "Retry ${track.title}")
                }
            }
        }
    }
}
