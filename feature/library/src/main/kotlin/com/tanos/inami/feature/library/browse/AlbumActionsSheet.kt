package com.tanos.inami.feature.library.browse

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.PlaylistAdd
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.designsystem.artwork.coverModel
import com.tanos.inami.designsystem.component.ArtworkImage
import com.tanos.inami.designsystem.component.InamiArtworkShapes
import com.tanos.inami.designsystem.component.ModalBottomSheet
import com.tanos.inami.designsystem.component.rememberModalBottomSheetState
import com.tanos.inami.feature.library.playlist.PlaylistPickerItem
import com.tanos.inami.feature.library.playlist.PlaylistPickerSheet
import com.tanos.inami.model.Album
import com.tanos.inami.model.Artist
import com.tanos.inami.model.Song

private data class CollectionAction(
    val label: String,
    val icon: ImageVector,
    val dismiss: Boolean = true,
    val run: () -> Unit,
)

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
        deleteMessage = { count -> "All $count songs in this album." },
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
            "All $count songs by ${artist.name}."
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
    val haptic = LocalHapticController.current
    val context = LocalContext.current
    val playlists by viewModel.playlists.collectAsStateWithLifecycle()
    var songs by remember(collectionKey) { mutableStateOf<List<Song>?>(null) }
    var showPlaylistPicker by remember(collectionKey) { mutableStateOf(false) }
    var showDeleteConfirmation by remember(collectionKey) { mutableStateOf(false) }

    LaunchedEffect(collectionKey) {
        haptic.accordionUnfold()
        onLoadSongs { songs = it }
    }

    val loadedSongs = songs.orEmpty()
    val actionsEnabled = loadedSongs.isNotEmpty()
    val actions = listOf(
        CollectionAction("Play", Icons.Filled.PlayArrow) {
            haptic.microDialPrecision()
            viewModel.play(loadedSongs)
        },
        CollectionAction("Shuffle", Icons.Filled.Shuffle) {
            haptic.screenTransition()
            viewModel.play(loadedSongs.shuffled())
        },
        CollectionAction("Add to playlist", Icons.Filled.PlaylistAdd, dismiss = false) {
            haptic.screenTransition()
            showPlaylistPicker = true
        },
        CollectionAction("Share", Icons.Filled.Share) {
            haptic.screenTransition()
            shareSongs(context, title, loadedSongs)
        },
        CollectionAction("Delete", Icons.Filled.DeleteOutline, dismiss = false) {
            haptic.screenTransition()
            showDeleteConfirmation = true
        },
    )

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
            Row(
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                ArtworkImage(
                    model = artworkUri,
                    contentDescription = null,
                    shape = artworkShape,
                    modifier = Modifier.size(64.dp),
                )
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = "$declaredTrackCount ${if (declaredTrackCount == 1) "song" else "songs"}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            HorizontalDivider(modifier = Modifier.padding(vertical = 10.dp))
            if (songs == null) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(vertical = 20.dp),
                    horizontalArrangement = Arrangement.Center,
                ) {
                    LoadingIndicator(modifier = Modifier.size(24.dp))
                }
            } else if (loadedSongs.isEmpty()) {
                Text(
                    text = emptyMessage,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 24.dp, vertical = 14.dp),
                )
            } else {
                actions.forEach { action ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .alpha(if (actionsEnabled) 1f else 0.38f)
                            .clickable(enabled = actionsEnabled) {
                                if (action.dismiss) onDismiss()
                                action.run()
                            }
                            .padding(horizontal = 24.dp, vertical = 14.dp),
                        horizontalArrangement = Arrangement.spacedBy(20.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector = action.icon,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Text(action.label, style = MaterialTheme.typography.bodyLarge)
                    }
                }
            }
        }
    }

    if (showPlaylistPicker) {
        PlaylistPickerSheet(
            items = playlists.map { playlist ->
                PlaylistPickerItem(
                    id = playlist.id.toString(),
                    title = playlist.name,
                    supportingText = "${playlist.trackCount} songs",
                    artworkUri = playlist.coverModel,
                )
            },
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
                        viewModel.recycle(loadedSongs.mapTo(linkedSetOf(), Song::id))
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
