package com.tanos.inami.feature.library.servers

import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.SaveAlt
import androidx.compose.material.icons.rounded.SearchOff
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.background
import com.tanos.inami.data.MusicServerFailure
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.designsystem.component.ArtworkImage
import com.tanos.inami.designsystem.component.DefaultArtworkFallback
import com.tanos.inami.designsystem.component.InamiArtworkShapes
import com.tanos.inami.designsystem.component.InamiConnectedChoiceGroup
import com.tanos.inami.designsystem.component.InamiEmptyState
import com.tanos.inami.designsystem.component.InamiErrorState
import com.tanos.inami.designsystem.component.InamiSearchField
import com.tanos.inami.designsystem.component.InamiTooltip
import com.tanos.inami.designsystem.component.NowPlayingArtworkOverlay
import com.tanos.inami.designsystem.component.PlaylistArtworkFallback
import com.tanos.inami.designsystem.component.SegmentedListDefaults
import com.tanos.inami.designsystem.component.SegmentedListHeader
import com.tanos.inami.designsystem.component.SegmentedListItem
import com.tanos.inami.designsystem.component.InamiDropdownMenu
import com.tanos.inami.designsystem.component.InamiDropdownMenuItem
import com.tanos.inami.feature.library.browse.CaptionedCoverTile
import com.tanos.inami.model.MusicServer
import com.tanos.inami.model.ServerAlbum
import com.tanos.inami.model.ServerArtist
import com.tanos.inami.model.ServerPlaylist
import com.tanos.inami.model.ServerSearchResult
import com.tanos.inami.model.ServerSong
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

