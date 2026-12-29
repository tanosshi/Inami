package com.tanos.inami.feature.library.playlist

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.PushPin
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.CopyAll
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.runtime.Composable
import com.tanos.inami.app.BackendUiPolicy
import com.tanos.inami.app.LocalBackendUiPolicy
import com.tanos.inami.common.countOf
import com.tanos.inami.designsystem.artwork.coverModel
import com.tanos.inami.designsystem.component.ArtworkImage
import com.tanos.inami.designsystem.component.InamiActionSheet
import com.tanos.inami.designsystem.component.InamiArtworkShapes
import com.tanos.inami.designsystem.component.SheetAction
import com.tanos.inami.model.Playlist

internal class PlaylistPinAction(val pinned: Boolean, val onToggle: () -> Unit)

@Composable
internal fun PlaylistActionsSheet(
    playlist: Playlist,
    pin: PlaylistPinAction,
    download: PlaylistDownloadChoice?,
    onDownload: (PlaylistDownloadChoice) -> Unit,
    crossSyncEnabled: Boolean,
    onPlay: () -> Unit,
    onShuffle: () -> Unit,
    onRename: () -> Unit,
    onChangeCover: () -> Unit,
    onCrossSync: () -> Unit,
    onShare: () -> Unit,
    onDelete: () -> Unit,
    onDismiss: () -> Unit,
) {
    val policy = LocalBackendUiPolicy.current
    InamiActionSheet(
        title = playlist.name,
        subtitle = countOf(playlist.trackCount, "song"),
        primary = playlistPrimaryActions(policy, pin, onPlay, onShuffle),
        groups = listOf(
            buildList {
                download?.let { add(it.toAction(onDownload)) }
                if (crossSyncEnabled && policy.localFiles) add(SheetAction("Playlist sync", Icons.Rounded.Sync, onClick = onCrossSync))
            },
            buildList {
                if (policy.playlistEditing) add(SheetAction("Rename playlist", Icons.Rounded.Edit, onClick = onRename))
                if (policy.localFiles) {
                    add(SheetAction("Change cover", Icons.Rounded.Image, onClick = onChangeCover))
                    add(SheetAction("Share", Icons.Rounded.Share, onClick = onShare))
                }
            },
            buildList { if (policy.playlistEditing) add(deletePlaylistAction(onDelete)) },
        ),
        onDismiss = onDismiss,
        artwork = { ArtworkImage(playlist.coverModel, null, it, shape = InamiArtworkShapes.thumbnail) },
    )
}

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
    onShuffle: () -> Unit,
    onDownload: (PlaylistDownloadChoice) -> Unit,
    onCrossSync: () -> Unit,
    onShare: () -> Unit,
    onDelete: () -> Unit,
    onDismiss: () -> Unit,
    onChooseKind: (() -> Unit)? = null,
) {
    val policy = LocalBackendUiPolicy.current
    InamiActionSheet(
        title = title,
        subtitle = songCount?.let { countOf(it, "song") } ?: "Online playlist",
        primary = playlistPrimaryActions(policy, pin, onPlay, onShuffle),
        groups = listOf(
            buildList {
                download?.let { add(it.toAction(onDownload)) }
                if (onChooseKind != null && policy.localFiles) {
                    add(SheetAction("Sync or make a copy", Icons.Rounded.CopyAll, onClick = onChooseKind))
                }
                if (crossSyncEnabled && policy.localFiles) add(SheetAction("Playlist sync", Icons.Rounded.Sync, onClick = onCrossSync))
            },
            buildList { if (policy.localFiles) add(SheetAction("Share", Icons.Rounded.Share, onClick = onShare)) },
            buildList { if (deleteAvailable) add(deletePlaylistAction(onDelete)) },
        ),
        onDismiss = onDismiss,
        artwork = { ArtworkImage(artworkModel, null, it, shape = InamiArtworkShapes.thumbnail) },
    )
}

private fun playlistPrimaryActions(
    policy: BackendUiPolicy,
    pin: PlaylistPinAction,
    onPlay: () -> Unit,
    onShuffle: () -> Unit,
): List<SheetAction> = buildList {
    if (policy.playback && policy.queueEditing) {
        add(SheetAction("Play", Icons.Rounded.PlayArrow, emphasized = true, onClick = onPlay))
        add(SheetAction("Shuffle", Icons.Rounded.Shuffle, onClick = onShuffle))
    }
    // Pins belong to this phone's playlists, not to another device's.
    if (policy.localFiles) {
        add(
            if (pin.pinned) {
                SheetAction("Unpin", Icons.Outlined.PushPin, onClick = pin.onToggle)
            } else {
                SheetAction("Pin to top", Icons.Rounded.PushPin, shortLabel = "Pin", onClick = pin.onToggle)
            },
        )
    }
}

private fun deletePlaylistAction(onDelete: () -> Unit) =
    SheetAction("Delete playlist", Icons.Rounded.DeleteOutline, destructive = true, onClick = onDelete)

private fun PlaylistDownloadChoice.toAction(onChoose: (PlaylistDownloadChoice) -> Unit) = SheetAction(
    label = label,
    icon = when (this) {
        PlaylistDownloadChoice.DOWNLOAD, PlaylistDownloadChoice.KEEP_OFFLINE -> Icons.Rounded.Download
        PlaylistDownloadChoice.STOP -> Icons.Rounded.Close
        PlaylistDownloadChoice.STOP_KEEPING_OFFLINE -> Icons.Rounded.CloudOff
    },
    onClick = { onChoose(this) },
)
