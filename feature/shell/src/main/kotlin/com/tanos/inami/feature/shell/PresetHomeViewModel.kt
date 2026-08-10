package com.tanos.inami.feature.shell

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tanos.inami.data.MusicRepository
import com.tanos.inami.data.PlaylistRepository
import com.tanos.inami.model.Album
import com.tanos.inami.model.Artist
import com.tanos.inami.model.Playlist
import com.tanos.inami.model.Song
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn

@HiltViewModel
class PresetHomeViewModel @Inject constructor(
    musicRepository: MusicRepository,
    playlistRepository: PlaylistRepository,
) : ViewModel() {
    val tracks: StateFlow<List<Song>> =
        musicRepository.observeRecentlyAddedSongs(TRACK_LIMIT)
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val albums: StateFlow<List<Album>> =
        musicRepository.observeRecentlyAddedAlbums(ALBUM_LIMIT)
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val artists: StateFlow<List<Artist>> =
        musicRepository.observeMostPopulatedArtists(ARTIST_LIMIT)
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val playlists: StateFlow<List<Playlist>> =
        playlistRepository.observePlaylists()
            .map { it.take(PLAYLIST_LIMIT) }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private companion object {
        const val TRACK_LIMIT = 16
        const val ALBUM_LIMIT = 10
        const val ARTIST_LIMIT = 12
        const val PLAYLIST_LIMIT = 10
    }
}
