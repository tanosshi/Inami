package com.tanos.inami.feature.library.browse

import androidx.compose.material.icons.outlined.PushPin
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.designsystem.artwork.coverModel
import com.tanos.inami.designsystem.component.ArtworkImage
import com.tanos.inami.designsystem.component.InamiArtworkShapes
import com.tanos.inami.designsystem.component.InamiDropdownMenu
import com.tanos.inami.designsystem.component.InamiTooltip
import com.tanos.inami.designsystem.component.ModalBottomSheet
import com.tanos.inami.designsystem.component.rememberModalBottomSheetState
import com.tanos.inami.model.Playlist

private data class PlaylistActionItem(
    val label: String,
    val icon: ImageVector,
    val isDestructive: Boolean = false,
    val action: () -> Unit,
)

class PlaylistPinAction(val pinned: Boolean, val onToggle: () -> Unit)

class PlaylistDownloadAction(val label: String, val icon: ImageVector, val action: () -> Unit)

@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
fun PlaylistActionsPresentation(
    playlist: Playlist,
    pin: PlaylistPinAction,
    download: PlaylistDownloadAction?,
    crossSyncEnabled: Boolean,
    onDismiss: () -> Unit,
    onPlay: () -> Unit,
    onRename: () -> Unit,
    onChangeCover: () -> Unit,
    onCrossSync: () -> Unit,
    onShare: () -> Unit,
    onDelete: () -> Unit,
    asDropdown: Boolean = false,
    dropdownOffset: Offset = Offset.Zero,
) {
    val policy = com.tanos.inami.app.LocalBackendUiPolicy.current
    val haptic = LocalHapticController.current
    val closeAfter: (() -> Unit) -> Unit = { action -> action(); onDismiss() }
    val actions = buildList {
        if (policy.playback && policy.queueEditing) add(PlaylistActionItem("Play", Icons.Filled.PlayArrow) { closeAfter(onPlay) })
        // Pins belong to this phone's playlists, not to another device's.
        if (policy.localFiles) {
            add(pin.toItem { haptic.toggleSwitch(); closeAfter(pin.onToggle) })
        }
        download?.let { add(PlaylistActionItem(it.label, it.icon) { closeAfter(it.action) }) }
        if (policy.playlistEditing) add(PlaylistActionItem("Rename playlist", Icons.Filled.Edit) { closeAfter(onRename) })
        if (policy.localFiles) add(PlaylistActionItem("Change cover", Icons.Filled.Image) { closeAfter(onChangeCover) })
        if (crossSyncEnabled && policy.localFiles) {
            add(PlaylistActionItem("Playlist sync", Icons.Filled.Sync) { closeAfter(onCrossSync) })
        }
        if (policy.localFiles) add(PlaylistActionItem("Share", Icons.Filled.Share) { closeAfter(onShare) })
    }
    val deleteAction = if (policy.playlistEditing) PlaylistActionItem("Delete playlist", Icons.Filled.DeleteOutline, isDestructive = true) {
        closeAfter(onDelete)
    } else null

    if (asDropdown) {
        ActionsDropdown(
            actions = actions,
            deleteAction = deleteAction,
            onDismiss = onDismiss,
            offset = dropdownOffset,
        )
    } else {
        ModalBottomSheet(
            onDismissRequest = onDismiss,
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        ) {
            Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(bottom = 12.dp)) {
                PlaylistModalHeader(playlist, onDismiss)
                HorizontalDivider(Modifier.padding(vertical = 6.dp))
                (actions + listOfNotNull(deleteAction)).forEach { item ->
                    val color = if (item.isDestructive) MaterialTheme.colorScheme.error else Color.Unspecified
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable(onClick = item.action)
                            .padding(horizontal = 24.dp, vertical = 14.dp),
                        horizontalArrangement = Arrangement.spacedBy(20.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector = item.icon,
                            contentDescription = null,
                            tint = if (item.isDestructive) color else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(item.label, style = MaterialTheme.typography.bodyLarge, color = color)
                    }
                }
            }
        }
    }
}

