package com.tanos.inami.feature.library.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tanos.inami.data.LibraryRepository
import com.tanos.inami.data.MusicRepository
import com.tanos.inami.data.PlayStatsRepository
import com.tanos.inami.model.Artist
import com.tanos.inami.model.ArtistPlayCount
import com.tanos.inami.model.Song
import com.tanos.inami.model.SortOrder
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

@HiltViewModel
class HomeViewModel @Inject constructor(
    musicRepository: MusicRepository,
    playStatsRepository: PlayStatsRepository,
    private val libraryRepository: LibraryRepository,
) : ViewModel() {
    private val refreshing = MutableStateFlow(false)

    private val dashboardState = combine(
        musicRepository.observeSongs(SortOrder.DATE_ADDED_DESC),
        musicRepository.observeArtists(SortOrder.TITLE_ASC),
        playStatsRepository.observeTopSongs(HOME_ITEM_LIMIT),
        playStatsRepository.observeTopArtists(HOME_ITEM_LIMIT),
        refreshing,
    ) { songs, artists, topSongs, topArtists, isRefreshing ->
        val songsById = songs.associateBy(Song::id)
        val artistsById = artists.associateBy(Artist::id)
        val suggestions = (topSongs.mapNotNull { songsById[it.songId] } + songs)
            .distinctBy(Song::id)
            .take(HOME_SUGGESTION_LIMIT)
        val rankedArtists = topArtists
            .map { count -> count.toHomeArtist(artistsById[count.artistId]) }
            .ifEmpty {
                artists.sortedByDescending(Artist::trackCount)
                    .take(HOME_ITEM_LIMIT)
                    .map { artist ->
                        HomeArtist(
                            id = artist.id,
                            name = artist.name,
                            artworkUri = artist.imageUri,
                            playCount = artist.trackCount,
                        )
                    }
            }
        HomeUiState(
            recentSongs = songs.take(HOME_ITEM_LIMIT),
            suggestions = suggestions,
            topArtists = rankedArtists,
            isRefreshing = isRefreshing,
        )
    }

    private val genreTags = combine(
        musicRepository.observeGenres().catch { emit(emptyList()) },
        playStatsRepository.observeGenreHistogram().catch { emit(emptyList()) },
        ::buildHomeGenreCloudTags,
    )

    val uiState: StateFlow<HomeUiState> = combine(dashboardState, genreTags) { dashboard, tags ->
        dashboard.copy(genreTags = tags)
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = HomeUiState(),
    )

    fun refresh() {
        if (refreshing.value) return
        viewModelScope.launch {
            refreshing.value = true
            try {
                libraryRepository.rescan()
            } finally {
                refreshing.value = false
            }
        }
    }

    private companion object {
        const val HOME_ITEM_LIMIT = 8
        const val HOME_SUGGESTION_LIMIT = 9
    }
}

data class HomeUiState(
    val recentSongs: List<Song> = emptyList(),
    val suggestions: List<Song> = emptyList(),
    val topArtists: List<HomeArtist> = emptyList(),
    val genreTags: List<GenreCloudTag> = emptyList(),
    val isRefreshing: Boolean = false,
)

data class HomeArtist(
    val id: Long,
    val name: String,
    val artworkUri: String?,
    val playCount: Int,
)

private fun ArtistPlayCount.toHomeArtist(artist: Artist?): HomeArtist = HomeArtist(
    id = artistId,
    name = name,
    artworkUri = artist?.imageUri,
    playCount = playCount,
)
