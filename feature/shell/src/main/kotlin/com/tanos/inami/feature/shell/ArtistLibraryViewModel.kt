package com.tanos.inami.feature.shell

import com.tanos.inami.common.userMessage

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tanos.inami.data.FavoritesRepository
import com.tanos.inami.data.MusicRepository
import com.tanos.inami.data.PlaylistRepository
import com.tanos.inami.model.Album
import com.tanos.inami.model.Artist
import com.tanos.inami.model.Playlist
import com.tanos.inami.model.Song
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class ArtistLibraryUiState(
    val artistId: Long? = null,
    val artist: Artist? = null,
    val songs: List<Song> = emptyList(),
    val albums: List<Album> = emptyList(),
    val playlists: List<Playlist> = emptyList(),
    val favoriteSongIds: Set<Long> = emptySet(),
    val message: String? = null,
) {
    val allFavorite: Boolean
        get() = songs.isNotEmpty() && songs.all { it.id in favoriteSongIds }
}

@HiltViewModel
class ArtistLibraryViewModel @Inject constructor(
    private val musicRepository: MusicRepository,
    private val playlistRepository: PlaylistRepository,
    private val favoritesRepository: FavoritesRepository,
) : ViewModel() {
    private val artistId = MutableStateFlow<Long?>(null)
    private val message = MutableStateFlow<String?>(null)
    private val playlistsRequested = MutableStateFlow(false)

    val uiState: StateFlow<ArtistLibraryUiState> = artistId
        .filterNotNull()
        .flatMapLatest { id ->
            combine(
                musicRepository.observeArtistTracks(id),
                musicRepository.observeArtists(listOf(id)).map { it.firstOrNull() },
                playlistsRequested.flatMapLatest { requested ->
                    if (requested) playlistRepository.observePlaylists() else flowOf(emptyList())
                },
                favoritesRepository.observeFavorites(),
                message,
            ) { songs, artist, playlists, favoriteIds, currentMessage ->
                val songIds = songs.mapTo(mutableSetOf(), Song::id)
                ArtistLibraryUiState(
                    artistId = id,
                    artist = artist,
                    songs = songs,
                    albums = songs.toArtistAlbums(id),
                    playlists = playlists.filterNot(Playlist::isSmart),
                    favoriteSongIds = favoriteIds.intersect(songIds),
                    message = currentMessage,
                )
            }
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = ArtistLibraryUiState(),
        )

    fun load(id: Long) {
        if (artistId.value != id) {
            artistId.value = id
            message.value = null
        }
    }

    fun toggleAllFavorites() {
        val state = uiState.value
        if (state.songs.isEmpty()) return
        viewModelScope.launch {
            val favorite = !state.allFavorite
            state.songs.forEach { favoritesRepository.setFavorite(it.id, favorite) }
            message.value = if (favorite) {
                "Added all songs to favorites"
            } else {
                "Removed all songs from favorites"
            }
        }
    }

    fun addAllToPlaylist(playlistId: Long) {
        val songIds = uiState.value.songs.map(Song::id)
        if (songIds.isEmpty()) return
        viewModelScope.launch {
            runCatching { playlistRepository.addToPlaylist(playlistId, songIds) }
                .onSuccess { message.value = "Added ${songIds.size} songs to playlist" }
                .onFailure { message.value = it.userMessage ?: "Could not add songs to playlist" }
        }
    }

    fun showPlaylistPicker() {
        playlistsRequested.value = true
    }

    fun hidePlaylistPicker() {
        playlistsRequested.value = false
    }

    fun removeAllFromLibrary() {
        val songIds = uiState.value.songs.map(Song::id)
        if (songIds.isEmpty()) return
        viewModelScope.launch {
            // Through the library being shown: another device's songs go to its recycle bin, never this phone's.
            runCatching { musicRepository.recycleSongs(songIds) }
                .onSuccess { moved -> message.value = if (moved) "Moved ${songIds.size} songs to the recycling bin" else "Could not remove songs from library" }
                .onFailure { message.value = com.tanos.inami.app.actionFailureText(it, it.userMessage ?: "Could not remove songs from library") }
        }
    }

    fun consumeMessage() {
        message.update { null }
    }
}

private fun List<Song>.toArtistAlbums(artistId: Long): List<Album> =
    groupBy { it.album.trim().lowercase().ifBlank { "<unknown>" } }
        .map { (key, songs) ->
            val first = songs.first()
            val storedAlbumId = songs.mapNotNull(Song::albumId)
                .groupingBy { it }
                .eachCount()
                .maxByOrNull { it.value }
                ?.key
            Album(
                id = storedAlbumId ?: key.hashCode().toLong(),
                name = first.album.ifBlank { "<unknown>" },
                artistId = artistId,
                artistName = first.artist,
                year = songs.firstOrNull { it.year > 0 }?.year,
                artworkUri = songs.firstNotNullOfOrNull(Song::artworkUri),
                trackCount = songs.size,
            )
        }
        .sortedBy { it.name.lowercase() }
