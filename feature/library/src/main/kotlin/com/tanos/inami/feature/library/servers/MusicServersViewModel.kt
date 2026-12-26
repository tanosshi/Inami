package com.tanos.inami.feature.library.servers

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tanos.inami.common.userMessage
import com.tanos.inami.data.DownloadFolderAccess
import com.tanos.inami.data.MusicServerException
import com.tanos.inami.data.MusicServerFailure
import com.tanos.inami.data.MusicServerLogin
import com.tanos.inami.data.MusicServerRepository
import com.tanos.inami.data.PlayerController
import com.tanos.inami.data.SettingsRepository
import com.tanos.inami.data.toSpec
import com.tanos.inami.model.MusicServer
import com.tanos.inami.model.ServerAlbum
import com.tanos.inami.model.ServerAlbumOrder
import com.tanos.inami.model.ServerArtist
import com.tanos.inami.model.ServerPage
import com.tanos.inami.model.ServerPlaylist
import com.tanos.inami.model.ServerSong
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@HiltViewModel
class MusicServersViewModel @Inject constructor(
    private val repository: MusicServerRepository,
    private val player: PlayerController,
    private val downloadFolder: DownloadFolderAccess,
    settingsRepository: SettingsRepository,
    private val savedState: SavedStateHandle,
) : ViewModel() {

    private data class Browsing(
        val places: List<ServerPlace>,
        val tab: ServerTab,
        val albumOrder: ServerAlbumOrder,
        val lists: Map<ServerListKey, ServerListState> = emptyMap(),
        val query: String = "",
        val search: ServerSearch = ServerSearch.Off,
        val startingShuffle: Boolean = false,
    ) {
        val listKey: ServerListKey?
            get() = when (val place = places.last()) {
                ServerPlace.AllServers -> null
                is ServerPlace.Detail -> place.listKey
                is ServerPlace.Home -> when (tab) {
                    ServerTab.ALBUMS -> ServerListKey.Albums(place.serverId, albumOrder)
                    ServerTab.ARTISTS -> ServerListKey.Artists(place.serverId)
                    ServerTab.PLAYLISTS -> ServerListKey.Playlists(place.serverId)
                    ServerTab.SONGS -> ServerListKey.Songs(place.serverId)
                }
            }
    }

    private val browsing = MutableStateFlow(
        Browsing(
            places = savedState.get<List<String>>(KEY_PLACES)?.map(ServerPlace::decode).orEmpty().ifEmpty { listOf(ServerPlace.AllServers) },
            tab = savedState.get<String>(KEY_TAB)?.let(ServerTab::valueOf) ?: ServerTab.ALBUMS,
            albumOrder = savedState.get<String>(KEY_ORDER)?.let(ServerAlbumOrder::valueOf) ?: ServerAlbumOrder.NEWEST,
        ),
    )
    private val loads = HashMap<ServerListKey, Job>()
    private var searchJob: Job? = null
    private var signInJob: Job? = null
    private var shuffleJob: Job? = null
    private var pendingAfterFolderChoice: (() -> Unit)? = null

    private val _signIn = MutableStateFlow<ServerSignIn?>(null)

    /** The open sign-in sheet, or null. */
    val signIn: StateFlow<ServerSignIn?> = _signIn.asStateFlow()

    private val eventChannel = Channel<MusicServersEvent>(Channel.BUFFERED)
    val events: Flow<MusicServersEvent> = eventChannel.receiveAsFlow()

    val uiState: StateFlow<MusicServersUiState> = combine(
        browsing,
        repository.servers,
        player.structuralState.map { it.currentSong?.id to it.isPlaying }.distinctUntilChanged(),
    ) { browsing, servers, (playingId, isPlaying) ->
        MusicServersUiState(
            servers = servers,
            place = browsing.places.last(),
            canGoBack = browsing.places.size > 1 || browsing.query.isNotEmpty(),
            tab = browsing.tab,
            albumOrder = browsing.albumOrder,
            listKey = browsing.listKey,
            lists = browsing.lists,
            query = browsing.query,
            search = browsing.search,
            startingShuffle = browsing.startingShuffle,
            playingId = playingId,
            isPlaying = isPlaying,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), MusicServersUiState())

    /** Where the folder picker opens, so confirming the known folder takes one tap. */
    val currentDownloadFolder: StateFlow<String?> = settingsRepository.observeSettings().map { it.downloadTreeUri }
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    init {
        val restored = savedState.contains(KEY_PLACES)
        viewModelScope.launch {
            val servers = repository.servers.filterNotNull().first()
            // Most people have one server; a page that only lists it would be a tap for nothing.
            if (!restored && servers.size == 1) goTo(listOf(ServerPlace.Home(servers.single().id)))
            repository.servers.filterNotNull().collect { current ->
                val ids = current.map(MusicServer::id)
                if (browsing.value.places.any { place -> place.server?.let { it !in ids } == true }) {
                    goTo(listOf(ServerPlace.AllServers))
                } else {
                    ensureLoaded()
                }
            }
        }
    }

    fun openServer(server: MusicServer) {
        if (server.needsSignIn) openSignIn(server) else goTo(browsing.value.places + ServerPlace.Home(server.id))
    }

    fun openAllServers() = goTo(listOf(ServerPlace.AllServers))

    fun open(album: ServerAlbum) =
        openDetail(ServerPlace.Detail.Kind.ALBUM, album.id, album.name, listOfNotNull(album.artist, album.year?.toString()), album.coverUri)

    fun open(artist: ServerArtist) = openDetail(ServerPlace.Detail.Kind.ARTIST, artist.id, artist.name, emptyList(), artist.coverUri)

    fun open(playlist: ServerPlaylist) =
        openDetail(ServerPlace.Detail.Kind.PLAYLIST, playlist.id, playlist.name, listOf("Playlist"), playlist.coverUri)

    private fun openDetail(kind: ServerPlace.Detail.Kind, id: String, title: String, subtitle: List<String>, coverUri: String?) {
        val places = browsing.value.places
        val serverId = places.last().server ?: return
        val detail = ServerPlace.Detail(serverId, kind, id, title, subtitle.filter(String::isNotBlank).joinToString(" · "), coverUri)
        // A fast double tap must not open the same page twice.
        if (places.last() != detail) goTo(places + detail)
    }

    fun back() {
        val state = browsing.value
        val left = state.places.last()
        if (left is ServerPlace.Home && state.query.isNotEmpty()) return search("")
        if (state.places.size < 2) return
        if (left is ServerPlace.Detail) drop { it == left.listKey }
        goTo(state.places.dropLast(1))
    }

    fun selectTab(tab: ServerTab) {
        savedState[KEY_TAB] = tab.name
        browsing.update { it.copy(tab = tab) }
        ensureLoaded()
    }

    fun setAlbumOrder(order: ServerAlbumOrder) {
        savedState[KEY_ORDER] = order.name
        browsing.update { it.copy(albumOrder = order) }
        ensureLoaded()
    }

    private fun goTo(places: List<ServerPlace>) {
        savedState[KEY_PLACES] = ArrayList(places.map(ServerPlace::encode))
        val leavesServer = browsing.value.places.last().server != places.last().server
        if (leavesServer) searchJob?.cancel()
        browsing.update {
            if (leavesServer) it.copy(places = places, query = "", search = ServerSearch.Off) else it.copy(places = places)
        }
        ensureLoaded()
    }

    private fun ensureLoaded() {
        val key = browsing.value.listKey ?: return
        val list = browsing.value.lists[key]
        if (list == null) load(key, offset = 0)
    }

    fun refresh() {
        val state = browsing.value
        if (state.places.last() is ServerPlace.Home && state.query.isNotBlank()) return search(state.query)
        state.listKey?.let { load(it, offset = 0) }
    }

    fun loadMore() {
        val key = browsing.value.listKey ?: return
        val list = browsing.value.lists[key] ?: return
        val offset = list.nextOffset ?: return
        if (!list.loading && list.problem == null) load(key, offset)
    }

    /** After a failure: the next part when there is something on the page already, else all of it. */
    fun retry() {
        val key = browsing.value.listKey ?: return
        load(key, browsing.value.lists[key]?.nextOffset?.takeIf { browsing.value.lists[key]?.entries?.isNotEmpty() == true } ?: 0)
    }

    private fun load(key: ServerListKey, offset: Int) {
        loads.remove(key)?.cancel()
        editList(key) { it.copy(loading = true, refreshing = offset == 0 && it.entries.isNotEmpty(), problem = null) }
        loads[key] = viewModelScope.launch {
            try {
                val page = fetch(key, offset)
                val previous = if (offset == 0) emptyList() else browsing.value.lists[key]?.entries.orEmpty()
                // A library that changes while it is paged can hand out an entry twice.
                val entries = withContext(Dispatchers.Default) { (previous + page.items).distinctBy(ServerEntry::key) }
                editList(key) { ServerListState(entries, page.nextOffset, loading = false) }
            } catch (error: CancellationException) {
                throw error
            } catch (error: Throwable) {
                val problem = error.toProblem("Couldn't load this from your server.")
                val hadEntries = browsing.value.lists[key]?.entries?.isNotEmpty() == true
                editList(key) { it.copy(loading = false, refreshing = false, problem = problem.takeUnless { hadEntries && offset == 0 }) }
                if (hadEntries && offset == 0) eventChannel.send(MusicServersEvent.Message(problem.message))
            }
        }
    }

    private suspend fun fetch(key: ServerListKey, offset: Int): ServerPage<ServerEntry> = when (key) {
        is ServerListKey.Albums -> repository.albums(key.serverId, key.order, offset).entries(ServerEntry::Album)
        is ServerListKey.Artists -> repository.artists(key.serverId, offset).entries(ServerEntry::Artist)
        is ServerListKey.Playlists -> ServerPage(repository.playlists(key.serverId).map(ServerEntry::Playlist), null)
        is ServerListKey.Songs -> repository.songs(key.serverId, offset).entries { ServerEntry.Song(it) }
        is ServerListKey.Inside -> when (key.kind) {
            ServerPlace.Detail.Kind.ALBUM -> ServerPage(repository.albumSongs(key.serverId, key.id).numbered(), null)
            ServerPlace.Detail.Kind.PLAYLIST -> ServerPage(repository.playlistSongs(key.serverId, key.id).numbered(), null)
            ServerPlace.Detail.Kind.ARTIST -> coroutineScope {
                val albums = async { repository.artistAlbums(key.serverId, key.id).map(ServerEntry::Album) }
                val songs = async { repository.artistSongs(key.serverId, key.id, key.title).numbered() }
                ServerPage(albums.await() + songs.await(), null)
            }
        }
    }

    private fun <T> ServerPage<T>.entries(entry: (T) -> ServerEntry) = ServerPage(items.map(entry), nextOffset)

    private fun List<ServerSong>.numbered() = mapIndexed { index, song -> ServerEntry.Song(song, index) }

    private fun editList(key: ServerListKey, change: (ServerListState) -> ServerListState) =
        browsing.update { it.copy(lists = it.lists + (key to change(it.lists[key] ?: ServerListState()))) }

    private fun drop(which: (ServerListKey) -> Boolean) {
        loads.keys.filter(which).forEach { loads.remove(it)?.cancel() }
        browsing.update { state -> state.copy(lists = state.lists.filterKeys { !which(it) }) }
    }

    fun search(query: String) {
        searchJob?.cancel()
        val serverId = browsing.value.places.last().server ?: return
        val wanted = query.trim()
        browsing.update { it.copy(query = query, search = if (wanted.isEmpty()) ServerSearch.Off else ServerSearch.Loading) }
        if (wanted.isEmpty()) return
        searchJob = viewModelScope.launch {
            delay(SEARCH_DELAY_MS)
            val outcome = try {
                ServerSearch.Results(repository.search(serverId, wanted))
            } catch (error: CancellationException) {
                throw error
            } catch (error: Throwable) {
                ServerSearch.Failed(error.toProblem("Couldn't search your server."))
            }
            browsing.update { it.copy(search = outcome) }
        }
    }

    fun play(songs: List<ServerSong>, startAt: Int = 0) {
        if (songs.isEmpty()) return
        shuffleJob?.cancel()
        player.setQueue(songs.map(ServerSong::toSpec), startAt.coerceIn(songs.indices))
    }

    fun shuffle(songs: List<ServerSong>) = play(songs.shuffled())

    /** Random songs from the whole server, not only from what is on the page. */
    fun shuffleServer() {
        val serverId = browsing.value.places.last().server ?: return
        if (shuffleJob?.isActive == true) return
        browsing.update { it.copy(startingShuffle = true) }
        shuffleJob = viewModelScope.launch {
            try {
                val songs = repository.randomSongs(serverId)
                if (songs.isEmpty()) {
                    eventChannel.send(MusicServersEvent.Message("There are no songs on this server yet."))
                } else {
                    player.setQueue(songs.map(ServerSong::toSpec), 0)
                }
            } catch (error: CancellationException) {
                throw error
            } catch (error: Throwable) {
                eventChannel.send(MusicServersEvent.Message(error.toProblem("Couldn't start playback.").message))
            } finally {
                browsing.update { it.copy(startingShuffle = false) }
            }
        }
    }

    fun download(songs: List<ServerSong>) {
        if (songs.isEmpty()) return
        viewModelScope.launch {
            try {
                val count = repository.download(songs)
                val text = if (count == 1) "Saving “${songs.first().title}”" else "Saving $count songs"
                eventChannel.send(MusicServersEvent.Message(text, opensDownloads = true))
            } catch (error: CancellationException) {
                throw error
            } catch (error: Throwable) {
                if ((error as? MusicServerException)?.failure == MusicServerFailure.NO_DOWNLOAD_FOLDER) {
                    pendingAfterFolderChoice = { download(songs) }
                    eventChannel.send(MusicServersEvent.ChooseDownloadFolder)
                } else {
                    eventChannel.send(MusicServersEvent.Message(error.toProblem("Couldn't start the download.").message))
                }
            }
        }
    }

    fun onDownloadFolderChosen(treeUri: String) {
        val retry = pendingAfterFolderChoice
        pendingAfterFolderChoice = null
        viewModelScope.launch {
            downloadFolder.choose(treeUri)
            retry?.invoke()
        }
    }

    fun onDownloadFolderDeclined() {
        pendingAfterFolderChoice = null
    }

    fun openSignIn(server: MusicServer? = null) {
        _signIn.value = ServerSignIn(server)
    }

    fun closeSignIn() {
        signInJob?.cancel()
        _signIn.value = null
    }

    fun clearSignInProblem() = _signIn.update { it?.copy(problem = null) }

    fun signIn(address: String, username: String, password: String, allowUnencrypted: Boolean) {
        val sheet = _signIn.value ?: return
        if (sheet.busy) return
        _signIn.value = sheet.copy(busy = true, problem = null)
        signInJob = viewModelScope.launch {
            try {
                val server = repository.signIn(MusicServerLogin(address, username, password, allowUnencrypted, sheet.server?.id))
                _signIn.value = null
                drop { it.serverId == server.id }
                if (browsing.value.places.last().server == server.id) {
                    ensureLoaded()
                } else {
                    goTo(listOf(ServerPlace.AllServers, ServerPlace.Home(server.id)))
                }
                eventChannel.send(MusicServersEvent.Message("Signed in to ${server.name}"))
            } catch (error: CancellationException) {
                throw error
            } catch (error: Throwable) {
                _signIn.update { it?.copy(busy = false, problem = error.toProblem("Couldn't sign in to this server.")) }
            }
        }
    }

    fun remove(server: MusicServer) {
        viewModelScope.launch {
            repository.remove(server.id)
            drop { it.serverId == server.id }
            eventChannel.send(MusicServersEvent.Message("${server.name} removed"))
        }
    }

    private fun Throwable.toProblem(fallback: String) = ServerProblem(userMessage ?: fallback, (this as? MusicServerException)?.failure)

    private companion object {
        const val KEY_PLACES = "server_places"
        const val KEY_TAB = "server_tab"
        const val KEY_ORDER = "server_album_order"
        const val SEARCH_DELAY_MS = 300L
    }
}