@Stable
internal class ServerActions(
    val onOpenServer: (MusicServer) -> Unit,
    val onAddServer: () -> Unit,
    val onSignInAgain: (MusicServer) -> Unit,
    val onTab: (ServerTab) -> Unit,
    val onSearch: (String) -> Unit,
    val onOpenAlbum: (ServerAlbum) -> Unit,
    val onOpenArtist: (ServerArtist) -> Unit,
    val onOpenPlaylist: (ServerPlaylist) -> Unit,
    val onPlay: (songs: List<ServerSong>, startAt: Int) -> Unit,
    val onShuffle: (List<ServerSong>) -> Unit,
    val onShuffleServer: () -> Unit,
    val onDownload: (List<ServerSong>) -> Unit,
    val onSongMore: (ServerSong) -> Unit,
    val onLoadMore: () -> Unit,
    val onRetry: () -> Unit,
    val onRetrySearch: () -> Unit,
)

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun ServersContent(
    servers: List<MusicServer>?,
    actions: ServerActions,
    onEdit: (MusicServer) -> Unit,
    onRemove: (MusicServer) -> Unit,
) {
    when {
        servers == null -> Loading()
        servers.isEmpty() -> InamiEmptyState(
            message = "Play music from your own server",
            hint = "Sign in to Navidrome, Jellyfin or another Subsonic server to stream its music here.",
            icon = Icons.Rounded.Dns,
            actionLabel = "Add server",
            onAction = actions.onAddServer,
        )
        else -> CenteredList {
            LazyColumn(
                modifier = Modifier.fillMaxSize().widthIn(max = ContentMaxWidth),
                contentPadding = ListPadding,
                verticalArrangement = Arrangement.spacedBy(SegmentedListDefaults.Gap),
            ) {
                itemsIndexed(servers, key = { _, server -> server.id }) { index, server ->
                    ServerRow(server, index, servers.size, { actions.onOpenServer(server) }, { onEdit(server) }, { onRemove(server) })
                }
                item(key = "library-title", contentType = "title") { SegmentedListHeader("In your library") }
                itemsIndexed(servers, key = { _, server -> "library:${server.id}" }, contentType = { _, _ -> "library" }) { index, server ->
                    SegmentedListItem(index = index, count = servers.size, contentPadding = PaddingValues()) {
                        ServerLibrarySwitch(
                            sourceId = server.id,
                            title = server.name,
                            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                        )
                    }
                }
                item(key = "library-note", contentType = "note") { ServerLibraryNote(Modifier.padding(start = 8.dp, end = 8.dp, top = 8.dp)) }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun ServerRow(
    server: MusicServer,
    index: Int,
    count: Int,
    onOpen: () -> Unit,
    onEdit: () -> Unit,
    onRemove: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    var menuOpen by remember { mutableStateOf(false) }
    SegmentedListItem(index = index, count = count, onClick = onOpen, onClickLabel = if (server.needsSignIn) "Sign in" else "Open") {
        Box(
            Modifier.size(48.dp).background(
                if (server.needsSignIn) colors.errorContainer else colors.primaryContainer,
                MaterialShapes.Cookie6Sided.toShape(),
            ),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                Icons.Rounded.Dns,
                contentDescription = null,
                tint = if (server.needsSignIn) colors.onErrorContainer else colors.onPrimaryContainer,
            )
        }
        RowTexts(
            title = server.name,
            details = if (server.needsSignIn) "Sign in again to keep listening" else "${server.kind.label} · ${server.username}",
            detailsColor = if (server.needsSignIn) colors.error else colors.onSurfaceVariant,
            modifier = Modifier.weight(1f),
        )
        Box {
            InamiTooltip("More for ${server.name}") {
                IconButton(onClick = { menuOpen = true }, shapes = IconButtonDefaults.shapes()) {
                    Icon(Icons.Rounded.MoreVert, contentDescription = "More for ${server.name}")
                }
            }
            InamiDropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                InamiDropdownMenuItem(
                    text = "Change address or sign-in",
                    onClick = {
                        menuOpen = false
                        onEdit()
                    },
                )
                InamiDropdownMenuItem(
                    text = "Remove server",
                    destructive = true,
                    onClick = {
                        menuOpen = false
                        onRemove()
                    },
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun ServerHomeContent(state: MusicServersUiState, actions: ServerActions) {
    val haptic = LocalHapticController.current
    val motion = InamiMotion.current
    Column(Modifier.fillMaxSize()) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            InamiSearchField(
                query = state.query,
                onQueryChange = actions.onSearch,
                placeholder = "Search ${state.server?.name.orEmpty()}",
                modifier = Modifier.weight(1f),
            )
            InamiTooltip("Shuffle this server") {
                FilledTonalIconButton(
                    onClick = {
                        haptic.screenTransition()
                        actions.onShuffleServer()
                    },
                    shapes = IconButtonDefaults.shapes(),
                    modifier = Modifier.size(56.dp),
                ) {
                    AnimatedContent(state.startingShuffle, transitionSpec = motion.crossfade(), label = "serverShuffle") { starting ->
                        if (starting) {
                            LoadingIndicator(color = LocalContentColor.current, modifier = Modifier.size(24.dp))
                        } else {
                            Icon(Icons.Rounded.Shuffle, contentDescription = "Shuffle this server")
                        }
                    }
                }
            }
        }
        if (state.search == ServerSearch.Off) {
            InamiConnectedChoiceGroup(
                options = ServerTab.entries,
                selected = state.tab,
                onSelect = actions.onTab,
                label = ServerTab::label,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
            )
        }
        AnimatedContent(
            targetState = state.tab.takeIf { state.search == ServerSearch.Off },
            transitionSpec = motion.crossfade(),
            label = "serverTab",
            modifier = Modifier.weight(1f).fillMaxWidth(),
        ) { tab ->
            when {
                tab == null -> SearchContent(state, actions)
                // While this tab fades out, the state already describes the next one.
                tab != state.tab -> Box(Modifier.fillMaxSize())
                else -> ServerListContent(state, actions, emptyTab = tab)
            }
        }
    }
}

@Composable
internal fun ServerDetailContent(place: ServerPlace.Detail, state: MusicServersUiState, actions: ServerActions) {
    val list = state.lists[place.listKey] ?: ServerListState()
    ServerEntries(
        list = list,
        state = state,
        actions = actions,
        emptyMessage = "No songs here",
        emptyHint = null,
        header = { DetailHeader(place, list.songs, actions) },
    ) { if (place.kind == ServerPlace.Detail.Kind.ARTIST) ServerArtistContent(place, list, state, actions) else RowList(list, state, actions, it) }
}

@Composable
private fun ServerListContent(state: MusicServersUiState, actions: ServerActions, emptyTab: ServerTab) {
    ServerEntries(
        list = state.list,
        state = state,
        actions = actions,
        emptyMessage = when (emptyTab) {
            ServerTab.ALBUMS -> "No albums yet"
            ServerTab.ARTISTS -> "No artists yet"
            ServerTab.PLAYLISTS -> "No playlists yet"
            ServerTab.SONGS -> "No songs to list"
        },
        emptyHint = when (emptyTab) {
            ServerTab.PLAYLISTS -> "Playlists you make on the server show up here."
            ServerTab.SONGS -> "Some servers don't list every song. Search finds them, and so do the albums."
            else -> "Music shows up here once the server has scanned it."
        },
        header = null,
    )
}

@Composable
private fun ServerEntries(
    list: ServerListState,
    state: MusicServersUiState,
    actions: ServerActions,
    emptyMessage: String,
    emptyHint: String?,
    header: (@Composable () -> Unit)?,
    content: @Composable ((@Composable () -> Unit)?) -> Unit = { shownHeader ->
        val first = list.entries.first()
        if (first is ServerEntry.Album || first is ServerEntry.Artist) TileGrid(list, actions) else RowList(list, state, actions, shownHeader)
    },
) {
    val problem = list.problem
    when {
        list.entries.isEmpty() && list.loading -> Loading()
        list.entries.isEmpty() && problem != null -> Failure(problem, state.server, actions, actions.onRetry)
        // Scrollable, so pulling down asks the server again.
        list.entries.isEmpty() -> InamiEmptyState(
            message = emptyMessage,
            hint = emptyHint,
            icon = Icons.Rounded.MusicNote,
            modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
        )
        else -> content(header)
    }
}

@Composable
private fun TileGrid(list: ServerListState, actions: ServerActions) {
    val gridState = rememberLazyGridState()
    val nearEnd by remember {
        derivedStateOf { gridState.layoutInfo.run { (visibleItemsInfo.lastOrNull()?.index ?: 0) >= totalItemsCount - LOAD_AHEAD } }
    }
    LaunchedEffect(nearEnd, list.nextOffset) { if (nearEnd) actions.onLoadMore() }
    LazyVerticalGrid(
        columns = GridCells.Adaptive(minSize = 148.dp),
        state = gridState,
        contentPadding = ListPadding,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp),
        modifier = Modifier.fillMaxSize(),
    ) {
        items(list.entries, key = ServerEntry::key, contentType = { it::class }) { entry ->
            when (entry) {
                is ServerEntry.Album -> AlbumCover(entry.album, actions)
                is ServerEntry.Artist -> ArtistCover(entry.artist, actions)
                else -> Unit
            }
        }
        if (list.nextOffset != null) item(key = "more", span = { GridItemSpan(maxLineSpan) }) { MoreFooter(list.problem, actions.onRetry) }
    }
}

@Composable
internal fun AlbumCover(album: ServerAlbum, actions: ServerActions, modifier: Modifier = Modifier) {
    CaptionedCoverTile(
        artwork = album.coverUri,
        title = album.name,
        subtitle = album.artist.ifEmpty { null },
        circle = false,
        onClick = { actions.onOpenAlbum(album) },
        onLongClick = { actions.onOpenAlbum(album) },
        modifier = modifier,
    )
}

@Composable
private fun ArtistCover(artist: ServerArtist, actions: ServerActions, modifier: Modifier = Modifier) {
    CaptionedCoverTile(
        artwork = artist.coverUri,
        title = artist.name,
        subtitle = artist.albumCount.takeIf { it > 0 }?.let { if (it == 1) "1 album" else "$it albums" },
        circle = true,
        onClick = { actions.onOpenArtist(artist) },
        onLongClick = { actions.onOpenArtist(artist) },
        modifier = modifier,
        fallbackIcon = {
            DefaultArtworkFallback(icon = Icons.Rounded.Person, iconSize = 48.dp)
        },
    )
}

@Composable
private fun RowList(
    list: ServerListState,
    state: MusicServersUiState,
    actions: ServerActions,
    header: (@Composable () -> Unit)?,
) {
    val listState = rememberLazyListState()
    val nearEnd by remember {
        derivedStateOf { listState.layoutInfo.run { (visibleItemsInfo.lastOrNull()?.index ?: 0) >= totalItemsCount - LOAD_AHEAD } }
    }
    LaunchedEffect(nearEnd, list.nextOffset) { if (nearEnd) actions.onLoadMore() }
    val songs = remember(list.entries) { list.songs }
    CenteredList {
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize().widthIn(max = ContentMaxWidth),
            contentPadding = ListPadding,
            verticalArrangement = Arrangement.spacedBy(SegmentedListDefaults.Gap),
        ) {
            if (header != null) item(key = "header", contentType = "header") { header() }
            itemsIndexed(list.entries, key = { _, entry -> entry.key }, contentType = { _, entry -> entry::class }) { index, entry ->
                when (entry) {
                    is ServerEntry.Song -> SongRow(entry.song, index, list.entries.size, state, { actions.onPlay(songs, index) }, actions.onSongMore)
                    is ServerEntry.Playlist -> PlaylistRow(entry.playlist, index, list.entries.size, actions)
                    else -> Unit
                }
            }
            if (list.nextOffset != null) item(key = "more") { MoreFooter(list.problem, actions.onRetry) }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun SongRow(
    song: ServerSong,
    index: Int,
    count: Int,
    state: MusicServersUiState,
    onPlay: () -> Unit,
    onMore: (ServerSong) -> Unit,
) {
    val playing = state.playingId == song.uri.hashCode().toLong()
    val details = remember(song) { listOf(song.artist, song.album).filter(String::isNotBlank).joinToString(" · ") }
    val colors = MaterialTheme.colorScheme
    SegmentedListItem(
        index = index,
        count = count,
        onClick = onPlay,
        onClickLabel = "Play",
        onLongClick = { onMore(song) },
        onLongClickLabel = "More",
        containerColor = if (playing) colors.secondaryContainer else colors.surfaceContainer,
    ) {
        Box(Modifier.size(48.dp)) {
            RowCover(song.coverUri)
            if (playing) NowPlayingArtworkOverlay(state.isPlaying, InamiArtworkShapes.thumbnail, Modifier.size(48.dp))
        }
        RowTexts(song.title, details, Modifier.weight(1f), titleColor = if (playing) colors.primary else colors.onSurface)
        InamiTooltip("More for ${song.title}") {
            IconButton(onClick = { onMore(song) }, shapes = IconButtonDefaults.shapes()) {
                Icon(Icons.Rounded.MoreVert, contentDescription = "More for ${song.title}")
            }
        }
    }
}

@Composable
private fun PlaylistRow(playlist: ServerPlaylist, index: Int, count: Int, actions: ServerActions) {
    SegmentedListItem(index = index, count = count, onClick = { actions.onOpenPlaylist(playlist) }, onClickLabel = "Open") {
        RowCover(playlist.coverUri) { PlaylistArtworkFallback() }
        RowTexts(playlist.name, songCount(playlist.songCount), Modifier.weight(1f))
    }
}

@Composable
private fun RowCover(
    model: String?,
    fallback: @Composable () -> Unit = { DefaultArtworkFallback(iconSize = 24.dp) },
) {
    ArtworkImage(
        model = model,
        contentDescription = null,
        shape = InamiArtworkShapes.thumbnail,
        modifier = Modifier.size(48.dp),
        fallbackIcon = fallback,
    )
}

@Composable
private fun RowTexts(
    title: String,
    details: String,
    modifier: Modifier = Modifier,
    titleColor: androidx.compose.ui.graphics.Color = MaterialTheme.colorScheme.onSurface,
    detailsColor: androidx.compose.ui.graphics.Color = MaterialTheme.colorScheme.onSurfaceVariant,
) {
    Column(modifier) {
        Text(title, style = MaterialTheme.typography.bodyLarge, color = titleColor, maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (details.isNotEmpty()) {
            Text(details, style = MaterialTheme.typography.bodyMedium, color = detailsColor, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun DetailHeader(place: ServerPlace.Detail, songs: List<ServerSong>, actions: ServerActions) {
    Column(Modifier.fillMaxWidth().padding(bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
            ArtworkImage(
                model = place.coverUri,
                contentDescription = null,
                shape = InamiArtworkShapes.hero,
                modifier = Modifier.size(128.dp),
            )
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(songCount(songs.size), style = MaterialTheme.typography.headlineSmallEmphasized)
                Text(
                    remember(songs) { playingTime(songs) },
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        CollectionButtons(songs, actions)
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun CollectionButtons(songs: List<ServerSong>, actions: ServerActions) {
    val haptic = LocalHapticController.current
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        Button(
            onClick = {
                haptic.microDialPrecision()
                actions.onPlay(songs, 0)
            },
            shapes = ButtonDefaults.shapes(),
            modifier = Modifier.weight(1f),
        ) {
            Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(ButtonDefaults.IconSize))
            Spacer(Modifier.width(ButtonDefaults.IconSpacing))
            Text("Play")
        }
        FilledTonalButton(
            onClick = {
                haptic.screenTransition()
                actions.onShuffle(songs)
            },
            shapes = ButtonDefaults.shapes(),
            modifier = Modifier.weight(1f),
        ) {
            Icon(Icons.Rounded.Shuffle, contentDescription = null, modifier = Modifier.size(ButtonDefaults.IconSize))
            Spacer(Modifier.width(ButtonDefaults.IconSpacing))
            Text("Shuffle")
        }
        InamiTooltip("Save all to this device") {
            FilledTonalIconButton(
                onClick = {
                    haptic.quickClick()
                    actions.onDownload(songs)
                },
                shapes = IconButtonDefaults.shapes(),
            ) {
                Icon(Icons.Rounded.SaveAlt, contentDescription = "Save all to this device")
            }
        }
    }
}

@Composable
private fun SearchContent(state: MusicServersUiState, actions: ServerActions) {
    when (val search = state.search) {
        ServerSearch.Off -> Box(Modifier.fillMaxSize())
        ServerSearch.Loading -> Loading()
        is ServerSearch.Failed -> Failure(search.problem, state.server, actions, actions.onRetrySearch)
        is ServerSearch.Results -> if (search.result.isEmpty) {
            InamiEmptyState(
                message = "Nothing found",
                hint = "Check the spelling, or try fewer words.",
                icon = Icons.Rounded.SearchOff,
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            SearchResults(search.result, state, actions)
        }
    }
}

@Composable
private fun SearchResults(result: ServerSearchResult, state: MusicServersUiState, actions: ServerActions) {
    CenteredList {
        LazyColumn(
            modifier = Modifier.fillMaxSize().widthIn(max = ContentMaxWidth),
            contentPadding = ListPadding,
            verticalArrangement = Arrangement.spacedBy(SegmentedListDefaults.Gap),
        ) {
            coverShelf("Artists", result.artists, ServerArtist::id) { ArtistCover(it, actions, Modifier.width(112.dp)) }
            coverShelf("Albums", result.albums, ServerAlbum::id) { AlbumCover(it, actions, Modifier.width(136.dp)) }
            if (result.songs.isNotEmpty()) {
                item(key = "songs-title", contentType = "title") { SegmentedListHeader("Songs") }
                itemsIndexed(result.songs, key = { index, song -> "song:$index:${song.id}" }, contentType = { _, _ -> "song" }) { index, song ->
                    SongRow(song, index, result.songs.size, state, { actions.onPlay(result.songs, index) }, actions.onSongMore)
                }
            }
        }
    }
}

internal fun <T : Any> LazyListScope.coverShelf(title: String, entries: List<T>, key: (T) -> String, cover: @Composable (T) -> Unit) {
    if (entries.isEmpty()) return
    item(key = "$title-title", contentType = "title") { SegmentedListHeader(title) }
    item(key = "$title-shelf", contentType = "shelf") {
        androidx.compose.foundation.lazy.LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            items(entries.distinctBy(key), key = key) { cover(it) }
        }
    }
}

@Composable
private fun Failure(problem: ServerProblem, server: MusicServer?, actions: ServerActions, onRetry: () -> Unit) {
    val signInAgain = problem.failure == MusicServerFailure.SIGN_IN_AGAIN && server != null
    InamiErrorState(
        message = problem.message,
        actionLabel = if (signInAgain) "Sign in" else "Try again",
        onAction = { if (signInAgain) actions.onSignInAgain(server) else onRetry() },
        modifier = Modifier.fillMaxSize(),
    )
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun MoreFooter(problem: ServerProblem?, onRetry: () -> Unit) {
    Column(Modifier.fillMaxWidth().padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        if (problem == null) {
            LoadingIndicator()
        } else {
            Text(problem.message, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            TextButton(onClick = onRetry, shapes = ButtonDefaults.shapes()) { Text("Try again") }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun Loading() {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { LoadingIndicator() }
}

@Composable
internal fun CenteredList(content: @Composable () -> Unit) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) { content() }
}

internal fun playingTime(songs: List<ServerSong>): String {
    val minutes = ((songs.sumOf(ServerSong::durationMs) + 30_000) / 60_000).coerceAtLeast(1)
    return if (minutes < 60) "$minutes min" else "${minutes / 60} h ${minutes % 60} min"
}

internal fun songCount(count: Int): String = if (count == 1) "1 song" else "$count songs"

private const val LOAD_AHEAD = 24
internal val ContentMaxWidth = 720.dp
internal val ListPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 32.dp)
