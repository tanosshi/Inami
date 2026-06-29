package com.tanos.inami.feature.shell.uipresets

import androidx.compose.foundation.clickable
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items as gridItems
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Sort
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.res.painterResource
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tanos.inami.designsystem.component.ArtworkImage
import com.tanos.inami.feature.library.browse.LibraryViewModel
import com.tanos.inami.feature.library.model.UiState
import com.tanos.inami.feature.library.playlist.PlaylistViewModel
import com.tanos.inami.feature.library.playlist.YouTubeMusicPlaylistContent
import com.tanos.inami.data.YouTubeMusicConnection
import com.tanos.inami.feature.shell.LibraryHandoffViewModel
import com.tanos.inami.feature.shell.ArtistDetailViewModel
import com.tanos.inami.feature.shell.AlbumMissingViewModel
import com.tanos.inami.feature.shell.R
import com.tanos.inami.feature.shell.nav.AlbumDetail
import com.tanos.inami.feature.shell.nav.ArtistDetail
import com.tanos.inami.feature.shell.nav.PlaylistDetail
import kotlinx.coroutines.launch


@Composable
fun SamsungTracksContent(
    contentPadding: PaddingValues = PaddingValues(),
    libraryViewModel: LibraryViewModel = hiltViewModel(),
    handoff: LibraryHandoffViewModel = hiltViewModel(),
) {
    val tracks by libraryViewModel.tracks.collectAsStateWithLifecycle()
    val songs = (tracks as? UiState.Content)?.data.orEmpty()
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()

    Column(Modifier.fillMaxSize().padding(contentPadding)) {
        SamsungSortRow(
            trailing = {
                SamsungShufflePlayCluster(
                    onShuffle = { songs.randomOrNull()?.let { handoff.playSong(it.id) } },
                    onPlay = { songs.firstOrNull()?.let { handoff.playSong(it.id) } },
                )
            },
        )
        Row(Modifier.fillMaxSize()) {
            LazyColumn(state = listState, modifier = Modifier.weight(1f)) {
                items(songs, key = { it.id }) { song ->
                    SamsungListRow(
                        title = song.title,
                        subtitle = song.artist,
                        artworkUri = song.artworkUri,
                        onClick = { handoff.playSong(song.id) },
                    )
                }
            }
            AlphabetIndexStrip(
                onLetter = { letter ->
                    val index = songs.indexOfFirst {
                        it.title.firstOrNull()?.uppercaseChar() == letter
                    }
                    if (index >= 0) scope.launch { listState.scrollToItem(index) }
                },
            )
        }
    }
}

@Composable
fun SamsungFoldersContent(
    contentPadding: PaddingValues = PaddingValues(),
    libraryViewModel: LibraryViewModel = hiltViewModel(),
) {
    val foldersState by libraryViewModel.folders.collectAsStateWithLifecycle()
    val folders = (foldersState as? UiState.Content)?.data.orEmpty()
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()

    Column(Modifier.fillMaxSize().padding(contentPadding)) {
        SamsungSortRow()
        Row(Modifier.fillMaxSize()) {
            LazyColumn(state = listState, modifier = Modifier.weight(1f)) {
                items(folders, key = { it.path }) { folder ->
                    SamsungListRow(
                        title = folder.displayName,
                        subtitle = folder.path,
                        artworkUri = null,
                        onClick = {},
                    )
                }
            }
            AlphabetIndexStrip(
                onLetter = { letter ->
                    val index = folders.indexOfFirst { it.displayName.startsWith(letter, ignoreCase = true) }
                    if (index >= 0) scope.launch { listState.animateScrollToItem(index) }
                },
            )
        }
    }
}

