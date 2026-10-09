package com.tanos.inami.feature.library.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tanos.inami.common.Dispatcher
import com.tanos.inami.common.InamiDispatcher
import com.tanos.inami.data.HomeStatsRepository
import com.tanos.inami.data.LastFmRepository
import com.tanos.inami.data.LibraryRepository
import com.tanos.inami.data.MusicRepository
import com.tanos.inami.data.PlaylistRepository
import com.tanos.inami.data.SettingsRepository
import com.tanos.inami.model.Artist
import com.tanos.inami.model.GenrePlayCount
import com.tanos.inami.model.HomeLayout
import com.tanos.inami.model.LastFmSurface
import com.tanos.inami.model.LastFmTasteProfile
import com.tanos.inami.model.Playlist
import com.tanos.inami.model.Song
import dagger.Lazy
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** Which Home widgets may mix in Last.fm data, from the Last.fm settings. */
private data class LastFmHomeSurfaces(val madeForYou: Boolean, val topArtists: Boolean, val taste: Boolean) {
    val any: Boolean get() = madeForYou || topArtists || taste
}

@HiltViewModel
class HomeViewModel @Inject constructor(
    private val musicRepository: MusicRepository,
    // Follows the library the phone shows, like [musicRepository], so its song and artist IDs always match.
    homeStats: HomeStatsRepository,
    private val libraryRepository: LibraryRepository,
    playlistRepository: PlaylistRepository,
    lastFmRepositoryProvider: Lazy<LastFmRepository>,
    settingsRepository: SettingsRepository,
    @Dispatcher(InamiDispatcher.Default) defaultDispatcher: CoroutineDispatcher,
) : ViewModel() {
    private val refreshing = MutableStateFlow(false)
    private val tasteVersion = MutableStateFlow(0)

    // Resolved off Main: creating it initialises Tink, which a startup worker may already hold.
    private val lastFmRepository: Deferred<LastFmRepository> =
        viewModelScope.async(defaultDispatcher, start = CoroutineStart.LAZY) { lastFmRepositoryProvider.get() }

    private val settings = settingsRepository.observeSettings()

    val layout: StateFlow<HomeLayout> = settings.map { it.homeLayout }
        .distinctUntilChanged()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), HomeLayout())

    private val surfaces: Flow<LastFmHomeSurfaces> = settings.map {
        LastFmHomeSurfaces(
            madeForYou = it.lastFm.shows(LastFmSurface.MADE_FOR_YOU),
            topArtists = it.lastFm.shows(LastFmSurface.TOP_ARTISTS),
            taste = it.lastFm.shows(LastFmSurface.YOUR_TASTE),
        )
    }.distinctUntilChanged()

    private val lastFmActive: Flow<Boolean> = combine(
        flow { emitAll(lastFmRepository.await().observeProfile()) }.map { it.isLoggedIn },
        settings.map { it.networking.lastFmTrackingEnabled && !it.networking.offlineMode },
        surfaces.map { it.any },
    ) { connected, enabled, wanted -> connected && enabled && wanted }
        .distinctUntilChanged()

    private val lastFmTaste: Flow<LastFmTasteProfile?> = combine(lastFmActive, tasteVersion, ::Pair)
        .mapLatest { (active, _) -> if (active) loadTaste(force = false) else null }
        .distinctUntilChanged()

    private val lastFmLibrary: StateFlow<LastFmLibraryMatch> = combine(
        lastFmTaste.flatMapLatest { taste ->
            if (taste == null || taste.isEmpty) {
                flowOf(LastFmLibraryMatch())
            } else {
                musicRepository.observeArtists()
                    .map(::libraryArtistIndex)
                    .distinctUntilChanged()
                    .mapLatest { index ->
                        matchTasteToLibrary(taste, index) { artistId -> musicRepository.observeArtistTracks(artistId).first() }
                    }
            }
        },
        surfaces,
    ) { match, allowed ->
        LastFmLibraryMatch(
            songWeights = if (allowed.madeForYou) match.songWeights else emptyMap(),
            artists = if (allowed.topArtists) match.artists else emptyMap(),
            tags = if (allowed.taste) match.tags else emptyList(),
        )
    }
        .catch { emit(LastFmLibraryMatch()) }
        .onStart { emit(LastFmLibraryMatch()) }
        .distinctUntilChanged()
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), LastFmLibraryMatch())

    private val recentSongs =
        musicRepository.observeRecentlyAddedSongs(CANDIDATE_SONG_LIMIT)
            .flowOn(Dispatchers.Default)

    private val rankedSongIds: Flow<List<Long>> = combine(
        homeStats.state.map { it.topSongIds.take(CANDIDATE_SONG_LIMIT) }.distinctUntilChanged(),
        lastFmLibrary.map { it.songWeights }.distinctUntilChanged(),
    ) { local, lastFm -> blendRankedSongs(local, lastFm).take(CANDIDATE_SONG_LIMIT) }
        .distinctUntilChanged()

    private val rankedSongs: Flow<List<Song>> = rankedSongIds
        .flatMapLatest(::songsInOrder)
        .flowOn(Dispatchers.Default)

    private val quickPickSongs: Flow<List<Song>> = homeStats.state
        .map { it.recentSongIds.take(QUICK_PICK_LIMIT) }
        .distinctUntilChanged()
        .flatMapLatest(::songsInOrder)
        .flowOn(Dispatchers.Default)

    private val quickPlaylists: Flow<List<Playlist>> = playlistRepository.observePlaylists()
        .map { playlists -> playlists.take(QUICK_PLAYLIST_LIMIT) }
        .catch { emit(emptyList()) }
        .distinctUntilChanged()

    private val homeArtists =
        combine(
            homeStats.state.map { it.artistPlayCounts }.distinctUntilChanged(),
            lastFmLibrary.map { it.artists }.distinctUntilChanged(),
        ) { local, lastFm -> blendArtistPlays(local, lastFm, HOME_ITEM_LIMIT) }
            .distinctUntilChanged()
            .flatMapLatest { counts ->
                val artistIds = counts.map { it.first }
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
        rankedSongs,
        homeArtists,
        refreshing,
        lastFmLibrary.map { it.songWeights.isNotEmpty() to it.artists.isNotEmpty() }.distinctUntilChanged(),
    ) { recent, ranked, artists, isRefreshing, (blendedSongs, blendedArtists) ->
        HomeUiState(
            recentSongs = recent.take(HOME_ITEM_LIMIT),
            suggestions = distinctAlbumSuggestions(
                songs = ranked + recent,
                limit = HOME_SUGGESTION_LIMIT,
            ),
            speedDial = ranked.take(SPEED_DIAL_LIMIT),
            topArtists = artists,
            isRefreshing = isRefreshing,
            isLoaded = true,
            blendsLastFm = blendedSongs,
            artistsBlendLastFm = blendedArtists,
        )
    }
    .flowOn(Dispatchers.Default)

    private val genreTags = combine(
        musicRepository.observeGenres().catch { emit(emptyList()) },
        homeStats.state.map { stats -> stats.genrePlayCounts.map { (genre, plays) -> GenrePlayCount(genre, plays) } }
            .catch { emit(emptyList()) },
        lastFmLibrary.map { it.tags }.distinctUntilChanged(),
    ) { genres, localPlays, tags ->
        val lastFm = lastFmGenrePlays(tags, genres, localPlays)
        buildHomeGenreCloudTags(genres, localPlays + lastFm.library + lastFm.external, lastFm.external) to
            (lastFm.library.isNotEmpty() || lastFm.external.isNotEmpty())
    }
    .flowOn(Dispatchers.Default)

    val uiState: StateFlow<HomeUiState> = combine(
        dashboardState,
        genreTags,
        quickPickSongs,
        quickPlaylists,
    ) { dashboard, (tags, tasteBlended), quickPicks, playlists ->
        dashboard.copy(
            genreTags = tags,
            tasteBlendsLastFm = tasteBlended,
            quickPicks = quickPicks,
            quickPlaylists = playlists,
        )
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
                if (lastFmActive.first()) {
                    loadTaste(force = true)
                    tasteVersion.value++
                }
            } finally {
                refreshing.value = false
            }
        }
    }

    private fun songsInOrder(songIds: List<Long>): Flow<List<Song>> =
        if (songIds.isEmpty()) {
            flowOf(emptyList())
        } else {
            musicRepository.observeSongs(songIds).map { songs ->
                val songsById = songs.associateBy(Song::id)
                songIds.mapNotNull(songsById::get)
            }
        }

    private suspend fun loadTaste(force: Boolean): LastFmTasteProfile? = try {
        lastFmRepository.await().tasteProfile(force)
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (_: Exception) {
        null
    }

    private companion object {
        const val HOME_ITEM_LIMIT = 8
        const val HOME_SUGGESTION_LIMIT = 9
        const val CANDIDATE_SONG_LIMIT = 30
        const val SPEED_DIAL_LIMIT = 27
        const val QUICK_PICK_LIMIT = 24
        const val QUICK_PLAYLIST_LIMIT = 8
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
    val speedDial: List<Song> = emptyList(),
    val quickPicks: List<Song> = emptyList(),
    val quickPlaylists: List<Playlist> = emptyList(),
    val topArtists: List<HomeArtist> = emptyList(),
    val genreTags: List<GenreCloudTag> = emptyList(),
    val isRefreshing: Boolean = false,
    val isLoaded: Boolean = false,
    val blendsLastFm: Boolean = false,
    val artistsBlendLastFm: Boolean = false,
    val tasteBlendsLastFm: Boolean = false,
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
