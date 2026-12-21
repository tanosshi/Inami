@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package com.tanos.inami.feature.library.browse

import com.tanos.inami.designsystem.artwork.coverModel

import androidx.compose.material.icons.automirrored.outlined.QueueMusic
import androidx.compose.material.icons.automirrored.filled.PlaylistPlay
import com.tanos.inami.model.DownloadFormat
import com.tanos.inami.designsystem.component.InamiEmptyState
import com.tanos.inami.designsystem.component.InamiDropdownMenuItem
import com.tanos.inami.designsystem.component.InamiDropdownMenu
import com.tanos.inami.designsystem.component.InamiTooltip
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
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
import androidx.compose.material.icons.automirrored.filled.PlaylistAdd
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import androidx.compose.material.icons.filled.Album
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.PlaylistAdd
import androidx.compose.material.icons.filled.QueueMusic
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.tanos.inami.designsystem.component.ArtworkImage
import com.tanos.inami.model.Playlist
import com.tanos.inami.model.Song
import com.tanos.inami.designsystem.LocalHapticController

private enum class SongModalPage { Actions, Playlists, Properties, ConfirmDelete, ConfirmForceDelete, EditInfo, Download }

private data class SongActionItem(
    val label: String,
    val icon: ImageVector,
    val action: () -> Unit,
)

/** Queueing and sharing need the song's page; a name-only pick (Last.fm) can only be played and looked up. */
private fun SongActionItem.availableOnline(song: Song): Boolean = when (label) {
    "Play", "Go to artist", "Show properties", "Queue similar online songs" -> true
    "Play next", "Add to queue", "Add to playlist", "Download", "Download FLAC", "Download MP3", "Share" ->
        !song.streamSourceUrl.isNullOrBlank()
    else -> false
}