@Composable
fun SamsungPlaylistsContent(
    onOpenPlaylist: (Long) -> Unit,
    onOpenSmartPlaylist: (Long) -> Unit,
    contentPadding: PaddingValues = PaddingValues(),
    playlistViewModel: PlaylistViewModel = hiltViewModel(),
    libraryViewModel: LibraryViewModel = hiltViewModel(),
) {
    val playlistsState by playlistViewModel.playlists.collectAsStateWithLifecycle()
    val youtubeMusicConnection by playlistViewModel.youtubeMusicConnection.collectAsStateWithLifecycle()
    val youtubeMusicDetail by playlistViewModel.youtubeMusicDetail.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) { playlistViewModel.refreshYouTubeMusic() }
    youtubeMusicDetail.playlist?.let { playlist ->
        YouTubeMusicPlaylistContent(
            playlist = playlist,
            state = youtubeMusicDetail,
            onBack = playlistViewModel::closeYouTubeMusicPlaylist,
            onPlay = playlistViewModel::playYouTubeMusicTrack,
            onRetry = { playlistViewModel.openYouTubeMusicPlaylist(playlist) },
            modifier = Modifier.fillMaxSize(),
        )
        return
    }
    val youtubeMusicPlaylists =
        (youtubeMusicConnection as? YouTubeMusicConnection.Connected)?.library?.playlists.orEmpty()
    val tracksState by libraryViewModel.tracks.collectAsStateWithLifecycle()
    val playlists = (playlistsState as? UiState.Content)?.data.orEmpty()
    val tracks = (tracksState as? UiState.Content)?.data.orEmpty()
    val trackCount = tracks.size
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()

    val headerCount = 3
    Box(Modifier.fillMaxSize().padding(contentPadding)) {
        LazyColumn(state = listState, modifier = Modifier.fillMaxSize()) {
            item { SamsungSortRow() }
            item {
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 19.dp),
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    val featured = listOf(
                        "Recently added" to tracks.getOrNull(0)?.artworkUri,
                        "Most played" to tracks.getOrNull(1)?.artworkUri,
                        "Recently played" to tracks.getOrNull(2)?.artworkUri,
                    )
                    items(featured, key = { it.first }) { (title, artworkUri) ->
                        Column(
                            modifier = Modifier.width(136.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            ArtworkImage(
                                model = artworkUri,
                                contentDescription = title,
                                modifier = Modifier.size(136.dp),
                                shape = RoundedCornerShape(20.dp),
                            )
                            Text(
                                text = title,
                                style = MaterialTheme.typography.bodyLarge.copy(
                                    fontSize = 15.sp,
                                    lineHeight = 19.sp,
                                ),
                                textAlign = TextAlign.Center,
                                modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = "$trackCount ${if (trackCount == 1) "track" else "tracks"}",
                                style = MaterialTheme.typography.bodySmall.copy(
                                    fontSize = 13.sp,
                                    lineHeight = 17.sp,
                                ),
                                color = Color(0xFF99999E),
                                textAlign = TextAlign.Center,
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    }
                }
            }
            item { Spacer(Modifier.height(24.dp)) }
            items(youtubeMusicPlaylists, key = { "ytm-${it.id}" }) { playlist ->
                SamsungPlaylistRow(
                    title = playlist.title,
                    trackCount = playlist.trackCount ?: 0,
                    artworkUris = listOfNotNull(playlist.thumbnailUrl),
                    onClick = {
                        playlistViewModel.openYouTubeMusicPlaylistAsLocalDetail(
                            playlist = playlist,
                            onOpenPlaylist = onOpenPlaylist,
                        )
                    },
                )
            }
            items(playlists, key = { it.id }) { playlist ->
                SamsungPlaylistRow(
                    title = playlist.name,
                    trackCount = playlist.trackCount,
                    artworkUris = playlist.artworkUris,
                    onClick = {
                        if (playlist.isSmart) {
                            onOpenSmartPlaylist(playlist.id)
                        } else {
                            onOpenPlaylist(playlist.id)
                        }
                    },
                )
            }
            if (playlists.isEmpty() && youtubeMusicPlaylists.isEmpty()) {
                item {
                    Text(
                        text = "No playlists yet.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(16.dp),
                    )
                }
            }
        }
        AlphabetIndexStrip(
            modifier = Modifier.align(Alignment.TopEnd).padding(top = 246.dp),
            width = 34.dp,
            onLetter = { letter ->
                val index = playlists.indexOfFirst {
                    it.name.firstOrNull()?.uppercaseChar() == letter
                }
                if (index >= 0) scope.launch { listState.scrollToItem(index + headerCount) }
            },
        )
    }
}

