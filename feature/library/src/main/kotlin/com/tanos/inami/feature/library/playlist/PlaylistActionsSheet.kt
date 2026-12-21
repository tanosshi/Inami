package com.tanos.inami.feature.library.playlist

import com.tanos.inami.feature.library.browse.PlaylistDownloadAction
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.Close
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.tanos.inami.designsystem.component.ArtworkImage
import com.tanos.inami.feature.library.browse.OnlinePlaylistActionsPresentation
import com.tanos.inami.feature.library.browse.PlaylistActionsPresentation
import com.tanos.inami.model.Playlist

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun PlaylistActionsSheet(
    playlist: Playlist,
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
