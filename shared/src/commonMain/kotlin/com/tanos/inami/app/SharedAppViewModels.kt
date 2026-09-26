package com.tanos.inami.app

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tanos.inami.data.AppearanceSettingsStore
import com.tanos.inami.data.FavoritesRepository
import com.tanos.inami.data.LibraryManagementState
import com.tanos.inami.data.LibraryManager
import com.tanos.inami.data.MusicRepository
import com.tanos.inami.data.PlaylistRepository
import com.tanos.inami.data.SettingsRepository
import com.tanos.inami.data.YouTubeMusicConnection
import com.tanos.inami.model.Album
import com.tanos.inami.model.AppSettings
import com.tanos.inami.model.Artist
import com.tanos.inami.model.Genre
import com.tanos.inami.model.Playlist
import com.tanos.inami.model.Song
import com.tanos.inami.model.SortOrder
import com.tanos.inami.model.ThemeMode
import com.tanos.inami.model.ThemePresetId
import com.tanos.inami.platform.PathRef
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class SettingsUiState(
    val settings: AppSettings = AppSettings(),
    val isPersistent: Boolean = false,
    val errorMessage: String? = null,
)

class SharedSettingsViewModel(
    private val repository: SettingsRepository?,
    private val appearanceStore: AppearanceSettingsStore? = null,
) : ViewModel() {
    private val localSettingsOverride = MutableStateFlow<AppSettings?>(null)
    private val operationError = MutableStateFlow<String?>(null)

    private val settingsSource = repository?.observeSettings() ?: appearanceStore?.observeSettings() ?: flowOf(AppSettings())

    val state: StateFlow<SettingsUiState> = combine(settingsSource, localSettingsOverride, operationError) { settings, override, error ->
            SettingsUiState(
                settings = override ?: settings,
                isPersistent = repository != null || appearanceStore != null,
                errorMessage = error,
            )
        }
        .catch { error ->
            emit(
                SettingsUiState(
                    isPersistent = repository != null || appearanceStore != null,
                    errorMessage = error.message ?: "Settings could not be loaded",
                ),
            )
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = SettingsUiState(isPersistent = repository != null || appearanceStore != null),
        )

    fun setThemeMode(value: ThemeMode) = update(
        local = { copy(themeMode = value) },
        persistent = { setThemeMode(value) },
        appearance = { setThemeMode(value) },
    )

    fun setThemePreset(value: ThemePresetId) = update(
        local = { copy(themePresetId = value) },
        persistent = { setThemePreset(value) },
        appearance = { setThemePreset(value) },
    )

    fun setAmoledDark(value: Boolean) = update(
        local = { copy(amoledDark = value) },
        persistent = { setAmoledDark(value) },
        appearance = { setAmoledDark(value) },
    )

    fun setSettings(value: AppSettings) {
        val previous = state.value.settings
        localSettingsOverride.value = value
        val target = appearanceStore ?: return
        viewModelScope.launch {
            operationError.value = null
            runCatching { target.setSettings(value) }
                .onFailure { error ->
                    localSettingsOverride.value = previous
                    operationError.value = error.message ?: "Settings could not be saved"
                }
        }
    }

    fun updateSettings(
        local: AppSettings.() -> AppSettings,
        persistent: suspend SettingsRepository.() -> Unit,
    ) = update(local = local, persistent = persistent)

    private fun update(
        local: AppSettings.() -> AppSettings,
        persistent: suspend SettingsRepository.() -> Unit,
        appearance: (suspend AppearanceSettingsStore.() -> Unit)? = null,
    ) {
        val target = repository
        val appearanceTarget = appearanceStore
        val previous = state.value.settings
        localSettingsOverride.value = state.value.settings.local()
        if (target == null && (appearanceTarget == null || appearance == null)) return
        viewModelScope.launch {
            operationError.value = null
            runCatching {
                if (target != null) target.persistent() else appearance!!.invoke(appearanceTarget!!)
            }
                .onFailure { error ->
                    localSettingsOverride.value = previous
                    operationError.value = error.message ?: "Settings could not be saved"
                }
        }
    }
}

data class SharedLibraryUiState(
    val favoriteSongIds: Set<Long> = emptySet(),
    val favoriteAlbumIds: Set<Long> = emptySet(),
    val favoritePlaylistIds: Set<Long> = emptySet(),
    val hasLibraryRepository: Boolean = false,
    val hasPlaylistRepository: Boolean = false,
    val libraryManagement: LibraryManagementState? = null,
    val errorMessage: String? = null,
)