@Composable
fun SongActionsPresentation(
    song: Song,
    playlists: List<Playlist>,
    onDismiss: () -> Unit,
    onPlay: () -> Unit,
    onPlayNext: () -> Unit,
    /** When set the sheet came from the player: "Play next" is replaced by this action. */
    onQueueSimilar: (() -> Unit)? = null,
    onAddToPlaylist: (Long) -> Unit,
    onOpenArtist: (() -> Unit)?,
    onOpenAlbum: (() -> Unit)?,
    onSelect: (() -> Unit)?,
    onDelete: ((Boolean) -> Unit) -> Unit,
    onForceDelete: () -> Unit,
    onShare: () -> Unit,
    selectionCount: Int = 1,
    onOpenProperties: (() -> Unit)? = null,
    useActionGrid: Boolean = true,
    asDropdown: Boolean = false,
    dropdownOffset: Offset = Offset.Zero,
    /** A song streamed online: it has no file, album or library entry to act on. */
    online: Boolean = false,
    /** Saves an online song to the library; null hides the action. */
    onDownload: (() -> Unit)? = null,
    /** Appends an online song to the end of the queue; null hides the action. */
    onAddToQueue: (() -> Unit)? = null,
    /** Offers a format per download; replaces [onDownload] when set. */
    onDownloadAs: ((DownloadFormat) -> Unit)? = null,
) {
    val policy = com.tanos.inami.app.LocalBackendUiPolicy.current
    val remoteLibrary = com.tanos.inami.app.LocalRemoteLibrary.current
    var page by remember(song.id) { mutableStateOf(SongModalPage.Actions) }
    val closeAfter: (() -> Unit) -> Unit = { action -> action(); onDismiss() }
    when (page) {
        SongModalPage.Properties -> {
            if (asDropdown) {
                SongPropertiesDialog(song = song, onDismiss = onDismiss)
            } else {
                SongPropertiesModal(song, onDismiss) { page = SongModalPage.Actions }
            }
        }
        SongModalPage.ConfirmDelete -> ConfirmDeleteModal(
            song = song,
            onDismiss = { page = SongModalPage.Actions },
            onConfirm = {
                onDelete { success ->
                    // Another device's songs can only go to its recycle bin, never be deleted from here.
                    if (success || !policy.localFiles) onDismiss() else page = SongModalPage.ConfirmForceDelete
                }
            },
        )
        SongModalPage.EditInfo -> remoteLibrary?.let {
            com.tanos.inami.app.RemoteSongInfoEditor(song, it, onDismiss = { page = SongModalPage.Actions }, onSaved = onDismiss)
        }
        SongModalPage.Download -> remoteLibrary?.let {
            com.tanos.inami.app.RemoteDownloadNotice(listOf(song.id), it, onDismiss = onDismiss)
        }
        SongModalPage.ConfirmForceDelete -> ConfirmForceDeleteModal(
            song = song,
            onDismiss = { page = SongModalPage.Actions },
            onConfirm = { closeAfter(onForceDelete) },
        )
        SongModalPage.Playlists -> {
            if (asDropdown) {
                PlaylistPickerDialog(
                    song = song,
                    playlists = playlists,
                    onDismiss = { page = SongModalPage.Actions },
                    onSelect = { playlistId -> closeAfter { onAddToPlaylist(playlistId) } },
                )
            } else {
                PlaylistPickerModal(
                    song = song,
                    playlists = playlists,
                    onDismiss = { page = SongModalPage.Actions },
                    onSelect = { playlistId -> closeAfter { onAddToPlaylist(playlistId) } },
                )
            }
        }
        SongModalPage.Actions -> {
            val downloadActions = when {
                !online || selectionCount != 1 -> emptyList()
                onDownloadAs != null -> listOf(
                    SongActionItem("Download FLAC", Icons.Filled.Download) { closeAfter { onDownloadAs(DownloadFormat.FLAC) } },
                    SongActionItem("Download MP3", Icons.Filled.Download) { closeAfter { onDownloadAs(DownloadFormat.MP3) } },
                )
                onDownload != null -> listOf(SongActionItem("Download", Icons.Filled.Download) { closeAfter(onDownload) })
                else -> emptyList()
            }
            val mainActions = (listOfNotNull(
                SongActionItem("Play", Icons.Filled.PlayArrow) { closeAfter(onPlay) },
                if (onQueueSimilar != null) {
                    SongActionItem("Queue similar online songs", Icons.AutoMirrored.Filled.QueueMusic) { closeAfter(onQueueSimilar) }
                } else {
                    SongActionItem("Play next", Icons.AutoMirrored.Filled.QueueMusic) { closeAfter(onPlayNext) }
                },
                onAddToQueue?.let { SongActionItem("Add to queue", Icons.AutoMirrored.Filled.PlaylistPlay) { closeAfter(it) } },
            ) + downloadActions + listOfNotNull(
                SongActionItem("Add to playlist", Icons.AutoMirrored.Filled.PlaylistAdd) { page = SongModalPage.Playlists },
                if (selectionCount == 1 && onOpenArtist != null) SongActionItem("Go to artist", Icons.Filled.Person) { closeAfter(onOpenArtist) } else null,
                if (selectionCount == 1 && onOpenAlbum != null) SongActionItem("Go to album", Icons.Filled.Album) { closeAfter(onOpenAlbum) } else null,
                if (selectionCount == 1) SongActionItem("Show properties", Icons.Filled.Info) {
                    if (onOpenProperties == null) page = SongModalPage.Properties else closeAfter(onOpenProperties)
                } else null,
                if (selectionCount == 1 && onSelect != null) SongActionItem("Select", Icons.Filled.CheckCircle) { closeAfter(onSelect) } else null,
                // Done by the other device itself (G11, G02).
                if (selectionCount == 1 && remoteLibrary != null && policy.remoteSongInfo) {
                    SongActionItem("Edit info", Icons.Filled.Edit) { page = SongModalPage.EditInfo }
                } else null,
                if (selectionCount == 1 && remoteLibrary != null && policy.remoteDownloads) {
                    SongActionItem("Download on ${remoteLibrary.deviceName}", Icons.Filled.Download) { page = SongModalPage.Download }
                } else null,
                SongActionItem("Share", Icons.Filled.Share) { closeAfter(onShare) },
            )).filter { action ->
                if (online && !action.availableOnline(song)) return@filter false
                when (action.label) {
                    "Play" -> policy.playback && policy.queueEditing
                    "Play next", "Add to queue", "Queue similar online songs" -> policy.queueEditing
                    "Add to playlist" -> policy.playlistEditing
                    "Share" -> policy.localFiles
                    "Go to artist", "Go to album" -> policy.capabilities.libraryBrowsing
                    else -> true
                }
            }
            val deleteAction = if (policy.recycleSongs && !online) SongActionItem("Delete", Icons.Filled.DeleteOutline) {
                page = SongModalPage.ConfirmDelete
            } else null

            if (asDropdown) {
                SongActionsDropdown(
                    actions = mainActions,
                    deleteAction = deleteAction,
                    onDismiss = onDismiss,
                    offset = dropdownOffset,
                )
            } else {
                SongActionsModal(
                    song = song,
                    selectionCount = selectionCount,
                    actions = mainActions + listOfNotNull(deleteAction),
                    onDismiss = onDismiss,
                    useActionGrid = useActionGrid,
                )
            }
        }
    }
}

