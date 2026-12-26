package com.tanos.inami.feature.library.browse

import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.Sort
import androidx.compose.material3.ButtonGroupDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.paging.LoadState
import androidx.paging.compose.LazyPagingItems
import androidx.paging.compose.collectAsLazyPagingItems
import androidx.paging.compose.itemContentType
import androidx.paging.compose.itemKey
import com.tanos.inami.common.Dispatcher
import com.tanos.inami.common.InamiDispatcher
import com.tanos.inami.common.countOf
import com.tanos.inami.data.FavoriteArtist
import com.tanos.inami.data.FavoritesRepository
import com.tanos.inami.data.LastFmRepository
import com.tanos.inami.data.MusicRepository
import com.tanos.inami.data.SettingsRepository
import com.tanos.inami.data.favoriteArtistKey
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.designsystem.artwork.coverModel
import com.tanos.inami.designsystem.component.InamiDropdownMenu
import com.tanos.inami.designsystem.component.InamiDropdownMenuItem
import com.tanos.inami.designsystem.component.scrollTopFade
import com.tanos.inami.designsystem.theme.cardShapes
import com.tanos.inami.designsystem.theme.connectedButtonShapes
import com.tanos.inami.feature.library.lastfm.LastFmLaunchResult
import com.tanos.inami.feature.library.lastfm.LastFmLibraryBridge
import com.tanos.inami.feature.library.lastfm.notInLibraryMessage
import com.tanos.inami.feature.library.model.UiState
import com.tanos.inami.feature.library.playlist.PlaylistViewModel
import com.tanos.inami.model.Album
import com.tanos.inami.model.Artist
import com.tanos.inami.model.LastFmSurface
import com.tanos.inami.model.LastFmTrackPlayCount
import com.tanos.inami.model.Playlist
import com.tanos.inami.model.Song
import com.tanos.inami.model.SongListItem
import com.tanos.inami.model.songCountLabel
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.channels.Channel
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
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

@Composable
fun FavouritesScreen(
    onSongClick: (Long) -> Unit,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(),
    onAlbumClick: (Long) -> Unit = {},
    onPlaylistClick: (Long) -> Unit = {},
    onArtistClick: (FavouriteArtistUi) -> Unit = {},
    onPlaySongs: (List<Song>) -> Unit = {},
    onShuffleSongs: (List<Song>) -> Unit = {},
    libraryViewModel: LibraryViewModel = hiltViewModel(),
    playlistViewModel: PlaylistViewModel = hiltViewModel(),
    favouritesViewModel: FavouritesViewModel = hiltViewModel(),
) {
    val songs = libraryViewModel.favoriteTracks.collectAsLazyPagingItems()
    val sort by libraryViewModel.favouriteSort.collectAsStateWithLifecycle()
    val albumsState by libraryViewModel.albums.collectAsStateWithLifecycle()
    val playlistsState by playlistViewModel.playlists.collectAsStateWithLifecycle()
    val favoriteAlbumIds by favouritesViewModel.favoriteAlbumIds.collectAsStateWithLifecycle()
    val favoritePlaylistIds by favouritesViewModel.favoritePlaylistIds.collectAsStateWithLifecycle()
    val artists by favouritesViewModel.favouriteArtists.collectAsStateWithLifecycle()
    val loved by favouritesViewModel.lastFmLoved.collectAsStateWithLifecycle()
    val resolving by favouritesViewModel.resolvingKey.collectAsStateWithLifecycle()
    val context = androidx.compose.ui.platform.LocalContext.current
    val currentOnSongClick by androidx.compose.runtime.rememberUpdatedState(onSongClick)
    androidx.compose.runtime.LaunchedEffect(favouritesViewModel) {
        favouritesViewModel.events.collect { event ->
            when (event) {
                is FavouritesEvent.PlayLocal -> currentOnSongClick(event.songId)
                is FavouritesEvent.Message ->
                    android.widget.Toast.makeText(context, event.text, android.widget.Toast.LENGTH_SHORT).show()
            }
        }
    }

    val albums = remember(albumsState, favoriteAlbumIds) {
        (albumsState as? UiState.Content)?.data.orEmpty().filter { it.id in favoriteAlbumIds }
    }
    val playlists = remember(playlistsState, favoritePlaylistIds) {
        (playlistsState as? UiState.Content)?.data.orEmpty().filter { it.id in favoritePlaylistIds }
    }
    val loading = songs.loadState.refresh is LoadState.Loading ||
        albumsState is UiState.Loading ||
        playlistsState is UiState.Loading ||
        artists == null

    FavouritesContent(
        playlists = playlists,
        artists = artists.orEmpty(),
        albums = albums,
        songs = songs,
        loading = loading,
        onSongClick = onSongClick,
        onAlbumClick = onAlbumClick,
        onPlaylistClick = onPlaylistClick,
        onArtistClick = onArtistClick,
        modifier = modifier,
        contentPadding = contentPadding,
        loved = loved.tracks,
        lovedLoading = loved.loading,
        resolvingKey = resolving,
        onLovedClick = favouritesViewModel::playLoved,
        sort = sort,
        onSortChange = libraryViewModel::setFavouriteSort,
        onPlaySongs = onPlaySongs,
        onShuffleSongs = onShuffleSongs,
        loadQueue = libraryViewModel::favouriteSongs,
    )
}