@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
fun OnlinePlaylistActionsPresentation(
    title: String,
    pin: PlaylistPinAction,
    trackCount: Int?,
    artworkModel: Any?,
    download: PlaylistDownloadAction?,
    crossSyncEnabled: Boolean,
    deleteAvailable: Boolean,
    onDismiss: () -> Unit,
    onPlay: () -> Unit,
    onCrossSync: () -> Unit,
    onShare: () -> Unit,
    onDelete: () -> Unit,
    asDropdown: Boolean = false,
    dropdownOffset: Offset = Offset.Zero,
    onChooseKind: (() -> Unit)? = null,
) {
    val policy = com.tanos.inami.app.LocalBackendUiPolicy.current
    val haptic = LocalHapticController.current
    val closeAfter: (() -> Unit) -> Unit = { action -> action(); onDismiss() }
    val actions = buildList {
        if (policy.playback && policy.queueEditing) add(PlaylistActionItem("Play", Icons.Filled.PlayArrow) { closeAfter(onPlay) })
        // Pins belong to this phone's playlists, not to another device's.
        if (policy.localFiles) {
            add(pin.toItem { haptic.toggleSwitch(); closeAfter(pin.onToggle) })
        }
        download?.let { add(PlaylistActionItem(it.label, it.icon) { closeAfter(it.action) }) }
        if (onChooseKind != null && policy.localFiles) {
            add(PlaylistActionItem("Sync or make a copy", Icons.Filled.Sync) { closeAfter(onChooseKind) })
        }
        if (crossSyncEnabled && policy.localFiles) {
            add(PlaylistActionItem("Playlist sync", Icons.Filled.Sync) { closeAfter(onCrossSync) })
        }
        if (policy.localFiles) add(PlaylistActionItem("Share", Icons.Filled.Share) { closeAfter(onShare) })
    }
    val deleteAction = if (deleteAvailable) {
        PlaylistActionItem("Delete playlist", Icons.Filled.DeleteOutline, isDestructive = true) {
            closeAfter(onDelete)
        }
    } else null

    if (asDropdown) {
        ActionsDropdown(
            actions = actions,
            deleteAction = deleteAction,
            onDismiss = onDismiss,
            offset = dropdownOffset,
        )
    } else {
        ModalBottomSheet(
            onDismissRequest = onDismiss,
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        ) {
            Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(bottom = 12.dp)) {
                OnlinePlaylistModalHeader(title, trackCount, artworkModel, onDismiss)
                HorizontalDivider(Modifier.padding(vertical = 6.dp))
                (actions + listOfNotNull(deleteAction)).forEach { item ->
                    val color = if (item.isDestructive) MaterialTheme.colorScheme.error else Color.Unspecified
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable(onClick = item.action)
                            .padding(horizontal = 24.dp, vertical = 14.dp),
                        horizontalArrangement = Arrangement.spacedBy(20.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector = item.icon,
                            contentDescription = null,
                            tint = if (item.isDestructive) color else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(item.label, style = MaterialTheme.typography.bodyLarge, color = color)
                    }
                }
            }
        }
    }
}

@Composable
private fun ActionsDropdown(
    actions: List<PlaylistActionItem>,
    deleteAction: PlaylistActionItem?,
    onDismiss: () -> Unit,
    offset: Offset,
) {
    Box(Modifier.offset { IntOffset(offset.x.toInt(), offset.y.toInt()) }) {
        InamiDropdownMenu(
            expanded = true,
            onDismissRequest = onDismiss,
            modifier = Modifier.widthIn(min = 200.dp, max = 260.dp),
        ) {
            actions.forEach { item ->
                DropdownMenuItem(
                    text = { Text(item.label, style = MaterialTheme.typography.bodyMedium) },
                    leadingIcon = {
                        Icon(
                            imageVector = item.icon,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    },
                    onClick = item.action,
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 0.dp),
                    modifier = Modifier.height(40.dp),
                )
            }
            if (deleteAction != null) {
                HorizontalDivider(
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
                )
                DropdownMenuItem(
                    text = {
                        Text(
                            deleteAction.label,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.error,
                        )
                    },
                    leadingIcon = {
                        Icon(
                            imageVector = deleteAction.icon,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                            tint = MaterialTheme.colorScheme.error,
                        )
                    },
                    onClick = deleteAction.action,
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 0.dp),
                    modifier = Modifier.height(40.dp),
                )
            }
        }
    }
}

@Composable
private fun PlaylistModalHeader(playlist: Playlist, onDismiss: () -> Unit) {
    val haptic = LocalHapticController.current
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        ArtworkImage(
            model = playlist.coverModel,
            contentDescription = null,
            modifier = Modifier.size(58.dp),
            shape = InamiArtworkShapes.thumbnail,
        )
        Column(Modifier.padding(horizontal = 14.dp).weight(1f)) {
            Text(
                playlist.name,
                style = MaterialTheme.typography.titleMediumEmphasized,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                "${playlist.trackCount} ${if (playlist.trackCount == 1) "song" else "songs"}",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        InamiTooltip("Close") {
            IconButton(onClick = { haptic.quickClick(); onDismiss() }, shapes = IconButtonDefaults.shapes()) { Icon(Icons.Filled.Close, contentDescription = "Close") }
        }
    }
}

@Composable
private fun OnlinePlaylistModalHeader(
    title: String,
    trackCount: Int?,
    artworkModel: Any?,
    onDismiss: () -> Unit
) {
    val haptic = LocalHapticController.current
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        ArtworkImage(
            model = artworkModel,
            contentDescription = null,
            modifier = Modifier.size(58.dp),
            shape = InamiArtworkShapes.thumbnail,
        )
        Column(Modifier.padding(horizontal = 14.dp).weight(1f)) {
            Text(
                title,
                style = MaterialTheme.typography.titleMediumEmphasized,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                trackCount?.let { "$it ${if (it == 1) "song" else "songs"}" } ?: "Online playlist",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        InamiTooltip("Close") {
            IconButton(onClick = { haptic.quickClick(); onDismiss() }, shapes = IconButtonDefaults.shapes()) { Icon(Icons.Filled.Close, contentDescription = "Close") }
        }
    }
}

private fun PlaylistPinAction.toItem(action: () -> Unit) = PlaylistActionItem(
    label = if (pinned) "Unpin" else "Pin to top",
    icon = if (pinned) Icons.Outlined.PushPin else Icons.Filled.PushPin,
    action = action,
)
