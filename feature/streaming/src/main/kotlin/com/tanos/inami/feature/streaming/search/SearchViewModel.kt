package com.tanos.inami.feature.streaming.search

import kotlinx.coroutines.delay
import kotlinx.coroutines.cancelAndJoin
import com.tanos.inami.model.QueueEnd
import com.tanos.inami.model.UserGoal
import java.util.Optional
import kotlin.jvm.optionals.getOrNull
import com.tanos.inami.model.visibleTextOrNull
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tanos.inami.common.Dispatcher
import com.tanos.inami.common.InamiDispatcher
import com.tanos.inami.common.InamiResult
import com.tanos.inami.common.toUserMessage
import com.tanos.inami.network.resolver.onlineFailureMessage
import com.tanos.inami.network.resolver.streamFailureMessage
import com.tanos.inami.data.MusicRepository
import com.tanos.inami.data.SongWithMatchedLyrics
import com.tanos.inami.data.internal.RemoteTrackLanguageFilter
import com.tanos.inami.data.internal.ParsedSearchQuery
import com.tanos.inami.data.internal.SearchField
import com.tanos.inami.data.internal.parseSearchQuery
import com.tanos.inami.data.PlayStatsRepository
import com.tanos.inami.data.PlayerController
import com.tanos.inami.data.RecommendationRepository
import com.tanos.inami.data.SearchHistoryRepository
import com.tanos.inami.data.SettingsRepository
import com.tanos.inami.data.SpotifyPlaylistSource
import com.tanos.inami.data.SoulseekDownloadController
import com.tanos.inami.data.StreamingRepository
import com.tanos.inami.data.TelemetryRepository
import com.tanos.inami.data.YouTubeMusicRepository
import com.tanos.inami.model.AppSettings
import com.tanos.inami.model.MediaItemSpec
import com.tanos.inami.model.RemoteArtist
import com.tanos.inami.model.RemoteTrack
import com.tanos.inami.model.RadioPage
import com.tanos.inami.model.RecommendationSeed
import com.tanos.inami.network.youtubeVideoIdOf
import com.tanos.inami.model.Song
import com.tanos.inami.model.SongSource
import com.tanos.inami.model.SortOrder
import com.tanos.inami.model.StreamSource
import com.tanos.inami.model.YouTubeMusicPlaylist
import com.tanos.inami.model.applyMinimalQuickFilter
import com.tanos.inami.model.isUnknownArtistName
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.Job
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.distinctUntilChangedBy
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeout
import javax.inject.Inject
import kotlin.time.TimeMark
import kotlin.time.TimeSource


