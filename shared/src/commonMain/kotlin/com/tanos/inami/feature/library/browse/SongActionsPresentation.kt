@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package com.tanos.inami.feature.library.browse

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Album
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.PlaylistAdd
import androidx.compose.material.icons.filled.QueueMusic
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.tanos.inami.designsystem.component.ArtworkImage
import com.tanos.inami.model.Playlist
import com.tanos.inami.model.Song

private enum class SongModalPage { Actions, Playlists, Properties, ConfirmDelete }

private data class SongActionItem(
    val label: String,
    val icon: ImageVector,
    val action: () -> Unit,
)

@Composable
fun SongActionsPresentation(
    song: Song,
    playlists: List<Playlist>,
    onDismiss: () -> Unit,
    onPlay: () -> Unit,
    onPlayNext: () -> Unit,
    onAddToPlaylist: (Long) -> Unit,
    onOpenArtist: () -> Unit,
    onOpenAlbum: () -> Unit,
    onSelect: (() -> Unit)?,
    onDelete: () -> Unit,
    onShare: () -> Unit,
    selectionCount: Int = 1,
    onOpenProperties: (() -> Unit)? = null,
    useActionGrid: Boolean = true,
) {
    var page by remember(song.id) { mutableStateOf(SongModalPage.Actions) }
    val closeAfter: (() -> Unit) -> Unit = { action -> action(); onDismiss() }
    when (page) {
        SongModalPage.Properties -> SongPropertiesModal(song, onDismiss) { page = SongModalPage.Actions }
        SongModalPage.ConfirmDelete -> ConfirmDeleteModal(
            song = song,
            onDismiss = { page = SongModalPage.Actions },
            onConfirm = { closeAfter(onDelete) },
        )
        SongModalPage.Playlists -> PlaylistPickerModal(
            song = song,
            playlists = playlists,
            onDismiss = { page = SongModalPage.Actions },
            onSelect = { playlistId -> closeAfter { onAddToPlaylist(playlistId) } },
        )
        SongModalPage.Actions -> {
            val actions = listOf(
                SongActionItem("Play", Icons.Filled.PlayArrow) { closeAfter(onPlay) },
                SongActionItem("Play next", Icons.Filled.QueueMusic) { closeAfter(onPlayNext) },
                SongActionItem("Add to playlist", Icons.Filled.PlaylistAdd) { page = SongModalPage.Playlists },
                if (selectionCount == 1) SongActionItem("Go to artist", Icons.Filled.Person) { closeAfter(onOpenArtist) } else null,
                if (selectionCount == 1) SongActionItem("Go to album", Icons.Filled.Album) { closeAfter(onOpenAlbum) } else null,
                if (selectionCount == 1) SongActionItem("Show properties", Icons.Filled.Info) {
                    if (onOpenProperties == null) page = SongModalPage.Properties else closeAfter(onOpenProperties)
                } else null,
                if (selectionCount == 1 && onSelect != null) SongActionItem("Select", Icons.Filled.CheckCircle) { closeAfter(onSelect) } else null,
                SongActionItem("Delete", Icons.Filled.DeleteOutline) { page = SongModalPage.ConfirmDelete },
                SongActionItem("Share", Icons.Filled.Share) { closeAfter(onShare) },
            ).filterNotNull()
            SongActionsModal(song, selectionCount, actions, onDismiss, useActionGrid)
        }
    }
}

