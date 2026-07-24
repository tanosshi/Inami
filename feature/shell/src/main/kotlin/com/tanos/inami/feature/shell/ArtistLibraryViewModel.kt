package com.tanos.inami.feature.shell

import com.tanos.inami.common.userMessage

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tanos.inami.data.FavoritesRepository
import com.tanos.inami.data.MusicRepository
import com.tanos.inami.data.PlaylistRepository
import com.tanos.inami.data.RecyclingBinRepository
import com.tanos.inami.model.Album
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
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class ArtistLibraryUiState(
    val artistId: Long? = null,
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
    private val recyclingBinRepository: RecyclingBinRepository,
) : ViewModel() {
    private val artistId = MutableStateFlow<Long?>(null)
    private val message = MutableStateFlow<String?>(null)

    val uiState: StateFlow<ArtistLibraryUiState> = artistId
        .filterNotNull()
        .flatMapLatest { id ->
            combine(
                musicRepository.observeArtistTracks(id),
                musicRepository.observeAlbums(),
                playlistRepository.observePlaylists(),
                favoritesRepository.observeFavorites(),
                message,
            ) { songs, albums, playlists, favoriteIds, currentMessage ->
                val albumNames = songs.mapTo(mutableSetOf()) { it.album.trim().lowercase() }
                ArtistLibraryUiState(
                    artistId = id,
                    songs = songs,
                    albums = albums.filter { album ->
                        album.artistId == id ||
                            album.name.trim().lowercase() in albumNames &&
                            songs.any { it.artist.equals(album.artistName, ignoreCase = true) }
                    },
                    playlists = playlists.filterNot(Playlist::isSmart),
                    favoriteSongIds = favoriteIds,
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

    fun removeAllFromLibrary() {
        val songIds = uiState.value.songs.map(Song::id)
        if (songIds.isEmpty()) return
        viewModelScope.launch {
            runCatching { recyclingBinRepository.recycle(songIds) }
                .onSuccess { message.value = "Moved ${songIds.size} songs to the recycling bin" }
                .onFailure { message.value = it.userMessage ?: "Could not remove songs from library" }
        }
    }

    fun consumeMessage() {
        message.update { null }
    }
}
