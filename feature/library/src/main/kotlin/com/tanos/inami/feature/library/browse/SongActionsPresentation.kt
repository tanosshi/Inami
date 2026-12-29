@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package com.tanos.inami.feature.library.browse

import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material.icons.automirrored.rounded.PlaylistPlay
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ContentCut
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.RingVolume
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.tanos.inami.data.SongOrigin
import com.tanos.inami.data.origin
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.designsystem.component.ArtworkImage
import com.tanos.inami.designsystem.component.InamiActionSheet
import com.tanos.inami.designsystem.component.InamiArtworkShapes
import com.tanos.inami.designsystem.component.InamiTooltip
import com.tanos.inami.designsystem.component.ModalBottomSheet
import com.tanos.inami.designsystem.component.SheetAction
import com.tanos.inami.designsystem.component.rememberModalBottomSheetState
import com.tanos.inami.designsystem.theme.cardShapes
import com.tanos.inami.feature.library.playlist.PlaylistPickerSheet
import com.tanos.inami.feature.library.playlist.toPickerItems
import com.tanos.inami.model.Playlist
import com.tanos.inami.model.Song
import com.tanos.inami.model.StreamSource
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private enum class SongModalPage { Actions, Playlists, Properties, ConfirmDelete, EditInfo, Download }

