@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package com.tanos.inami.feature.library.browse

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material.icons.automirrored.rounded.PlaylistPlay
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ContentCut
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.DeleteForever
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.RingVolume
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.tanos.inami.designsystem.component.AppMessages
import com.tanos.inami.designsystem.component.ArtworkImage
import com.tanos.inami.designsystem.component.InamiActionSheet
import com.tanos.inami.designsystem.component.InamiArtworkShapes
import com.tanos.inami.designsystem.component.InamiConfirmDialog
import com.tanos.inami.designsystem.component.SheetAction
import com.tanos.inami.feature.library.playlist.PlaylistPickerSheet
import com.tanos.inami.feature.library.playlist.pickerSubtitle
import com.tanos.inami.feature.library.playlist.toPickerItems
import com.tanos.inami.model.Playlist
import com.tanos.inami.model.Song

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
    /** Where the small properties sheet leads on to; null when there is no fuller page. */
    fullPage: FullSongPage? = null,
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
        SongModalPage.Properties -> SongPropertiesSheet(
            song = song,
            onDismiss = onDismiss,
            onBack = { page = SongModalPage.Actions },
            fullPage = fullPage?.let { full ->
                FullSongPage(full.editable) {
                    onDismiss()
                    full.open()
                }
            },
        )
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
                subtitle = song.pickerSubtitle(),
                songId = song.id.takeUnless { online },
                onDismiss = { page = SongModalPage.Actions },
                onAdd = { playlistIds ->
                    playlistIds.forEach(onAddToPlaylist)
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
                add(SheetAction("Show properties", Icons.Rounded.Info, closes = false) { page = SongModalPage.Properties })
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
                            AppMessages.show("Couldn't delete “${song.title}” on the other device.")
                            onDone()
                        }
                    }
                }
            },
        )
    }
}

@Composable
private fun ConfirmDeleteModal(song: Song, enabled: Boolean, onDismiss: () -> Unit, onConfirm: () -> Unit) {
    val recycles = com.tanos.inami.app.LocalRecycleBinEnabled.current
    InamiConfirmDialog(
        title = if (recycles) "Move “${song.title}” to the recycling bin?" else "Delete “${song.title}” for good?",
        text = com.tanos.inami.app.deleteOutcomeText(1, recycles),
        confirmLabel = if (recycles) "Move to bin" else "Delete",
        onConfirm = onConfirm,
        onDismiss = onDismiss,
        icon = Icons.Rounded.Delete,
        destructive = true,
        confirmEnabled = enabled,
    )
}

@Composable
private fun ConfirmForceDeleteModal(song: Song, onDismiss: () -> Unit, onConfirm: () -> Unit) {
    InamiConfirmDialog(
        title = "Delete “${song.title}” for good?",
        text = "It couldn't be moved to the recycling bin. You can delete it from this device instead, but that can't be undone.",
        confirmLabel = "Delete for good",
        onConfirm = onConfirm,
        onDismiss = onDismiss,
        icon = Icons.Rounded.DeleteForever,
        destructive = true,
    )
}
