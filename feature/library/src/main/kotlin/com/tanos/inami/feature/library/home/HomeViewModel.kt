package com.tanos.inami.feature.library.home

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tanos.inami.common.Dispatcher
import com.tanos.inami.common.InamiDispatcher
import com.tanos.inami.data.FavoritesRepository
import com.tanos.inami.data.HomeStatsRepository
import com.tanos.inami.data.StreamedPlay
import com.tanos.inami.data.LastFmRepository
import com.tanos.inami.data.LibraryRepository
import com.tanos.inami.data.ListeningHabitsRepository
import com.tanos.inami.data.ListeningMoment
import com.tanos.inami.data.MusicRepository
import com.tanos.inami.data.PlaylistRepository
import com.tanos.inami.data.SettingsRepository
import com.tanos.inami.data.StreamedPlaysRepository
import com.tanos.inami.data.StreamingRepository
import com.tanos.inami.data.PlayerController
import com.tanos.inami.data.YouTubeMusicConnection
import com.tanos.inami.data.YouTubeMusicRepository
import com.tanos.inami.common.InamiResult
import com.tanos.inami.common.OnlineRowPurpose
import com.tanos.inami.feature.library.home.styles.HomeSentenceDeck
import com.tanos.inami.feature.library.lastfm.LastFmLaunchResult
import com.tanos.inami.feature.library.lastfm.notInLibraryMessage
import com.tanos.inami.feature.library.lastfm.LastFmLibraryBridge
import com.tanos.inami.model.EnrichmentContext
import com.tanos.inami.model.HomeDataSource
import com.tanos.inami.model.HomeStyle
import com.tanos.inami.model.applyMinimalQuickFilter
import com.tanos.inami.model.HomeSection
import com.tanos.inami.model.HomeRange
import com.tanos.inami.model.LastFmPeriod
import com.tanos.inami.model.NewRelease
import com.tanos.inami.model.NewReleaseSettings
import com.tanos.inami.model.MetadataEnricherOption
import com.tanos.inami.model.NewReleaseTrack
import com.tanos.inami.model.ReleaseType
import com.tanos.inami.data.NewReleaseRepository
import kotlinx.coroutines.flow.transformLatest
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.withContext
import com.tanos.inami.model.LastFmTrackPlayCount
import com.tanos.inami.model.Artist
import com.tanos.inami.model.GenrePlayCount
import com.tanos.inami.model.HomeLayout
import com.tanos.inami.model.LastFmSurface
import com.tanos.inami.model.LastFmTasteArtist
import com.tanos.inami.model.LastFmTasteProfile
import com.tanos.inami.model.Playlist
import com.tanos.inami.model.RemoteTrack
import com.tanos.inami.model.Song
import com.tanos.inami.model.isUnknownArtistName
import com.tanos.inami.model.onlineSongId
import com.tanos.inami.model.onlineTrackKey
import com.tanos.inami.model.withoutGrowthNote
import dagger.Lazy
import dagger.hilt.android.lifecycle.HiltViewModel
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.onCompletion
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

