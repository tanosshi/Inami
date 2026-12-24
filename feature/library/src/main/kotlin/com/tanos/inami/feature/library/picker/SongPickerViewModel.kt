package com.tanos.inami.feature.library.picker

import com.tanos.inami.model.OnlineService
import com.tanos.inami.data.OnlineAccounts
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.paging.PagingData
import androidx.paging.cachedIn
import com.tanos.inami.common.userMessage
import com.tanos.inami.data.FavoriteArtist
import com.tanos.inami.data.FavoritesRepository
import com.tanos.inami.data.favoriteArtistKey
import com.tanos.inami.data.MusicRepository
import com.tanos.inami.data.PlaylistRepository
import com.tanos.inami.data.SongPagingRequest
import com.tanos.inami.feature.library.playlist.PlaylistEditSignals
import com.tanos.inami.model.Album
import com.tanos.inami.model.Artist
import com.tanos.inami.model.SongListItem
import com.tanos.inami.model.SortOrder
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

sealed interface SongPickerTarget {
    data object Favourites : SongPickerTarget
    data class Playlist(val id: Long) : SongPickerTarget
    data class OnlinePlaylist(val remoteId: String, val title: String) : SongPickerTarget
}

enum class GroupSelection { NONE, PARTIAL, ALL, ADDED }

data class PickerGroups<T>(
    val items: List<T> = emptyList(),
    val libraryCount: Int = 0,
    val loading: Boolean = true,
    val failed: Boolean = false,
)

sealed interface PickerSaveState {
    data object Idle : PickerSaveState
    data object Saving : PickerSaveState

    data class Matching(val done: Int, val total: Int, val service: OnlineService) : PickerSaveState
}

sealed interface SongPickerEvent {
    data class Saved(
        val added: Int,
        val requested: Int,
        val targetName: String,
        val songsOnly: Boolean = true,
    ) : SongPickerEvent
    data class Message(val text: String) : SongPickerEvent
}