@Composable
fun SamsungArtistsContent(
    onOpenArtist: (String) -> Unit,
    contentPadding: PaddingValues = PaddingValues(),
    libraryViewModel: LibraryViewModel = hiltViewModel(),
) {
    val artistsState by libraryViewModel.artists.collectAsStateWithLifecycle()
    val artists = (artistsState as? UiState.Content)?.data.orEmpty()
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()

    Column(Modifier.fillMaxSize().padding(contentPadding)) {
        SamsungSortRow()
        Row(Modifier.fillMaxSize()) {
            LazyColumn(state = listState, modifier = Modifier.weight(1f)) {
                items(artists, key = { it.id }) { artist ->
                    SamsungListRow(
                        title = artist.name,
                        subtitle = "${artist.albumCount} album | ${artist.trackCount} " +
                            if (artist.trackCount == 1) "track" else "tracks",
                        artworkUri = artist.imageUri,
                        onClick = { onOpenArtist(artist.id.toString()) },
                    )
                }
            }
            AlphabetIndexStrip(
                onLetter = { letter ->
                    val index = artists.indexOfFirst {
                        it.name.firstOrNull()?.uppercaseChar() == letter
                    }
                    if (index >= 0) scope.launch { listState.scrollToItem(index) }
                },
            )
        }
    }
}

@Composable
fun SamsungGenresContent(
    contentPadding: PaddingValues = PaddingValues(),
    libraryViewModel: LibraryViewModel = hiltViewModel(),
) {
    val genresState by libraryViewModel.genres.collectAsStateWithLifecycle()
    val genres = (genresState as? UiState.Content)?.data.orEmpty()
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()

    Column(Modifier.fillMaxSize().padding(contentPadding)) {
        SamsungSortRow()
        Row(Modifier.fillMaxSize()) {
            LazyColumn(state = listState, modifier = Modifier.weight(1f)) {
                items(genres, key = { it.id }) { genre ->
                    SamsungListRow(
                        title = genre.name,
                        subtitle = "${genre.trackCount} " +
                            if (genre.trackCount == 1) "track" else "tracks",
                        artworkUri = null,
                        onClick = {},
                    )
                }
            }
            AlphabetIndexStrip(
                onLetter = { letter ->
                    val index = genres.indexOfFirst {
                        it.name.firstOrNull()?.uppercaseChar() == letter
                    }
                    if (index >= 0) scope.launch { listState.scrollToItem(index) }
                },
            )
        }
    }
}