@Composable
private fun SongActionsModal(
    song: Song,
    selectionCount: Int,
    actions: List<SongActionItem>,
    onDismiss: () -> Unit,
    useActionGrid: Boolean,
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    ) {
        Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(bottom = 12.dp)) {
            SongModalHeader(song, selectionCount, onDismiss)
            HorizontalDivider(Modifier.padding(vertical = 6.dp))
            if (useActionGrid) {
                actions.chunked(2).forEach { row ->
                    Row(Modifier.fillMaxWidth()) {
                        row.forEach { action ->
                            Row(
                                modifier = Modifier.weight(1f).clickable(onClick = action.action).padding(horizontal = 24.dp, vertical = 14.dp),
                                horizontalArrangement = Arrangement.spacedBy(20.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Icon(action.icon, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                                Text(action.label, style = MaterialTheme.typography.bodyLarge, maxLines = 1)
                            }
                        }
                        if (row.size == 1) androidx.compose.foundation.layout.Spacer(Modifier.weight(1f))
                    }
                }
            } else {
                actions.forEach { action ->
                    Row(
                        modifier = Modifier.fillMaxWidth().clickable(onClick = action.action).padding(horizontal = 24.dp, vertical = 14.dp),
                        horizontalArrangement = Arrangement.spacedBy(20.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(action.icon, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(action.label, style = MaterialTheme.typography.bodyLarge, maxLines = 1)
                    }
                }
            }
        }
    }
}

@Composable
private fun PlaylistPickerModal(
    song: Song,
    playlists: List<Playlist>,
    onDismiss: () -> Unit,
    onSelect: (Long) -> Unit,
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    ) {
        Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(bottom = 16.dp)) {
            Text("Add ${song.title} to", style = MaterialTheme.typography.headlineSmall, modifier = Modifier.padding(20.dp, 8.dp))
            if (playlists.isEmpty()) {
                Text("No playlists yet", color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(20.dp, 28.dp))
            } else {
                LazyColumn(contentPadding = PaddingValues(bottom = 12.dp)) {
                    items(playlists, key = Playlist::id) { playlist ->
                        ListItem(
                            modifier = Modifier.selectable(selected = false, onClick = { onSelect(playlist.id) }),
                            headlineContent = { Text(playlist.name) },
                            supportingContent = { Text("${playlist.trackCount} songs") },
                            leadingContent = {
                                ArtworkImage(
                                    playlist.customArtworkUri ?: playlist.artworkUris.firstOrNull(),
                                    null,
                                    Modifier.size(48.dp),
                                )
                            },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SongPropertiesModal(song: Song, onDismiss: () -> Unit, onBack: () -> Unit) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    ) {
        Column(
            Modifier.fillMaxWidth().navigationBarsPadding().verticalScroll(rememberScrollState()).padding(20.dp, 8.dp, 20.dp, 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Song properties", style = MaterialTheme.typography.headlineSmall, modifier = Modifier.weight(1f))
                IconButton(onClick = onBack) { Icon(Icons.Filled.Close, contentDescription = "Back to actions") }
            }
            Surface(shape = MaterialTheme.shapes.extraLarge, color = MaterialTheme.colorScheme.surfaceContainerHigh) {
                Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                    ArtworkImage(song.artworkUri, null, Modifier.size(88.dp))
                    Column(Modifier.padding(start = 16.dp).weight(1f)) {
                        Text(song.title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        Text(song.artist, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
            Text("Details", style = MaterialTheme.typography.titleMedium)
            SelectionContainer {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    song.detailRows().forEach { (label, value) -> PropertyRow(label, value) }
                }
            }
        }
    }
}

@Composable
private fun ConfirmDeleteModal(song: Song, onDismiss: () -> Unit, onConfirm: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Move song to recycling bin?") },
        text = { Text(song.title) },
        confirmButton = { Button(onClick = onConfirm) { Text("Delete") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

@Composable
private fun SongModalHeader(song: Song, selectionCount: Int, onDismiss: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        ArtworkImage(song.artworkUri, null, Modifier.size(58.dp))
        Column(Modifier.padding(horizontal = 14.dp).weight(1f)) {
            Text(
                if (selectionCount > 1) "$selectionCount songs selected" else song.title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                if (selectionCount > 1) "Bulk track actions" else song.artist,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        IconButton(onClick = onDismiss) { Icon(Icons.Filled.Close, contentDescription = "Close") }
    }
}

@Composable
private fun PropertyRow(label: String, value: String) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, modifier = Modifier.padding(start = 24.dp).weight(1f, fill = false), maxLines = 3, overflow = TextOverflow.Ellipsis)
    }
}

private fun Song.detailRows(): List<Pair<String, String>> = buildList {
    if (album.isNotBlank()) add("Album" to album)
    if (durationMs > 0) add("Duration" to formatDuration(durationMs))
    if (trackNumber > 0) add("Track number" to trackNumber.toString())
    if (discNumber > 0) add("Disc" to discNumber.toString())
    if (year > 0) add("Year" to year.toString())
    if (genres.isNotEmpty()) add("Genres" to genres.joinToString(", "))
    mimeType?.let { add("Format" to it) }
    bitrate?.takeIf { it > 0 }?.let { add("Bitrate" to "${it / 1_000} kbps") }
    sampleRate?.takeIf { it > 0 }?.let { add("Sample rate" to "${it / 100 / 10.0} kHz") }
    if (sizeBytes > 0) add("File size" to formatBytes(sizeBytes))
    trackGainDb?.let { add("Track gain" to "${rounded(it)} dB") }
    albumGainDb?.let { add("Album gain" to "${rounded(it)} dB") }
    streamSourceBackend?.let { add("Stream backend" to it.name) }
    add("Path" to (streamSourceUrl ?: sourceUri))
}

private fun formatDuration(durationMs: Long): String {
    val seconds = durationMs / 1_000
    return "${seconds / 60}:${(seconds % 60).toString().padStart(2, '0')}"
}

private fun formatBytes(bytes: Long): String = when {
    bytes >= 1_073_741_824 -> "${rounded(bytes / 1_073_741_824.0)} GB"
    bytes >= 1_048_576 -> "${rounded(bytes / 1_048_576.0)} MB"
    bytes >= 1_024 -> "${bytes / 1_024} KB"
    else -> "$bytes B"
}

private fun rounded(value: Double): String = ((value * 100).toLong() / 100.0).toString()