@Composable
private fun SongActionsDropdown(
    actions: List<SongActionItem>,
    deleteAction: SongActionItem?,
    onDismiss: () -> Unit,
    offset: Offset,
) {
    // A zero-size Box positioned at the exact pixel click location acts as the anchor,
    // so DropdownMenu opens precisely from the cursor without any Compose auto-centering.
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
internal fun PlaylistPickerDialog(
    song: Song? = null,
    playlists: List<Playlist>,
    onDismiss: () -> Unit,
    onSelect: (Long) -> Unit,
) {
    val haptic = LocalHapticController.current
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (song != null) "Add \"${song.title}\" to playlist" else "Add to playlist") },
        text = {
            if (playlists.isEmpty()) {
                InamiEmptyState(message = "No playlists yet", icon = Icons.AutoMirrored.Outlined.QueueMusic, hint = "Create one from the Playlists tab.", compact = true)
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxWidth().heightIn(max = 380.dp),
                    contentPadding = PaddingValues(vertical = 4.dp),
                ) {
                    items(playlists, key = Playlist::id) { playlist ->
                        ListItem(
                            modifier = Modifier.clickable { haptic.quickClick(); onSelect(playlist.id) },
                            colors = ListItemDefaults.colors(containerColor = androidx.compose.ui.graphics.Color.Transparent),
                            headlineContent = { Text(playlist.name) },
                            supportingContent = { Text("${playlist.trackCount} ${if (playlist.trackCount == 1) "song" else "songs"}") },
                            leadingContent = {
                                ArtworkImage(
                                    playlist.coverModel,
                                    null,
                                    Modifier.size(44.dp),
                                    shape = MaterialTheme.shapes.small,
                                )
                            },
                        )
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(onClick = { haptic.quickClick(); onDismiss() }, shapes = ButtonDefaults.shapes()) { Text("Cancel") }
        },
    )
}