@Composable
fun SamsungAlbumsContent(
    onOpenAlbum: (Long) -> Unit,
    contentPadding: PaddingValues = PaddingValues(),
    libraryViewModel: LibraryViewModel = hiltViewModel(),
) {
    val albumsState by libraryViewModel.albums.collectAsStateWithLifecycle()
    val albums = (albumsState as? UiState.Content)?.data.orEmpty()

    Column(Modifier.fillMaxSize().padding(contentPadding)) {
        SamsungSortRow()
        LazyVerticalGrid(
            columns = GridCells.Fixed(2),
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 18.dp),
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            gridItems(albums, key = { it.id }) { album ->
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onOpenAlbum(album.id) },
                ) {
                    ArtworkImage(
                        model = album.artworkUri,
                        contentDescription = album.name,
                        modifier = Modifier.fillMaxWidth().aspectRatio(1f),
                        shape = RoundedCornerShape(12.dp),
                    )
                    Text(
                        text = album.name,
                        style = MaterialTheme.typography.bodyLarge.copy(
                            fontSize = 15.sp,
                            lineHeight = 19.sp,
                        ),
                        color = Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(top = 8.dp),
                    )
                    Text(
                        text = album.artistName,
                        style = MaterialTheme.typography.bodySmall.copy(
                            fontSize = 12.sp,
                            lineHeight = 16.sp,
                        ),
                        color = Color.White.copy(alpha = 0.55f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

@Composable
fun SamsungAlbumDetailContent(
    key: AlbumDetail,
    onNavigateUp: () -> Unit,
    contentPadding: PaddingValues = PaddingValues(),
    libraryViewModel: LibraryViewModel = hiltViewModel(),
    handoff: LibraryHandoffViewModel = hiltViewModel(),
    missingViewModel: AlbumMissingViewModel = hiltViewModel(),
) {
    val albumId = key.albumId.toLongOrNull()
    val albumsState by libraryViewModel.albums.collectAsStateWithLifecycle()
    val tracksState by libraryViewModel.tracks.collectAsStateWithLifecycle()
    val album = (albumsState as? UiState.Content)?.data?.firstOrNull { it.id == albumId }
    val tracks = (tracksState as? UiState.Content)?.data.orEmpty()
    val songs = remember(tracks, album?.name) {
        tracks.filter { album != null && it.album == album.name }
    }
    val missingState by missingViewModel.state.collectAsStateWithLifecycle()
    LaunchedEffect(album?.artistName, album?.name, songs) {
        val current = album ?: return@LaunchedEffect
        missingViewModel.load(current.artistName, current.name, songs.map { it.title })
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = contentPadding.calculateBottomPadding()),
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth().height(56.dp).padding(horizontal = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = onNavigateUp) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                }
                Spacer(Modifier.weight(1f))
                IconButton(onClick = {}) {
                    Icon(Icons.Filled.FavoriteBorder, contentDescription = "Favourite")
                }
                IconButton(onClick = {}) {
                    Icon(Icons.Filled.Search, contentDescription = "Search")
                }
                IconButton(onClick = {}) {
                    Icon(Icons.Filled.MoreVert, contentDescription = "More")
                }
            }
        }
        item {
            Column(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                ArtworkImage(
                    model = album?.artworkUri,
                    contentDescription = album?.name,
                    modifier = Modifier.size(196.dp),
                    shape = RoundedCornerShape(18.dp),
                )
                Text(
                    text = album?.name ?: "Album",
                    style = MaterialTheme.typography.headlineSmall.copy(
                        fontSize = 25.sp,
                        lineHeight = 31.sp,
                    ),
                    fontWeight = FontWeight.Bold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 16.dp),
                )
                Text(
                    text = listOfNotNull(
                        album?.artistName,
                        album?.year?.takeIf { it > 0 }?.toString(),
                        "${songs.size} tracks",
                    ).joinToString("  |  "),
                    style = MaterialTheme.typography.bodyMedium,
                    color = Color.White.copy(alpha = 0.58f),
                    modifier = Modifier.padding(top = 5.dp),
                )
                Row(
                    modifier = Modifier.fillMaxWidth().padding(top = 18.dp, bottom = 10.dp),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    FilledIconButton(
                        onClick = { songs.randomOrNull()?.let { handoff.playSong(it.id) } },
                        modifier = Modifier.size(44.dp),
                        colors = IconButtonDefaults.filledIconButtonColors(
                            containerColor = Color(0xFF2A2A2D),
                            contentColor = Color.White,
                        ),
                    ) {
                        Icon(Icons.Filled.Shuffle, contentDescription = "Shuffle", modifier = Modifier.size(22.dp))
                    }
                    Spacer(Modifier.width(12.dp))
                    FilledIconButton(
                        onClick = { albumId?.let(handoff::playAlbum) },
                        modifier = Modifier.size(44.dp),
                        colors = IconButtonDefaults.filledIconButtonColors(
                            containerColor = Color.White,
                            contentColor = Color.Black,
                        ),
                    ) {
                        Icon(Icons.Filled.PlayArrow, contentDescription = "Play album", modifier = Modifier.size(24.dp))
                    }
                }
            }
        }
        items(songs, key = { it.id }) { song ->
            SamsungListRow(
                title = song.title,
                subtitle = song.artist,
                artworkUri = song.artworkUri,
                onClick = { handoff.playSong(song.id) },
            )
        }
        if (missingState.isLoading) {
            item(key = "missing-loading") {
                Row(
                    modifier = Modifier.fillMaxWidth().animateItem().padding(horizontal = 20.dp, vertical = 18.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(20.dp),
                        strokeWidth = 2.dp,
                        color = Color.White,
                    )
                    Text("Checking for missing tracks…", color = Color(0xFF99999E))
                }
            }
        }
        if (missingState.tracks.isNotEmpty()) {
            item {
                Column(Modifier.fillMaxWidth().animateItem().padding(top = 12.dp)) {
                    HorizontalDivider(color = Color(0xFF3A3A3D), modifier = Modifier.padding(horizontal = 16.dp))
                    Text(
                        "Missing",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = Color(0xFF99999E),
                        modifier = Modifier.padding(horizontal = 20.dp, vertical = 14.dp),
                    )
                }
            }
            items(missingState.tracks, key = { "missing:${it.trackNumber}:${it.title}" }) { track ->
                Box(Modifier.animateItem()) {
                    SamsungListRow(
                        title = track.title,
                        subtitle = track.artist,
                        artworkUri = album?.artworkUri,
                        onClick = { missingViewModel.play(track) },
                    )
                }
            }
        }
    }
}

