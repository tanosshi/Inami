package com.tanos.inami.feature.library.browse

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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.PlaylistAdd
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.tanos.inami.designsystem.component.ArtworkImage
import com.tanos.inami.designsystem.LocalHapticController

private data class CollectionActionItem(
    val label: String,
    val icon: ImageVector,
    val isDestructive: Boolean = false,
    val action: () -> Unit,
)

@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
fun CollectionActionsPresentation(
    title: String,
    subtitle: String,
    trackCount: Int,
    artworkUri: String?,
    artworkShape: Shape,
    onDismiss: () -> Unit,
    onPlay: () -> Unit,
    onShuffle: () -> Unit,
    onAddToPlaylist: () -> Unit,
    onShare: () -> Unit,
    onDelete: () -> Unit,
    asDropdown: Boolean = false,
    dropdownOffset: Offset = Offset.Zero,
) {
    val policy = com.tanos.inami.app.LocalBackendUiPolicy.current
    val closeAfter: (() -> Unit) -> Unit = { action -> action(); onDismiss() }
    val actions = listOf(
        CollectionActionItem("Play", Icons.Filled.PlayArrow) { closeAfter(onPlay) },
        CollectionActionItem("Shuffle", Icons.Filled.Shuffle) { closeAfter(onShuffle) },
        CollectionActionItem("Add to playlist", Icons.AutoMirrored.Filled.PlaylistAdd) { closeAfter(onAddToPlaylist) },
        CollectionActionItem("Share", Icons.Filled.Share) { closeAfter(onShare) },
    ).filter { action ->
        when (action.label) {
            "Play", "Shuffle" -> policy.playback && policy.queueEditing
            "Add to playlist" -> policy.playlistEditing
            "Share" -> policy.localFiles
            else -> true
        }
    }
    val deleteAction = if (policy.recycleSongs) CollectionActionItem("Delete", Icons.Filled.DeleteOutline, isDestructive = true) {
        closeAfter(onDelete)
    } else null

    if (asDropdown) {
        CollectionActionsDropdown(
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
                CollectionModalHeader(title, subtitle, trackCount, artworkUri, artworkShape, onDismiss)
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
private fun CollectionActionsDropdown(
    actions: List<CollectionActionItem>,
    deleteAction: CollectionActionItem?,
    onDismiss: () -> Unit,
    offset: Offset,
) {
    Box(Modifier.offset { IntOffset(offset.x.toInt(), offset.y.toInt()) }) {
        DropdownMenu(
            expanded = true,
            onDismissRequest = onDismiss,
            modifier = Modifier.widthIn(min = 200.dp, max = 260.dp),
            shape = RoundedCornerShape(14.dp),
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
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
private fun CollectionModalHeader(
    title: String,
    subtitle: String,
    trackCount: Int,
    artworkUri: String?,
    artworkShape: Shape,
    onDismiss: () -> Unit
) {
    val haptic = LocalHapticController.current
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        ArtworkImage(
            model = artworkUri,
            contentDescription = null,
            modifier = Modifier.size(58.dp),
            shape = artworkShape,
        )
        Column(Modifier.padding(horizontal = 14.dp).weight(1f)) {
            Text(
                title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                subtitle,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodyMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                "$trackCount ${if (trackCount == 1) "song" else "songs"}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        IconButton(onClick = { haptic.quickClick(); onDismiss() }, shapes = IconButtonDefaults.shapes()) { Icon(Icons.Filled.Close, contentDescription = "Close") }
    }
}