@OptIn(FlowPreview::class, ExperimentalCoroutinesApi::class)
@HiltViewModel
class SearchViewModel @Inject constructor(
    private val streamingRepository: StreamingRepository,
    private val musicRepository: MusicRepository,
    private val playerController: PlayerController,
    private val settingsRepository: SettingsRepository,
    soulseekControllerSlot: Optional<SoulseekDownloadController>,
    private val telemetryRepository: TelemetryRepository,
    private val youtubeMusicRepository: YouTubeMusicRepository,
    private val spotifyPlaylistSource: SpotifyPlaylistSource,
    private val recommendationRepository: RecommendationRepository,
    private val remoteTrackLanguageFilter: RemoteTrackLanguageFilter,
    private val searchHistoryRepository: SearchHistoryRepository,
    private val playStatsRepository: PlayStatsRepository,
    @Dispatcher(InamiDispatcher.Default) private val defaultDispatcher: CoroutineDispatcher,
    private val lastFmRepositoryProvider: javax.inject.Provider<com.tanos.inami.data.LastFmRepository>,
    private val connectivity: com.tanos.inami.network.http.ConnectivityMonitor,
    aiMusicBlocklist: com.tanos.inami.data.AiMusicBlocklist,
) : ViewModel() {
    private val soulseekController = soulseekControllerSlot.getOrNull()

    private val query = MutableStateFlow("")

    /** Pasted playlist links already looked up, so returning to search does not fetch them again. */
    private val resolvedPlaylistLinks = java.util.concurrent.ConcurrentHashMap<String, SearchPlaylistLink>()

    val queryText: StateFlow<String> = query.asStateFlow()
    private val refreshRequests = MutableStateFlow(0)
    private val isRefreshing = MutableStateFlow(false)
    private val resolvingIds = MutableStateFlow<Set<String>>(emptySet())
    private val message = MutableStateFlow<String?>(null)
    private val activityStatus = MutableStateFlow<String?>(null)
    private val lyricsQuery = MutableStateFlow<String?>(null)
    private val lyricsMatches = MutableStateFlow<List<SongWithMatchedLyrics>>(emptyList())
    private val matchedLyrics = MutableStateFlow<Map<Long, List<String>>>(emptyMap())
    private val lyricsSearchStatus = MutableStateFlow(LyricsSearchStatus.Idle)
    private val lyricsSearchTries = MutableStateFlow(0)
    private var playJob: Job? = null

    private val aiMusicFilter = aiMusicBlocklist.filter.map { it?.fingerprint ?: 0 }.distinctUntilChanged()

    private val remoteSearchProviders = combine(settingsRepository.observeSettings(), aiMusicFilter) { settings, aiMusic ->
        val online = !settings.networking.isOffline
        SearchProviders(
            tracksEnabled = online && settings.hasPlayableOnlineSource,
            soundCloudEnabled = online && settings.soundCloudSearchEnabled,
            youtubeMusicEnabled = online && settings.streamingEnabled,
            deezerArtistsEnabled = online && settings.deezerArtistSearchActive,
            strictYouTubeSearchEnabled = settings.strictYouTubeSearchEnabled,
            minimalQuickFilterEnabled = settings.minimalQuickFilterEnabled,
            aiMusicFilter = aiMusic,
        )
    }.distinctUntilChanged()

    private val searchByLyricsEnabled = settingsRepository.observeSettings()
        .map { it.searchByLyricsEnabled }
        .distinctUntilChanged()

    private val minimalQuickFilterEnabled = settingsRepository.observeSettings()
        .map { it.minimalQuickFilterEnabled }
        .distinctUntilChanged()

    private val debouncedOnlineQuery = query
        .map { it.trim() }
        .debounce { q -> if (q.isBlank()) 0L else ONLINE_SEARCH_DEBOUNCE_MS }
        .distinctUntilChanged()

    private val debouncedLocalQuery = query
        .map { it.trim() }
        .debounce { q -> if (q.isBlank()) 0L else LOCAL_SEARCH_DEBOUNCE_MS }
        .distinctUntilChanged()

    private val advancedSearchSettings = settingsRepository.observeSettings()
        .map { settings ->
            AdvancedSearchSettings(
                resolveAmount = settings.newPipeResolveAmount.coerceIn(1, MAX_PRERESOLVE_COUNT),
                showExtraInformation = settings.showExtraSearchInformation,
            )
        }
        .distinctUntilChanged()

    /** The last search that finished, so closing and reopening search on the same query never searches again. */
    @Volatile private var settledPhase: Pair<PhaseRequest, SearchPhase>? = null

    private val phase: StateFlow<SearchPhase> = combine(
        debouncedOnlineQuery,
        remoteSearchProviders,
        refreshRequests,
    ) { q, providers, refresh -> PhaseRequest(q, providers, refresh) }
        .flatMapLatest { request ->
            val (q, providers) = request
            val settled = settledPhase?.takeIf { (settledRequest, _) -> settledRequest == request }?.second
            val playlistLink = q.takeIf { providers.youtubeMusicEnabled }?.let(::searchPlaylistLinkOf)
            val upstream: Flow<SearchPhase> = if (settled != null) {
                flowOf(settled)
            } else if (playlistLink != null) {
                playlistLinkPhase(playlistLink)
            } else if (q.length < MIN_QUERY_LENGTH) {
                flowOf(SearchPhase.Idle)
            } else {
                val parsed = parseSearchQuery(q)
                val metadataFilters = parsed.filters.filterKeys { it != SearchField.LANGUAGE }
                val languageCode = parsed.language
                val remoteQuery = parsed.remoteText()
                val trackResults: Flow<InamiResult<List<RemoteTrack>>> =
                    if (providers.tracksEnabled) {
                        streamingRepository.search(remoteQuery, TRACK_RESULT_LIMIT).mapLatest { result ->
                            if (result is InamiResult.Success) {
                                val metadataFiltered = if (metadataFilters.isNotEmpty()) {
                                    result.data.filter { it.matchesFilters(metadataFilters) }
                                } else {
                                    result.data
                                }
                                val languageFiltered = if (languageCode != null) {
                                    remoteTrackLanguageFilter.filter(metadataFiltered, languageCode)
                                } else {
                                    metadataFiltered
                                }
                                InamiResult.Success(
                                    languageFiltered.mapNotNull {
                                        it.applyMinimalQuickFilter(providers.minimalQuickFilterEnabled)
                                    },
                                )
                            } else {
                                result
                            }
                        }
                    } else {
                        flowOf(InamiResult.Success(emptyList()))
                    }
                val rawArtistResults: Flow<InamiResult<List<RemoteArtist>>> =
                    if (providers.deezerArtistsEnabled) {
                        streamingRepository.searchArtists(q, ARTIST_RESULT_LIMIT)
                    } else {
                        musicRepository.observeArtists(SortOrder.TITLE_ASC).map { artists ->
                            InamiResult.Success(
                                artists.asSequence()
                                    .filter { it.name.contains(q, ignoreCase = true) }
                                    .take(ARTIST_RESULT_LIMIT)
                                    .map { artist ->
                                        RemoteArtist(
                                            sourceId = "local:${artist.id}",
                                            name = artist.name,
                                            imageUrl = artist.imageUri,
                                        )
                                    }
                                    .toList()
                            )
                        }
                    }
                val artistResults = rawArtistResults.map { result ->
                    if (result is InamiResult.Success) {
                        InamiResult.Success(
                            result.data.mapNotNull {
                                it.applyMinimalQuickFilter(providers.minimalQuickFilterEnabled)
                            },
                        )
                    } else {
                        result
                    }
                }
                val playlistResults: Flow<InamiResult<List<YouTubeMusicPlaylist>>> =
                    if (providers.youtubeMusicEnabled) {
                        flow {
                            emit(InamiResult.Loading)
                            val playlists = youtubeMusicRepository.searchPlaylists(remoteQuery, PLAYLIST_RESULT_LIMIT)
                                .getOrDefault(emptyList())
                            emit(InamiResult.Success(playlists))
                        }
                    } else {
                        flowOf(InamiResult.Success(emptyList()))
                    }
                combine(trackResults.withCompletion(), artistResults, playlistResults, ::toPhase)
            }
            upstream.onEach { current -> if (current.isSettled) settledPhase = request to current }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(), SearchPhase.Idle)

    private val discoveredArtists = MutableStateFlow<Map<String, String>>(emptyMap())

    private fun SearchPhase.withDiscoveredArtists(names: Map<String, String>): SearchPhase {
        if (this !is SearchPhase.Results || names.isEmpty()) return this
        return copy(tracks = tracks.map { track -> names[track.sourceId]?.takeIf { track.artist == null }?.let { track.copy(artist = it) } ?: track })
    }

    private fun SearchPhase.withoutHiddenUploaders(hidden: Set<String>): SearchPhase {
        if (this !is SearchPhase.Results || hidden.isEmpty()) return this
        return copy(tracks = tracks.filterNot { it.soulseekItem?.username?.lowercase() in hidden })
    }

    private val prefetchJobs = HashMap<String, Job>()
    @Volatile private var prefetchHead: String? = null
    @Volatile private var prefetchUnmetered = false

    /**
     * Resolves the rows on top. A row still on top keeps its running resolve; only rows that left are cancelled,
     * so a reshuffle never throws away a request already sent. Called from one collector only.
     */
    private fun prefetchTop(scope: kotlinx.coroutines.CoroutineScope, tracks: List<RemoteTrack>, unmetered: Boolean) {
        val wanted = tracks.associateBy { "${it.backend}:${it.sourceId}" }
        prefetchHead = wanted.keys.firstOrNull()
        prefetchUnmetered = unmetered
        prefetchJobs.keys.retainAll { key ->
            val keep = key in wanted
            if (!keep) prefetchJobs[key]?.cancel()
            keep
        }
        wanted.forEach { (key, track) ->
            // A resolve cut off by closing search runs again; a finished or running one is kept.
            if (prefetchJobs[key]?.isCancelled == false) return@forEach
            prefetchJobs[key] = scope.launch {
                try {
                    val resolved = streamingRepository.prefetchToSpec(track)
                    if (track.artist == null && resolved is InamiResult.Success &&
                        !resolved.data.artist.equals("Unknown", ignoreCase = true)
                    ) {
                        discoveredArtists.update { it + (track.sourceId to resolved.data.artist) }
                    }
                    if (resolved is InamiResult.Success && prefetchUnmetered && prefetchHead == key) {
                        playerController.preloadStreamHead(resolved.data)
                    }
                } catch (error: CancellationException) {
                    throw error
                } catch (_: Exception) {
                    Unit
                }
            }
        }
    }

    private val observedPhase: Flow<SearchPhase> = flow {
        coroutineScope {
            launch {
                val prefetchScope = this
                // and never download its opening.
                combine(phase, advancedSearchSettings, connectivity.isUnmetered) { current, advanced, unmetered ->
                    val count = if (unmetered) advanced.resolveAmount else minOf(advanced.resolveAmount, METERED_PRERESOLVE_COUNT)
                    val tracks = (current as? SearchPhase.Results)?.tracks
                        .orEmpty()
                        .asSequence()
                        .filter { it.backend != StreamSource.SOULSEEK }
                        .take(count)
                        .toList()
                    tracks to unmetered
                }
                    .distinctUntilChangedBy { (tracks, unmetered) -> tracks.map { it.backend to it.sourceId } to unmetered }
                    .debounce(PRERESOLVE_SETTLE_MS)
                    .collect { (tracks, unmetered) -> prefetchTop(prefetchScope, tracks, unmetered) }
            }

            var loadingSince: TimeMark? = null
            phase.collect { current ->
                if (isRefreshing.value) {
                    if (current is SearchPhase.Loading) return@collect
                    isRefreshing.value = false
                }
                if (current is SearchPhase.Loading) {
                    if (loadingSince == null) loadingSince = TimeSource.Monotonic.markNow()
                } else {
                    loadingSince?.let { started ->
                        telemetryRepository.recordDuration(
                            "wait",
                            "searchMs",
                            started.elapsedNow().inWholeMilliseconds,
                        )
                        val outcome = when (current) {
                            is SearchPhase.Results -> "results"
                            is SearchPhase.Empty -> "empty"
                            is SearchPhase.Error -> "error"
                            else -> "cancelled"
                        }
                        telemetryRepository.record("search", outcome)
                    }
                    loadingSince = null
                }
                emit(current)
            }
        }
    }

    private val localResults: StateFlow<List<Song>> = debouncedLocalQuery
        .flatMapLatest { q ->
            when {
                q.isBlank() -> musicRepository.observeRecentlyAddedSongs(IDLE_LIBRARY_RESULTS)
                searchPlaylistLinkOf(q) != null || q.length < MIN_QUERY_LENGTH -> flowOf(emptyList())
                else -> musicRepository.search(q)
            }
        }
        .flowOn(defaultDispatcher)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(), emptyList())

    private val displayedLocalResults: StateFlow<List<Song>> = combine(
        localResults,
        lyricsMatches,
        searchByLyricsEnabled,
        minimalQuickFilterEnabled,
    ) { local, lyricsResults, lyricsEnabled, minimalEnabled ->
        val merged = if (!lyricsEnabled || lyricsResults.isEmpty()) {
            local
        } else {
            val lyricsSongs = lyricsResults.map { it.song }
            (lyricsSongs + local).distinctBy { it.id }
        }
        merged.mapNotNull { it.applyMinimalQuickFilter(minimalEnabled) }
    }.flowOn(defaultDispatcher)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(), emptyList())

    init {
        viewModelScope.launch {
            combine(debouncedLocalQuery, searchByLyricsEnabled, lyricsSearchTries) { q, enabled, _ -> q to enabled }
                .collectLatest { (q, enabled) ->
                    if (enabled && q.length >= MIN_QUERY_LENGTH && searchPlaylistLinkOf(q) == null) {
                        lyricsQuery.value = q
                        searchLyrics(q)
                    } else {
                        lyricsQuery.value = null
                        lyricsSearchStatus.value = LyricsSearchStatus.Idle
                        showLyricsMatches(emptyList())
                    }
                }
        }
    }

    private suspend fun searchLyrics(query: String) = coroutineScope {
        lyricsSearchStatus.value = LyricsSearchStatus.Idle
        val slowHint = launch {
            delay(LYRICS_SEARCH_QUIET_MS)
            lyricsSearchStatus.value = LyricsSearchStatus.Searching
        }
        try {
            val lyricsText = parseSearchQuery(query).text
            showLyricsMatches(if (lyricsText.isBlank()) emptyList() else musicRepository.searchByLyrics(lyricsText))
            slowHint.cancelAndJoin()
            lyricsSearchStatus.value = LyricsSearchStatus.Idle
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            slowHint.cancelAndJoin()
            showLyricsMatches(emptyList())
            lyricsSearchStatus.value = LyricsSearchStatus.Failed
        }
    }

    private fun showLyricsMatches(matches: List<SongWithMatchedLyrics>) {
        lyricsMatches.value = matches
        matchedLyrics.value = matches.associate { it.song.id to it.matchedLyrics }
    }

    fun retryLyricsSearch() = lyricsSearchTries.update { it + 1 }

    private val lastFmTopArtists: Flow<List<com.tanos.inami.model.LastFmArtistPlayCount>> = settingsRepository.observeSettings()
        .map { it.networking.lastFmTrackingEnabled && !it.networking.isOffline }
        .distinctUntilChanged()
        .mapLatest { enabled ->
            if (!enabled) return@mapLatest emptyList()
            try {
                lastFmRepositoryProvider.get().topArtists(com.tanos.inami.model.LastFmPeriod.OVERALL, LAST_FM_IDLE_ARTIST_LIMIT)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                emptyList()
            }
        }
        .onStart { emit(emptyList()) }

    private val lastFmArtistPlays: Flow<Map<Long, Int>> = lastFmTopArtists
        .flatMapLatest { top ->
            if (top.isEmpty()) {
                flowOf(emptyMap())
            } else {
                musicRepository.observeArtists().map { artists ->
                    val byName = artists.associateBy { it.name.idleArtistKey() }
                    buildMap {
                        top.forEach { entry ->
                            val artist = byName[entry.name.idleArtistKey()] ?: return@forEach
                            put(artist.id, maxOf(get(artist.id) ?: 0, entry.playCount.coerceAtMost(Int.MAX_VALUE.toLong()).toInt()))
                        }
                    }
                }
            }
        }
        .distinctUntilChanged()

    private val idleArtists: Flow<Pair<List<IdleArtist>, Boolean>> = combine(
        playStatsRepository.observeTopArtists(IDLE_ARTIST_LIMIT),
        musicRepository.observeMostPopulatedArtists(IDLE_ARTIST_LIMIT),
        lastFmArtistPlays,
    ) { played, populated, scrobbled -> Triple(played, populated, scrobbled) }
        .distinctUntilChanged()
        .flatMapLatest { (localPlayed, populated, scrobbled) ->
            // Plays here are scrobbled too, so the larger count wins, never the sum.
            val playCounts = HashMap<Long, Int>()
            localPlayed.forEach { playCounts[it.artistId] = it.playCount }
            scrobbled.forEach { (id, plays) -> playCounts[id] = maxOf(playCounts[id] ?: 0, plays) }
            val played = playCounts.entries.sortedByDescending { it.value }.map { it.key }
            val ids = (played + populated.filterNot { it.name.isUnknownArtistName() }.map { it.id }).distinct().take(IDLE_ARTIST_LIMIT)
            musicRepository.observeArtists(ids).mapLatest { artists ->
                val byId = artists.associateBy { it.id }
                ids.mapNotNull { id ->
                    val artist = byId[id]?.takeUnless { it.name.isUnknownArtistName() } ?: return@mapNotNull null
                    IdleArtist(
                        id = artist.id,
                        name = artist.name,
                        imageUri = artist.imageUri?.takeIf(String::isNotBlank)
                            ?: musicRepository.observeArtistTracks(artist.id).first()
                                .firstNotNullOfOrNull { song -> song.artworkUri?.takeIf(String::isNotBlank) },
                        playCount = playCounts[id] ?: 0,
                        trackCount = artist.trackCount,
                    )
                } to (played.size >= minOf(ids.size, RANKED_ARTISTS_NEEDED))
            }
        }
        .flowOn(defaultDispatcher)

    private val idleContent: StateFlow<SearchIdleContent> = combine(
        searchHistoryRepository.observeRecentSearches(),
        idleArtists,
    ) { recent, (artists, fromHistory) ->
        SearchIdleContent(
            recentSearches = recent,
            artists = artists,
            artistsFromHistory = fromHistory,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), SearchIdleContent())

    private val libraryState = combine(displayedLocalResults, playerController.state) { local, playback ->
        SearchLibraryState(
            localResults = local,
            favoriteSongIds = playback.favoriteSongIds,
        )
    }

    private val searchState =
        combine(
            debouncedLocalQuery,
            combine(observedPhase, discoveredArtists, soulseekController?.hiddenUploaders ?: flowOf(emptySet())) { phase, names, hidden ->
                phase.withDiscoveredArtists(names).withoutHiddenUploaders(hidden)
            },
            resolvingIds,
            libraryState,
            lyricsQuery,
            matchedLyrics,
            lyricsSearchStatus,
            settingsRepository.observeSettings().map { settings ->
                SearchDisclosureState(
                    accepted = settings.legalDisclaimerAccepted,
                    hasEnabledOnlineSearch = settings.hasPlayableOnlineSource,
                    soulseekFilterEnabled = settings.soulseekSearchEnabled && !settings.networking.isOffline,
                    soulseekFirst = UserGoal.SOULSEEK in settings.goals,
                    soundCloudFilterEnabled = settings.soundCloudSearchEnabled && !settings.networking.isOffline,
                    youtubeMusicFilterEnabled = settings.streamingEnabled && !settings.networking.isOffline,
                    hiddenMusic = listOfNotNull(
                        "AI music".takeIf { settings.aiMusic.activeLists.isNotEmpty() },
                        "explicit songs".takeIf { settings.hideExplicitSongs },
                    ).joinToString(" and ").ifEmpty { null },
                )
            },
        ) { args ->
            val q = args[0] as String
            val ph = args[1] as SearchPhase
            val resolving = args[2] as Set<String>
            val library = args[3] as SearchLibraryState
            val lq = args[4] as String?
            val ml = args[5] as Map<Long, List<String>>
            val lyricsStatus = args[6] as LyricsSearchStatus
            val disclosure = args[7] as SearchDisclosureState
            SearchUiState(
                query = q,
                phase = ph,
                localResults = library.localResults,
                favoriteSongIds = library.favoriteSongIds,
                resolvingIds = resolving,
                disclaimerAccepted = disclosure.accepted,
                hasEnabledOnlineSearch = disclosure.hasEnabledOnlineSearch,
                soulseekFilterEnabled = disclosure.soulseekFilterEnabled,
                soulseekFirst = disclosure.soulseekFirst,
                soundCloudFilterEnabled = disclosure.soundCloudFilterEnabled,
                youtubeMusicFilterEnabled = disclosure.youtubeMusicFilterEnabled,
                hiddenMusic = disclosure.hiddenMusic,
                lyricsQuery = lq,
                matchedLyrics = ml,
                lyricsSearchStatus = lyricsStatus,
            )
        }

    val uiState: StateFlow<SearchUiState> =
        combine(
            searchState,
            idleContent,
            message,
            combine(activityStatus, advancedSearchSettings) { status, advanced ->
                status.takeIf { advanced.showExtraInformation }
            },
            isRefreshing,
        ) { state, idle, msg, status, refreshing ->
            state.copy(
                message = msg,
                activityStatus = status,
                isRefreshing = refreshing,
                idle = idle,
            )
        }.stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS),
            initialValue = SearchUiState(),
        )

    init {
        viewModelScope.launch {
            playerController.state.collect { playback ->
                val song = playback.currentSong
                if (song?.source != SongSource.STREAM) return@collect
                activityStatus.value = when {
                    playback.playbackError != null ->
                        "Playback failed for \"${song.title}\": ${playback.playbackError}"
                    playback.isBufferingIndicatorVisible ->
                        "Buffering \"${song.title}\" from ${song.streamSourceBackend ?: "stream source"}..."
                    playback.isBuffering -> return@collect
                    playback.isPlaying ->
                        "Playing \"${song.title}\""
                    else ->
                        "Player loaded \"${song.title}\" but audio is not playing."
                }
            }
        }
        viewModelScope.launch {
            val soulseek = soulseekController ?: return@launch
            soulseek.status.collect { status ->
                // The snackbar above the app consumes it.
                if (status != null) activityStatus.value = status
            }
        }
    }

    private data class SearchDisclosureState(
        val accepted: Boolean,
        val hasEnabledOnlineSearch: Boolean,
        val soulseekFilterEnabled: Boolean,
        val soulseekFirst: Boolean,
        val soundCloudFilterEnabled: Boolean,
        val youtubeMusicFilterEnabled: Boolean,
        val hiddenMusic: String?,
    )

    fun onQueryChange(value: String) {
        query.value = value
        if (value.isNotBlank() && uiState.value.soulseekFilterEnabled) soulseekController?.warmUp()
    }

    fun clearQuery() {
        query.value = ""
    }

    private val pickedSuggestion = MutableStateFlow<String?>(null)

    /**
     * Up to two completions for what is being typed: matching past searches first, then what YouTube suggests.
     * They wait a moment after typing stops, and step aside once one was picked or the query was searched.
     */
    val suggestions: StateFlow<List<String>> = combine(
        query.debounce(SUGGESTION_DELAY_MS).map(String::trim).distinctUntilChanged(),
        pickedSuggestion,
    ) { typed, picked -> typed.takeUnless { it.length < MIN_SUGGESTION_QUERY || it.equals(picked, ignoreCase = true) } }
        .distinctUntilChanged()
        .mapLatest { typed ->
            if (typed == null || searchPlaylistLinkOf(typed) != null) return@mapLatest emptyList()
            val needle = typed.lowercase()
            val history = searchHistoryRepository.observeRecentSearches().first()
                .filter { past -> past.lowercase().let { it != needle && it.startsWith(needle) } }
            val online = streamingRepository.searchSuggestions(typed)
            (history + online)
                .map(String::trim)
                .filter { it.isNotEmpty() && !it.equals(typed, ignoreCase = true) }
                .distinctBy(String::lowercase)
                .take(SUGGESTIONS_SHOWN)
        }
        .catch { emit(emptyList()) }
        .flowOn(defaultDispatcher)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), emptyList())

    fun applySuggestion(suggestion: String) {
        pickedSuggestion.value = suggestion.trim()
        onQueryChange(suggestion)
        searchHistoryRepository.record(suggestion)
    }

    private var recordJob: Job? = null
    private var recordedQuery: String? = null

    /** The search key was pressed. Only this puts a query in the linked YouTube account's search history. */
    fun submitTypedQuery() {
        submitQuery()
        val typed = query.value.trim()
        if (typed.length < MIN_QUERY_LENGTH || typed == recordedQuery || searchPlaylistLinkOf(typed) != null) return
        val text = parseSearchQuery(typed).remoteText()
        if (text.isBlank()) return
        recordJob?.cancel()
        recordJob = viewModelScope.launch {
            if (!remoteSearchProviders.first().youtubeMusicEnabled) return@launch
            recordedQuery = typed
            youtubeMusicRepository.recordSearch(text)
        }
    }

    fun submitQuery() {
        pickedSuggestion.value = query.value.trim()
        searchHistoryRepository.record(query.value)
    }

    fun removeRecentSearch(value: String) {
        searchHistoryRepository.remove(value)
    }

    fun clearRecentSearches() {
        searchHistoryRepository.clear()
    }

    fun refresh() {
        val current = query.value.trim()
        if (current.length < MIN_QUERY_LENGTH || isRefreshing.value) return
        streamingRepository.invalidateSearch(parseSearchQuery(current).text.ifBlank { current })
        isRefreshing.value = true
        refreshRequests.update { it + 1 }
    }

    fun acceptDisclaimer() {
        viewModelScope.launch { settingsRepository.setLegalDisclaimerAccepted(true) }
    }

    fun consumeMessage() {
        message.value = null
    }

    fun play(track: RemoteTrack) {
        submitQuery()
        if (track.backend == StreamSource.SOULSEEK) {
            streamSoulseek(track)
            return
        }
        
        val currentResults = (uiState.value.phase as? SearchPhase.Results)?.tracks.orEmpty()
        val queueTracks = if (currentResults.any { it.sourceId == track.sourceId }) {
            currentResults.filter { it.backend != StreamSource.SOULSEEK }
        } else {
            listOf(track)
        }
        
        resolveAndEnqueue(track, autoPlay = true, queue = queueTracks)
    }

    private fun streamSoulseek(track: RemoteTrack) {
        val item = track.soulseekItem
        if (item == null) {
            message.value = "Cannot stream \"${track.title}\": missing Soulseek result details"
            return
        }
        if (track.sourceId in resolvingIds.value) return
        resolvingIds.update { it + track.sourceId }
        activityStatus.value = "Streaming \"${track.title}\" from Soulseek..."
        viewModelScope.launch {
            try {
                val pool = (uiState.value.phase as? SearchPhase.Results)?.tracks.orEmpty().mapNotNull { it.soulseekItem }
                soulseekController?.streamItem(
                    item = item,
                    title = track.title,
                    artist = track.artist,
                    pool = pool,
                    album = track.album,
                    artworkUri = track.thumbnailUrl,
                )
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                message.value = "Couldn't stream \"${track.title}\". ${error.onlineFailureMessage(SOULSEEK_STREAM_FAILURE_MESSAGE)}"
            } finally {
                resolvingIds.update { it - track.sourceId }
            }
        }
    }

    fun enqueue(track: RemoteTrack) {
        submitQuery()
        if (track.backend == StreamSource.SOULSEEK) {
            message.value = "Soulseek results are download-only."
            return
        }
        resolveAndEnqueue(track, autoPlay = false)
    }

    fun playLocal(song: Song) {
        submitQuery()
        viewModelScope.launch {
            runCatching {
                val queue = displayedLocalResults.value
                    .takeIf { results -> results.any { it.id == song.id } }
                    .orEmpty()
                    .ifEmpty { listOf(song) }
                val startIndex = queue.indexOfFirst { it.id == song.id }.coerceAtLeast(0)
                playerController.setQueue(queue.map { it.toSpec() }, startIndex = startIndex)
                playerController.play()
            }.onFailure { error ->
                message.value = "Couldn't play \"${song.title}\". ${error.toUserMessage("Try again.")}"
            }
        }
    }

    private fun resolveAndEnqueue(track: RemoteTrack, autoPlay: Boolean, queue: List<RemoteTrack>? = null) {
        if (track.sourceId in resolvingIds.value) return
        if (autoPlay) {
            playJob?.cancel()
            recommendationRepository.clearSongRadio()
        }
        resolvingIds.update { it + track.sourceId }
        activityStatus.value = if (autoPlay) {
            "Resolving \"${track.title}\" with ${track.backend.name}..."
        } else {
            "Resolving \"${track.title}\" before adding it to the queue..."
        }
        val startedAt = System.nanoTime()
        val job = viewModelScope.launch {
            val playbackSettings = async { settingsRepository.observeSettings().first() }
            
            if (autoPlay) {
                val songs = queue ?: listOf(track)
                val start = songs.indexOfFirst { it.sourceId == track.sourceId }.coerceAtLeast(0)
                playerController.setPendingStreamQueue(
                    items = songs.map { it.toPendingStreamSpec() },
                    startIndex = start,
                )
            }

            val seed = track.toRecommendationSeed()
            val radio = if (autoPlay && seed.videoId != null) {
                async { songRadio(playbackSettings.await(), seed) }
            } else {
                null
            }
            val enrichedTrack = async {
                val settings = playbackSettings.await()
                val enriched = if (settings.enricherBehavior.allows(com.tanos.inami.model.EnrichmentContext.STREAMING)) {
                    runCatching { streamingRepository.cleanTrackMetadata(track) }.getOrDefault(track)
                        .applyMinimalQuickFilter(settings.minimalQuickFilterEnabled) ?: track
                } else {
                    track
                }
                if (autoPlay) playerController.preloadArtwork(enriched.thumbnailUrl)
                enriched
            }
            try {
                val resolve: suspend () -> InamiResult<MediaItemSpec> = if (autoPlay) {
                    { streamingRepository.resolveToSpec(track) }
                } else {
                    { streamingRepository.resolveToSpecForLater(track) }
                }
                when (val result = withTimeout(RESOLVE_TIMEOUT_MS) { resolve() }) {
                    is InamiResult.Success -> {
                        val metadata = enrichedTrack.await()
                        val spec = result.data.copy(
                            title = metadata.title,
                            artist = metadata.artist?.visibleTextOrNull() ?: result.data.artist,
                            artworkUri = metadata.thumbnailUrl ?: result.data.artworkUri,
                        )
                        val elapsedMs = (System.nanoTime() - startedAt) / 1_000_000L
                        if (autoPlay) {
                            // The queue is already loaded and the player has usually started this song itself.
                            playerController.replaceCurrentIfStream(track.sourceId, spec)
                            playerController.play()
                            val (radioEnabled, page) = radio?.await()
                                ?: songRadio(playbackSettings.await(), seed.playedAs(spec))
                            if (page != null) {
                                playerController.appendRadioItems(page.candidates)
                            } else if (radioEnabled) {
                                message.value = "Couldn’t build Song Radio. The selected song will keep playing."
                            }
                            activityStatus.value =
                                "Resolved with ${spec.sourceBackend ?: track.backend.name} in ${elapsedMs} ms. " +
                                    "Connecting the player..."
                        } else {
                            playerController.enqueueResolved(spec)
                            activityStatus.value = "Added \"${track.title}\" to the queue after ${elapsedMs} ms."
                            message.value = "Added \"${track.title}\" to queue"
                        }
                    }

                    is InamiResult.Error -> {
                        radio?.cancel()
                        activityStatus.value =
                            "Resolution failed for \"${track.title}\": ${result.throwable.detailedReason()}"
                        if (!isPlayerPlaying(track)) {
                            message.value = "Couldn't play \"${track.title}\". ${result.throwable.streamFailureMessage()}"
                        }
                    }

                    InamiResult.Loading -> Unit
                }
            } catch (error: TimeoutCancellationException) {
                radio?.cancel()
                activityStatus.value =
                    "Resolution timed out after ${RESOLVE_TIMEOUT_MS / 1000}s for \"${track.title}\"."
                message.value = "Couldn't stream \"${track.title}\". The service took too long to respond. Try again."
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                radio?.cancel()
                activityStatus.value = "Streaming failed for \"${track.title}\": ${error.detailedReason()}"
                message.value = "Couldn't stream \"${track.title}\". ${error.streamFailureMessage()}"
            } finally {
                resolvingIds.update { it - track.sourceId }
            }
        }
        if (autoPlay) playJob = job
    }

    private suspend fun songRadio(settings: AppSettings, seed: RecommendationSeed): Pair<Boolean, RadioPage?> =
        (settings.queueEnd == QueueEnd.SIMILAR) to
            if (settings.queueEnd == QueueEnd.SIMILAR) recommendationRepository.startSongRadio(seed) else null

    /** The player looks a queued song up on its own, so it can have the song playing after this screen's lookup failed. */
    private fun isPlayerPlaying(track: RemoteTrack): Boolean {
        val playback = playerController.state.value
        val mediaId = track.sourceId.toLongOrNull() ?: track.sourceId.hashCode().toLong()
        return playback.isPlaying && playback.currentSong?.id == mediaId
    }

    private fun RecommendationSeed.playedAs(spec: MediaItemSpec): RecommendationSeed {
        val playedUrl = spec.sourceUrl ?: return this
        val playedVideoId = youtubeVideoIdOf(playedUrl) ?: return this
        return copy(videoId = playedVideoId, sourceUrl = playedUrl)
    }

    private fun RemoteTrack.toRecommendationSeed() = RecommendationSeed(
        videoId = youtubeInfo?.videoId ?: sourceId.takeIf { it.matches(YOUTUBE_VIDEO_ID) },
        title = title,
        artist = artist.orEmpty(),
        album = album,
        sourceUrl = sourceUrl,
    )

    private fun RemoteTrack.toPendingStreamSpec(): MediaItemSpec =
        MediaItemSpec(
            id = sourceId,
            uri = sourceUrl,
            title = title,
            artist = artist ?: "Unknown Artist",
            artworkUri = thumbnailUrl,
            source = SongSource.STREAM,
            sourceUrl = sourceUrl,
            sourceBackend = backend.name,
            durationMs = durationMs,
            metadataPolished = namedByCatalog,
        )

    private fun Song.toSpec() = MediaItemSpec(
        id = id.toString(),
        uri = sourceUri,
        title = title,
        artist = artist,
        artworkUri = artworkUri,
        source = source,
        sourceUrl = streamSourceUrl,
        sourceBackend = streamSourceBackend?.name,
    )

    private class TrackSearchUpdate(val result: InamiResult<List<RemoteTrack>>, val complete: Boolean)

    private fun Flow<InamiResult<List<RemoteTrack>>>.withCompletion(): Flow<TrackSearchUpdate> = flow {
        var last: InamiResult<List<RemoteTrack>> = InamiResult.Loading
        collect { result ->
            last = result
            emit(TrackSearchUpdate(result, complete = false))
        }
        emit(TrackSearchUpdate(last, complete = true))
    }

    private fun playlistLinkPhase(link: SearchPlaylistLink): Flow<SearchPhase> = flow {
        val cacheKey = "${link.source}:${link.playlistId}"
        resolvedPlaylistLinks[cacheKey]?.let { cached ->
            emit(SearchPhase.PlaylistLink(cached))
            return@flow
        }
        emit(SearchPhase.PlaylistLink(link, loading = true))
        val resolved = when (link.source) {
            PlaylistLinkSource.SPOTIFY -> spotifyPlaylistSource.readPlaylistSummary(link.playlistId).getOrNull()?.let { summary ->
                link.copy(
                    title = summary.title,
                    trackCount = summary.totalTracks,
                    thumbnailUrl = summary.coverUrl,
                    owner = summary.owner,
                    description = summary.description,
                )
            }
            PlaylistLinkSource.YOUTUBE_MUSIC -> youtubeMusicRepository.playlistMetadata(link.playlistId).getOrNull()?.let { metadata ->
                link.copy(
                    title = metadata.title.takeIf(String::isNotBlank) ?: link.title,
                    trackCount = metadata.trackCount,
                    thumbnailUrl = metadata.thumbnailUrl,
                )
            }
        }
        if (resolved != null) resolvedPlaylistLinks[cacheKey] = resolved
        emit(SearchPhase.PlaylistLink(resolved ?: link, detailsFailed = resolved == null))
    }

    private fun toPhase(
        trackUpdate: TrackSearchUpdate,
        artistResult: InamiResult<List<RemoteArtist>>,
        playlistResult: InamiResult<List<YouTubeMusicPlaylist>>,
    ): SearchPhase {
        val trackResult = trackUpdate.result
        val tracks = (trackResult as? InamiResult.Success<List<RemoteTrack>>)?.data.orEmpty()
        val artists = (artistResult as? InamiResult.Success<List<RemoteArtist>>)?.data.orEmpty()
        val playlists = (playlistResult as? InamiResult.Success<List<YouTubeMusicPlaylist>>)?.data.orEmpty()

        val anyLoading = !trackUpdate.complete ||
            trackResult is InamiResult.Loading ||
            artistResult is InamiResult.Loading ||
            playlistResult is InamiResult.Loading

        if (tracks.isNotEmpty() || artists.isNotEmpty() || playlists.isNotEmpty()) {
            return SearchPhase.Results(
                tracks = tracks,
                artists = artists,
                playlists = playlists,
                isIncremental = anyLoading,
            )
        }

        if (anyLoading) {
            return SearchPhase.Loading
        }

        val error = (trackResult as? InamiResult.Error)?.throwable
            ?: (artistResult as? InamiResult.Error)?.throwable
            ?: (playlistResult as? InamiResult.Error)?.throwable
        return error?.let { SearchPhase.Error(it.onlineFailureMessage(SEARCH_FAILURE_MESSAGE)) } ?: SearchPhase.Empty
    }

    private fun Throwable.detailedReason(): String =
        generateSequence(this as Throwable?) { it.cause }
            .map { it.message?.takeIf(String::isNotBlank) ?: it.javaClass.simpleName }
            .distinct()
            .joinToString(" -> ")

    private companion object {
        const val ONLINE_SEARCH_DEBOUNCE_MS = 350L
        const val LOCAL_SEARCH_DEBOUNCE_MS = 125L
        const val MIN_QUERY_LENGTH = 2
        const val IDLE_LIBRARY_RESULTS = 12
        const val IDLE_ARTIST_LIMIT = 30

        /** "Your most played" is only claimed when plays fill the row, not the library's biggest artists. */
        const val RANKED_ARTISTS_NEEDED = 12
        const val LAST_FM_IDLE_ARTIST_LIMIT = 100
        const val SUGGESTION_DELAY_MS = 300L
        const val LYRICS_SEARCH_QUIET_MS = 300L
        const val MIN_SUGGESTION_QUERY = 2
        const val SUGGESTIONS_SHOWN = 2

        private val NonAlphanumeric = Regex("[^\\p{L}\\p{N}]+")

        fun String.idleArtistKey(): String = lowercase().replace(NonAlphanumeric, "")
        const val ARTIST_RESULT_LIMIT = 3
        const val TRACK_RESULT_LIMIT = 12
        const val PLAYLIST_RESULT_LIMIT = 8
        const val MAX_PRERESOLVE_COUNT = 24
        const val METERED_PRERESOLVE_COUNT = 1
        const val PRERESOLVE_SETTLE_MS = 1_000L
        const val STOP_TIMEOUT_MS = 5_000L
        const val RESOLVE_TIMEOUT_MS = 75_000L
        const val SEARCH_FAILURE_MESSAGE = "Search isn't available right now. Try again."
        const val SOULSEEK_STREAM_FAILURE_MESSAGE = "The peer couldn't send this file. Try another result."
        val YOUTUBE_VIDEO_ID = Regex("^[A-Za-z0-9_-]{11}$")
    }

    private data class PhaseRequest(val query: String, val providers: SearchProviders, val refresh: Int)

    /** A finished search; still-arriving rows, loading and errors are never replayed. */
    private val SearchPhase.isSettled: Boolean
        get() = when (this) {
            is SearchPhase.Results -> !isIncremental
            is SearchPhase.PlaylistLink -> !loading
            SearchPhase.Empty -> true
            else -> false
        }

    private data class SearchProviders(
        val tracksEnabled: Boolean,
        val soundCloudEnabled: Boolean,
        val youtubeMusicEnabled: Boolean,
        val deezerArtistsEnabled: Boolean,
        val strictYouTubeSearchEnabled: Boolean,
        val minimalQuickFilterEnabled: Boolean,
        /** A search under other AI music lists is another search. */
        val aiMusicFilter: Int,
    )

    private data class AdvancedSearchSettings(
        val resolveAmount: Int,
        val showExtraInformation: Boolean,
    )

    private data class SearchLibraryState(
        val localResults: List<Song>,
        val favoriteSongIds: Set<Long>,
    )
}

/** What online sources are asked for. `language:` never goes out, lyric language is filtered afterwards. */
private fun ParsedSearchQuery.remoteText(): String =
    text.ifBlank { filters.filterKeys { it != SearchField.LANGUAGE }.values.joinToString(" ") }

internal fun RemoteTrack.matchesFilters(filters: Map<SearchField, String>): Boolean =
    filters.all { (field, value) ->
        when (field) {
            SearchField.ARTIST -> artist.orEmpty().contains(value, ignoreCase = true)
            SearchField.TITLE -> title.contains(value, ignoreCase = true)
            SearchField.LANGUAGE -> true
            else -> "$title ${artist.orEmpty()}".contains(value, ignoreCase = true)
        }
    }