@Composable
private fun SamsungSortRow(
    label: String = "Name",
    trailing: (@Composable () -> Unit)? = null,
) {
    Row(
        modifier = Modifier.fillMaxWidth().height(58.dp).padding(start = 18.dp, end = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = Icons.AutoMirrored.Filled.Sort,
            contentDescription = null,
            tint = Color.White,
            modifier = Modifier.size(24.dp),
        )
        Text(
            text = label,
            style = MaterialTheme.typography.bodyLarge.copy(fontSize = 15.sp),
            fontWeight = FontWeight.SemiBold,
            color = Color(0xFF99999E),
            modifier = Modifier.padding(start = 8.dp).weight(1f),
        )
        trailing?.invoke()
    }
}

@Composable
private fun SamsungShufflePlayCluster(onShuffle: () -> Unit, onPlay: () -> Unit) {
    val chipColors = IconButtonDefaults.filledIconButtonColors(
        containerColor = Color(0xFF2D2D30),
        contentColor = Color.White,
    )
    FilledIconButton(onClick = onShuffle, modifier = Modifier.size(34.dp), colors = chipColors) {
        Icon(Icons.Filled.Shuffle, contentDescription = "Shuffle", modifier = Modifier.size(18.dp))
    }
    Spacer(Modifier.width(14.dp))
    FilledIconButton(onClick = onPlay, modifier = Modifier.size(34.dp), colors = chipColors) {
        Icon(Icons.Filled.PlayArrow, contentDescription = "Play all", modifier = Modifier.size(20.dp))
    }
}

