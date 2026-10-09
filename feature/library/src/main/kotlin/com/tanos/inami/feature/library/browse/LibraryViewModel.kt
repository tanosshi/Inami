package com.tanos.inami.feature.library.browse

import com.tanos.inami.common.userMessage

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tanos.inami.common.Dispatcher
import com.tanos.inami.common.InamiDispatcher
import com.tanos.inami.common.InamiResult
import androidx.paging.PagingData
import androidx.paging.cachedIn
import com.tanos.inami.data.FavoritesRepository
import com.tanos.inami.data.LibraryRepository
import com.tanos.inami.data.HabitCollectionScores
import com.tanos.inami.data.ListeningHabitsRepository
import com.tanos.inami.data.ListeningMoment
import com.tanos.inami.data.MusicRepository
import com.tanos.inami.data.ScanState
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
import com.tanos.inami.model.ScanSource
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
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class LibraryViewModel @Inject constructor(
    private val musicRepository: MusicRepository,
    private val libraryRepository: LibraryRepository,
    private val settingsRepository: SettingsRepository,
    private val favoritesRepository: FavoritesRepository,
    private val habitsRepository: ListeningHabitsRepository,
    @Dispatcher(InamiDispatcher.Default) private val defaultDispatcher: CoroutineDispatcher,
) : ViewModel() {

    private val _sortOrder = MutableStateFlow(SortOrder.TITLE_ASC)
    val sortOrder: StateFlow<SortOrder> = _sortOrder.asStateFlow()

    private val _sortFilterState = MutableStateFlow(LibrarySortFilterState())
    val sortFilterState: StateFlow<LibrarySortFilterState> = _sortFilterState.asStateFlow()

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
        _sortFilterState
            .map { it.field == LibrarySortField.USUALLY_PLAYED_NOW }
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

    val playlistHabitScores: StateFlow<Map<Long, Double>> =
        habitScores.map { it.playlists }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyMap())

    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

    private val _searchActive = MutableStateFlow(false)
    val searchActive: StateFlow<Boolean> = _searchActive.asStateFlow()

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
                filters = sortFilter.filters.mapTo(mutableSetOf(), LibraryFilterOption::toSongLibraryFilter),
                matchAllFilters = sortFilter.filterMode == LibraryFilterMode.AND,
                favoriteSongIds = favoriteIds.takeIf {
                    LibraryFilterOption.LIKED in sortFilter.filters
                }.orEmpty(),
                excludeUnknownArtist = minimalEnabled,
                shuffleSeed = shuffleSeed,
            )
        }
            .distinctUntilChanged()
            .flatMapLatest(musicRepository::pagedSongs)
            .cachedIn(viewModelScope)

    val favoriteTracks: kotlinx.coroutines.flow.Flow<PagingData<SongListItem>> =
        combine(favoriteSongIds, minimalQuickFilterEnabled) { favoriteIds, minimalEnabled ->
            SongPagingRequest(
                filters = setOf(SongLibraryFilter.LIKED),
                favoriteSongIds = favoriteIds,
                excludeUnknownArtist = minimalEnabled,
            )
        }
            .distinctUntilChanged()
            .flatMapLatest(musicRepository::pagedSongs)
            .cachedIn(viewModelScope)

    /** Small, SQL-bounded song sample for preset home/discovery surfaces. */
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
        ) { albums, sortFilter, scores -> sortAlbums(albums, sortFilter, scores.albums, shuffleSeed) }
            .flowOn(defaultDispatcher)
            .map { it.toUiState() }
            .asUiStateFlow()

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

    val genres: StateFlow<UiState<List<Genre>>> =
        musicRepository.observeGenres()
            .map { it.toUiState() }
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

    /** Persisted SAF trees + live scan progress, combined for the picker/scan UI. */
    val scanUiState: StateFlow<ScanUiState> =
        combine(
            libraryRepository.observeScanState(),
            libraryRepository.observeSafTrees(),
            libraryRepository.observeIgnoredSafTrees(),
        ) { scan, trees, ignoredTrees ->
            ScanUiState(
                scan = scan,
                safTrees = trees,
                ignoredSafTrees = ignoredTrees,
            )
        }
            .catch { emit(ScanUiState(scan = ScanState.Error(it.userMessage ?: "Scan state unavailable"))) }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ScanUiState())

    private val _userMessage = MutableStateFlow<String?>(null)
    val userMessage: StateFlow<String?> = _userMessage.asStateFlow()

    fun setSortOrder(order: SortOrder) {
        if (_sortOrder.value == order) return
        _sortOrder.value = order
    }

    fun applySortFilter(state: LibrarySortFilterState) {
        _sortFilterState.value = state
        setSortOrder(state.toSortOrder())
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

    fun rescan(source: ScanSource? = null) {
        viewModelScope.launch {
            when (val result = libraryRepository.rescan(source)) {
                is InamiResult.Error ->
                    _userMessage.update { result.throwable.userMessage ?: "Rescan failed" }
                else -> Unit
            }
        }
    }

    fun schedulePeriodicScan() = libraryRepository.schedulePeriodicScan()

    val autoRescanOnPermissionGrant: StateFlow<Boolean> =
        settingsRepository.observeSettings()
            .map { it.autoRescanOnPermissionGrant }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), true)

    fun setAutoRescanOnPermissionGrant(enabled: Boolean) {
        viewModelScope.launch { settingsRepository.setAutoRescanOnPermissionGrant(enabled) }
    }

    fun addSafTree(treeUri: String) {
        viewModelScope.launch {
            runCatching { libraryRepository.addSafTree(treeUri) }
                .onSuccess { rescan(ScanSource.SAF_TREE) }
                .onFailure { error -> _userMessage.update { error.userMessage ?: "Could not add folder" } }
        }
    }

    fun removeSafTree(treeUri: String) {
        viewModelScope.launch { runCatching { libraryRepository.removeSafTree(treeUri) } }
    }

    fun addIgnoredSafTree(treeUri: String) {
        viewModelScope.launch {
            runCatching { libraryRepository.addIgnoredSafTree(treeUri) }
                .onSuccess {
                    _userMessage.update { "Folder ignored. Rescanning library." }
                    rescan()
                }
                .onFailure { error ->
                    _userMessage.update { error.userMessage ?: "Could not ignore folder" }
                }
        }
    }

    fun removeIgnoredSafTree(treeUri: String) {
        viewModelScope.launch {
            runCatching { libraryRepository.removeIgnoredSafTree(treeUri) }
                .onSuccess {
                    _userMessage.update { "Folder restored. Rescanning library." }
                    rescan()
                }
                .onFailure { error ->
                    _userMessage.update { error.userMessage ?: "Could not restore folder" }
                }
        }
    }

    fun consumeUserMessage() = _userMessage.update { null }

    fun songsInFolder(songs: List<Song>, path: String): List<Song> = songs.songsInFolder(path)

    private fun <T> kotlinx.coroutines.flow.Flow<UiState<T>>.asUiStateFlow(): StateFlow<UiState<T>> =
        catch { emit(UiState.Error(it.userMessage ?: "Failed to load")) }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), UiState.Loading)

    private companion object {
        const val PRESET_PREVIEW_LIMIT = 16
        const val HABIT_REFRESH_DEBOUNCE_MS = 1_000L
    }
}


private fun LibraryFilterOption.toSongLibraryFilter(): SongLibraryFilter = when (this) {
    LibraryFilterOption.LIKED -> SongLibraryFilter.LIKED
    LibraryFilterOption.DOWNLOADED -> SongLibraryFilter.DOWNLOADED
    LibraryFilterOption.NEVER_PLAYED -> SongLibraryFilter.NEVER_PLAYED
    LibraryFilterOption.ADDED_TODAY -> SongLibraryFilter.ADDED_TODAY
    LibraryFilterOption.ADDED_THIS_WEEK -> SongLibraryFilter.ADDED_THIS_WEEK
    LibraryFilterOption.DUPLICATES -> SongLibraryFilter.DUPLICATES
}

/** SAF trees + the live scan progress, surfaced together to the scan/picker UI. */
data class ScanUiState(
    val scan: ScanState = ScanState.Idle,
    val safTrees: List<String> = emptyList(),
    val ignoredSafTrees: List<String> = emptyList(),
)
