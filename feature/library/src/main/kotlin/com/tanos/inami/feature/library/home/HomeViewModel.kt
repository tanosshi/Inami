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
import com.tanos.inami.data.StreamedPlaysRepository
import com.tanos.inami.data.StreamingRepository
import com.tanos.inami.data.PlayerController
import com.tanos.inami.data.YouTubeMusicConnection
import com.tanos.inami.data.YouTubeMusicRepository
import com.tanos.inami.common.InamiResult
import com.tanos.inami.feature.library.lastfm.LastFmLaunchResult
import com.tanos.inami.feature.library.lastfm.LastFmLibraryBridge
import com.tanos.inami.model.HomeDataSource
import com.tanos.inami.model.HomeSection
import com.tanos.inami.model.NewRelease
import com.tanos.inami.model.NewReleaseSettings
import com.tanos.inami.model.NewReleaseTrack
import com.tanos.inami.model.ReleaseType
import com.tanos.inami.data.NewReleaseRepository
import kotlinx.coroutines.flow.transformLatest
import kotlinx.coroutines.withContext
import com.tanos.inami.model.LastFmTrackPlayCount
import com.tanos.inami.model.Artist
import com.tanos.inami.model.GenrePlayCount
import com.tanos.inami.model.HomeLayout
import com.tanos.inami.model.LastFmSurface
import com.tanos.inami.model.LastFmTasteProfile
import com.tanos.inami.model.Playlist
import com.tanos.inami.model.Song
import com.tanos.inami.model.onlineSongId
import com.tanos.inami.model.onlineTrackKey
import dagger.Lazy
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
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
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.shareIn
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
    streamedPlaysRepository: StreamedPlaysRepository,
    private val youTubeMusicRepository: YouTubeMusicRepository,
    private val streamingRepository: StreamingRepository,
    private val playerController: PlayerController,
    private val bridge: LastFmLibraryBridge,
    private val newReleaseRepository: NewReleaseRepository,
) : ViewModel() {
    private val newReleaseRefresh = MutableStateFlow(0)
    private val releaseSheet = MutableStateFlow<NewReleaseSheetState?>(null)
    val newReleaseSheet: StateFlow<NewReleaseSheetState?> = releaseSheet
    private val refreshing = MutableStateFlow(false)
    private val tasteVersion = MutableStateFlow(0)
    private val youTubeVersion = MutableStateFlow(0)
    private val resolvingOnline = MutableStateFlow<Set<Long>>(emptySet())
    private val events = Channel<HomeEvent>(Channel.BUFFERED)
    val eventFlow: Flow<HomeEvent> = events.receiveAsFlow()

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
        .shareIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), replay = 1)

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

    private val localMatches = java.util.concurrent.ConcurrentHashMap<String, Long>()

    private val dataSources: Flow<Set<HomeDataSource>> = settings
        .map { it.homeLayout.dataSources }
        .distinctUntilChanged()

    private val streamedTracks: Flow<List<OnlineHomeTrack>> = dataSources
        .map { HomeDataSource.STREAMED in it }
        .distinctUntilChanged()
        .flatMapLatest { enabled ->
            if (enabled) streamedPlaysRepository.observeTopStreamed(ONLINE_SOURCE_LIMIT).map(::streamedHomeTracks) else flowOf(emptyList())
        }
        .catch { emit(emptyList()) }

    private val youTubeTracks: Flow<List<OnlineHomeTrack>> = combine(
        dataSources.map { HomeDataSource.YOUTUBE_MUSIC in it },
        youTubeMusicRepository.connection.map { it is YouTubeMusicConnection.Connected }.distinctUntilChanged(),
        youTubeVersion,
    ) { enabled, connected, version -> Triple(enabled, connected, version) }
        .distinctUntilChanged()
        .mapLatest { (enabled, connected, version) ->
            if (!enabled || !connected) return@mapLatest emptyList()
            val forced = version > 0
            kotlinx.coroutines.coroutineScope {
                val history = async { youTubeMusicRepository.listeningHistory(preferCache = !forced).getOrDefault(emptyList()) }
                val liked = async { youTubeMusicRepository.playlistTracks(LIKED_PLAYLIST, preferCache = !forced).getOrDefault(emptyList()) }
                youTubeHomeTracks(history.await(), liked.await())
            }
        }
        .catch { emit(emptyList()) }

    private val lastFmOnlineTracks: Flow<List<OnlineHomeTrack>> = combine(
        dataSources.map { HomeDataSource.LAST_FM in it }.distinctUntilChanged(),
        surfaces.map { it.madeForYou }.distinctUntilChanged(),
        lastFmTaste,
    ) { enabled, madeForYou, taste -> taste?.takeIf { enabled && madeForYou } }
        .flatMapLatest { taste ->
            if (taste == null || taste.tracks.isEmpty()) {
                flowOf(emptyList())
            } else {
                val tracks = taste.tracks.take(ONLINE_SOURCE_LIMIT)
                val weights = tracks.associate { onlineTrackKey(it.title, it.artist) to it.weight }
                flow { emitAll(lastFmRepository.await().coveredTracks(tracks.map { LastFmTrackPlayCount(it.title, it.artist, it.plays) })) }
                    .map { covered -> lastFmHomeTracks(covered, weights) }
            }
        }
        .catch { emit(emptyList()) }

    private val onlineBlend: StateFlow<OnlineBlend> = combine(streamedTracks, youTubeTracks, lastFmOnlineTracks) { streamed, youTube, lastFm ->
        mergeOnlineTracks(listOf(streamed, youTube, lastFm), ONLINE_CANDIDATE_LIMIT)
    }
        .distinctUntilChanged()
        .mapLatest { candidates ->
            val localWeights = HashMap<Long, Float>()
            val online = ArrayList<OnlineHomeTrack>(candidates.size)
            candidates.forEach { track ->
                val local = localMatches.getOrPut(track.key) { bridge.findLocal(track.title, track.artist, LOCAL_MATCH_MINIMUM)?.id ?: NO_LOCAL_MATCH }
                if (local != NO_LOCAL_MATCH) localWeights.merge(local, track.weight, ::maxOf) else online += track
            }
            OnlineBlend(localWeights, online)
        }
        .catch { emit(OnlineBlend()) }
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), OnlineBlend())

    private val recentSongs =
        musicRepository.observeRecentlyAddedSongs(CANDIDATE_SONG_LIMIT)
            .flowOn(Dispatchers.Default)

    private val rankedSongIds: Flow<List<Long>> = combine(
        homeStats.state.map { it.topSongIds.take(CANDIDATE_SONG_LIMIT) }.distinctUntilChanged(),
        lastFmLibrary.map { it.songWeights }.distinctUntilChanged(),
        onlineBlend.map { it.localWeights }.distinctUntilChanged(),
    ) { local, lastFm, online ->
        val weights = HashMap(lastFm).apply { online.forEach { (id, weight) -> merge(id, weight, ::maxOf) } }
        blendRankedSongs(local, weights).take(CANDIDATE_SONG_LIMIT)
    }
        .distinctUntilChanged()

    private val rankedSongs: Flow<List<Song>> = rankedSongIds
        .flatMapLatest(::songsInOrder)
        .flowOn(Dispatchers.Default)

    private val quickPickSongs: Flow<List<Song>> = homeStats.state
        .map { it.recentSongIds.take(QUICK_PICK_LIMIT) }
        .distinctUntilChanged()
        .flatMapLatest(::songsInOrder)
        .flowOn(Dispatchers.Default)

    private val quickPlaylists: Flow<List<Playlist>> = combine(
        playlistRepository.observePlaylists(),
        playlistRepository.observePlaylistOpens(),
    ) { playlists, opens -> mostOpenedFirst(playlists, opens).take(QUICK_PLAYLIST_LIMIT) }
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

    private var lastReleaseFetch = NewReleaseFetch()

    private val newReleaseFetch: StateFlow<NewReleaseFetch> = combine(
        settings.map { it.homeLayout.isVisible(HomeSection.NEW_RELEASES) && !it.networking.offlineMode }.distinctUntilChanged(),
        settings.map { it.homeLayout.newReleases }.distinctUntilChanged(),
        combine(
            homeStats.state.map { it.artistPlayCounts }.distinctUntilChanged(),
            lastFmLibrary.map { it.artists }.distinctUntilChanged(),
        ) { local, lastFm -> local to lastFm },
        newReleaseRefresh,
    ) { enabled, config, (local, lastFm), refresh -> NewReleaseQuery(enabled, config, local, lastFm, refresh) }
        .distinctUntilChanged()
        .transformLatest { query ->
            val config = query.config
            val limit = if (config.showMultiple) config.maxShown else 1
            if (!query.enabled) {
                emit(NewReleaseFetch())
                return@transformLatest
            }
            val ranked = blendArtistPlays(query.localPlays, query.lastFmArtists, config.artistLimit)
                .filter { (_, plays) -> plays >= config.minPlays }
            if (ranked.isEmpty()) {
                emit(NewReleaseFetch(checked = true, windowDays = config.windowDays, limit = limit))
                return@transformLatest
            }
            // Keeps the releases already on screen while checking again, so the section does not blink away.
            val previous = lastReleaseFetch.candidates.takeIf { lastReleaseFetch.windowDays == config.windowDays }.orEmpty()
            emit(NewReleaseFetch(candidates = previous, loading = true, checked = previous.isNotEmpty(), windowDays = config.windowDays, limit = limit))
            val names = musicRepository.observeArtists(ranked.map { it.first }).first()
                .associateBy(Artist::id)
                .let { byId -> ranked.mapNotNull { (id, _) -> byId[id]?.name } }
            val releases = newReleaseRepository.latestReleases(names, config.windowDays, force = query.refresh > 0)
                .sortedByDescending { it.releaseDate }
                .distinctBy(NewRelease::catalogId)
            emit(NewReleaseFetch(candidates = releases, checked = true, windowDays = config.windowDays, limit = limit))
        }
        .catch { emit(NewReleaseFetch(checked = true)) }
        .onEach { lastReleaseFetch = it }
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), NewReleaseFetch())

    private val newReleases: Flow<NewReleaseState> = combine(
        newReleaseFetch,
        newReleaseRepository.observeDismissed().catch { emit(emptySet()) },
    ) { fetch, dismissed ->
        val unseen = fetch.candidates.filterNot { it.catalogId in dismissed }
        NewReleaseState(
            releases = unseen.take(fetch.limit),
            loading = fetch.loading,
            checked = fetch.checked,
            windowDays = fetch.windowDays,
            caughtUp = fetch.checked && fetch.candidates.isNotEmpty() && unseen.isEmpty(),
        )
    }
        .distinctUntilChanged()
        .flowOn(Dispatchers.Default)

    private val dashboardState = combine(
        combine(recentSongs, rankedSongs, onlineBlend, ::Triple),
        homeArtists,
        refreshing,
        lastFmLibrary.map { it.songWeights.isNotEmpty() to it.artists.isNotEmpty() }.distinctUntilChanged(),
        resolvingOnline,
    ) { (recent, ranked, blend), artists, isRefreshing, (blendedSongs, blendedArtists), resolving ->
        val online = blend.online
        val speedDial = blendOnlineIntoSongs(ranked, online, SPEED_DIAL_LIMIT)
        val suggestionPool = blendOnlineIntoSongs(ranked + recent, online, CANDIDATE_SONG_LIMIT)
        HomeUiState(
            recentSongs = recent.take(HOME_ITEM_LIMIT),
            suggestions = distinctAlbumSuggestions(
                songs = suggestionPool,
                limit = HOME_SUGGESTION_LIMIT,
            ),
            speedDial = speedDial,
            topArtists = artists,
            isRefreshing = isRefreshing,
            isLoaded = true,
            blendsLastFm = blendedSongs || online.any { HomeDataSource.LAST_FM in it.origins },
            artistsBlendLastFm = blendedArtists,
            onlineTracks = online.associateBy(OnlineHomeTrack::songId),
            onlineOrigins = online.flatMapTo(LinkedHashSet()) { it.origins },
            resolvingSongIds = resolving,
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
    .combine(newReleases) { dashboard, releases -> dashboard.copy(newReleases = releases) }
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
                youTubeVersion.value++
                localMatches.clear()
                newReleaseRefresh.value++
            } finally {
                refreshing.value = false
            }
        }
    }

    fun openRelease(release: NewRelease) {
        viewModelScope.launch {
            if (release.type == ReleaseType.SINGLE) {
                playOnlineTrack(release.title, release.artistName, 0L)
                return@launch
            }
            val localAlbumId = findLocalAlbum(release)
            if (localAlbumId != null) {
                events.send(HomeEvent.OpenAlbum(localAlbumId))
                return@launch
            }
            releaseSheet.value = NewReleaseSheetState(release, loading = true)
            val tracks = newReleaseRepository.tracks(release)
            releaseSheet.update { current -> current?.takeIf { it.release == release }?.copy(tracks = tracks, loading = false) }
        }
    }

    /** Marks every release found in the window as seen, including any beyond the ones on screen. */
    fun dismissNewReleases() {
        val catalogIds = newReleaseFetch.value.candidates.map(NewRelease::catalogId)
        if (catalogIds.isEmpty()) return
        viewModelScope.launch {
            try {
                val added = newReleaseRepository.dismiss(catalogIds)
                if (added.isNotEmpty()) events.send(HomeEvent.ReleasesDismissed(added))
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                events.send(HomeEvent.Message("Couldn't dismiss the new releases"))
            }
        }
    }

    fun restoreNewReleases(catalogIds: Set<Long>) {
        viewModelScope.launch { runCatching { newReleaseRepository.restore(catalogIds) } }
    }

    fun dismissReleaseSheet() {
        releaseSheet.value = null
    }

    fun playReleaseTrack(track: NewReleaseTrack) {
        viewModelScope.launch { playOnlineTrack(track.title, track.artist, track.durationMs) }
    }

    private suspend fun playOnlineTrack(title: String, artist: String, durationMs: Long) {
        val key = onlineSongId(onlineTrackKey(title, artist))
        if (key in resolvingOnline.value) return
        resolvingOnline.update { it + key }
        releaseSheet.update { it?.copy(resolvingTitle = title) }
        try {
            when (val result = bridge.launch(title, artist, durationMs)) {
                is LastFmLaunchResult.Local -> events.send(HomeEvent.PlayLocal(result.songId))
                LastFmLaunchResult.Streaming -> Unit
                LastFmLaunchResult.NotFound -> events.send(HomeEvent.Message("Couldn't find \"$title\" online"))
                LastFmLaunchResult.Failed -> events.send(HomeEvent.Message("Couldn't start \"$title\""))
            }
        } finally {
            resolvingOnline.update { it - key }
            releaseSheet.update { it?.copy(resolvingTitle = null) }
        }
    }

    private suspend fun findLocalAlbum(release: NewRelease): Long? = withContext(Dispatchers.Default) {
        val wantedAlbum = release.title.lowercase().filter(Char::isLetterOrDigit)
        musicRepository.search(release.title).first().firstOrNull { song ->
            song.albumId != null &&
                song.album.lowercase().filter(Char::isLetterOrDigit) == wantedAlbum &&
                LastFmLibraryBridge.similarity(song.title, release.artistName, song) != null
        }?.albumId
    }

    fun playOnline(songId: Long): Boolean {
        val track = uiState.value.onlineTracks[songId] ?: return false
        if (songId in resolvingOnline.value) return true
        viewModelScope.launch {
            resolvingOnline.update { it + songId }
            try {
                val direct = track.toRemoteTrack()?.let { remote ->
                    when (val spec = streamingRepository.resolveToSpec(remote)) {
                        is InamiResult.Success -> {
                            playerController.setQueue(
                                listOf(spec.data.copy(title = track.title, artist = track.artist, artworkUri = track.artworkUri ?: spec.data.artworkUri)),
                                startIndex = 0,
                            )
                            playerController.play()
                            true
                        }
                        else -> false
                    }
                } ?: false
                if (!direct) {
                    when (val result = bridge.launch(track.title, track.artist, track.durationMs)) {
                        is LastFmLaunchResult.Local -> events.send(HomeEvent.PlayLocal(result.songId))
                        LastFmLaunchResult.Streaming -> Unit
                        LastFmLaunchResult.NotFound -> events.send(HomeEvent.Message("Couldn't find \"${track.title}\" online"))
                        LastFmLaunchResult.Failed -> events.send(HomeEvent.Message("Couldn't start \"${track.title}\""))
                    }
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                events.send(HomeEvent.Message("Couldn't start \"${track.title}\""))
            } finally {
                resolvingOnline.update { it - songId }
            }
        }
        return true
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
        const val ONLINE_SOURCE_LIMIT = 40
        const val ONLINE_CANDIDATE_LIMIT = 40
        const val LOCAL_MATCH_MINIMUM = 0.85f
        const val NO_LOCAL_MATCH = Long.MIN_VALUE
        const val LIKED_PLAYLIST = "LM"
    }
}