@Composable
private fun AlphabetIndexStrip(
    onLetter: (Char) -> Unit,
    modifier: Modifier = Modifier,
    width: Dp = 30.dp,
) {
    Box(
        modifier = modifier
            .fillMaxHeight()
            .width(width)
            .padding(vertical = 8.dp),
        contentAlignment = Alignment.Center,
    ) {
        Surface(
            modifier = Modifier.fillMaxHeight().width(22.dp),
            shape = RoundedCornerShape(11.dp),
            color = Color(0xFF333333),
        ) {
            Column(
                modifier = Modifier.fillMaxHeight(),
                verticalArrangement = Arrangement.SpaceEvenly,
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                ('A'..'Z').forEach { letter ->
                    Box(
                        modifier = Modifier.clickable { onLetter(letter) },
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = letter.toString(),
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp),
                            color = Color(0xFF99999E),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SamsungPlaylistRow(
    title: String,
    trackCount: Int,
    artworkUris: List<String>,
    onClick: () -> Unit,
) {
    Column(modifier = Modifier.padding(end = 28.dp)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(53.dp)
                .clickable(onClick = onClick)
                .padding(start = 17.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            PlaylistArtworkCollage(
                artworkUris = artworkUris,
                modifier = Modifier.size(45.dp),
                shape = RoundedCornerShape(8.dp),
            )
            Spacer(Modifier.width(15.dp))
            Text(
                text = title,
                style = MaterialTheme.typography.bodyLarge.copy(
                    fontSize = 16.sp,
                    lineHeight = 20.sp,
                ),
                color = Color(0xFFFAFAFF),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Text(
                text = "$trackCount ${if (trackCount == 1) "track" else "tracks"}",
                style = MaterialTheme.typography.bodySmall.copy(
                    fontSize = 13.sp,
                    lineHeight = 17.sp,
                ),
                color = Color(0xFF99999E),
                modifier = Modifier.padding(end = 20.dp),
            )
        }
        HorizontalDivider(
            modifier = Modifier.padding(start = 77.dp),
            color = Color(0xFF3A3A3D),
        )
    }
}

@Composable
private fun SamsungListRow(
    title: String,
    subtitle: String,
    onClick: () -> Unit,
    artworkUri: String? = null,
    artworkUris: List<String> = emptyList(),
) {
    Column {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(70.dp)
                .clickable(onClick = onClick)
                .padding(start = 18.dp, end = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (artworkUris.isNotEmpty()) {
                PlaylistArtworkCollage(
                    artworkUris = artworkUris,
                    modifier = Modifier.size(48.dp),
                    shape = RoundedCornerShape(8.dp),
                )
            } else {
                ArtworkImage(
                    model = artworkUri,
                    contentDescription = null,
                    modifier = Modifier.size(48.dp),
                    shape = RoundedCornerShape(11.dp),
                )
            }
            Spacer(Modifier.width(16.dp))
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.Center,
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.bodyLarge.copy(
                        fontSize = 16.sp,
                        lineHeight = 20.sp,
                    ),
                    color = Color(0xFFFAFAFF),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall.copy(
                        fontSize = 13.sp,
                        lineHeight = 17.sp,
                    ),
                    color = Color(0xFF99999E),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Icon(
                Icons.Filled.MoreVert,
                contentDescription = null,
                tint = Color(0xFF99999E),
                modifier = Modifier.size(20.dp),
            )
        }
        HorizontalDivider(
            modifier = Modifier.padding(start = 82.dp, end = 0.dp),
            color = Color(0xFF3A3A3D),
        )
    }
}

@Composable
fun SamsungArtistDetailContent(
    key: ArtistDetail,
    onNavigateUp: () -> Unit,
    onOpenAlbum: (Long) -> Unit,
    contentPadding: PaddingValues = PaddingValues(),
    libraryViewModel: LibraryViewModel = hiltViewModel(),
    handoff: LibraryHandoffViewModel = hiltViewModel(),
    artistDetailViewModel: ArtistDetailViewModel = hiltViewModel(),
) {
    val artistId = key.artistId.toLongOrNull()
    val artistsState by libraryViewModel.artists.collectAsStateWithLifecycle()
    val tracksState by libraryViewModel.tracks.collectAsStateWithLifecycle()
    val albumsState by libraryViewModel.albums.collectAsStateWithLifecycle()
    val onlineState by artistDetailViewModel.state.collectAsStateWithLifecycle()
    val artist = (artistsState as? UiState.Content)?.data?.firstOrNull { it.id == artistId }
    val artistName = artist?.name ?: key.artistName
    val tracks = (tracksState as? UiState.Content)?.data.orEmpty()
    val songs = remember(tracks, artistName) {
        tracks.filter { artistName != null && it.artist.equals(artistName, ignoreCase = true) }
    }
    val allAlbums = (albumsState as? UiState.Content)?.data.orEmpty()
    val albums = remember(allAlbums, artistId, artist?.name) {
        allAlbums.filter { artist != null && (it.artistId == artistId || it.artistName == artist.name) }
    }

    var selectedTab by remember { mutableStateOf(0) }

    LaunchedEffect(artistName) { artistName?.let(artistDetailViewModel::load) }
    LaunchedEffect(onlineState.settingsLoaded, onlineState.artistScreensEnabled) {
        if (onlineState.settingsLoaded && !onlineState.artistScreensEnabled) onNavigateUp()
    }
    if (!onlineState.settingsLoaded || !onlineState.artistScreensEnabled) return

    Column(Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier.fillMaxWidth().height(56.dp).padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onNavigateUp) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
            }
            Text(
                text = onlineState.displayName ?: artistName ?: "Artist",
                style = MaterialTheme.typography.titleLarge.copy(fontSize = 20.sp),
                fontWeight = FontWeight.Bold,
                color = Color.White,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f).padding(start = 4.dp),
            )
            IconButton(onClick = {}) {
                Icon(Icons.Filled.FavoriteBorder, contentDescription = "Favourite")
            }
            IconButton(onClick = {}) {
                Icon(Icons.Filled.Search, contentDescription = "Search")
            }
            IconButton(onClick = {}) {
                Icon(Icons.Filled.MoreVert, contentDescription = "More")
            }
        }
        SamsungSegmentedControl(
            labels = listOf("Track (${songs.size + onlineState.songs.size})", "Album (${albums.size})"),
            selected = selectedTab,
            onSelect = { selectedTab = it },
        )
        if (selectedTab == 0) {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(bottom = contentPadding.calculateBottomPadding()),
            ) {
                item {
                    SamsungSortRow(
                        trailing = {
                            SamsungShufflePlayCluster(
                                onShuffle = { artistDetailViewModel.playAll(songs, shuffle = true) },
                                onPlay = { artistDetailViewModel.playAll(songs) },
                            )
                        },
                    )
                }
                items(songs, key = { it.id }) { song ->
                    SamsungListRow(
                        title = song.title,
                        subtitle = song.album,
                        artworkUri = song.artworkUri,
                        onClick = { handoff.playSong(song.id) },
                    )
                }
                if (onlineState.songs.isNotEmpty()) {
                    item {
                        Text(
                            "Online songs",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 20.dp, vertical = 12.dp),
                        )
                    }
                    items(onlineState.songs, key = { "online:${it.backend}:${it.sourceId}" }) { track ->
                        SamsungListRow(
                            title = track.title,
                            subtitle = listOfNotNull(track.artist, track.backend.name.replace('_', ' ')).joinToString(" • "),
                            artworkUri = track.thumbnailUrl,
                            onClick = { artistDetailViewModel.play(track) },
                        )
                    }
                }
            }
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(bottom = contentPadding.calculateBottomPadding()),
            ) {
                items(albums, key = { it.id }) { album ->
                    SamsungListRow(
                        title = album.name,
                        subtitle = album.year?.takeIf { it > 0 }?.toString() ?: album.artistName,
                        artworkUri = album.artworkUri,
                        onClick = { onOpenAlbum(album.id) },
                    )
                }
            }
        }
    }
}