@Composable
internal fun SongActionsPresentation(
    song: Song,
    playlists: List<Playlist>,
    onDismiss: () -> Unit,
    onPlay: () -> Unit,
    onPlayNext: () -> Unit,
    /** The sheet came from the player: the song already plays, so its speed and trim take the place of playing it. */
    fromPlayer: Boolean = false,
    onQueueSimilar: () -> Unit = {},
    /** Speed and pitch of what is playing; only the player offers it. */
    onOpenSpeed: (() -> Unit)? = null,
    speedSummary: String? = null,
    /** Opens the trim of what is playing; only the player offers it. */
    onOpenTrim: (() -> Unit)? = null,
    trimSummary: String? = null,
    onForgetTrim: (() -> Unit)? = null,
    onAddToPlaylist: (Long) -> Unit,
    onOpenArtist: (() -> Unit)?,
    onOpenAlbum: (() -> Unit)?,
    onSelect: (() -> Unit)?,
    onDelete: ((Boolean) -> Unit) -> Unit,
    onForceDelete: () -> Unit,
    onShare: () -> Unit,
    onOpenProperties: (() -> Unit)? = null,
    /** A song streamed online: it has no file, album or library entry to act on. */
    online: Boolean = false,
    /** Saves an online song to the library; null hides the action. */
    onDownload: (() -> Unit)? = null,
    /** Appends an online song to the end of the queue; null hides the action. */
    onAddToQueue: (() -> Unit)? = null,
    /** Copies the song to the phone's ringtones; null hides the action. */
    onRingtone: (() -> Unit)? = null,
) {
    val policy = com.tanos.inami.app.LocalBackendUiPolicy.current
    val remoteLibrary = com.tanos.inami.app.LocalRemoteLibrary.current
    var page by remember(song.id) { mutableStateOf(SongModalPage.Actions) }
    when (page) {
        SongModalPage.Properties -> SongPropertiesModal(song, onDismiss) { page = SongModalPage.Actions }
        SongModalPage.ConfirmDelete -> SongDeleteDialogs(
            song = song,
            onDelete = onDelete,
            onForceDelete = onForceDelete,
            onCancel = { page = SongModalPage.Actions },
            onDone = onDismiss,
        )
        SongModalPage.EditInfo -> remoteLibrary?.let {
            com.tanos.inami.app.RemoteSongInfoEditor(song, it, onDismiss = { page = SongModalPage.Actions }, onSaved = onDismiss)
        }
        SongModalPage.Download -> remoteLibrary?.let {
            com.tanos.inami.app.RemoteDownloadNotice(listOf(song.id), it, onDismiss = onDismiss)
        }
        SongModalPage.Playlists -> {
            PlaylistPickerSheet(
                items = remember(playlists) { playlists.toPickerItems() },
                title = "Add ${song.title} to",
                onDismiss = { page = SongModalPage.Actions },
                onSelect = { item ->
                    onAddToPlaylist(item.id.toLong())
                    onDismiss()
                },
            )
        }
        SongModalPage.Actions -> {
            // Queueing and sharing need the song's page; a name-only pick (Last.fm) can only be played and looked up.
            val linked = !online || !song.streamSourceUrl.isNullOrBlank()
            val primary = buildList {
                if (fromPlayer) {
                    if (onOpenSpeed != null && policy.localFiles) {
                        add(
                            SheetAction(
                                "Speed and pitch",
                                Icons.Rounded.Speed,
                                shortLabel = "Speed",
                                value = speedSummary,
                                emphasized = speedSummary != null,
                                onClick = onOpenSpeed,
                            ),
                        )
                    }
                    if (onOpenTrim != null && policy.localFiles) {
                        add(
                            SheetAction(
                                "Trim",
                                Icons.Rounded.ContentCut,
                                value = trimSummary,
                                emphasized = trimSummary != null,
                                onClick = onOpenTrim,
                            ),
                        )
                    }
                } else {
                    if (policy.playback && policy.queueEditing) {
                        add(SheetAction("Play", Icons.Rounded.PlayArrow, emphasized = true, onClick = onPlay))
                    }
                    if (policy.queueEditing && linked) {
                        add(SheetAction("Play next", Icons.AutoMirrored.Rounded.QueueMusic, onClick = onPlayNext))
                    }
                }
                if (policy.playlistEditing && linked) {
                    add(
                        SheetAction(
                            "Add to playlist",
                            Icons.AutoMirrored.Rounded.PlaylistAdd,
                            shortLabel = "Playlist",
                            closes = false,
                        ) { page = SongModalPage.Playlists },
                    )
                }
            }
            val queue = buildList {
                if (fromPlayer && policy.queueEditing) {
                    add(SheetAction("Queue similar online songs", Icons.AutoMirrored.Rounded.QueueMusic, onClick = onQueueSimilar))
                }
                if (onAddToQueue != null && policy.queueEditing && linked) {
                    add(SheetAction("Add to queue", Icons.AutoMirrored.Rounded.PlaylistPlay, onClick = onAddToQueue))
                }
                if (online && onDownload != null && linked) {
                    add(SheetAction("Download", Icons.Rounded.Download, onClick = onDownload))
                }
                if (onForgetTrim != null && policy.localFiles) {
                    add(SheetAction("Forget trim", Icons.Rounded.ContentCut, value = trimSummary, onClick = onForgetTrim))
                }
                // Done by the other device itself (G02).
                if (remoteLibrary != null && policy.remoteDownloads && !online) {
                    add(
                        SheetAction("Download on ${remoteLibrary.deviceName}", Icons.Rounded.Download, closes = false) {
                            page = SongModalPage.Download
                        },
                    )
                }
            }
            val places = buildList {
                if (onOpenArtist != null && policy.capabilities.libraryBrowsing) {
                    add(SheetAction("Go to artist", Icons.Rounded.Person, onClick = onOpenArtist))
                }
                if (onOpenAlbum != null && policy.capabilities.libraryBrowsing && !online) {
                    add(SheetAction("Go to album", Icons.Rounded.Album, onClick = onOpenAlbum))
                }
            }
            val more = buildList {
                add(
                    if (onOpenProperties != null) {
                        SheetAction("Show properties", Icons.Rounded.Info, onClick = onOpenProperties)
                    } else {
                        SheetAction("Show properties", Icons.Rounded.Info, closes = false) { page = SongModalPage.Properties }
                    },
                )
                // Done by the other device itself (G11).
                if (remoteLibrary != null && policy.remoteSongInfo && !online) {
                    add(SheetAction("Edit info", Icons.Rounded.Edit, closes = false) { page = SongModalPage.EditInfo })
                }
                if (onSelect != null && !online) add(SheetAction("Select", Icons.Rounded.CheckCircle, onClick = onSelect))
                if (onRingtone != null && policy.localFiles && !online) {
                    add(SheetAction("Save as ringtone", Icons.Rounded.RingVolume, onClick = onRingtone))
                }
                if (policy.localFiles && linked) add(SheetAction("Share", Icons.Rounded.Share, onClick = onShare))
            }
            val removal = buildList {
                if (policy.recycleSongs && !online) {
                    add(
                        SheetAction("Delete", Icons.Rounded.DeleteOutline, destructive = true, closes = false) {
                            page = SongModalPage.ConfirmDelete
                        },
                    )
                }
            }
            InamiActionSheet(
                title = song.title,
                subtitle = song.artist,
                primary = primary,
                groups = listOf(queue, places, more, removal),
                onDismiss = onDismiss,
                artwork = { ArtworkImage(song.artworkUri, null, it, shape = InamiArtworkShapes.thumbnail) },
            )
        }
    }
}

