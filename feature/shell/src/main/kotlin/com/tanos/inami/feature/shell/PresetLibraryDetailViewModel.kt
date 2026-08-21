package com.tanos.inami.feature.shell

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tanos.inami.data.MusicRepository
import com.tanos.inami.model.Album
import com.tanos.inami.model.Artist
import com.tanos.inami.model.Song
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class PresetLibraryDetailViewModel @Inject constructor(
    private val musicRepository: MusicRepository,
) : ViewModel() {
    private val albumId = MutableStateFlow<Long?>(null)
    private val artistId = MutableStateFlow<Long?>(null)

    val albumTracks = albumId.selectedFlow(musicRepository::observeAlbumTracks)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val album: Flow<Album?> = combine(albumId, albumTracks) { id, tracks ->
        val first = tracks.firstOrNull() ?: return@combine null
        Album(
            id = id ?: return@combine null,
            name = first.album,
            artistId = null,
            artistName = tracks.groupingBy(Song::artist).eachCount().maxByOrNull { it.value }?.key.orEmpty(),
            year = tracks.firstOrNull { it.year > 0 }?.year,
            artworkUri = tracks.firstNotNullOfOrNull(Song::artworkUri),
            trackCount = tracks.size,
        )
    }

    val artistTracks = artistId.selectedFlow(musicRepository::observeArtistTracks)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val artist = artistId.flatMapLatest { id ->
        if (id == null) flowOf(null) else musicRepository.observeArtists(listOf(id)).map { it.firstOrNull() }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    val artistAlbums = artistTracks.map { tracks ->
        tracks.groupBy { it.album.trim().lowercase() }
            .map { (key, albumTracks) ->
                val first = albumTracks.first()
                Album(
                    id = key.hashCode().toLong(),
                    name = first.album,
                    artistId = artistId.value,
                    artistName = first.artist,
                    year = albumTracks.firstOrNull { it.year > 0 }?.year,
                    artworkUri = albumTracks.firstNotNullOfOrNull(Song::artworkUri),
                    trackCount = albumTracks.size,
                )
            }
            .sortedBy { it.name.lowercase() }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    fun loadAlbum(id: Long) {
        albumId.value = id
    }

    fun loadArtist(id: Long) {
        artistId.value = id
    }

    private fun <T> MutableStateFlow<Long?>.selectedFlow(block: (Long) -> Flow<List<T>>): Flow<List<T>> =
        flatMapLatest { id -> if (id == null) flowOf(emptyList()) else block(id) }
}
