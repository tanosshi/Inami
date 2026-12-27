package com.tanos.inami.feature.library.browse

import com.tanos.inami.common.userMessage

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tanos.inami.common.Dispatcher
import com.tanos.inami.common.InamiDispatcher
import androidx.paging.PagingData
import androidx.paging.cachedIn
import com.tanos.inami.data.FavoritesRepository
import com.tanos.inami.data.HabitCollectionScores
import com.tanos.inami.data.ListeningHabitsRepository
import com.tanos.inami.data.ListeningMoment
import com.tanos.inami.data.MusicRepository
import com.tanos.inami.data.SettingsRepository
import com.tanos.inami.data.SongLibraryFilter
import com.tanos.inami.data.SongPagingRequest
import com.tanos.inami.feature.library.model.FolderNode
import com.tanos.inami.feature.library.model.UiState
import com.tanos.inami.feature.library.model.mapContent
import com.tanos.inami.feature.library.model.songsInFolder
import com.tanos.inami.feature.library.model.toFolderNodes
import com.tanos.inami.feature.library.model.toUiState
import com.tanos.inami.model.Album
import com.tanos.inami.model.Artist
import com.tanos.inami.model.Genre
import com.tanos.inami.model.LibraryDisplaySettings
import com.tanos.inami.model.Song
import com.tanos.inami.model.SongListItem
import com.tanos.inami.model.SortOrder
import com.tanos.inami.model.applyMinimalQuickFilter
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.launch
import com.tanos.inami.data.HabitDataReadiness
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class LibraryViewModel @Inject constructor(
    private val musicRepository: MusicRepository,
    private val settingsRepository: SettingsRepository,
    private val favoritesRepository: FavoritesRepository,
    private val habitsRepository: ListeningHabitsRepository,
    @Dispatcher(InamiDispatcher.Default) private val defaultDispatcher: CoroutineDispatcher,
) : ViewModel() {

    private val _sortOrder = MutableStateFlow(SortOrder.TITLE_ASC)
    val sortOrder: StateFlow<SortOrder> = _sortOrder.asStateFlow()

    private val _sortFilterState = MutableStateFlow(LibrarySortFilterState())

    /** Tracks, albums and artists. */
    val sortFilterState: StateFlow<LibrarySortFilterState> = _sortFilterState.asStateFlow()

    private val playlistFilters = MutableStateFlow(LibrarySortFilterState())

    /** The playlists tab has its own sort, kept between launches. */
    val playlistSortFilterState: StateFlow<LibrarySortFilterState> = combine(
        playlistFilters,
        settingsRepository.observeSettings().map { it.libraryDisplay }.distinctUntilChanged(),
    ) { filters, display -> display.playlistSortFilter(filters) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, LibrarySortFilterState())

    fun setPlaylistsLayout(layout: com.tanos.inami.model.CollectionLayout) {
        viewModelScope.launch { settingsRepository.updateLibraryDisplay { it.copy(playlistsLayout = layout) } }
    }

    val libraryDisplay: StateFlow<LibraryDisplaySettings?> = settingsRepository.observeSettings()
        .map { it.libraryDisplay }
        .distinctUntilChanged()
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    private val shuffleSeed = System.nanoTime()

    private val favoriteSongIds: StateFlow<Set<Long>> =
        favoritesRepository.observeFavorites()
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptySet())

    val minimalQuickFilterEnabled: StateFlow<Boolean> =
        settingsRepository.observeSettings()
            .map { it.minimalQuickFilterEnabled }
            .distinctUntilChanged()
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), false)

    val skipAwareRanking: StateFlow<Boolean> =
        settingsRepository.observeSettings()
            .map { it.listeningHabits.skipAwareRanking }
            .distinctUntilChanged()
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), false)

    private val effectiveSortFilter: Flow<LibrarySortFilterState> =
        combine(_sortFilterState, skipAwareRanking) { state, skipAware ->
            if (!skipAware && state.field == LibrarySortField.SKIP_RATE) state.copy(field = LibrarySortField.TITLE) else state
        }.distinctUntilChanged()

    private val listeningMoment: Flow<ListeningMoment?> =
        combine(_sortFilterState, playlistSortFilterState) { songs, playlists ->
            songs.field == LibrarySortField.USUALLY_PLAYED_NOW || playlists.field == LibrarySortField.USUALLY_PLAYED_NOW
        }
            .distinctUntilChanged()
            .flatMapLatest { timed -> if (timed) listeningMomentTicks() else flowOf(null) }
            .distinctUntilChanged()

    private val habitScores: StateFlow<HabitCollectionScores> =
        combine(listeningMoment, skipAwareRanking) { moment, skipAware -> moment to skipAware }
            .flatMapLatest { (moment, skipAware) ->
                if (moment == null) {
                    flowOf(HabitCollectionScores())
                } else {
                    habitsRepository.observeChanges()
                        .debounce(HABIT_REFRESH_DEBOUNCE_MS)
                        .mapLatest { habitsRepository.collectionScores(moment, skipAware) }
                }
            }
            .catch { emit(HabitCollectionScores()) }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), HabitCollectionScores())

    /** Null until known, so the sort sheet never greys out "Usually played now" on a guess. */
    val habitReadiness: StateFlow<HabitDataReadiness?> =
        habitsRepository.observeReadiness()
            .catch { }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    val playlistHabitScores: StateFlow<Map<Long, Double>> =
        habitScores.map { it.playlists }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyMap())

    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

    private val _searchActive = MutableStateFlow(false)
    val searchActive: StateFlow<Boolean> = _searchActive.asStateFlow()

    private val trackListFrozen = MutableStateFlow(false)

    fun setTrackListFrozen(frozen: Boolean) {
        trackListFrozen.value = frozen
    }

    private val trackRequest = MutableStateFlow<SongPagingRequest?>(null)

    suspend fun visibleTrackIds(): List<Long> =
        trackRequest.value?.let { musicRepository.songIds(it) }.orEmpty()

    /** What a tap or Shuffle plays while a filter is on: the songs shown, in their order. Null when nothing is filtered. */
    suspend fun filteredQueue(): List<Song>? {
        if (!_sortFilterState.value.hasFilter) return null
        return trackRequest.value?.let { musicRepository.queueSongs(it) }
    }

    /** Null until read. Only asked for while the filter sheet is open. */
    val songYears: StateFlow<Map<Int, Int>?> = musicRepository.observeSongYears()
        .catch { emit(emptyMap()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    val pagedTracks: kotlinx.coroutines.flow.Flow<PagingData<SongListItem>> =
        combine(
            effectiveSortFilter,
            minimalQuickFilterEnabled,
            favoriteSongIds,
            skipAwareRanking,
            listeningMoment,
        ) { sortFilter, minimalEnabled, favoriteIds, skipAware, moment ->
            SongPagingRequest(
                sortOrder = sortFilter.toSortOrder(),
                nowEpochSeconds = moment?.epochSec ?: (System.currentTimeMillis() / 1_000L),
                utcOffsetSeconds = moment?.utcOffsetSec ?: 0,
                skipAware = skipAware,
                filters = sortFilter.filters.mapNotNullTo(mutableSetOf(), LibraryFilterOption::toSongLibraryFilter),
                matchAllFilters = sortFilter.filterMode == LibraryFilterMode.AND,
                favoriteSongIds = favoriteIds.takeIf {
                    LibraryFilterOption.LIKED in sortFilter.filters
                }.orEmpty(),
                excludeUnknownArtist = minimalEnabled,
                shuffleSeed = shuffleSeed,
                releaseYears = sortFilter.releaseYears,
            )
        }
            .distinctUntilChanged()
            .onEach { request -> if (!trackListFrozen.value) trackRequest.value = request }
            .flatMapLatest(musicRepository::pagedSongs)
            .heldWhile(trackListFrozen)
            .cachedIn(viewModelScope)

    private val _favouriteSort = MutableStateFlow(FavouriteSort.DATE_ADDED)
    val favouriteSort: StateFlow<FavouriteSort> = _favouriteSort.asStateFlow()

    fun setFavouriteSort(sort: FavouriteSort) {
        _favouriteSort.value = sort
    }

    val favoriteTracks: kotlinx.coroutines.flow.Flow<PagingData<SongListItem>> =
        combine(favoriteSongIds, minimalQuickFilterEnabled, _favouriteSort) { favoriteIds, minimalEnabled, sort ->
            SongPagingRequest(
                sortOrder = sort.toSortOrder(),
                filters = setOf(SongLibraryFilter.LIKED),
                favoriteSongIds = favoriteIds,
                excludeUnknownArtist = minimalEnabled,
            )
        }
            .distinctUntilChanged()
            .flatMapLatest(musicRepository::pagedSongs)
            .cachedIn(viewModelScope)

    val previewTracks: StateFlow<UiState<List<Song>>> =
        musicRepository.observeRecentlyAddedSongs(PRESET_PREVIEW_LIMIT)
            .map { it.toUiState() }
            .asUiStateFlow()

    val albums: StateFlow<UiState<List<Album>>> =
        combine(
            combine(_sortOrder, minimalQuickFilterEnabled) { order, enabled -> order to enabled }
                .flatMapLatest { (order, enabled) ->
                    musicRepository.observeAlbums(order).map { albums ->
                        albums.mapNotNull { it.applyMinimalQuickFilter(enabled) }
                    }
                },
            _sortFilterState,
            habitScores,
        ) { albums, sortFilter, scores -> 
            val shown = if (sortFilter.releaseYears.isEmpty) albums else albums.filter { sortFilter.releaseYears.matches(it.year) }
            sortAlbums(shown, sortFilter, scores.albums, shuffleSeed)
        }
            .flowOn(defaultDispatcher)
            .map { it.toUiState() }
            .asUiStateFlow()

    val albumYears: StateFlow<Map<Int, Int>?> = musicRepository.observeAlbums(SortOrder.TITLE_ASC)
        .map { albums -> albums.groupingBy { it.year ?: 0 }.eachCount() }
        .flowOn(defaultDispatcher)
        .catch { emit(emptyMap()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    val artists: StateFlow<UiState<List<Artist>>> =
        combine(
            combine(_sortOrder, minimalQuickFilterEnabled) { order, enabled -> order to enabled }
                .flatMapLatest { (order, enabled) ->
                    musicRepository.observeArtists(order).map { artists ->
                        artists.mapNotNull { it.applyMinimalQuickFilter(enabled) }
                    }
                },
            _sortFilterState,
            habitScores,
        ) { artists, sortFilter, scores -> sortArtists(artists, sortFilter, scores.artists, shuffleSeed) }
            .flowOn(defaultDispatcher)
            .map { it.toUiState() }
            .asUiStateFlow()

    val artistsWithArtwork: StateFlow<UiState<List<Artist>>> =
        combine(artists, albums) { artistState, albumState ->
            val albumList = (albumState as? UiState.Content)?.data.orEmpty()
            artistState.mapContent { applyArtistAlbumArtworkFallbacks(it, albumList) }
        }
            .flowOn(defaultDispatcher)
            .asUiStateFlow()

    val folders: StateFlow<UiState<List<FolderNode>>> =
        musicRepository.observeSongs(SortOrder.TITLE_ASC)
            .map { it.toFolderNodes().toUiState() }
            .flowOn(defaultDispatcher)
            .asUiStateFlow()

    val searchResults: StateFlow<UiState<List<Song>>> =
        _searchQuery
            .debounce(250)
            .distinctUntilChanged()
            .flatMapLatest { q ->
                if (q.isBlank()) flowOf(emptyList()) else musicRepository.search(q)
            }
            .map { it.toUiState() }
            .asUiStateFlow()

    fun setSortOrder(order: SortOrder) {
        if (_sortOrder.value == order) return
        _sortOrder.value = order
    }

    fun applySortFilter(state: LibrarySortFilterState) {
        _sortFilterState.value = state
        setSortOrder(state.toSortOrder())
        refreshHabitsFor(state)
    }

    fun applyPlaylistSortFilter(state: LibrarySortFilterState) {
        playlistFilters.value = state
        viewModelScope.launch {
            settingsRepository.updateLibraryDisplay {
                it.copy(
                    pinAutoPlaylists = state.pinAutoPlaylists,
                    playlistsSort = state.field.name,
                    playlistsSortDescending = state.direction == LibrarySortDirection.DESCENDING,
                )
            }
        }
        refreshHabitsFor(state)
    }

    private fun refreshHabitsFor(state: LibrarySortFilterState) {
        if (state.field == LibrarySortField.USUALLY_PLAYED_NOW) {
            viewModelScope.launch { runCatching { habitsRepository.refreshLastFmLinks() } }
        }
    }

    private fun listeningMomentTicks(): Flow<ListeningMoment> = flow {
        while (true) {
            val moment = ListeningMoment.now()
            emit(moment)
            val nextMs = (moment.epochSec + ListeningMoment.GRANULARITY_SEC) * 1_000L
            delay((nextMs - System.currentTimeMillis()).coerceAtLeast(1_000L))
        }
    }

    suspend fun favouriteSongs(): List<Song> = musicRepository.queueSongs(
        SongPagingRequest(
            sortOrder = _favouriteSort.value.toSortOrder(),
            filters = setOf(SongLibraryFilter.LIKED),
            favoriteSongIds = favoriteSongIds.value,
        ),
    )

    suspend fun getSong(songId: Long): Song? = musicRepository.getSong(songId)

    suspend fun titlePosition(letter: Char): Int = musicRepository.titlePosition(letter)

    fun observeAlbumTracks(albumId: Long): kotlinx.coroutines.flow.Flow<UiState<List<Song>>> =
        musicRepository.observeAlbumTracks(albumId)
            .map { it.toUiState() }
            .catch { emit(UiState.Error(it.userMessage ?: "Failed to load album tracks")) }

    fun observeArtistTracks(artistId: Long): kotlinx.coroutines.flow.Flow<UiState<List<Song>>> =
        musicRepository.observeArtistTracks(artistId)
            .map { it.toUiState() }
            .catch { emit(UiState.Error(it.userMessage ?: "Failed to load artist tracks")) }

    fun onSearchQueryChange(query: String) = _searchQuery.update { query }

    fun onSearchActiveChange(active: Boolean) {
        _searchActive.update { active }
        if (!active) _searchQuery.update { "" }
    }

    fun songsInFolder(songs: List<Song>, path: String): List<Song> = songs.songsInFolder(path)

    private fun <T> kotlinx.coroutines.flow.Flow<UiState<T>>.asUiStateFlow(): StateFlow<UiState<T>> =
        catch { emit(UiState.Error(it.userMessage ?: "Failed to load")) }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), UiState.Loading)

    private companion object {
        const val PRESET_PREVIEW_LIMIT = 16
        const val HABIT_REFRESH_DEBOUNCE_MS = 1_000L
    }
}


/** Null for the filters only listening history offers. */
private fun LibraryFilterOption.toSongLibraryFilter(): SongLibraryFilter? = when (this) {
    LibraryFilterOption.LIKED -> SongLibraryFilter.LIKED
    LibraryFilterOption.DOWNLOADED -> SongLibraryFilter.DOWNLOADED
    LibraryFilterOption.NEVER_PLAYED -> SongLibraryFilter.NEVER_PLAYED
    LibraryFilterOption.ADDED_TODAY -> SongLibraryFilter.ADDED_TODAY
    LibraryFilterOption.ADDED_THIS_WEEK -> SongLibraryFilter.ADDED_THIS_WEEK
    LibraryFilterOption.DUPLICATES -> SongLibraryFilter.DUPLICATES
    LibraryFilterOption.PLAYED_THIS_WEEK,
    LibraryFilterOption.ON_REPEAT,
    LibraryFilterOption.LATE_NIGHT,
    LibraryFilterOption.TEN_PLUS_PLAYS,
    LibraryFilterOption.OVER_A_MONTH_AGO,
    -> null
}

internal fun <T> Flow<T>.heldWhile(held: StateFlow<Boolean>): Flow<T> = channelFlow {
    val lock = Mutex()
    var pending: Any? = NoPendingValue
    launch {
        held.collect { isHeld ->
            if (isHeld) return@collect
            lock.withLock {
                val value = pending
                pending = NoPendingValue
                if (value !== NoPendingValue) {
                    @Suppress("UNCHECKED_CAST")
                    send(value as T)
                }
            }
        }
    }
    collect { value ->
        lock.withLock { if (held.value) pending = value else send(value) }
    }
}

private object NoPendingValue
