package com.tanos.inami.feature.library.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tanos.inami.data.HomeStatsRepository
import com.tanos.inami.data.LibraryRepository
import com.tanos.inami.data.MusicRepository
import com.tanos.inami.model.Artist
import com.tanos.inami.model.GenrePlayCount
import com.tanos.inami.model.Song
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

@HiltViewModel
class HomeViewModel @Inject constructor(
    musicRepository: MusicRepository,
    // Follows the library the phone shows, like [musicRepository], so its song and artist IDs always match.
    homeStats: HomeStatsRepository,
    private val libraryRepository: LibraryRepository,
) : ViewModel() {
    private val refreshing = MutableStateFlow(false)

    private val recentSongs =
        musicRepository.observeRecentlyAddedSongs(CANDIDATE_SONG_LIMIT)
            .flowOn(Dispatchers.Default)

    private val suggestedSongs =
        homeStats.state.map { it.topSongIds.take(CANDIDATE_SONG_LIMIT) }.distinctUntilChanged()
            .flatMapLatest { songIds ->
                if (songIds.isEmpty()) {
                    flowOf(emptyList())
                } else {
                    musicRepository.observeSongs(songIds).map { songs ->
                        val songsById = songs.associateBy(Song::id)
                        songIds.mapNotNull(songsById::get)
                    }
                }
            }
            .flowOn(Dispatchers.Default)

    private val homeArtists =
        homeStats.state.map { stats -> stats.artistPlayCounts.entries.sortedByDescending { it.value }.take(HOME_ITEM_LIMIT) }
            .distinctUntilChanged()
            .flatMapLatest { counts ->
                val artistIds = counts.map { it.key }
                if (artistIds.isEmpty()) {
                    musicRepository.observeMostPopulatedArtists(HOME_ITEM_LIMIT)
                        .map { artists -> artists.map(Artist::toHomeArtist) }
                } else {
                    musicRepository.observeArtists(artistIds).map { artists ->
                        val artistsById = artists.associateBy(Artist::id)
                        counts.mapNotNull { (id, plays) -> artistsById[id]?.toHomeArtist(plays) }
                    }
                }
            }
            .flowOn(Dispatchers.Default)

    private val dashboardState = combine(
        recentSongs,
        suggestedSongs,
        homeArtists,
        refreshing,
    ) { recent, suggestions, artists, isRefreshing ->
        HomeUiState(
            recentSongs = recent.take(HOME_ITEM_LIMIT),
            suggestions = distinctAlbumSuggestions(
                songs = suggestions + recent,
                limit = HOME_SUGGESTION_LIMIT,
            ),
            topArtists = artists,
            isRefreshing = isRefreshing,
            isLoaded = true,
        )
    }
    .flowOn(Dispatchers.Default)
    .stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = HomeUiState(),
    )

    private val genreTags = combine(
        musicRepository.observeGenres().catch { emit(emptyList()) },
        homeStats.state.map { stats -> stats.genrePlayCounts.map { (genre, plays) -> GenrePlayCount(genre, plays) } }
            .catch { emit(emptyList()) },
        ::buildHomeGenreCloudTags,
    )
    .flowOn(Dispatchers.Default)
    .stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = emptyList(),
    )

    val uiState: StateFlow<HomeUiState> = combine(dashboardState, genreTags) { dashboard, tags ->
        dashboard.copy(genreTags = tags)
    }
    .flowOn(Dispatchers.Default)
    .stateIn(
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
        const val CANDIDATE_SONG_LIMIT = 30
    }
}

internal fun distinctAlbumSuggestions(songs: List<Song>, limit: Int): List<Song> {
    val seenKeys = mutableSetOf<String>()
    val result = ArrayList<Song>(limit)
    for (song in songs) {
        val key = song.suggestionAlbumKey()
        if (seenKeys.add(key)) {
            result.add(song)
            if (result.size == limit) break
        }
    }
    return result
}

private fun Song.suggestionAlbumKey(): String {
    val art = artworkUri?.trim()
    if (!art.isNullOrEmpty()) {
        return "art:$art"
    }
    val normAlbum = album.trim().lowercase()
    val normArtist = artist.trim().lowercase()
    if (normAlbum.isNotEmpty() && normAlbum != "unknown album" && normAlbum != "<unknown>" && normAlbum != "unknown") {
        return "album:$normAlbum|$normArtist"
    }
    return "id:$id"
}

data class HomeUiState(
    val recentSongs: List<Song> = emptyList(),
    val suggestions: List<Song> = emptyList(),
    val topArtists: List<HomeArtist> = emptyList(),
    val genreTags: List<GenreCloudTag> = emptyList(),
    val isRefreshing: Boolean = false,
    val isLoaded: Boolean = false,
)

data class HomeArtist(
    val id: Long,
    val name: String,
    val artworkUri: String?,
    val playCount: Int,
)

private fun Artist.toHomeArtist(playCount: Int = 0): HomeArtist = HomeArtist(
    id = id,
    name = name,
    artworkUri = imageUri,
    playCount = playCount,
)
