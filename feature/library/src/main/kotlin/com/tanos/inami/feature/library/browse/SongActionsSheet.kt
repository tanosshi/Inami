package com.tanos.inami.feature.library.browse

import android.content.Context
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Album
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PlaylistAdd
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.QueueMusic
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.tanos.inami.data.MusicRepository
import com.tanos.inami.data.PlayerController
import com.tanos.inami.data.PlaylistRepository
import com.tanos.inami.data.RecyclingBinRepository
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.designsystem.component.ArtworkImage
import com.tanos.inami.feature.library.playlist.PlaylistPickerItem
import com.tanos.inami.feature.library.playlist.PlaylistPickerSheet
import com.tanos.inami.model.MediaItemSpec
import com.tanos.inami.model.Song
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class SongActionsViewModel @Inject constructor(
    private val playerController: PlayerController,
    private val musicRepository: MusicRepository,
    private val recyclingBinRepository: RecyclingBinRepository,
    private val playlistRepository: PlaylistRepository,
) : ViewModel() {

    val playlists = playlistRepository.observePlaylists()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val currentSongId = playerController.state
        .map { it.currentSong?.id }
        .distinctUntilChanged()
        .stateIn(
            viewModelScope,
            SharingStarted.WhileSubscribed(5_000),
            playerController.state.value.currentSong?.id,
        )

    fun play(song: Song) = playerController.setQueue(listOf(song.toSpec()), 0)

    fun play(songs: List<Song>) {
        if (songs.isNotEmpty()) playerController.setQueue(songs.map { it.toSpec() }, 0)
    }

    fun play(songIds: List<Long>, onComplete: () -> Unit = {}) {
        if (songIds.isEmpty()) return
        viewModelScope.launch {
            play(musicRepository.getSongs(songIds))
            onComplete()
        }
    }

    fun loadSongs(songIds: List<Long>, onLoaded: (List<Song>) -> Unit) {
        if (songIds.isEmpty()) return
        viewModelScope.launch { onLoaded(musicRepository.getSongs(songIds)) }
    }

    fun loadAlbumSongs(albumId: Long, onLoaded: (List<Song>) -> Unit) {
        viewModelScope.launch { onLoaded(musicRepository.observeAlbumTracks(albumId).first()) }
    }

    fun loadArtistSongs(artistId: Long, onLoaded: (List<Song>) -> Unit) {
        viewModelScope.launch { onLoaded(musicRepository.observeArtistTracks(artistId).first()) }
    }

    fun playNext(song: Song) = playerController.playNext(song.toSpec())

    fun recycle(song: Song) {
        viewModelScope.launch { recyclingBinRepository.recycle(listOf(song.id)) }
    }

    fun recycle(songIds: Set<Long>) {
        if (songIds.isNotEmpty()) {
            viewModelScope.launch { recyclingBinRepository.recycle(songIds.toList()) }
        }
    }

    fun addToPlaylist(songId: Long, playlistId: Long) {
        addToPlaylist(listOf(songId), playlistId)
    }

    fun addToPlaylist(songIds: List<Long>, playlistId: Long) {
        if (songIds.isNotEmpty()) {
            viewModelScope.launch { playlistRepository.addToPlaylist(playlistId, songIds) }
        }
    }

    fun goToArtist(song: Song, onFound: (Long) -> Unit) {
        viewModelScope.launch {
            musicRepository.observeArtists().first()
                .firstOrNull { it.name.equals(song.artist, ignoreCase = true) }
                ?.let { onFound(it.id) }
        }
    }

    fun goToAlbum(song: Song, onFound: (Long) -> Unit) {
        viewModelScope.launch {
            musicRepository.observeAlbums().first()
                .firstOrNull {
                    it.name.equals(song.album, ignoreCase = true) &&
                        (it.artistName.equals(song.artist, ignoreCase = true) || song.artist.isBlank())
                }
                ?.let { onFound(it.id) }
        }
    }

    private fun Song.toSpec() = MediaItemSpec(
        id = id.toString(),
        uri = sourceUri,
        title = title,
        artist = artist,
        artworkUri = artworkUri,
        source = source,
        sourceUrl = streamSourceUrl,
        sourceBackend = streamSourceBackend?.name,
    )
}

