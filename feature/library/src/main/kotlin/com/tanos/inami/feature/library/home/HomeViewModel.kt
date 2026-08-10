package com.tanos.inami.feature.library.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tanos.inami.data.LibraryRepository
import com.tanos.inami.data.MusicRepository
import com.tanos.inami.data.PlayStatsRepository
import com.tanos.inami.model.Artist
import com.tanos.inami.model.ArtistPlayCount
import com.tanos.inami.model.Song
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

@HiltViewModel
class HomeViewModel @Inject constructor(
    musicRepository: MusicRepository,
    playStatsRepository: PlayStatsRepository,
    private val libraryRepository: LibraryRepository,
) : ViewModel() {
    private val refreshing = MutableStateFlow(false)

    private val recentSongs =
        musicRepository.observeRecentlyAddedSongs(HOME_SUGGESTION_LIMIT)

    private val suggestedSongs =
        playStatsRepository.observeTopSongs(HOME_SUGGESTION_LIMIT)
            .flatMapLatest { counts ->
                val songIds = counts.map { it.songId }
                if (songIds.isEmpty()) {
                    flowOf(emptyList())
                } else {
                    musicRepository.observeSongs(songIds).map { songs ->
                        val songsById = songs.associateBy(Song::id)
                        counts.mapNotNull { count -> songsById[count.songId] }
                    }
                }
            }

    private val homeArtists =
        playStatsRepository.observeTopArtists(HOME_ITEM_LIMIT)
            .flatMapLatest { counts ->
                val artistIds = counts.map { it.artistId }
                if (artistIds.isEmpty()) {
                    musicRepository.observeMostPopulatedArtists(HOME_ITEM_LIMIT)
                        .map { artists -> artists.map(Artist::toHomeArtist) }
                } else {
                    musicRepository.observeArtists(artistIds).map { artists ->
                        val artistsById = artists.associateBy(Artist::id)
                        counts.map { count -> count.toHomeArtist(artistsById[count.artistId]) }
                    }
                }
            }

    private val dashboardState = combine(
        recentSongs,
        suggestedSongs,
        homeArtists,
        refreshing,
    ) { recent, suggestions, artists, isRefreshing ->
        HomeUiState(
            recentSongs = recent.take(HOME_ITEM_LIMIT),
            suggestions = (suggestions + recent)
                .distinctBy(Song::id)
                .take(HOME_SUGGESTION_LIMIT),
            topArtists = artists,
            isRefreshing = isRefreshing,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = HomeUiState(),
    )

    private val genreTags = combine(
        musicRepository.observeGenres().catch { emit(emptyList()) },
        playStatsRepository.observeGenreHistogram().catch { emit(emptyList()) },
        ::buildHomeGenreCloudTags,
    ).stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = emptyList(),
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

private fun Artist.toHomeArtist(): HomeArtist = HomeArtist(
    id = id,
    name = name,
    artworkUri = imageUri,
    playCount = trackCount,
)

private fun ArtistPlayCount.toHomeArtist(artist: Artist?): HomeArtist = HomeArtist(
    id = artistId,
    name = name,
    artworkUri = artist?.imageUri,
    playCount = playCount,
)
