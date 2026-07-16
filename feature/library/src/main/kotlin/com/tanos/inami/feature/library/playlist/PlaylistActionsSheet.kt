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
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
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
import com.tanos.inami.model.Playlist

internal enum class PlaylistSheetAction(val label: String) {
    PLAY("Play"),
    RENAME("Rename playlist"),
    CHANGE_COVER("Change Cover"),
    CROSS_SYNC("Cross-sync"),
    SHARE("Share"),
    DELETE("Delete playlist"),
}

internal fun playlistSheetActions(crossSyncEnabled: Boolean): List<PlaylistSheetAction> = buildList {
    add(PlaylistSheetAction.PLAY)
    add(PlaylistSheetAction.RENAME)
    add(PlaylistSheetAction.CHANGE_COVER)
    if (crossSyncEnabled) add(PlaylistSheetAction.CROSS_SYNC)
    add(PlaylistSheetAction.SHARE)
    add(PlaylistSheetAction.DELETE)
}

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
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(bottom = 12.dp),
        ) {
            ListItem(
                headlineContent = {
                    Text(playlist.name, maxLines = 1, overflow = TextOverflow.Ellipsis)
                },
                supportingContent = {
                    Text(
                        "${playlist.trackCount} ${if (playlist.trackCount == 1) "track" else "tracks"}",
                    )
                },
                leadingContent = {
                    ArtworkImage(
                        model = playlist.customArtworkUri ?: playlist.artworkUris.firstOrNull(),
                        contentDescription = null,
                        modifier = Modifier.size(56.dp),
                        shape = RoundedCornerShape(10.dp),
                    )
                },
            )
            HorizontalDivider()
            playlistSheetActions(crossSyncEnabled).forEach { action ->
                PlaylistActionRow(
                    action = action,
                    onClick = {
                        onDismiss()
                        when (action) {
                            PlaylistSheetAction.PLAY -> onPlay()
                            PlaylistSheetAction.RENAME -> onRename()
                            PlaylistSheetAction.CHANGE_COVER -> onChangeCover()
                            PlaylistSheetAction.CROSS_SYNC -> onCrossSync()
                            PlaylistSheetAction.SHARE -> onShare()
                            PlaylistSheetAction.DELETE -> onDelete()
                        }
                    },
                )
            }
        }
    }
}

@Composable
private fun PlaylistActionRow(action: PlaylistSheetAction, onClick: () -> Unit) {
    val destructive = action == PlaylistSheetAction.DELETE
    val color = if (destructive) MaterialTheme.colorScheme.error else Color.Unspecified
    ListItem(
        modifier = Modifier.clickable(onClick = onClick),
        headlineContent = { Text(action.label, color = color) },
        leadingContent = {
            Icon(
                imageVector = action.icon(),
                contentDescription = null,
                tint = if (destructive) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
            )
        },
    )
}

private fun PlaylistSheetAction.icon(): ImageVector = when (this) {
    PlaylistSheetAction.PLAY -> Icons.Filled.PlayArrow
    PlaylistSheetAction.RENAME -> Icons.Filled.Edit
    PlaylistSheetAction.CHANGE_COVER -> Icons.Filled.Image
    PlaylistSheetAction.CROSS_SYNC -> Icons.Filled.Sync
    PlaylistSheetAction.SHARE -> Icons.Filled.Share
    PlaylistSheetAction.DELETE -> Icons.Filled.DeleteOutline
}