@OptIn(ExperimentalCoroutinesApi::class, FlowPreview::class)
class SharedLibraryViewModel(
    private val musicRepository: MusicRepository?,
    private val playlistRepository: PlaylistRepository?,
    private val favoritesRepository: FavoritesRepository?,
    private val libraryManager: LibraryManager?,
    val youtubeMusicConnection: StateFlow<YouTubeMusicConnection>? = null,
) : ViewModel() {
    private val repositoryError = MutableStateFlow<String?>(null)
    private val searchQueryState = MutableStateFlow("")
    val searchFilter = MutableStateFlow(com.tanos.inami.feature.streaming.search.SearchFilter.All)
    val searchQuery: StateFlow<String> = searchQueryState.asStateFlow()

    private val sortOrder = MutableStateFlow(SortOrder.TITLE_ASC)
    
    val songs = (musicRepository?.let { repository ->
        sortOrder.flatMapLatest(repository::observeSongs)
    } ?: flowOf(emptyList())).flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val albums = (musicRepository?.let { repository ->
        sortOrder.flatMapLatest(repository::observeAlbums)
    } ?: flowOf(emptyList())).flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val artists = (musicRepository?.let { repository ->
        sortOrder.flatMapLatest(repository::observeArtists)
    } ?: flowOf(emptyList())).flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val genres = musicRepository?.observeGenres() ?: flowOf(emptyList())
    val playlists = (playlistRepository?.observePlaylists() ?: flowOf(emptyList()))
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    val crossSyncLinks = playlistRepository?.observeCrossSyncLinks() ?: flowOf(emptyList())
    val favoriteSongs = favoritesRepository?.observeFavorites() ?: flowOf(emptySet())
    val favoriteAlbums = favoritesRepository?.observeFavoriteAlbums() ?: flowOf(emptySet())
    val favoritePlaylists = favoritesRepository?.observeFavoritePlaylists() ?: flowOf(emptySet())
    val libraryManagement: Flow<LibraryManagementState?> = libraryManager?.state ?: flowOf(null)

    val state: StateFlow<SharedLibraryUiState> = combine(
        repositoryError,
        libraryManagement,
        favoriteSongs,
        favoriteAlbums,
        favoritePlaylists,
    ) { error, management, favSongs, favAlbums, favPlaylists ->
        SharedLibraryUiState(
            favoriteSongIds = favSongs,
            favoriteAlbumIds = favAlbums,
            favoritePlaylistIds = favPlaylists,
            hasLibraryRepository = musicRepository != null,
            hasPlaylistRepository = playlistRepository != null,
            libraryManagement = management,
            errorMessage = error,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = SharedLibraryUiState(
            hasLibraryRepository = musicRepository != null,
            hasPlaylistRepository = playlistRepository != null,
        ),
    )

    init {
        if (libraryManager != null) {
            viewModelScope.launch { libraryManager.scan() }
        }
    }

    val visibleSongs: StateFlow<List<Song>> = searchQueryState
        .debounce { if (it.isBlank()) 0L else 120L }
        .flatMapLatest { query ->
            val normalized = query.trim()
            when {
                normalized.isBlank() -> musicRepository?.observeRecentlyAddedSongs(50) ?: flowOf(emptyList())
                normalized.length < 2 -> flowOf(emptyList())
                else -> musicRepository?.search(normalized) ?: flowOf(emptyList())
            }
        }.flowOn(Dispatchers.Default).stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = emptyList(),
    )

    fun setSearchQuery(value: String) {
        searchQueryState.value = value
    }

    val searchArtists: StateFlow<List<Artist>> = combine(
        artists, searchQueryState.debounce { if (it.isBlank()) 0L else 120L },
    ) { artists, query ->
        artists.filter { it.name.contains(query.trim(), ignoreCase = true) }.take(50)
    }.flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    fun setSortOrder(order: SortOrder) {
        sortOrder.value = order
    }

    fun setFavorite(songId: Long, favorite: Boolean) {
        val target = favoritesRepository ?: return
        viewModelScope.launch {
            runCatching { target.setFavorite(songId, favorite) }
                .onFailure { repositoryError.value = actionFailureText(it, "Favorite could not be updated") }
        }
    }

    fun setAlbumFavorite(albumId: Long, favorite: Boolean) {
        val target = favoritesRepository ?: return
        viewModelScope.launch {
            runCatching { target.setAlbumFavorite(albumId, favorite) }
                .onFailure { repositoryError.value = actionFailureText(it, "Album favorite could not be updated") }
        }
    }

    fun setPlaylistFavorite(playlistId: Long, favorite: Boolean) {
        val target = favoritesRepository ?: return
        viewModelScope.launch {
            runCatching { target.setPlaylistFavorite(playlistId, favorite) }
                .onFailure { repositoryError.value = actionFailureText(it, "Playlist favorite could not be updated") }
        }
    }

    fun createPlaylist(name: String) {
        val target = playlistRepository ?: return
        val normalized = name.trim()
        if (normalized.isEmpty()) return
        viewModelScope.launch {
            runCatching { target.createPlaylist(normalized) }
                .onFailure { repositoryError.value = actionFailureText(it, "Playlist could not be created") }
        }
    }

    fun addToPlaylist(playlistId: Long, songIds: List<Long>) {
        val target = playlistRepository ?: return
        if (songIds.isEmpty()) return
        viewModelScope.launch {
            runCatching { target.addToPlaylist(playlistId, songIds.distinct()) }
                .onFailure { repositoryError.value = actionFailureText(it, "Songs could not be added to the playlist") }
        }
    }

    fun renamePlaylist(playlistId: Long, name: String) {
        val target = playlistRepository ?: return
        val normalized = name.trim()
        if (normalized.isEmpty()) return
        viewModelScope.launch {
            runCatching { target.renamePlaylist(playlistId, normalized) }
                .onFailure { repositoryError.value = actionFailureText(it, "Playlist could not be renamed") }
        }
    }

    fun deletePlaylist(playlistId: Long) {
        val target = playlistRepository ?: return
        viewModelScope.launch {
            runCatching { target.deletePlaylist(playlistId) }
                .onFailure { repositoryError.value = actionFailureText(it, "Playlist could not be deleted") }
        }
    }

    fun recycleSongs(songIds: List<Long>, onResult: (Boolean) -> Unit = {}) {
        val target = musicRepository ?: return
        if (songIds.isEmpty()) return
        viewModelScope.launch {
            val result = runCatching { target.recycleSongs(songIds.distinct()) }
            val success = result.getOrDefault(false)
            if (!success) {
                repositoryError.value = actionFailureText(result.exceptionOrNull(), "Songs could not be moved to the recycling bin")
            }
            onResult(success)
        }
    }

    fun forceDeleteSongs(songIds: List<Long>, onResult: (Boolean) -> Unit = {}) {
        val target = musicRepository ?: return
        if (songIds.isEmpty()) return
        viewModelScope.launch {
            val result = runCatching { target.deleteSongsFromDevice(songIds.distinct()) }
            val success = result.getOrDefault(false)
            if (!success) repositoryError.value = actionFailureText(result.exceptionOrNull(), "Songs could not be deleted")
            onResult(success)
        }
    }

    fun addLibraryRoot() {
        val target = libraryManager ?: return
        viewModelScope.launch {
            runCatching {
                if (target.chooseAndAddRoot()) target.scan()
            }.onFailure { repositoryError.value = actionFailureText(it, "Music folder could not be added") }
        }
    }

    fun removeLibraryRoot(root: PathRef) {
        val target = libraryManager ?: return
        viewModelScope.launch {
            runCatching {
                target.removeRoot(root)
                target.scan()
            }.onFailure { repositoryError.value = actionFailureText(it, "Music folder could not be removed") }
        }
    }

    fun rescanLibrary() {
        val target = libraryManager ?: return
        viewModelScope.launch {
            runCatching { target.scan() }
                .onFailure { repositoryError.value = actionFailureText(it, "Library scan failed") }
        }
    }

    private fun <T> recover(source: Flow<T>?, fallback: T): Flow<T> = source
        ?.catch { error ->
            repositoryError.value = error.message ?: "Library data could not be loaded"
            emit(fallback)
        }
        ?: flowOf(fallback)
}

/** What the user sees when a library action fails; another device's refusal says why, never an error code. */
fun actionFailureText(failure: Throwable?, fallback: String): String = when (failure) {
    is com.tanos.inami.remote.backend.RemoteBackendException ->
        com.tanos.inami.remote.ui.RemoteErrorMessages.forCode(failure.code, "")
    null -> fallback
    else -> failure.message ?: fallback
}