/** Asks before a song is deleted, and again when the recycling bin can't take it. */
@Composable
internal fun SongDeleteDialogs(
    song: Song,
    onDelete: ((Boolean) -> Unit) -> Unit,
    onForceDelete: () -> Unit,
    onCancel: () -> Unit,
    onDone: () -> Unit,
) {
    val localFiles = com.tanos.inami.app.LocalBackendUiPolicy.current.localFiles
    val appContext = LocalContext.current.applicationContext
    var deleting by remember(song.id) { mutableStateOf(false) }
    var recyclingFailed by remember(song.id) { mutableStateOf(false) }
    if (recyclingFailed) {
        ConfirmForceDeleteModal(
            song = song,
            onDismiss = onCancel,
            onConfirm = {
                onForceDelete()
                onDone()
            },
        )
    } else {
        ConfirmDeleteModal(
            song = song,
            enabled = !deleting,
            onDismiss = onCancel,
            onConfirm = {
                deleting = true
                onDelete { success ->
                    when {
                        success -> onDone()
                        localFiles -> recyclingFailed = true
                        // Another device's songs can only go to its recycle bin, never be deleted from here.
                        else -> {
                            Toast.makeText(appContext, "Couldn't delete \"${song.title}\" on the other device.", Toast.LENGTH_LONG).show()
                            onDone()
                        }
                    }
                }
            },
        )
    }
}

@Composable
private fun SongPropertiesModal(song: Song, onDismiss: () -> Unit, onBack: () -> Unit) {
    val origin = rememberOrigin(song)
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
            Surface(shape = cardShapes.extraLarge, color = MaterialTheme.colorScheme.surfaceContainerHigh) {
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
                    song.detailRows(origin).forEach { (label, value) -> PropertyRow(label, value) }
                }
            }
        }
    }
}

@Composable
private fun ConfirmDeleteModal(song: Song, enabled: Boolean, onDismiss: () -> Unit, onConfirm: () -> Unit) {
    val haptic = LocalHapticController.current
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(if (com.tanos.inami.app.LocalRecycleBinEnabled.current) "Move song to recycling bin?" else "Delete song for good?")
        },
        text = {
            Text("“${song.title}”. ${com.tanos.inami.app.deleteOutcomeText(1, com.tanos.inami.app.LocalRecycleBinEnabled.current)}")
        },
        confirmButton = {
            Button(onClick = { haptic.successPulse(); onConfirm() }, enabled = enabled, shapes = ButtonDefaults.shapes()) { Text("Delete") }
        },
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
                colors = androidx.compose.material3.ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error, contentColor = MaterialTheme.colorScheme.onError),
                shapes = ButtonDefaults.shapes(),
            ) {
                Text("Force Delete")
            }
        },
        dismissButton = { TextButton(onClick = { haptic.quickClick(); onDismiss() }, shapes = ButtonDefaults.shapes()) { Text("Cancel") } },
    )
}

@Composable
private fun PropertyRow(label: String, value: String) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, modifier = Modifier.padding(start = 24.dp).weight(1f, fill = false), maxLines = 8, overflow = TextOverflow.Ellipsis)
    }
}

/** Null for the moment it takes to ask Android where the file lies. */
@Composable
private fun rememberOrigin(song: Song): SongOrigin? {
    val context = LocalContext.current.applicationContext
    return produceState<SongOrigin?>(null, song) { value = withContext(Dispatchers.IO) { song.origin(context) } }.value
}

private fun Song.detailRows(origin: SongOrigin?): List<Pair<String, String>> = buildList {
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
    streamSourceBackend?.takeIf { it != StreamSource.SERVER }?.let { add("Stream backend" to it.name) }
    origin?.let { add(it.label to it.value) }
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