/** Most opened first, then most recently opened; playlists never opened keep their usual order after them. */
internal fun mostOpenedFirst(playlists: List<Playlist>, opens: Map<Long, Pair<Int, Long>>): List<Playlist> =
    playlists.withIndex()
        .sortedWith(
            compareByDescending<IndexedValue<Playlist>> { opens[it.value.id]?.first ?: 0 }
                .thenByDescending { opens[it.value.id]?.second ?: 0L }
                .thenBy { it.index },
        )
        .map { it.value }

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
    val onlineTracks: Map<Long, OnlineHomeTrack> = emptyMap(),
    val onlineOrigins: Set<HomeDataSource> = emptySet(),
    val resolvingSongIds: Set<Long> = emptySet(),
    val newReleases: NewReleaseState = NewReleaseState(),
)

data class NewReleaseState(
    val releases: List<NewRelease> = emptyList(),
    val loading: Boolean = false,
    val checked: Boolean = false,
    val windowDays: Int = NewReleaseSettings().windowDays,
    /** Releases were found, but the user already marked all of them as seen. */
    val caughtUp: Boolean = false,
)

internal data class NewReleaseFetch(
    val candidates: List<NewRelease> = emptyList(),
    val loading: Boolean = false,
    val checked: Boolean = false,
    val windowDays: Int = NewReleaseSettings().windowDays,
    val limit: Int = NewReleaseSettings().maxShown,
)

data class NewReleaseSheetState(
    val release: NewRelease,
    val tracks: List<NewReleaseTrack> = emptyList(),
    val loading: Boolean = false,
    val resolvingTitle: String? = null,
)

private data class NewReleaseQuery(
    val enabled: Boolean,
    val config: NewReleaseSettings,
    val localPlays: Map<Long, Int>,
    val lastFmArtists: Map<Long, com.tanos.inami.model.LastFmTasteArtist>,
    val refresh: Int,
)

internal data class OnlineBlend(
    val localWeights: Map<Long, Float> = emptyMap(),
    val online: List<OnlineHomeTrack> = emptyList(),
)

sealed interface HomeEvent {
    data class PlayLocal(val songId: Long) : HomeEvent
    data class OpenAlbum(val albumId: Long) : HomeEvent
    data class Message(val text: String) : HomeEvent
    data class ReleasesDismissed(val catalogIds: Set<Long>) : HomeEvent
}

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