@OptIn(FlowPreview::class, ExperimentalCoroutinesApi::class)
@HiltViewModel
class SongPickerViewModel @Inject constructor(
    private val musicRepository: MusicRepository,
    private val favoritesRepository: FavoritesRepository,
    private val playlistRepository: PlaylistRepository,
    private val accounts: OnlineAccounts,
    private val playlistEdits: PlaylistEditSignals,
) : ViewModel() {

    private val target = MutableStateFlow<SongPickerTarget?>(null)

    fun bind(value: SongPickerTarget) {
        if (target.value == null) target.value = value
    }

    val targetName: StateFlow<String?> = target.filterNotNull()
        .flatMapLatest { target ->
            when (target) {
                SongPickerTarget.Favourites -> flowOf("Favourites")
                is SongPickerTarget.Playlist -> playlistRepository.observePlaylist(target.id).map { it?.name }
                is SongPickerTarget.OnlinePlaylist -> flowOf(target.title)
            }
        }
        .catch { emit(null) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    /** Songs the target already holds; shown as added and never sent twice. */
    val existing: StateFlow<Set<Long>> = target.filterNotNull()
        .flatMapLatest { target ->
            when (target) {
                SongPickerTarget.Favourites -> favoritesRepository.observeFavorites()
                is SongPickerTarget.Playlist -> playlistRepository.observePlaylistTracks(target.id)
                    .map { songs -> songs.mapTo(HashSet(songs.size)) { it.id } }
                is SongPickerTarget.OnlinePlaylist -> flowOf(emptySet())
            }
        }
        .catch { emit(emptySet()) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptySet())

    private val _query = MutableStateFlow("")
    val query: StateFlow<String> = _query.asStateFlow()

    fun setQuery(value: String) {
        _query.value = value
    }

    private val searchQuery: StateFlow<String> = _query
        .debounce { if (it.isBlank()) 0L else SEARCH_DEBOUNCE_MS }
        .map { it.trim() }
        .distinctUntilChanged()
        .stateIn(viewModelScope, SharingStarted.Eagerly, "")

    val tracks: Flow<PagingData<SongListItem>> = searchQuery
        .flatMapLatest { text ->
            musicRepository.pagedSongs(
                SongPagingRequest(
                    sortOrder = SortOrder.TITLE_ASC,
                    query = text.takeIf { it.isNotEmpty() },
                ),
            )
        }
        .cachedIn(viewModelScope)

    val albums: StateFlow<PickerGroups<Album>> =
        groups(musicRepository.observeAlbums(SortOrder.TITLE_ASC)) { album, text ->
            album.name.contains(text, ignoreCase = true) || album.artistName.contains(text, ignoreCase = true)
        }

    val artists: StateFlow<PickerGroups<Artist>> =
        groups(musicRepository.observeArtists(SortOrder.TITLE_ASC)) { artist, text ->
            artist.name.contains(text, ignoreCase = true)
        }

    private fun <T> groups(source: Flow<List<T>>, matches: (T, String) -> Boolean): StateFlow<PickerGroups<T>> =
        combine(source, searchQuery) { all, text ->
            PickerGroups(
                items = if (text.isEmpty()) all else all.filter { matches(it, text) },
                libraryCount = all.size,
                loading = false,
            )
        }
            .flowOn(Dispatchers.Default)
            .catch { emit(PickerGroups(loading = false, failed = true)) }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), PickerGroups())

    private val _selected = MutableStateFlow<Set<Long>>(emptySet())
    val selected: StateFlow<Set<Long>> = _selected.asStateFlow()

    /** Favourites hold an album or artist itself, so picking one there never picks its songs. */
    private val pickedEntities = MutableStateFlow<Map<String, PickedEntity>>(emptyMap())

    val pickedEntityCount: StateFlow<Int> = pickedEntities.map { it.size }
        .stateIn(viewModelScope, SharingStarted.Eagerly, 0)

    private val heldEntities: StateFlow<Set<String>> = target.filterNotNull()
        .flatMapLatest { target ->
            if (target != SongPickerTarget.Favourites) return@flatMapLatest flowOf(emptySet())
            combine(
                favoritesRepository.observeFavoriteAlbums(),
                favoritesRepository.observeFavoriteArtists(),
                musicRepository.observeArtists(SortOrder.TITLE_ASC),
            ) { albums, liked, library ->
                val held = albums.mapTo(HashSet(), ::albumKey)
                if (liked.isNotEmpty()) {
                    val names = liked.mapTo(HashSet(), FavoriteArtist::key)
                    library.forEach { if (favoriteArtistKey(it.name) in names) held += artistKey(it.id) }
                }
                held
            }
        }
        .catch { emit(emptySet()) }
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptySet())

    private val groupSongs = MutableStateFlow<Map<String, List<Long>>>(emptyMap())

    private val _loadingGroups = MutableStateFlow<Set<String>>(emptySet())
    val loadingGroups: StateFlow<Set<String>> = _loadingGroups.asStateFlow()

    val groupStates: StateFlow<Map<String, GroupSelection>> =
        combine(groupSongs, _selected, existing, pickedEntities, heldEntities) { groups, selected, existing, entities, held ->
            entities.mapValues { GroupSelection.ALL } + held.associateWith { GroupSelection.ADDED } + groups.mapValues { (_, ids) ->
                val fresh = ids.filterNot { it in existing }
                val picked = fresh.count { it in selected }
                when {
                    fresh.isEmpty() -> GroupSelection.ADDED
                    picked == fresh.size -> GroupSelection.ALL
                    picked > 0 -> GroupSelection.PARTIAL
                    else -> GroupSelection.NONE
                }
            }
        }
            .flowOn(Dispatchers.Default)
            .stateIn(viewModelScope, SharingStarted.Eagerly, emptyMap())

    private val _saveState = MutableStateFlow<PickerSaveState>(PickerSaveState.Idle)
    val saveState: StateFlow<PickerSaveState> = _saveState.asStateFlow()

    private val _events = Channel<SongPickerEvent>(Channel.BUFFERED)
    val events: Flow<SongPickerEvent> = _events.receiveAsFlow()

    fun toggleSong(songId: Long) {
        if (_saveState.value != PickerSaveState.Idle || songId in existing.value) return
        _selected.update { current -> if (songId in current) current - songId else current + songId }
    }

    fun clearSelection() {
        if (_saveState.value != PickerSaveState.Idle) return
        _selected.value = emptySet()
        pickedEntities.value = emptyMap()
    }

    fun toggleAlbum(album: Album) {
        if (target.value == SongPickerTarget.Favourites) return toggleEntity(albumKey(album.id), PickedEntity.OfAlbum(album.id))
        toggleGroup(albumKey(album.id)) { musicRepository.observeAlbumTracks(album.id).first().map { it.id } }
    }

    fun toggleArtist(artist: Artist) {
        if (target.value == SongPickerTarget.Favourites) {
            return toggleEntity(artistKey(artist.id), PickedEntity.OfArtist(FavoriteArtist(artist.name, artist.imageUri)))
        }
        toggleGroup(artistKey(artist.id)) { musicRepository.observeArtistTracks(artist.id).first().map { it.id } }
    }

    private fun toggleEntity(key: String, entity: PickedEntity) {
        if (_saveState.value != PickerSaveState.Idle || key in heldEntities.value) return
        pickedEntities.update { current -> if (key in current) current - key else current + (key to entity) }
    }

    private fun toggleGroup(key: String, load: suspend () -> List<Long>) {
        if (_saveState.value != PickerSaveState.Idle || key in _loadingGroups.value) return
        val cached = groupSongs.value[key]
        if (cached != null) {
            applyGroup(cached)
            return
        }
        _loadingGroups.update { it + key }
        viewModelScope.launch {
            try {
                val ids = load()
                groupSongs.update { it + (key to ids) }
                applyGroup(ids)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Throwable) {
                _events.send(SongPickerEvent.Message("Couldn't load these songs. Try again."))
            } finally {
                _loadingGroups.update { it - key }
            }
        }
    }

    private fun applyGroup(ids: List<Long>) {
        val held = existing.value
        val fresh = ids.filterNot { it in held }
        if (fresh.isEmpty()) {
            _events.trySend(SongPickerEvent.Message("All of these are already in ${targetName.value ?: "the list"}"))
            return
        }
        _selected.update { current ->
            if (fresh.all { it in current }) current - fresh.toSet() else current + fresh
        }
    }

    fun save() {
        if (_saveState.value != PickerSaveState.Idle) return
        val destination = target.value ?: return
        val held = existing.value
        val ids = _selected.value.filterNot { it in held }
        val entities = pickedEntities.value.values.toList()
        if (ids.isEmpty() && entities.isEmpty()) return
        val name = targetName.value ?: "the playlist"
        _saveState.value = if (destination is SongPickerTarget.OnlinePlaylist) {
            PickerSaveState.Matching(0, ids.size, OnlineService.ofPlaylist(destination.remoteId))
        } else {
            PickerSaveState.Saving
        }
        viewModelScope.launch {
            try {
                val added = when (destination) {
                    SongPickerTarget.Favourites -> addToFavourites(ids, entities)
                    is SongPickerTarget.Playlist -> ids.size.also { playlistRepository.addToPlaylist(destination.id, ids) }
                    is SongPickerTarget.OnlinePlaylist -> addToOnlinePlaylist(destination.remoteId, ids)
                }
                if (added == 0) {
                    _events.send(SongPickerEvent.Message("These songs weren't found online"))
                } else {
                    _selected.value = emptySet()
                    pickedEntities.value = emptyMap()
                    _events.send(SongPickerEvent.Saved(added, ids.size + entities.size, name, songsOnly = entities.isEmpty()))
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Throwable) {
                _events.send(SongPickerEvent.Message(error.userMessage ?: "Couldn't add to $name"))
            } finally {
                _saveState.value = PickerSaveState.Idle
            }
        }
    }

    private suspend fun addToFavourites(songIds: List<Long>, entities: List<PickedEntity>): Int {
        favoritesRepository.setFavorites(songIds, favorite = true)
        favoritesRepository.setArtistsFavorite(entities.filterIsInstance<PickedEntity.OfArtist>().map { it.artist }, favorite = true)
        entities.filterIsInstance<PickedEntity.OfAlbum>().forEach { favoritesRepository.setAlbumFavorite(it.id, favorite = true) }
        return songIds.size + entities.size
    }

    private suspend fun addToOnlinePlaylist(remoteId: String, songIds: List<Long>): Int {
        val service = OnlineService.ofPlaylist(remoteId)
        val trackIds = ArrayList<String>(songIds.size)
        songIds.forEachIndexed { index, songId ->
            runCatching { musicRepository.getSong(songId) }.getOrNull()?.let { song ->
                accounts.findRecording(service, song.title, song.artist, song.durationMs)
                    .getOrNull()
                    ?.sourceId
                    ?.takeIf { it.isNotBlank() }
                    ?.let(trackIds::add)
            }
            _saveState.value = PickerSaveState.Matching(index + 1, songIds.size, service)
        }
        if (trackIds.isEmpty()) return 0
        accounts.of(service).addToPlaylist(remoteId, trackIds).getOrThrow()
        playlistEdits.onlinePlaylistChanged(remoteId)
        return trackIds.size
    }

    private sealed interface PickedEntity {
        data class OfAlbum(val id: Long) : PickedEntity
        data class OfArtist(val artist: FavoriteArtist) : PickedEntity
    }

    companion object {
        private const val SEARCH_DEBOUNCE_MS = 250L
        fun albumKey(id: Long) = "album:$id"
        fun artistKey(id: Long) = "artist:$id"
    }
}