@Composable
private fun SamsungSegmentedControl(
    labels: List<String>,
    selected: Int,
    onSelect: (Int) -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        labels.forEachIndexed { index, label ->
            val active = index == selected
            Surface(
                modifier = Modifier.weight(1f).height(44.dp).clickable { onSelect(index) },
                shape = RoundedCornerShape(22.dp),
                color = if (active) Color(0xFF26262A) else Color.Transparent,
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Text(
                        text = label,
                        style = MaterialTheme.typography.bodyLarge.copy(fontSize = 15.sp),
                        fontWeight = if (active) FontWeight.Bold else FontWeight.Normal,
                        color = Color.White.copy(alpha = if (active) 1f else 0.6f),
                    )
                }
            }
        }
    }
}

@Composable
fun SamsungPlaylistDetailContent(
    key: PlaylistDetail,
    onNavigateUp: () -> Unit,
    contentPadding: PaddingValues = PaddingValues(),
    playlistViewModel: PlaylistViewModel = hiltViewModel(),
    handoff: LibraryHandoffViewModel = hiltViewModel(),
) {
    LaunchedEffect(key.id) { playlistViewModel.observeDetail(key.id) }
    val detail by playlistViewModel.detail.collectAsStateWithLifecycle()
    val playlist = detail.playlist
    val songs = detail.tracks

    Column(
        modifier = Modifier.fillMaxSize().background(Color.Black),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().height(326.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Row(
                modifier = Modifier.fillMaxWidth().statusBarsPadding().height(76.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(
                    onClick = onNavigateUp,
                    modifier = Modifier.padding(start = 13.dp).size(40.dp),
                ) {
                    Icon(
                        painter = painterResource(R.drawable.samsung_back),
                        contentDescription = "Back",
                        tint = Color.White,
                    )
                }
                Spacer(Modifier.weight(1f))
                IconButton(onClick = {}, modifier = Modifier.size(40.dp)) {
                    Icon(Icons.Filled.FavoriteBorder, contentDescription = "Favourite")
                }
                IconButton(onClick = {}, modifier = Modifier.size(40.dp)) {
                    Icon(Icons.Filled.Add, contentDescription = "Add tracks")
                }
                IconButton(
                    onClick = {},
                    modifier = Modifier.padding(end = 14.dp).size(40.dp),
                ) {
                    Icon(Icons.Filled.MoreVert, contentDescription = "More")
                }
            }
            PlaylistArtworkCollage(
                artworkUris = playlist?.artworkUris ?: songs.mapNotNull { it.artworkUri },
                modifier = Modifier.size(124.dp),
                shape = RoundedCornerShape(20.dp),
            )
            Text(
                text = playlist?.name ?: "Playlist",
                style = MaterialTheme.typography.headlineSmall.copy(
                    fontSize = 18.sp,
                    lineHeight = 24.sp,
                ),
                fontWeight = FontWeight.Normal,
                color = Color.White,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 16.dp, start = 24.dp, end = 24.dp),
            )
            Text(
                text = "${songs.size} ${if (songs.size == 1) "track" else "tracks"}",
                style = MaterialTheme.typography.bodyMedium.copy(fontSize = 13.sp),
                color = Color.White.copy(alpha = 0.72f),
                modifier = Modifier.padding(top = 5.dp),
            )
        }

        Surface(
            modifier = Modifier.fillMaxWidth().weight(1f),
            shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
            color = Color(0xFF17171A),
        ) {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(bottom = contentPadding.calculateBottomPadding()),
            ) {
                item {
                    SamsungSortRow(
                        label = "Custom",
                        trailing = {
                            SamsungShufflePlayCluster(
                                onShuffle = { songs.randomOrNull()?.let { handoff.playSong(it.id) } },
                                onPlay = { songs.firstOrNull()?.let { handoff.playSong(it.id) } },
                            )
                        },
                    )
                }
                items(songs, key = { it.id }) { song ->
                    SamsungListRow(
                        title = song.title,
                        subtitle = song.artist,
                        artworkUri = song.artworkUri,
                        onClick = { handoff.playSong(song.id) },
                    )
                }
            }
        }
    }
}
