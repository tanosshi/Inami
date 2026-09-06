package com.tanos.inami.feature.library.playlist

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
    downloadAvailable: Boolean,
    crossSyncEnabled: Boolean,
    deleteAvailable: Boolean,
    onPlay: () -> Unit,
    onDownload: () -> Unit,
    onCrossSync: () -> Unit,
    onShare: () -> Unit,
    onDelete: () -> Unit,
    onDismiss: () -> Unit,
) {
    OnlinePlaylistActionsPresentation(
        title = title,
        trackCount = songCount,
        artworkModel = artworkModel,
        downloadAvailable = downloadAvailable,
        crossSyncEnabled = crossSyncEnabled,
        deleteAvailable = deleteAvailable,
        onDismiss = onDismiss,
        onPlay = onPlay,
        onDownload = onDownload,
        onCrossSync = onCrossSync,
        onShare = onShare,
        onDelete = onDelete,
    )
}