@Composable
private fun SongPropertiesDialog(song: Song, onDismiss: () -> Unit) {
    val haptic = LocalHapticController.current
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Song properties") },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth().heightIn(max = 480.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Surface(
                    shape = MaterialTheme.shapes.large,
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        ArtworkImage(song.artworkUri, null, Modifier.size(68.dp), shape = MaterialTheme.shapes.small)
                        Column(Modifier.padding(start = 14.dp).weight(1f)) {
                            Text(
                                song.title,
                                style = MaterialTheme.typography.titleMediumEmphasized,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                song.artist,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                style = MaterialTheme.typography.bodyMedium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
                Text("Details", style = MaterialTheme.typography.titleSmallEmphasized)
                SelectionContainer {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        song.detailRows().forEach { (label, value) -> PropertyRow(label, value) }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { haptic.quickClick(); onDismiss() }, shapes = ButtonDefaults.shapes()) { Text("Close") }
        },
    )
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
    val haptic = LocalHapticController.current
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    ) {
        Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(bottom = 16.dp)) {
            Text("Add ${song.title} to", style = MaterialTheme.typography.headlineSmall, modifier = Modifier.padding(20.dp, 8.dp))
            if (playlists.isEmpty()) {
                InamiEmptyState(message = "No playlists yet", icon = Icons.AutoMirrored.Outlined.QueueMusic, hint = "Create one from the Playlists tab.", compact = true, modifier = Modifier.padding(20.dp, 28.dp))
            } else {
                LazyColumn(contentPadding = PaddingValues(bottom = 12.dp)) {
                    items(playlists, key = Playlist::id) { playlist ->
                        ListItem(
                            modifier = Modifier.selectable(selected = false, onClick = { haptic.quickClick(); onSelect(playlist.id) }),
                            headlineContent = { Text(playlist.name) },
                            supportingContent = { Text("${playlist.trackCount} songs") },
                            leadingContent = {
                                ArtworkImage(
                                    playlist.coverModel,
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
    val haptic = LocalHapticController.current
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
                InamiTooltip("Back to actions") {
                    IconButton(onClick = { haptic.quickClick(); onBack() }, shapes = IconButtonDefaults.shapes()) { Icon(Icons.Filled.Close, contentDescription = "Back to actions") }
                }
            }
            Surface(shape = MaterialTheme.shapes.extraLarge, color = MaterialTheme.colorScheme.surfaceContainerHigh) {
                Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                    ArtworkImage(song.artworkUri, null, Modifier.size(88.dp))
                    Column(Modifier.padding(start = 16.dp).weight(1f)) {
                        Text(song.title, style = MaterialTheme.typography.titleLargeEmphasized, maxLines = 2, overflow = TextOverflow.Ellipsis)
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
    val haptic = LocalHapticController.current
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(if (com.tanos.inami.app.LocalRecycleBinEnabled.current) "Move song to recycling bin?" else "Delete song for good?")
        },
        text = {
            Text("“${song.title}”. ${com.tanos.inami.app.deleteOutcomeText(1, com.tanos.inami.app.LocalRecycleBinEnabled.current)}")
        },
        confirmButton = { Button(onClick = { haptic.successPulse(); onConfirm() }, shapes = ButtonDefaults.shapes()) { Text("Delete") } },
        dismissButton = { TextButton(onClick = { haptic.quickClick(); onDismiss() }, shapes = ButtonDefaults.shapes()) { Text("Cancel") } },
    )
}

@Composable
private fun ConfirmForceDeleteModal(song: Song, onDismiss: () -> Unit, onConfirm: () -> Unit) {
    val haptic = LocalHapticController.current
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Recycling failed", color = MaterialTheme.colorScheme.error) },
        text = { Text("Could not move \"${song.title}\" to the recycling bin. Would you like to force delete it from the device permanently?") },
        confirmButton = {
            Button(
                onClick = { haptic.successPulse(); onConfirm() },
                colors = androidx.compose.material3.ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                shapes = ButtonDefaults.shapes(),
            ) {
                Text("Force Delete")
            }
        },
        dismissButton = { TextButton(onClick = { haptic.quickClick(); onDismiss() }, shapes = ButtonDefaults.shapes()) { Text("Cancel") } },
    )
}

@Composable
private fun SongModalHeader(song: Song, selectionCount: Int, onDismiss: () -> Unit) {
    val haptic = LocalHapticController.current
    Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        ArtworkImage(song.artworkUri, null, Modifier.size(58.dp))
        Column(Modifier.padding(horizontal = 14.dp).weight(1f)) {
            Text(
                if (selectionCount > 1) "$selectionCount songs selected" else song.title,
                style = MaterialTheme.typography.titleMediumEmphasized,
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
        InamiTooltip("Close") {
            IconButton(onClick = { haptic.quickClick(); onDismiss() }, shapes = IconButtonDefaults.shapes()) { Icon(Icons.Filled.Close, contentDescription = "Close") }
        }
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
    sampleRate?.takeIf { it > 0 }?.let { add("Sample rate" to sampleRateLabel(it, mimeType)) }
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

private fun sampleRateLabel(sampleRate: Int, mimeType: String?): String {
    val dsd = mimeType?.lowercase()?.let { "dsf" in it || "dff" in it || "dsd" in it } == true || sampleRate > 1_000_000
    if (!dsd) return "${"%.1f".format(sampleRate / 1000.0)} kHz"
    val multiple = if (sampleRate % 44_100 == 0) sampleRate / 44_100 else sampleRate / 48_000
    return "DSD$multiple · ${"%.4f".format(sampleRate / 1_000_000.0)} MHz"
}
