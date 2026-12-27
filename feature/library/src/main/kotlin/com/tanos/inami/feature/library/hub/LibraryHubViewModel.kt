package com.tanos.inami.feature.library.hub

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tanos.inami.common.Dispatcher
import com.tanos.inami.common.InamiDispatcher
import com.tanos.inami.data.DownloadRepository
import com.tanos.inami.data.FavoritesRepository
import com.tanos.inami.data.HomeStatsRepository
import com.tanos.inami.data.MusicRepository
import com.tanos.inami.data.OnlineAccounts
import com.tanos.inami.data.PlaylistRepository
import com.tanos.inami.data.SettingsRepository
import com.tanos.inami.feature.library.model.UiState
import com.tanos.inami.feature.library.model.toUiState
import com.tanos.inami.feature.library.playlist.playlistListEntries
import com.tanos.inami.model.Song
import com.tanos.inami.model.isUnknownArtistName
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update

/** The pages the Library tab opens, in the order they are listed. */
enum class LibraryShelf {
    FAVOURITES,
    PLAYLISTS,
    ALBUMS,
    ARTISTS,
    TRACKS,
    GENRES,
    FOLDERS,
    RECENTLY_ADDED,
    DOWNLOADS,
    INSIGHTS,
}

/** [counts] misses a shelf while its number is being read, when it can't be read, and when it has none to show. */
@Immutable
data class LibraryHubState(
    val counts: Map<LibraryShelf, Int> = emptyMap(),
    val activeDownloads: Int = 0,
    val libraryIsEmpty: Boolean = false,
)

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class LibraryHubViewModel @Inject constructor(
    private val musicRepository: MusicRepository,
    private val playlistRepository: PlaylistRepository,
    private val homeStats: HomeStatsRepository,
    private val accounts: OnlineAccounts,
    favoritesRepository: FavoritesRepository,
    downloadRepository: DownloadRepository,
    settingsRepository: SettingsRepository,
    @param:Dispatcher(InamiDispatcher.Default) private val defaultDispatcher: CoroutineDispatcher,
) : ViewModel() {

    private val settings = settingsRepository.observeSettings()

    /** The pages leave out unknown artists while this is on, so the numbers have to as well. */
    private val hidesUnknown: Flow<Boolean> = settings.map { it.minimalQuickFilterEnabled }.distinctUntilChanged()

    private val songCount: Flow<Int> = musicRepository.observeSongCount()

    private val counts: Flow<Map<LibraryShelf, Int>> = combine(
        listOf(
            LibraryShelf.FAVOURITES to combine(
                favoritesRepository.observeFavorites(),
                favoritesRepository.observeFavoriteAlbums(),
                favoritesRepository.observeFavoritePlaylists(),
                favoritesRepository.observeFavoriteArtists(),
            ) { songs, albums, playlists, artists -> songs.size + albums.size + playlists.size + artists.size },
            LibraryShelf.PLAYLISTS to playlistCount(),
            LibraryShelf.ALBUMS to combine(musicRepository.observeAlbums(), hidesUnknown) { albums, hides ->
                if (hides) albums.count { !it.artistName.isUnknownArtistName() } else albums.size
            },
            LibraryShelf.ARTISTS to combine(musicRepository.observeArtists(), hidesUnknown) { artists, hides ->
                if (hides) artists.count { !it.name.isUnknownArtistName() } else artists.size
            },
            LibraryShelf.TRACKS to combine(songCount, hidesUnknown) { songs, hides -> songs.takeUnless { hides } },
            LibraryShelf.GENRES to musicRepository.observeGenres().map { it.size },
        ).map { (shelf, count) -> count.orUnknown().map { shelf to it } },
    ) { known -> known.mapNotNull { (shelf, count) -> count?.let { shelf to it } }.toMap() }

    val state: StateFlow<LibraryHubState> = combine(
        counts,
        downloadRepository.observeActiveDownloadCount().orUnknown(),
        songCount.orUnknown(),
    ) { counts, downloads, songs -> LibraryHubState(counts, downloads ?: 0, libraryIsEmpty = songs == 0) }
        .flowOn(defaultDispatcher)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), LibraryHubState())

    private val recentAttempt = MutableStateFlow(0)

    val recentlyPlayed: StateFlow<UiState<List<Song>>> = recentAttempt
        .flatMapLatest { recentSongs().catch { emit(UiState.Error(it.message.orEmpty())) } }
        .flowOn(defaultDispatcher)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), UiState.Loading)

    fun retryRecentlyPlayed() = recentAttempt.update { it + 1 }

    private fun recentSongs(): Flow<UiState<List<Song>>> = homeStats.state
        .map { it.recentSongIds.take(RECENT_LIMIT) }
        .distinctUntilChanged()
        .flatMapLatest { ids ->
            if (ids.isEmpty()) {
                // The stats start out empty until they are read once, which is not the same as nothing played.
                flow {
                    delay(EMPTY_HISTORY_GRACE_MS)
                    emit(UiState.Empty)
                }
            } else {
                musicRepository.observeSongs(ids).map { it.toUiState() }
            }
        }

    /** As many as the Playlists page lists, with the ones of connected accounts. */
    private fun playlistCount(): Flow<Int> = combine(
        playlistRepository.observePlaylists(),
        playlistRepository.observeCrossSyncLinks(),
        playlistRepository.observeOnlineCopies(),
        accounts.connections,
        settings.map { it.streamingEnabled }.distinctUntilChanged(),
    ) { playlists, links, copies, connections, streaming ->
        val online = if (streaming) {
            connections.playlists.filterNot { it.title.contains("Episodes for later", ignoreCase = true) }
        } else {
            emptyList()
        }
        val entries = playlistListEntries(playlists, links, online, copies)
        entries.local.size + entries.online.size
    }

    /** Null until the first value, so one slow query doesn't hold back the others, and after a failure. */
    private fun Flow<Int?>.orUnknown(): Flow<Int?> = onStart { emit(null) }.catch { emit(null) }.distinctUntilChanged()

    private companion object {
        const val STOP_TIMEOUT_MS = 5_000L
        const val RECENT_LIMIT = 16
        const val EMPTY_HISTORY_GRACE_MS = 800L
    }
}
