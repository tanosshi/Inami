package com.tanos.inami.feature.library.playlist

import com.tanos.inami.feature.library.browse.PlaylistPinAction
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.Download
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.runtime.Composable
import com.tanos.inami.feature.library.browse.OnlinePlaylistActionsPresentation
import com.tanos.inami.feature.library.browse.PlaylistActionsPresentation
import com.tanos.inami.feature.library.browse.PlaylistDownloadAction
import com.tanos.inami.model.Playlist

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun PlaylistActionsSheet(
    playlist: Playlist,
    pin: PlaylistPinAction,
    download: PlaylistDownloadChoice?,
    onDownload: (PlaylistDownloadChoice) -> Unit,
    crossSyncEnabled: Boolean,
    onPlay: () -> Unit,
    onRename: () -> Unit,
    onChangeCover: () -> Unit,
    onCrossSync: () -> Unit,
    onShare: () -> Unit,
    onDelete: () -> Unit,
    onDismiss: () -> Unit,
) {
    PlaylistActionsPresentation(
        playlist = playlist,
        pin = pin,
        download = download?.toMenuAction(onDownload),
        crossSyncEnabled = crossSyncEnabled,
        onDismiss = onDismiss,
        onPlay = onPlay,
        onRename = onRename,
        onChangeCover = onChangeCover,
        onCrossSync = onCrossSync,
        onShare = onShare,
        onDelete = onDelete,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun OnlinePlaylistActionsSheet(
    title: String,
    pin: PlaylistPinAction,
    songCount: Int?,
    artworkModel: Any?,
    download: PlaylistDownloadChoice?,
    crossSyncEnabled: Boolean,
    deleteAvailable: Boolean,
    onPlay: () -> Unit,
    onDownload: (PlaylistDownloadChoice) -> Unit,
    onCrossSync: () -> Unit,
    onShare: () -> Unit,
    onDelete: () -> Unit,
    onDismiss: () -> Unit,
    onChooseKind: (() -> Unit)? = null,
) {
    OnlinePlaylistActionsPresentation(
        title = title,
        pin = pin,
        trackCount = songCount,
        artworkModel = artworkModel,
        download = download?.toMenuAction(onDownload),
        crossSyncEnabled = crossSyncEnabled,
        deleteAvailable = deleteAvailable,
        onDismiss = onDismiss,
        onPlay = onPlay,
        onCrossSync = onCrossSync,
        onShare = onShare,
        onDelete = onDelete,
        onChooseKind = onChooseKind,
    )
}

private fun PlaylistDownloadChoice.toMenuAction(onChoose: (PlaylistDownloadChoice) -> Unit) = PlaylistDownloadAction(
    label = label,
    icon = when (this) {
        PlaylistDownloadChoice.DOWNLOAD, PlaylistDownloadChoice.KEEP_OFFLINE -> Icons.Filled.Download
        PlaylistDownloadChoice.STOP -> Icons.Filled.Close
        PlaylistDownloadChoice.STOP_KEEPING_OFFLINE -> Icons.Filled.CloudOff
    },
    action = { onChoose(this) },
)