@Composable
private fun FavouritesContent(
    playlists: List<Playlist>,
    artists: List<FavouriteArtistUi>,
    albums: List<Album>,
    songs: LazyPagingItems<SongListItem>,
    loading: Boolean,
    onSongClick: (Long) -> Unit,
    onAlbumClick: (Long) -> Unit,
    onPlaylistClick: (Long) -> Unit,
    onArtistClick: (FavouriteArtistUi) -> Unit,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(),
    loved: List<LastFmTrackPlayCount> = emptyList(),
    lovedLoading: Boolean = false,
    resolvingKey: String? = null,
    onLovedClick: (LastFmTrackPlayCount) -> Unit = {},
    sort: FavouriteSort = FavouriteSort.DATE_ADDED,
    onSortChange: (FavouriteSort) -> Unit = {},
    onPlaySongs: (List<Song>) -> Unit = {},
    onShuffleSongs: (List<Song>) -> Unit = {},
    loadQueue: suspend () -> List<Song> = { emptyList() },
) {
    val scope = rememberCoroutineScope()
    val nothingLocal = playlists.isEmpty() && artists.isEmpty() && albums.isEmpty() && songs.itemCount == 0
    val listState = rememberLazyListState()
    when {
        (loading || lovedLoading) && nothingLocal && loved.isEmpty() -> LoadingState(modifier)
        songs.loadState.refresh is LoadState.Error && nothingLocal && loved.isEmpty() -> EmptyState(
            message = "Couldn't load favourite songs",
            hint = "Your favourites are unchanged. Try loading them again.",
            actionLabel = "Retry",
            onAction = songs::retry,
            modifier = modifier,
        )
        nothingLocal && loved.isEmpty() -> EmptyState(
            message = "No favourites yet",
            hint = "Like a playlist, artist, album, or song to collect it here. Tracks you love on Last.fm show up too.",
            modifier = modifier,
        )
        else -> LazyColumn(
            modifier = modifier
                .fillMaxSize()
                .scrollTopFade(listState, contentPadding.calculateTopPadding()),
            state = listState,
            contentPadding = contentPadding,
        ) {
            if (songs.itemCount > 0) {
                item(key = "song_tools", contentType = "tools") {
                    FavouriteSongTools(
                        sort = sort,
                        onSortChange = onSortChange,
                        onShuffle = {
                            scope.launch {
                                val queue = loadQueue()
                                if (queue.isNotEmpty()) onShuffleSongs(queue)
                            }
                        },
                        onPlay = {
                            scope.launch {
                                val queue = loadQueue()
                                if (queue.isNotEmpty()) onPlaySongs(queue)
                            }
                        },
                    )
                }
            }
            if (playlists.isNotEmpty()) {
                item(key = "playlist_header", contentType = "header") { FavouriteSectionHeader("Playlists") }
                items(
                    items = playlists,
                    key = { "playlist_${it.id}" },
                    contentType = { "playlist" },
                ) { playlist ->
                    SongRow(
                        title = playlist.name,
                        artist = playlist.songCountLabel(),
                        album = "",
                        artworkUri = playlist.coverModel,
                        onClick = { onPlaylistClick(playlist.id) },
                    )
                }
            }
            if (artists.isNotEmpty()) {
                item(key = "artist_header", contentType = "header") { FavouriteSectionHeader("Artists") }
                items(
                    items = artists,
                    key = { "artist_${it.key}" },
                    contentType = { "artist" },
                ) { artist ->
                    SongRow(
                        title = artist.name,
                        artist = when (val count = artist.songCount) {
                            null -> "Not in your library"
                            1 -> "1 song"
                            else -> "$count songs"
                        },
                        album = "",
                        artworkUri = artist.artwork,
                        onClick = { onArtistClick(artist) },
                        artworkShape = CircleShape,
                    )
                }
            }
            if (albums.isNotEmpty()) {
                item(key = "album_header", contentType = "header") { FavouriteSectionHeader("Albums") }
                items(
                    items = albums,
                    key = { "album_${it.id}" },
                    contentType = { "album" },
                ) { album ->
                    SongRow(
                        title = album.name,
                        artist = album.artistName,
                        album = "",
                        artworkUri = album.artworkUri,
                        onClick = { onAlbumClick(album.id) },
                    )
                }
            }
            if (songs.itemCount > 0) {
                item(key = "song_header", contentType = "header") { FavouriteSectionHeader("Songs") }
                items(
                    count = songs.itemCount,
                    key = songs.itemKey { "song_${it.id}" },
                    contentType = songs.itemContentType { "song" },
                ) { index ->
                    val song = songs[index]
                    SongRow(
                        title = song?.title.orEmpty(),
                        artist = song?.artist.orEmpty(),
                        album = song?.album.orEmpty(),
                        artworkUri = song?.artworkUri,
                        onClick = { song?.id?.let(onSongClick) },
                        enabled = song != null,
                    )
                }
            }
            if (lovedLoading && loved.isEmpty()) {
                item(key = "loved_header", contentType = "header") {
                    FavouriteSectionHeader("Loved on Last.fm", subtitle = "Loading your loved tracks…")
                }
                item(key = "loved_loading", contentType = "loading") {
                    Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) {
                        androidx.compose.material3.LoadingIndicator()
                    }
                }
            }
            if (loved.isNotEmpty()) {
                item(key = "loved_header", contentType = "header") {
                    FavouriteSectionHeader("Loved on Last.fm", subtitle = "${countOf(loved.size, "song")} · tap to play")
                }
                items(
                    items = loved,
                    key = { "loved_${it.artist}|${it.name}" },
                    contentType = { "loved" },
                ) { track ->
                    LovedTrackRow(
                        track = track,
                        resolving = resolvingKey == lovedKey(track),
                        onClick = { onLovedClick(track) },
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun LovedTrackRow(track: LastFmTrackPlayCount, resolving: Boolean, onClick: () -> Unit) {
    SongRow(
        title = track.name,
        artist = track.artist,
        album = "",
        artworkUri = track.artworkUrl,
        onClick = onClick,
        enabled = !resolving,
        trailing = {
            Box(Modifier.size(32.dp), contentAlignment = Alignment.Center) {
                if (resolving) {
                    androidx.compose.material3.LoadingIndicator(Modifier.size(32.dp))
                } else {
                    Icon(
                        imageVector = Icons.Rounded.Favorite,
                        contentDescription = "Loved on Last.fm",
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
        },
    )
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun FavouriteSongTools(
    sort: FavouriteSort,
    onSortChange: (FavouriteSort) -> Unit,
    onShuffle: () -> Unit,
    onPlay: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val haptic = LocalHapticController.current
    val colors = MaterialTheme.colorScheme
    var open by remember { mutableStateOf(false) }
    Row(
        modifier = modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Box {
            FilledTonalButton(
                onClick = {
                    haptic.quickClick()
                    open = true
                },
                shape = cardShapes.large,
                contentPadding = PaddingValues(start = 14.dp, end = 10.dp),
                modifier = Modifier
                    .height(48.dp)
                    .semantics { contentDescription = "Sort favourites by ${sort.label}" },
            ) {
                Icon(Icons.Rounded.Sort, contentDescription = null, modifier = Modifier.size(18.dp))
                Text(
                    sort.label,
                    style = MaterialTheme.typography.labelLarge,
                    modifier = Modifier.padding(start = 8.dp),
                )
                Icon(
                    Icons.Rounded.ExpandMore,
                    contentDescription = null,
                    modifier = Modifier.padding(start = 4.dp).size(18.dp),
                )
            }
            InamiDropdownMenu(expanded = open, onDismissRequest = { open = false }) {
                FavouriteSort.entries.forEach { option ->
                    InamiDropdownMenuItem(
                        text = option.label,
                        selected = option == sort,
                        onClick = {
                            open = false
                            if (option != sort) {
                                haptic.quickClick()
                                onSortChange(option)
                            }
                        },
                    )
                }
            }
        }
        Spacer(Modifier.weight(1f))
        Row(horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween)) {
            ConnectedFavouriteButton(
                icon = Icons.Rounded.Shuffle,
                description = "Shuffle favourites",
                shape = connectedButtonShapes(0, 1).shape,
                pressedShape = connectedButtonShapes(0, 1).pressedShape,
                containerColor = colors.secondaryContainer,
                contentColor = colors.onSecondaryContainer,
                onClick = onShuffle,
            )
            ConnectedFavouriteButton(
                icon = Icons.Rounded.PlayArrow,
                description = "Play favourites",
                shape = connectedButtonShapes(1, 1).shape,
                pressedShape = connectedButtonShapes(1, 1).pressedShape,
                containerColor = colors.primary,
                contentColor = colors.onPrimary,
                onClick = onPlay,
            )
        }
    }
}

@Composable
private fun ConnectedFavouriteButton(
    icon: ImageVector,
    description: String,
    shape: Shape,
    pressedShape: Shape,
    containerColor: Color,
    contentColor: Color,
    onClick: () -> Unit,
) {
    val haptic = LocalHapticController.current
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    Surface(
        shape = if (pressed) pressedShape else shape,
        color = containerColor,
        contentColor = contentColor,
        modifier = Modifier
            .size(48.dp)
            .clickable(
                interactionSource = interaction,
                indication = LocalIndication.current,
                role = Role.Button,
                onClick = {
                    haptic.quickClick()
                    onClick()
                },
            )
            .semantics { contentDescription = description },
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(icon, contentDescription = null, modifier = Modifier.size(20.dp))
        }
    }
}

private fun lovedKey(track: LastFmTrackPlayCount) = "${track.artist}|${track.name}"

@Composable
private fun FavouriteSectionHeader(title: String, subtitle: String? = null) {
    Column(Modifier.padding(start = 24.dp, top = 12.dp, end = 24.dp, bottom = 8.dp)) {
        Text(text = title, style = MaterialTheme.typography.titleLargeEmphasized)
        subtitle?.let {
            Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** A liked artist, with what the library knows about them; [libraryId] and [songCount] are null when it has none. */
data class FavouriteArtistUi(
    val key: String,
    val name: String,
    val artwork: String?,
    val libraryId: Long? = null,
    val songCount: Int? = null,
)

internal fun favouriteArtistRows(liked: List<FavoriteArtist>, library: List<Artist>): List<FavouriteArtistUi> {
    val wanted = liked.mapTo(HashSet(liked.size), FavoriteArtist::key)
    val byKey = HashMap<String, Artist>()
    library.forEach { artist ->
        val key = favoriteArtistKey(artist.name)
        if (key in wanted) byKey.putIfAbsent(key, artist)
    }
    return liked.map { favourite ->
        val local = byKey[favourite.key]
        FavouriteArtistUi(
            key = favourite.key,
            name = local?.name ?: favourite.name,
            artwork = local?.imageUri?.takeIf(String::isNotBlank) ?: favourite.imageUrl,
            libraryId = local?.id,
            songCount = local?.trackCount,
        )
    }
}

data class LastFmLovedState(
    val tracks: List<LastFmTrackPlayCount> = emptyList(),
    val loading: Boolean = false,
)

sealed interface FavouritesEvent {
    data class PlayLocal(val songId: Long) : FavouritesEvent
    data class Message(val text: String) : FavouritesEvent
}

@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
@HiltViewModel
class FavouritesViewModel @Inject constructor(
    private val favoritesRepository: FavoritesRepository,
    musicRepository: MusicRepository,
    lastFmRepositoryProvider: dagger.Lazy<LastFmRepository>,
    settingsRepository: SettingsRepository,
    private val bridge: LastFmLibraryBridge,
    @Dispatcher(InamiDispatcher.Default) defaultDispatcher: CoroutineDispatcher,
) : ViewModel() {
    // Resolved off Main: creating it initialises Tink, which a startup worker may already hold.
    private val lastFmRepository =
        viewModelScope.async(defaultDispatcher, start = CoroutineStart.LAZY) { lastFmRepositoryProvider.get() }
    private val eventChannel = Channel<FavouritesEvent>(Channel.BUFFERED)
    val events: Flow<FavouritesEvent> = eventChannel.receiveAsFlow()
    val resolvingKey = MutableStateFlow<String?>(null)

    val lastFmLoved: StateFlow<LastFmLovedState> = combine(
        flow { emitAll(lastFmRepository.await().observeProfile()) }.map { it.isLoggedIn },
        settingsRepository.observeSettings().map { settings ->
            settings.networking.lastFmTrackingEnabled && !settings.networking.isOffline &&
                settings.lastFm.shows(LastFmSurface.FAVOURITES)
        },
    ) { connected, enabled -> connected && enabled }
        .distinctUntilChanged()
        .flatMapLatest { active ->
            if (!active) {
                flowOf(LastFmLovedState())
            } else {
                flow {
                    emit(LastFmLovedState(loading = true))
                    val repository = lastFmRepository.await()
                    emitAll(repository.coveredTracks(repository.lovedTracks()).map { LastFmLovedState(tracks = it) })
                }.catch { emit(LastFmLovedState()) }
            }
        }
        .flowOn(defaultDispatcher)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), LastFmLovedState())

    fun playLoved(track: LastFmTrackPlayCount) {
        if (resolvingKey.value != null) return
        resolvingKey.value = lovedKey(track)
        viewModelScope.launch {
            try {
                when (val result = bridge.launch(track.name, track.artist)) {
                    is LastFmLaunchResult.Local -> eventChannel.send(FavouritesEvent.PlayLocal(result.songId))
                    LastFmLaunchResult.Streaming -> Unit
                    LastFmLaunchResult.NotInLibrary -> eventChannel.send(FavouritesEvent.Message(notInLibraryMessage(track.name)))
                    LastFmLaunchResult.NotFound -> eventChannel.send(FavouritesEvent.Message("Couldn't find \"${track.name}\" to play"))
                    LastFmLaunchResult.Failed -> eventChannel.send(FavouritesEvent.Message("Couldn't start \"${track.name}\""))
                }
            } finally {
                resolvingKey.value = null
            }
        }
    }

    val favoriteIds: StateFlow<Set<Long>> = favoritesRepository.observeFavorites().asFavoriteState()
    val favoriteAlbumIds: StateFlow<Set<Long>> = favoritesRepository.observeFavoriteAlbums().asFavoriteState()
    val favoritePlaylistIds: StateFlow<Set<Long>> = favoritesRepository.observeFavoritePlaylists().asFavoriteState()


    /** Null until they are read. */
    val likedArtists: StateFlow<List<FavoriteArtist>?> = favoritesRepository.observeFavoriteArtists()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    val favouriteArtists: StateFlow<List<FavouriteArtistUi>?> = favoritesRepository.observeFavoriteArtists()
        .flatMapLatest { liked ->
            if (liked.isEmpty()) {
                flowOf(emptyList())
            } else {
                musicRepository.observeArtists()
                    .map { library -> favouriteArtistRows(liked, library) }
                    .catch { emit(favouriteArtistRows(liked, emptyList())) }
            }
        }
        .distinctUntilChanged()
        .flowOn(defaultDispatcher)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    private val artistToggles = Mutex()

    /** [names] are the spellings the artist is known by on screen; the first one is saved. */
    fun toggleArtist(names: List<String>, imageUrl: String?) {
        val name = names.firstOrNull() ?: return
        viewModelScope.launch {
            val keys = names.mapTo(HashSet(), ::favoriteArtistKey)
            // One at a time, so a quick second tap undoes the first instead of repeating it.
            artistToggles.withLock {
                val liked = favoritesRepository.observeFavoriteArtists().first().filter { it.key in keys }
                if (liked.isEmpty()) {
                    favoritesRepository.setArtistsFavorite(listOf(FavoriteArtist(name, imageUrl)), favorite = true)
                } else {
                    favoritesRepository.setArtistsFavorite(liked, favorite = false)
                }
            }
        }
    }

    fun toggleAlbum(albumId: Long) {
        viewModelScope.launch {
            favoritesRepository.setAlbumFavorite(albumId, albumId !in favoriteAlbumIds.value)
        }
    }

    fun togglePlaylist(playlistId: Long) {
        viewModelScope.launch {
            favoritesRepository.setPlaylistFavorite(playlistId, playlistId !in favoritePlaylistIds.value)
        }
    }

    private fun kotlinx.coroutines.flow.Flow<Set<Long>>.asFavoriteState(): StateFlow<Set<Long>> =
        stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = emptySet(),
        )
}