@OptIn(kotlinx.coroutines.FlowPreview::class)
@HiltViewModel
class HomeViewModel @Inject constructor(
    private val musicRepository: MusicRepository,
    // Follows the library the phone shows, like [musicRepository], so its song and artist IDs always match.
    private val homeStats: HomeStatsRepository,
    private val libraryRepository: LibraryRepository,
    private val habitsRepository: ListeningHabitsRepository,
    playlistRepository: PlaylistRepository,
    lastFmRepositoryProvider: Lazy<LastFmRepository>,
    private val settingsRepository: SettingsRepository,
    @Dispatcher(InamiDispatcher.Default) defaultDispatcher: CoroutineDispatcher,
    streamedPlaysRepository: StreamedPlaysRepository,
    youTubeMusicRepositoryProvider: Lazy<YouTubeMusicRepository>,
    private val streamingRepository: StreamingRepository,
    private val playerController: PlayerController,
    private val bridge: LastFmLibraryBridge,
    private val newReleaseRepository: NewReleaseRepository,
    private val rangeOverride: HomeRangeOverride,
    favoritesRepository: FavoritesRepository,
    val sentences: HomeSentenceDeck,
) : ViewModel() {
    private val newReleaseRefresh = MutableStateFlow(0)
    private val releaseSheet = MutableStateFlow<NewReleaseSheetState?>(null)
    val newReleaseSheet: StateFlow<NewReleaseSheetState?> = releaseSheet
    private val refreshing = MutableStateFlow(false)
    /** Seeds the ranked sections; a new value on every refresh, and once per launch, draws their new order. */
    private val sectionShuffle = MutableStateFlow(System.nanoTime())
    private val tasteVersion = MutableStateFlow(0)
    private val youTubeVersion = MutableStateFlow(0)
    private val resolvingOnline = MutableStateFlow<Set<Long>>(emptySet())
    private val events = Channel<HomeEvent>(Channel.BUFFERED)
    val eventFlow: Flow<HomeEvent> = events.receiveAsFlow()

    // Both resolved off Main: creating them initialises Tink, which a startup worker may already hold.
    private val lastFmRepository: Deferred<LastFmRepository> =
        viewModelScope.async(defaultDispatcher, start = CoroutineStart.LAZY) { lastFmRepositoryProvider.get() }
    private val youTubeMusicRepository: Deferred<YouTubeMusicRepository> =
        viewModelScope.async(defaultDispatcher, start = CoroutineStart.LAZY) { youTubeMusicRepositoryProvider.get() }

    private val settings = settingsRepository.observeSettings()

    private val skipAwareRanking: Flow<Boolean> = settings.map { it.listeningHabits.skipAwareRanking }
        .distinctUntilChanged()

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
        settings.map { it.networking.lastFmTrackingEnabled && !it.networking.isOffline },
        surfaces.map { it.any },
    ) { connected, enabled, wanted -> connected && enabled && wanted }
        .distinctUntilChanged()

    private val temporaryRange: StateFlow<HomeRange?> = rangeOverride.range

    private val wantedRanges: Flow<Map<HomeSection, HomeRange>> =
        combine(settings.map { it.homeLayout }.distinctUntilChanged(), temporaryRange) { layout, temporary ->
            RANGED_SECTIONS.associateWith { section -> temporary ?: layout.rangeOf(section) ?: HomeRange.ALL_TIME }
        }
            .distinctUntilChanged()
            .shareIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), replay = 1)

    private fun rangeFor(section: HomeSection): Flow<HomeRange> =
        wantedRanges.map { it.getValue(section) }.distinctUntilChanged()

    private val statsByRange = ConcurrentHashMap<HomeRange, Flow<com.tanos.inami.data.HomeStats>>()

    /** Plays inside [range], shared by every section that looks at the same window. */
    private fun statsFor(range: HomeRange): Flow<com.tanos.inami.data.HomeStats> = statsByRange.getOrPut(range) {
        flow { emitAll(homeStats.rangedStats(range.sinceSec(System.currentTimeMillis() / 1_000L))) }
            .catch { emit(com.tanos.inami.data.HomeStats()) }
            .shareIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), replay = 1)
    }

    private val tasteByPeriod = ConcurrentHashMap<LastFmPeriod, Flow<LastFmTasteProfile?>>()

    private fun lastFmTasteFor(period: LastFmPeriod): Flow<LastFmTasteProfile?> = tasteByPeriod.getOrPut(period) {
        combine(lastFmActive, tasteVersion, ::Pair)
            .mapLatest { (active, _) -> if (active) loadTaste(period, force = false) else null }
            .distinctUntilChanged()
            .shareIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), replay = 1)
    }

    private val matchByPeriod = ConcurrentHashMap<LastFmPeriod, Flow<LastFmLibraryMatch>>()

    /** Last.fm taste for [period] matched to the library; each Home section gates the parts it may use. */
    private fun lastFmMatchFor(period: LastFmPeriod): Flow<LastFmLibraryMatch> = matchByPeriod.getOrPut(period) {
        lastFmTasteFor(period)
            .flatMapLatest { taste ->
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
            }
            .catch { emit(LastFmLibraryMatch()) }
            .onStart { emit(LastFmLibraryMatch(pending = true)) }
            .distinctUntilChanged()
            .flowOn(Dispatchers.Default)
            .shareIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), replay = 1)
    }

    /** [lastFmMatchFor] without its loading step, so a section ranks once with Last.fm instead of twice. */
    private fun settledLastFmMatch(period: LastFmPeriod): Flow<LastFmLibraryMatch> =
        lastFmMatchFor(period).map { it.takeUnless(LastFmLibraryMatch::pending) }.settled(LastFmLibraryMatch())

    private fun lastFmArtistsFor(range: HomeRange): Flow<Map<Long, LastFmTasteArtist>> =
        combine(settledLastFmMatch(range.lastFmPeriod), surfaces) { match, allowed ->
            if (allowed.topArtists) match.artists else emptyMap()
        }.distinctUntilChanged()

    /**
     * Waits for a slow source before the first ranking, so picks don't reshuffle under the user a moment after Home
     * opens or the range changes; the wait is capped at [SOURCE_SETTLE_MS], after which [fallback] stands in.
     */
    private fun <T : Any> Flow<T?>.settled(fallback: T): Flow<T> = channelFlow {
        val known = AtomicBoolean(false)
        val timeout = launch {
            delay(SOURCE_SETTLE_MS)
            if (known.compareAndSet(false, true)) send(fallback)
        }
        collect { value ->
            if (value != null) {
                known.set(true)
                timeout.cancel()
                send(value)
            }
        }
    }

    private val localMatches = ConcurrentHashMap<String, Long>()

    private val dataSources: Flow<Set<HomeDataSource>> = settings
        .map { it.homeLayout.dataSources }
        .distinctUntilChanged()

    private val favouriteIds: Flow<Set<Long>> = favoritesRepository.observeFavorites()
        .catch { emit(emptySet()) }
        .distinctUntilChanged()
        .shareIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), replay = 1)

    private val streamedPlays: Flow<List<StreamedPlay>> = dataSources
        .map { HomeDataSource.STREAMED in it }
        .distinctUntilChanged()
        .flatMapLatest { enabled ->
            if (enabled) streamedPlaysRepository.observeTopStreamed(STREAMED_FETCH_LIMIT) else flowOf(emptyList())
        }
        .catch { emit(emptyList()) }
        .shareIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), replay = 1)

    private val youTubeTaste: Flow<YouTubeTaste> = combine(
        dataSources.map { HomeDataSource.YOUTUBE_MUSIC in it },
        flow { emitAll(youTubeMusicRepository.await().connection) }.map { it is YouTubeMusicConnection.Connected }.distinctUntilChanged(),
        youTubeVersion,
        settings.map { it.minimalQuickFilterEnabled }.distinctUntilChanged(),
    ) { enabled, connected, version, quickFilter -> YouTubeTasteQuery(enabled, connected, version, quickFilter) }
        .distinctUntilChanged()
        .mapLatest { query ->
            if (!query.enabled || !query.connected) return@mapLatest YouTubeTaste()
            val forced = query.version > 0
            kotlinx.coroutines.coroutineScope {
                val history = async { youTubeMusicRepository.await().listeningHistory(preferCache = !forced).getOrDefault(emptyList()) }
                val liked = async { youTubeMusicRepository.await().playlistTracks(LIKED_PLAYLIST, preferCache = !forced).getOrDefault(emptyList()) }
                YouTubeTaste(
                    history = searchNames(history.await(), query.quickFilter),
                    liked = searchNames(liked.await(), query.quickFilter),
                )
            }
        }
        .flowOn(Dispatchers.Default)
        .catch { emit(YouTubeTaste()) }
        .shareIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), replay = 1)

    private fun searchNames(tracks: List<RemoteTrack>, quickFilter: Boolean): List<RemoteTrack> =
        streamingRepository.cleanOnlineRows(tracks, OnlineRowPurpose.COLLECTION).mapNotNull { it.applyMinimalQuickFilter(quickFilter) }

    private val polisher = HomeOnlinePolisher(streamingRepository, viewModelScope)

    private val polishGate: StateFlow<Boolean> = settings
        .map { it.hasPlayableOnlineSource && !it.networking.isOffline && it.looksUp(EnrichmentContext.STREAMING) }
        .distinctUntilChanged()
        .stateIn(viewModelScope, SharingStarted.Eagerly, false)

    private fun requestOnlinePolish(picks: List<OnlineHomeTrack>) = polisher.request(picks, polishGate.value)

    private val lastFmTracksByPeriod = ConcurrentHashMap<LastFmPeriod, Flow<List<OnlineHomeTrack>>>()

    private fun lastFmOnlineTracks(period: LastFmPeriod): Flow<List<OnlineHomeTrack>> = lastFmTracksByPeriod.getOrPut(period) {
        combine(
            dataSources.map { HomeDataSource.LAST_FM in it }.distinctUntilChanged(),
            surfaces.map { it.madeForYou }.distinctUntilChanged(),
            lastFmTasteFor(period),
        ) { enabled, madeForYou, taste -> taste?.takeIf { enabled && madeForYou } }
            .distinctUntilChanged()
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
            .shareIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), replay = 1)
    }

    private val blendByRange = ConcurrentHashMap<HomeRange, Flow<OnlineBlend>>()

    /** Streamed, YouTube Music and Last.fm picks weighted for [range], each matched to a library song where possible. */
    private fun onlineBlendFor(range: HomeRange): Flow<OnlineBlend> = blendByRange.getOrPut(range) {
        combine(streamedPlays, youTubeTaste, lastFmOnlineTracks(range.lastFmPeriod), polishGate) { streamed, youTube, lastFm, _ ->
            val streamedInRange = streamedHomeTracks(streamed, range.sinceSec(System.currentTimeMillis() / 1_000L)).take(ONLINE_SOURCE_LIMIT)
            val youTubeForRange = youTubeHomeTracks(youTube.history, youTube.liked, range.recency)
            mergeOnlineTracks(listOf(streamedInRange, youTubeForRange, lastFm), ONLINE_CANDIDATE_LIMIT)
        }
            .distinctUntilChanged()
            .mapLatest { candidates ->
                val localWeights = HashMap<Long, Float>()
                val online = ArrayList<OnlineHomeTrack>(candidates.size)
                candidates.forEach { track ->
                    val local = localMatches.getOrPut(track.key) { bridge.findLocal(track.title, track.artist, LOCAL_MATCH_MINIMUM)?.id ?: NO_LOCAL_MATCH }
                    if (local != NO_LOCAL_MATCH) localWeights.merge(local, track.weight, ::maxOf) else online += track
                }
                requestOnlinePolish(online)
                OnlineBlend(localWeights, online)
            }
            .catch { emit(OnlineBlend()) }
            .onCompletion { polisher.cancel() }
            .flowOn(Dispatchers.Default)
            .shareIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), replay = 1)
    }

    private val recentSongs =
        musicRepository.observeRecentlyAddedSongs(CANDIDATE_SONG_LIMIT)
            .flowOn(Dispatchers.Default)

    /**
     * Local plays in the section's range blended with that range's Last.fm, online picks and favourites. A range
     * change restarts the whole ranking, and the old list stays on screen until the new one is complete.
     */
    private fun rankedSongs(section: HomeSection): Flow<RankedSongs> = rangeFor(section).flatMapLatest { range ->
        combine(
            combine(
                statsFor(range).map { it.topSongIds.take(CANDIDATE_SONG_LIMIT) }.distinctUntilChanged(),
                combine(settledLastFmMatch(range.lastFmPeriod), surfaces) { match, allowed ->
                    if (allowed.madeForYou) match.songWeights else emptyMap()
                }.distinctUntilChanged(),
                onlineBlendFor(range).settled(OnlineBlend()),
                favouriteIds,
            ) { local, lastFm, blend, favourites ->
                val weights = HashMap(lastFm)
                blend.localWeights.forEach { (id, weight) -> weights.merge(id, weight, ::maxOf) }
                favouriteWeights(favourites, local, range.recency, epochDay(), FAVOURITE_CANDIDATE_LIMIT)
                    .forEach { (id, weight) -> weights.merge(id, weight, ::maxOf) }
                RankedIds(
                    ids = blendRankedSongs(local, weights).take(CANDIDATE_SONG_LIMIT),
                    weights = weights,
                    online = blend.online,
                    blendsLastFm = lastFm.isNotEmpty(),
                )
            },
            sectionShuffle,
            skipAwareRanking,
        ) { ranked, shuffle, skipAware ->
            ranked.copy(seed = shuffle * 31L + section.ordinal, skipAware = skipAware)
        }
            .distinctUntilChanged()
            .flatMapLatest { ranked ->
                flow {
                    val ordered = weightedRandomOrder(
                        ids = ranked.ids,
                        tasteWeights = ranked.weights,
                        affinity = habitAffinity(ranked.ids, ranked.skipAware),
                        seed = ranked.seed,
                        limit = CANDIDATE_SONG_LIMIT,
                    )
                    emitAll(
                        songsInOrder(ordered).map { songs -> RankedSongs(range, songs, ranked.online, ranked.blendsLastFm) },
                    )
                }
            }
    }
        .flowOn(Dispatchers.Default)

    private val madeForYouSongs: Flow<RankedSongs> = rankedSongs(HomeSection.MADE_FOR_YOU)
    private val speedDialSongs: Flow<RankedSongs> = rankedSongs(HomeSection.SPEED_DIAL)

    private val quickPickSongs: Flow<List<Song>> = homeStats.state
        .map { it.recentSongIds.take(QUICK_PICK_LIMIT) }
        .distinctUntilChanged()
        .flatMapLatest(::songsInOrder)
        .flowOn(Dispatchers.Default)

    private val quickPlaylists: Flow<List<Playlist>> = combine(
        playlistRepository.observePlaylists(),
        playlistRepository.observePlaylistOpens(),
    ) { playlists, opens -> mostOpenedFirst(playlists.filter { it.trackCount >= 1 }, opens).take(QUICK_PLAYLIST_LIMIT) }
        .catch { emit(emptyList()) }
        .distinctUntilChanged()

    private val homeArtists: Flow<RankedArtists> = rangeFor(HomeSection.TOP_ARTISTS).flatMapLatest { range ->
        combine(
            statsFor(range).map { it.artistPlayCounts }.distinctUntilChanged(),
            lastFmArtistsFor(range),
        ) { local, lastFm -> blendArtistPlays(local, lastFm, HOME_ITEM_LIMIT) to lastFm.isNotEmpty() }
            .distinctUntilChanged()
            .flatMapLatest { (counts, blendsLastFm) ->
                val artistIds = counts.map { it.first }
                val artists = if (artistIds.isEmpty()) {
                    musicRepository.observeMostPopulatedArtists(HOME_ITEM_LIMIT)
                        .map { artists -> artists.filterNot { it.name.isUnknownArtistName() }.map(Artist::toHomeArtist) }
                } else {
                    musicRepository.observeArtists(artistIds).map { artists ->
                        val artistsById = artists.associateBy(Artist::id)
                        counts.mapNotNull { (id, plays) ->
                            artistsById[id]?.takeUnless { it.name.isUnknownArtistName() }?.toHomeArtist(plays)
                        }
                    }
                }
                artists.map { RankedArtists(range, it, blendsLastFm, ranked = artistIds.isNotEmpty()) }
            }
    }
        .flowOn(Dispatchers.Default)

    private var lastReleaseFetch = NewReleaseFetch()

    private val newReleaseFetch: StateFlow<NewReleaseFetch> = combine(
        settings.map {
            NewReleaseGate(
                shown = it.homeLayout.isVisible(HomeSection.NEW_RELEASES) && it.networking.looksUpByItself,
                sourceInstalled = it.installedSources.options.any(NEW_RELEASE_SOURCES::contains),
            )
        }.distinctUntilChanged(),
        settings.map { it.homeLayout.newReleases }.distinctUntilChanged(),
        rangeFor(HomeSection.NEW_RELEASES).flatMapLatest { range ->
            combine(
                statsFor(range).map { it.artistPlayCounts }.distinctUntilChanged(),
                lastFmArtistsFor(range),
            ) { local, lastFm -> local to lastFm }
        },
        newReleaseRefresh,
    ) { gate, config, (local, lastFm), refresh -> NewReleaseQuery(gate, config, local, lastFm, refresh) }
        .distinctUntilChanged()
        // Plays and Last.fm artists arrive one after another at start-up; checking each half-ready step made the
        // section appear and vanish, so only the settled inputs are checked.
        .debounce(NEW_RELEASE_SETTLE_MS)
        .transformLatest { query ->
            val config = query.config
            val limit = if (config.showMultiple) config.maxShown else 1
            if (!query.gate.shown) {
                emit(NewReleaseFetch())
                return@transformLatest
            }
            // Releases come from Deezer, which is only asked once its source plugin is installed.
            if (!query.gate.sourceInstalled) {
                emit(NewReleaseFetch(checked = true, needsSource = true))
                return@transformLatest
            }
            // Keeps the releases already on screen while checking again, so the section does not blink away.
            val previous = lastReleaseFetch.candidates.takeIf { lastReleaseFetch.windowDays == config.windowDays }.orEmpty()
            val ranked = blendArtistPlays(query.localPlays, query.lastFmArtists, config.artistLimit)
                .filter { (_, plays) -> plays >= config.minPlays }
            if (ranked.isEmpty()) {
                emit(NewReleaseFetch(candidates = previous, checked = true, windowDays = config.windowDays, limit = limit))
                return@transformLatest
            }
            emit(NewReleaseFetch(candidates = previous, loading = true, checked = previous.isNotEmpty(), windowDays = config.windowDays, limit = limit))
            val names = musicRepository.observeArtists(ranked.map { it.first }).first()
                .associateBy(Artist::id)
                .let { byId -> ranked.mapNotNull { (id, _) -> byId[id]?.name } }
            // A later check with more artists adds to what was found; it never takes a found release back off screen.
            val releases = (newReleaseRepository.latestReleases(names, config.windowDays, force = query.refresh > 0) + previous)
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
            needsSource = fetch.needsSource,
        )
    }
        .distinctUntilChanged()
        .flowOn(Dispatchers.Default)

    private val dashboardState: Flow<RangedDashboard> = combine(
        combine(recentSongs, madeForYouSongs, speedDialSongs, ::Triple),
        homeArtists,
        refreshing,
        resolvingOnline,
        polisher.polished,
    ) { (recent, madeForYou, speed), artists, isRefreshing, resolving, polished ->
        val speedOnline = speed.online.withPolished(polished)
        val madeForYouOnline = madeForYou.online.withPolished(polished)
        val speedDial = blendOnlineIntoSongs(speed.songs, speedOnline, SPEED_DIAL_LIMIT)
        val suggestionPool = blendOnlineIntoSongs(madeForYou.songs + recent, madeForYouOnline, CANDIDATE_SONG_LIMIT)
        val online = madeForYouOnline + speedOnline
        RangedDashboard(
            state = HomeUiState(
                recentSongs = recent.take(HOME_ITEM_LIMIT),
                suggestions = distinctAlbumSuggestions(
                    songs = suggestionPool,
                    limit = HOME_SUGGESTION_LIMIT,
                ),
                speedDial = speedDial,
                topArtists = artists.artists,
                isRefreshing = isRefreshing,
                isLoaded = true,
                blendsLastFm = madeForYou.blendsLastFm || madeForYouOnline.any { HomeDataSource.LAST_FM in it.origins },
                artistsBlendLastFm = artists.blendsLastFm,
                artistsRanked = artists.ranked,
                onlineTracks = online.associateBy(OnlineHomeTrack::songId),
                onlineOrigins = online.flatMapTo(LinkedHashSet()) { it.origins },
                resolvingSongIds = resolving,
            ),
            shownRanges = mapOf(
                HomeSection.MADE_FOR_YOU to madeForYou.range,
                HomeSection.SPEED_DIAL to speed.range,
                HomeSection.TOP_ARTISTS to artists.range,
            ),
        )
    }
    .flowOn(Dispatchers.Default)

    private val genreTags: Flow<RankedTaste> = rangeFor(HomeSection.YOUR_TASTE).flatMapLatest { range ->
        combine(
            musicRepository.observeGenres().catch { emit(emptyList()) },
            statsFor(range).map { stats -> stats.genrePlayCounts.map { (genre, plays) -> GenrePlayCount(genre, plays) } }
                .catch { emit(emptyList()) },
            combine(settledLastFmMatch(range.lastFmPeriod), surfaces) { match, allowed ->
                if (allowed.taste) match.tags else emptyList()
            }.distinctUntilChanged(),
        ) { genres, localPlays, tags ->
            val lastFm = lastFmGenrePlays(tags, genres, localPlays)
            RankedTaste(
                range = range,
                tags = buildHomeGenreCloudTags(genres, localPlays + lastFm.library + lastFm.external, lastFm.external),
                blendsLastFm = lastFm.library.isNotEmpty() || lastFm.external.isNotEmpty(),
            )
        }
    }
    .flowOn(Dispatchers.Default)

    /** The most played songs in order, over the window of Speed dial. Only worked out for the style that shows it. */
    private val chart: Flow<HomeChart> = settings.map { it.homeLayout.style == HomeStyle.CHART }
        .distinctUntilChanged()
        .flatMapLatest { shown ->
            if (!shown) return@flatMapLatest flowOf(HomeChart())
            rangeFor(HomeSection.SPEED_DIAL).flatMapLatest { range ->
                chartFor(range).flatMapLatest { chart ->
                    if (chart.entries.isNotEmpty() || range == HomeRange.ALL_TIME) flowOf(chart) else chartFor(HomeRange.ALL_TIME)
                }
            }
        }
        .catch { emit(HomeChart(loaded = true)) }
        .flowOn(Dispatchers.Default)

    private fun chartFor(range: HomeRange): Flow<HomeChart> = statsFor(range)
        .map { it.topSongIds.take(CHART_LIMIT) to it.songPlayCounts }
        .distinctUntilChanged()
        .flatMapLatest { (ids, plays) ->
            songsInOrder(ids).map { songs -> HomeChart(range, songs.map { ChartEntry(it, plays[it.id] ?: 0) }, loaded = true) }
        }

    val uiState: StateFlow<HomeUiState> = combine(
        dashboardState,
        genreTags,
        quickPickSongs,
        quickPlaylists,
        wantedRanges,
    ) { dashboard, taste, quickPicks, playlists, wanted ->
        val shown = dashboard.shownRanges + (HomeSection.YOUR_TASTE to taste.range)
        dashboard.state.copy(
            genreTags = taste.tags,
            tasteBlendsLastFm = taste.blendsLastFm,
            quickPicks = quickPicks,
            quickPlaylists = playlists,
            sectionRanges = shown,
            settlingSections = shown.filter { (section, range) -> wanted[section] != range }.keys,
        )
    }
    .combine(newReleases) { dashboard, releases -> dashboard.copy(newReleases = releases) }
    .combine(chart) { dashboard, chart -> dashboard.copy(chart = chart) }
    .flowOn(Dispatchers.Default)
    .stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = HomeUiState(),
    )

    fun setStyle(style: HomeStyle) {
        viewModelScope.launch { settingsRepository.updateHomeLayout { it.copy(style = style) } }
    }

    fun refresh() {
        if (refreshing.value) return
        viewModelScope.launch {
            refreshing.value = true
            try {
                libraryRepository.rescan()
                if (lastFmActive.first()) {
                    wantedRanges.first().values
                        .mapTo(HashSet()) { it.lastFmPeriod }
                        .forEach { period -> loadTaste(period, force = true) }
                    tasteVersion.value++
                }
                youTubeVersion.value++
                localMatches.clear()
                sectionShuffle.value = System.nanoTime()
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

    fun moveSection(section: HomeSection, neighbour: HomeSection, after: Boolean) {
        viewModelScope.launch { settingsRepository.updateHomeLayout { it.moved(section, neighbour, after) } }
    }

    fun hideSection(section: HomeSection) {
        viewModelScope.launch {
            settingsRepository.updateHomeLayout { it.withVisible(section, false) }
            events.send(HomeEvent.SectionHidden(section))
        }
    }

    fun showSection(section: HomeSection) {
        viewModelScope.launch { settingsRepository.updateHomeLayout { it.withVisible(section, true) } }
    }

    fun keepNewSection() {
        viewModelScope.launch { settingsRepository.updateHomeLayout { it.withoutGrowthNote() } }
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
                LastFmLaunchResult.NotInLibrary -> events.send(HomeEvent.Message(notInLibraryMessage(title)))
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
                                listOf(
                                    spec.data.copy(
                                        title = track.title,
                                        artist = track.artist,
                                        album = track.album.orEmpty(),
                                        artworkUri = track.artworkUri ?: spec.data.artworkUri,
                                        metadataPolished = track.polished || spec.data.metadataPolished,
                                    ),
                                ),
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
                        LastFmLaunchResult.NotInLibrary -> events.send(HomeEvent.Message(notInLibraryMessage(track.title)))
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

    /** How strongly each song is usually played at this time of day, empty when this hour has too little history. */
    private suspend fun habitAffinity(songIds: List<Long>, skipAware: Boolean): Map<Long, Float> {
        if (songIds.isEmpty()) return emptyMap()
        return try {
            habitAffinityWeights(
                scores = habitsRepository.songAffinity(songIds, ListeningMoment.now(), skipAware),
                poolSize = songIds.size,
            )
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            emptyMap()
        }
    }

    private suspend fun loadTaste(period: LastFmPeriod, force: Boolean): LastFmTasteProfile? = try {
        lastFmRepository.await().tasteProfile(period, force)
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
        const val CHART_LIMIT = 10
        const val ONLINE_SOURCE_LIMIT = 40
        const val ONLINE_CANDIDATE_LIMIT = 40
        const val LOCAL_MATCH_MINIMUM = 0.85f
        const val NO_LOCAL_MATCH = Long.MIN_VALUE
        const val LIKED_PLAYLIST = "LM"
        const val NEW_RELEASE_SETTLE_MS = 600L
        const val SOURCE_SETTLE_MS = 1_500L
        const val STREAMED_FETCH_LIMIT = 200
        const val FAVOURITE_CANDIDATE_LIMIT = 12
        const val MS_PER_DAY = 86_400_000L
        val RANGED_SECTIONS = HomeSection.entries.filter(HomeSection::hasRange)

        fun epochDay(): Long = System.currentTimeMillis() / MS_PER_DAY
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
    val artistsRanked: Boolean = true,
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
    /** The listening window each section currently ranks from, so its title can name it. */
    val sectionRanges: Map<HomeSection, HomeRange> = emptyMap(),
    /** Sections still showing an earlier range while the newly picked one is ranked. */
    val settlingSections: Set<HomeSection> = emptySet(),
    val chart: HomeChart = HomeChart(),
)

/** A song on the chart. [plays] is 0 when the library shown only knows the order. */
@Immutable
data class ChartEntry(val song: Song, val plays: Int)

@Immutable
data class HomeChart(
    val range: HomeRange = HomeRange.ALL_TIME,
    val entries: List<ChartEntry> = emptyList(),
    val loaded: Boolean = false,
)

data class NewReleaseState(
    val releases: List<NewRelease> = emptyList(),
    val loading: Boolean = false,
    val checked: Boolean = false,
    val windowDays: Int = NewReleaseSettings().windowDays,
    /** Releases were found, but the user already marked all of them as seen. */
    val caughtUp: Boolean = false,
    /** The Deezer source plugin that finds releases isn't installed. */
    val needsSource: Boolean = false,
)

internal data class NewReleaseFetch(
    val candidates: List<NewRelease> = emptyList(),
    val loading: Boolean = false,
    val checked: Boolean = false,
    val windowDays: Int = NewReleaseSettings().windowDays,
    val limit: Int = NewReleaseSettings().maxShown,
    val needsSource: Boolean = false,
)

private data class NewReleaseGate(val shown: Boolean, val sourceInstalled: Boolean)

private val NEW_RELEASE_SOURCES = setOf(MetadataEnricherOption.COVERS_DEEZER, MetadataEnricherOption.ARTIST_IMAGES_DEEZER)

data class NewReleaseSheetState(
    val release: NewRelease,
    val tracks: List<NewReleaseTrack> = emptyList(),
    val loading: Boolean = false,
    val resolvingTitle: String? = null,
)

private data class NewReleaseQuery(
    val gate: NewReleaseGate,
    val config: NewReleaseSettings,
    val localPlays: Map<Long, Int>,
    val lastFmArtists: Map<Long, LastFmTasteArtist>,
    val refresh: Int,
)

private data class YouTubeTaste(val history: List<RemoteTrack> = emptyList(), val liked: List<RemoteTrack> = emptyList())

private data class YouTubeTasteQuery(
    val enabled: Boolean,
    val connected: Boolean,
    val version: Int,
    val quickFilter: Boolean,
)

private data class RankedIds(
    val ids: List<Long>,
    val weights: Map<Long, Float>,
    val online: List<OnlineHomeTrack>,
    val blendsLastFm: Boolean,
    val seed: Long = 0L,
    val skipAware: Boolean = false,
)

/** A ranked song section with the range it was ranked for and the online picks that fill its gaps. */
private data class RankedSongs(
    val range: HomeRange,
    val songs: List<Song>,
    val online: List<OnlineHomeTrack>,
    val blendsLastFm: Boolean,
)

/** [ranked] is false when nothing was played in [range] and the biggest artists of the library stand in. */
private data class RankedArtists(
    val range: HomeRange,
    val artists: List<HomeArtist>,
    val blendsLastFm: Boolean,
    val ranked: Boolean,
)

private data class RankedTaste(val range: HomeRange, val tags: List<GenreCloudTag>, val blendsLastFm: Boolean)

private data class RangedDashboard(val state: HomeUiState, val shownRanges: Map<HomeSection, HomeRange>)

internal data class OnlineBlend(
    val localWeights: Map<Long, Float> = emptyMap(),
    val online: List<OnlineHomeTrack> = emptyList(),
)

sealed interface HomeEvent {
    data class PlayLocal(val songId: Long) : HomeEvent
    data class OpenAlbum(val albumId: Long) : HomeEvent
    data class Message(val text: String) : HomeEvent
    data class ReleasesDismissed(val catalogIds: Set<Long>) : HomeEvent
    data class SectionHidden(val section: HomeSection) : HomeEvent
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
