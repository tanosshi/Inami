package com.tanos.inami.feature.library.browse

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.platform.LocalContext
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tanos.inami.common.countOf
import com.tanos.inami.designsystem.component.ArtworkImage
import com.tanos.inami.designsystem.component.InamiActionSheet
import com.tanos.inami.designsystem.component.InamiArtworkShapes
import com.tanos.inami.designsystem.component.SheetAction
import com.tanos.inami.feature.library.playlist.PlaylistPickerSheet
import com.tanos.inami.feature.library.playlist.toPickerItems
import com.tanos.inami.model.Album
import com.tanos.inami.model.Artist
import com.tanos.inami.model.Song

@Composable
fun AlbumActionsSheet(
    album: Album,
    onDismiss: () -> Unit,
    viewModel: SongActionsViewModel = hiltViewModel(),
) {
    LibraryCollectionActionsSheet(
        collectionKey = album.id,
        title = album.name,
        subtitle = album.artistName,
        artworkUri = album.artworkUri,
        artworkShape = InamiArtworkShapes.compact,
        declaredTrackCount = album.trackCount,
        emptyMessage = "No songs in this album",
        deleteTitle = "Delete album?",
        deleteMessage = { count -> if (count == 1) "The only song in this album." else "All ${countOf(count, "song")} in this album." },
        onLoadSongs = { onLoaded -> viewModel.loadAlbumSongs(album.id, onLoaded) },
        onDismiss = onDismiss,
        viewModel = viewModel,
    )
}

@Composable
fun ArtistActionsSheet(
    artist: Artist,
    onDismiss: () -> Unit,
    viewModel: SongActionsViewModel = hiltViewModel(),
) {
    LibraryCollectionActionsSheet(
        collectionKey = artist.id,
        title = artist.name,
        subtitle = artist.country?.takeIf(String::isNotBlank)
            ?: "${artist.albumCount} ${if (artist.albumCount == 1) "album" else "albums"}",
        artworkUri = artist.imageUri,
        artworkShape = CircleShape,
        declaredTrackCount = artist.trackCount,
        emptyMessage = "No songs by this artist",
        deleteTitle = "Delete artist?",
        deleteMessage = { count ->
            if (count == 1) "The only song by ${artist.name}." else "All ${countOf(count, "song")} by ${artist.name}."
        },
        onLoadSongs = { onLoaded -> viewModel.loadArtistSongs(artist.id, onLoaded) },
        onDismiss = onDismiss,
        viewModel = viewModel,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun LibraryCollectionActionsSheet(
    collectionKey: Long,
    title: String,
    subtitle: String,
    artworkUri: String?,
    artworkShape: Shape,
    declaredTrackCount: Int,
    emptyMessage: String,
    deleteTitle: String,
    deleteMessage: (Int) -> String,
    onLoadSongs: ((List<Song>) -> Unit) -> Unit,
    onDismiss: () -> Unit,
    viewModel: SongActionsViewModel,
) {
    val context = LocalContext.current
    val playlists by viewModel.playlists.collectAsStateWithLifecycle()
    var songs by remember(collectionKey) { mutableStateOf<List<Song>?>(null) }
    var showPlaylistPicker by remember(collectionKey) { mutableStateOf(false) }
    var showDeleteConfirmation by remember(collectionKey) { mutableStateOf(false) }

    LaunchedEffect(collectionKey) {
        onLoadSongs { songs = it }
    }

    val loadedSongs = songs.orEmpty()
    val ready = loadedSongs.isNotEmpty()
    val empty = songs?.isEmpty() == true
    val policy = com.tanos.inami.app.LocalBackendUiPolicy.current
    val primary = buildList {
        if (policy.playback && policy.queueEditing) {
            add(SheetAction("Play", Icons.Rounded.PlayArrow, emphasized = true, enabled = ready) { viewModel.play(loadedSongs) })
            add(SheetAction("Shuffle", Icons.Rounded.Shuffle, enabled = ready) { viewModel.play(loadedSongs.shuffled()) })
        }
        if (policy.playlistEditing) {
            add(
                SheetAction(
                    "Add to playlist",
                    Icons.AutoMirrored.Rounded.PlaylistAdd,
                    shortLabel = "Playlist",
                    enabled = ready,
                    closes = false,
                ) { showPlaylistPicker = true },
            )
        }
    }
    val share = buildList {
        if (policy.localFiles) {
            add(SheetAction("Share", Icons.Rounded.Share, enabled = ready) { shareSongs(context, title, loadedSongs) })
        }
    }
    val removal = buildList {
        if (policy.recycleSongs) {
            add(
                SheetAction("Delete", Icons.Rounded.DeleteOutline, destructive = true, enabled = ready, closes = false) {
                    showDeleteConfirmation = true
                },
            )
        }
    }
    InamiActionSheet(
        title = title,
        subtitle = subtitle,
        detail = if (empty) emptyMessage else countOf(songs?.size ?: declaredTrackCount, "song"),
        primary = if (empty) emptyList() else primary,
        groups = if (empty) emptyList() else listOf(share, removal),
        onDismiss = onDismiss,
        artwork = { ArtworkImage(artworkUri, null, it, shape = artworkShape) },
    )

    if (showPlaylistPicker) {
        PlaylistPickerSheet(
            items = playlists.toPickerItems(),
            onSelect = { playlist ->
                viewModel.addToPlaylist(loadedSongs.map(Song::id), playlist.id.toLong())
                showPlaylistPicker = false
                onDismiss()
            },
            onDismiss = { showPlaylistPicker = false },
        )
    }

    if (showDeleteConfirmation) {
        AlertDialog(
            onDismissRequest = { showDeleteConfirmation = false },
            title = { Text(deleteTitle) },
            text = {
                Text(
                    deleteMessage(loadedSongs.size) + " " +
                        com.tanos.inami.app.deleteOutcomeText(loadedSongs.size, com.tanos.inami.app.LocalRecycleBinEnabled.current),
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        val appContext = context.applicationContext
                        viewModel.recycle(loadedSongs.mapTo(linkedSetOf(), Song::id)) { deleted ->
                            if (!deleted) {
                                Toast.makeText(appContext, "Couldn't delete the songs of \"$title\".", Toast.LENGTH_LONG).show()
                            }
                        }
                        showDeleteConfirmation = false
                        onDismiss()
                    },
                    shapes = ButtonDefaults.shapes(),
                ) {
                    Text("Delete")
                }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteConfirmation = false }, shapes = ButtonDefaults.shapes()) {
                    Text("Cancel")
                }
            },
        )
    }
}

private fun shareSongs(context: Context, chooserTitle: String, songs: List<Song>) {
    val uris = ArrayList(songs.mapNotNull { song ->
        song.sourceUri.takeIf(String::isNotBlank)?.let(Uri::parse)
    })
    if (uris.isEmpty()) return

    runCatching {
        val intent = Intent(
            if (uris.size == 1) Intent.ACTION_SEND else Intent.ACTION_SEND_MULTIPLE,
        ).apply {
            type = "audio/*"
            if (uris.size == 1) {
                putExtra(Intent.EXTRA_STREAM, uris.single())
            } else {
                putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris)
            }
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(intent, chooserTitle))
    }
}