private data class SongAction(
    val label: String,
    val icon: ImageVector,
    val dismiss: Boolean = true,
    val run: () -> Unit,
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SongActionsSheet(
    song: Song,
    onDismiss: () -> Unit,
    onOpenArtist: (Long) -> Unit,
    onOpenAlbum: (Long) -> Unit,
    onOpenProperties: (Long) -> Unit,
    onSelect: (() -> Unit)? = null,
    viewModel: SongActionsViewModel = hiltViewModel(),
) {
    val haptic = LocalHapticController.current
    LaunchedEffect(Unit) {
        haptic.accordionUnfold()
    }
    val context = LocalContext.current
    val playlists by viewModel.playlists.collectAsStateWithLifecycle()
    var showPlaylistPicker by remember { mutableStateOf(false) }
    val actions = listOfNotNull(
        SongAction("Play", Icons.Filled.PlayArrow) { 
            haptic.microDialPrecision()
            viewModel.play(song) 
        },
        SongAction("Play next", Icons.Filled.QueueMusic) { 
            haptic.screenTransition()
            viewModel.playNext(song) 
        },
        SongAction("Add to playlist", Icons.Filled.PlaylistAdd, dismiss = false) {
            haptic.screenTransition()
            showPlaylistPicker = true
        },
        SongAction("Go to artist", Icons.Filled.Person) { 
            haptic.screenTransition()
            viewModel.goToArtist(song, onOpenArtist) 
        },
        SongAction("Go to album", Icons.Filled.Album) { 
            haptic.screenTransition()
            viewModel.goToAlbum(song, onOpenAlbum) 
        },
        SongAction("Show properties", Icons.Filled.Info) { 
            haptic.screenTransition()
            onOpenProperties(song.id) 
        },
        onSelect?.let { select ->
            SongAction("Select", Icons.Filled.CheckCircle) {
                haptic.screenTransition()
                select()
            }
        },
        SongAction("Delete", Icons.Filled.DeleteOutline) { 
            haptic.screenTransition()
            viewModel.recycle(song) 
        },
        SongAction("Share", Icons.Filled.Share) { 
            haptic.screenTransition()
            shareSong(context, song) 
        },
    )
    if (showPlaylistPicker) {
        PlaylistPickerSheet(
            items = playlists.map { playlist ->
                PlaylistPickerItem(
                    id = playlist.id.toString(),
                    title = playlist.name,
                    supportingText = "${playlist.trackCount} songs",
                    artworkUri = playlist.customArtworkUri ?: playlist.artworkUris.firstOrNull(),
                )
            },
            onSelect = { item ->
                viewModel.addToPlaylist(song.id, item.id.toLong())
                onDismiss()
            },
            onDismiss = onDismiss,
        )
    } else {
        ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().navigationBarsPadding().padding(bottom = 12.dp),
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                ArtworkImage(
                    model = song.artworkUri,
                    contentDescription = null,
                    modifier = Modifier.size(56.dp),
                    shape = RoundedCornerShape(10.dp),
                )
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(song.title, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    if (song.artist.isNotBlank()) {
                        Text(
                            song.artist,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    if (song.album.isNotBlank()) {
                        Text(
                            song.album,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
            HorizontalDivider(modifier = Modifier.padding(vertical = 10.dp))
            actions.forEach { action ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable {
                            if (action.dismiss) onDismiss()
                            action.run()
                        }
                        .padding(horizontal = 24.dp, vertical = 14.dp),
                    horizontalArrangement = Arrangement.spacedBy(20.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(action.icon, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(action.label, style = MaterialTheme.typography.bodyLarge)
                }
            }
        }
    }
    }
}

private fun shareSong(context: Context, song: Song) {
    runCatching {
        val intent = android.content.Intent(android.content.Intent.ACTION_SEND).apply {
            type = "audio/*"
            putExtra(android.content.Intent.EXTRA_STREAM, android.net.Uri.parse(song.sourceUri))
            addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(android.content.Intent.createChooser(intent, song.title))
    }
}
