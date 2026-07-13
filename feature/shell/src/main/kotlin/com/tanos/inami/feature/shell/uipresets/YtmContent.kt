package com.tanos.inami.feature.shell.uipresets

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.TrendingUp
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.EmojiEmotions
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.NewReleases
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tanos.inami.designsystem.component.ArtworkImage
import com.tanos.inami.feature.library.browse.LibraryViewModel
import com.tanos.inami.feature.library.model.UiState
import com.tanos.inami.feature.library.playlist.PlaylistViewModel
import com.tanos.inami.feature.library.playlist.CreatePlaylistDialog
import com.tanos.inami.feature.library.playlist.PlaylistImportStateDialog
import com.tanos.inami.feature.library.playlist.YouTubeMusicPlaylistContent
import com.tanos.inami.feature.library.playlist.YouTubeMusicPlaylistRow
import com.tanos.inami.data.YouTubeMusicConnection
import com.tanos.inami.feature.shell.LibraryHandoffViewModel

@Composable
fun YtmHomeContent(
    onOpenAlbum: (String) -> Unit,
    onOpenArtist: (String) -> Unit,
    onOpenPlaylist: (Long) -> Unit,
    contentPadding: PaddingValues = PaddingValues(),
    libraryViewModel: LibraryViewModel = hiltViewModel(),
    playlistViewModel: PlaylistViewModel = hiltViewModel(),
    handoff: LibraryHandoffViewModel = hiltViewModel(),
) {
    val tracksState by libraryViewModel.tracks.collectAsStateWithLifecycle()
    val albumsState by libraryViewModel.albums.collectAsStateWithLifecycle()
    val artistsState by libraryViewModel.artists.collectAsStateWithLifecycle()
    val playlistsState by playlistViewModel.playlists.collectAsStateWithLifecycle()

    val tracks = (tracksState as? UiState.Content)?.data.orEmpty()
    val albums = (albumsState as? UiState.Content)?.data.orEmpty()
    val artists = (artistsState as? UiState.Content)?.data.orEmpty()
    val playlists = (playlistsState as? UiState.Content)?.data.orEmpty()
    val quickPickColumns = remember(tracks) { tracks.take(16).chunked(4) }
    val listenAgain = remember(tracks) { tracks.drop(6).take(10) }
    val recommendedAlbums = remember(albums) { albums.take(10) }
    val recommendedArtists = remember(artists) { artists.take(10) }
    val recommendedPlaylists = remember(playlists) { playlists.take(10) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = contentPadding,
    ) {
        item {
            LazyRow(
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(listOf("Podcasts", "Relax", "Energize", "Party")) { label ->
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    ) {
                        Text(
                            text = label,
                            style = MaterialTheme.typography.labelLarge,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                        )
                    }
                }
            }
        }

        if (tracks.size >= 5) {
            item {
                Column(Modifier.padding(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(bottom = 16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(
                            modifier = Modifier
                                .size(38.dp)
                                .background(MaterialTheme.colorScheme.primary, CircleShape),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = "I",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onPrimary,
                            )
                        }
                        Column(Modifier.padding(start = 10.dp).weight(1f)) {
                            Text(
                                text = "YOUR MUSIC",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Text(
                                text = "Speed dial",
                                style = MaterialTheme.typography.headlineSmall,
                                fontWeight = FontWeight.Bold,
                            )
                        }
                        Text(
                            text = "›",
                            style = MaterialTheme.typography.headlineMedium,
                        )
                    }
                    tracks.take(9).chunked(3).forEach { rowSongs ->
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(bottom = 6.dp),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            rowSongs.forEach { song ->
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .aspectRatio(1f)
                                        .clickable { handoff.playSong(song.id) },
                                ) {
                                    ArtworkImage(
                                        model = song.artworkUri,
                                        contentDescription = null,
                                        modifier = Modifier.fillMaxSize(),
                                        shape = RoundedCornerShape(10.dp),
                                    )
                                    Text(
                                        text = song.title,
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.Bold,
                                        color = Color.White,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier
                                            .align(Alignment.BottomStart)
                                            .fillMaxWidth()
                                            .background(
                                                androidx.compose.ui.graphics.Brush.verticalGradient(
                                                    listOf(Color.Transparent, Color.Black.copy(alpha = 0.78f)),
                                                ),
                                            )
                                            .padding(start = 8.dp, end = 8.dp, top = 8.dp, bottom = 5.dp),
                                    )
                                }
                            }
                            repeat(3 - rowSongs.size) { Box(Modifier.weight(1f)) }
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                        horizontalArrangement = Arrangement.Center,
                    ) {
                        repeat(3) { index ->
                            Box(
                                Modifier
                                    .padding(horizontal = 3.dp)
                                    .size(7.dp)
                                    .background(
                                        if (index == 0) MaterialTheme.colorScheme.onSurface
                                        else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.35f),
                                        CircleShape,
                                    ),
                            )
                        }
                    }
                }
            }
        }

        if (tracks.size >= 3) {
            item {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 22.dp, bottom = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "Quick picks",
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.weight(1f),
                    )
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        border = androidx.compose.foundation.BorderStroke(
                            1.dp,
                            MaterialTheme.colorScheme.outline,
                        ),
                        color = Color.Transparent,
                    ) {
                        Text(
                            text = "Play all",
                            style = MaterialTheme.typography.labelLarge,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp),
                        )
                    }
                }
            }
            item {
                LazyRow(
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(18.dp),
                ) {
                    items(quickPickColumns, key = { column -> "quick-${column.first().id}" }) { columnSongs ->
                        Column(
                            modifier = Modifier.width(300.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            columnSongs.forEach { song ->
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable { handoff.playSong(song.id) },
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                            ArtworkImage(
                                model = song.artworkUri,
                                contentDescription = null,
                                        modifier = Modifier.size(52.dp),
                                        shape = RoundedCornerShape(3.dp),
                            )
                                    Column(Modifier.padding(start = 10.dp).weight(1f)) {
                                        Text(
                                            text = song.title,
                                            style = MaterialTheme.typography.bodyMedium,
                                            fontWeight = FontWeight.SemiBold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        Text(
                                            text = song.artist,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                    Icon(
                                        Icons.Filled.MoreVert,
                                        contentDescription = "More",
                                        modifier = Modifier.size(20.dp),
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        if (tracks.size > 6) {
            item { YtmSectionHeader("Listen again") }
            item {
                LazyRow(
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    items(listenAgain, key = { "again-${it.id}" }) { song ->
                        Column(
                            modifier = Modifier
                                .width(140.dp)
                                .clickable { handoff.playSong(song.id) },
                        ) {
                            ArtworkImage(
                                model = song.artworkUri,
                                contentDescription = null,
                                modifier = Modifier.size(140.dp),
                                shape = RoundedCornerShape(8.dp),
                            )
                            Text(
                                text = song.title,
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Medium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.padding(top = 6.dp),
                            )
                            Text(
                                text = song.artist,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
        }

        if (albums.size >= 2) {
            item { YtmSectionHeader("Albums for you") }
            item {
                LazyRow(
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    items(recommendedAlbums, key = { "album-${it.id}" }) { album ->
                        Column(
                            modifier = Modifier
                                .width(120.dp)
                                .clickable { onOpenAlbum(album.id.toString()) },
                        ) {
                            ArtworkImage(
                                model = album.artworkUri,
                                contentDescription = null,
                                modifier = Modifier.size(120.dp),
                                shape = RoundedCornerShape(8.dp),
                            )
                            Text(
                                text = album.name,
                                style = MaterialTheme.typography.bodyMedium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.padding(top = 6.dp),
                            )
                            Text(
                                text = album.artistName,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
        }

        if (artists.size >= 2) {
            item { YtmSectionHeader("Artists for you") }
            item {
                LazyRow(
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    items(recommendedArtists, key = { "artist-${it.id}" }) { artist ->
                        Column(
                            modifier = Modifier
                                .width(104.dp)
                                .clickable { onOpenArtist(artist.id.toString()) },
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            ArtworkImage(
                                model = artist.imageUri,
                                contentDescription = null,
                                modifier = Modifier.size(104.dp),
                                shape = CircleShape,
                            )
                            Text(
                                text = artist.name,
                                style = MaterialTheme.typography.bodySmall,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.padding(top = 6.dp),
                            )
                        }
                    }
                }
            }
        }

        if (playlists.size >= 3) {
            item { YtmSectionHeader("Your playlists") }
            item {
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    items(recommendedPlaylists, key = { "pl-${it.id}" }) { playlist ->
                        Column(
                            modifier = Modifier
                                .width(120.dp)
                                .clickable { onOpenPlaylist(playlist.id) },
                        ) {
                            PlaylistArtworkCollage(
                                artworkUris = playlist.artworkUris,
                                modifier = Modifier.size(120.dp),
                                shape = RoundedCornerShape(4.dp),
                            )
                            Text(
                                text = playlist.name,
                                style = MaterialTheme.typography.bodyMedium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.padding(top = 6.dp),
                            )
                            Text(
                                text = "${playlist.trackCount} tracks",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                            )
                        }
                    }
                }
            }
        }

        if (tracks.isEmpty() && playlists.isEmpty()) {
            item {
                Text(
                    text = "Your music will appear here once your library is scanned.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(24.dp),
                )
            }
        }
    }
}

@Composable
fun YtmExploreContent(
    onOpenAlbum: (String) -> Unit,
    contentPadding: PaddingValues = PaddingValues(),
    libraryViewModel: LibraryViewModel = hiltViewModel(),
    handoff: LibraryHandoffViewModel = hiltViewModel(),
) {
    val albumsState by libraryViewModel.albums.collectAsStateWithLifecycle()
    val genresState by libraryViewModel.genres.collectAsStateWithLifecycle()
    val tracksState by libraryViewModel.tracks.collectAsStateWithLifecycle()
    val albums = (albumsState as? UiState.Content)?.data.orEmpty()
    val genres = (genresState as? UiState.Content)?.data.orEmpty()
    val tracks = (tracksState as? UiState.Content)?.data.orEmpty()
    val albumRows = remember(albums) { albums.take(6).chunked(2) }
    val genreRows = remember(genres) {
        genres.map { it.name }
            .ifEmpty { listOf("Chill", "Romance", "Sleep", "Energy", "Focus", "Party") }
            .take(8)
            .chunked(2)
    }

    LazyColumn(modifier = Modifier.fillMaxSize(), contentPadding = contentPadding) {
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                listOf(
                    "New releases" to Icons.Filled.NewReleases,
                    "Charts" to Icons.AutoMirrored.Filled.TrendingUp,
                    "Moods & genres" to Icons.Filled.EmojiEmotions,
                ).forEach { (label, icon) ->
                    Surface(
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    ) {
                        Column(Modifier.padding(14.dp)) {
                            Icon(imageVector = icon, contentDescription = null)
                            Text(
                                text = label,
                                style = MaterialTheme.typography.titleMedium,
                                modifier = Modifier.padding(top = 28.dp),
                            )
                        }
                    }
                }
            }
        }

        if (albums.isNotEmpty() || tracks.isNotEmpty()) {
            item { YtmSectionHeader("New albums & singles") }
            if (albumRows.isNotEmpty()) {
                items(albumRows, key = { row -> "explore-${row.first().id}" }) { rowAlbums ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        rowAlbums.forEach { album ->
                            Column(
                                modifier = Modifier
                                    .weight(1f)
                                    .clickable { onOpenAlbum(album.id.toString()) },
                            ) {
                                ArtworkImage(
                                    model = album.artworkUri,
                                    contentDescription = null,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .aspectRatio(1f),
                                    shape = RoundedCornerShape(8.dp),
                                )
                                Text(
                                    text = album.name,
                                    style = MaterialTheme.typography.bodyLarge,
                                    fontWeight = FontWeight.Medium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.padding(top = 8.dp),
                                )
                                Text(
                                    text = "Album • ${album.artistName}",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                        if (rowAlbums.size == 1) Box(Modifier.weight(1f))
                    }
                }
            }
        }

        item { YtmSectionHeader("Moods & genres") }
        item {
            val pillColors = listOf(
                Color(0xFF5C6BC0), Color(0xFFEF5350), Color(0xFF8E24AA), Color(0xFF26A69A),
                Color(0xFFFFA726), Color(0xFF66BB6A), Color(0xFFEC407A), Color(0xFF42A5F5),
            )
            Column(Modifier.padding(horizontal = 16.dp)) {
                genreRows.forEachIndexed { rowIndex, rowLabels ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 10.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        rowLabels.forEachIndexed { colIndex, label ->
                            val stripe = pillColors[(rowIndex * 2 + colIndex) % pillColors.size]
                            Surface(
                                modifier = Modifier
                                    .weight(1f)
                                    .clickable { tracks.firstOrNull()?.let { handoff.playSong(it.id) } },
                                shape = RoundedCornerShape(8.dp),
                                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Box(
                                        Modifier
                                            .width(5.dp)
                                            .height(44.dp)
                                            .background(stripe),
                                    )
                                    Text(
                                        text = label,
                                        style = MaterialTheme.typography.bodyLarge,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.padding(horizontal = 12.dp),
                                    )
                                }
                            }
                        }
                        if (rowLabels.size == 1) Box(Modifier.weight(1f))
                    }
                }
            }
        }
    }
}

@Composable
fun YtmSamplesPlaceholder(contentPadding: PaddingValues = PaddingValues()) {
    Box(
        modifier = Modifier.fillMaxSize().padding(contentPadding),
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text = "Samples",
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold,
            )
            Text(
                text = "Nothing here yet — this tab is a demo.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 8.dp),
            )
        }
    }
}

@Composable
private fun YtmSectionHeader(title: String) {
    Text(
        text = title,
        style = MaterialTheme.typography.headlineSmall,
        fontWeight = FontWeight.Bold,
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 16.dp, end = 16.dp, top = 18.dp, bottom = 10.dp),
    )
}

@Composable
fun YtmLibraryContent(
    onOpenPlaylist: (Long) -> Unit,
    onOpenSmartPlaylist: (Long) -> Unit,
    contentPadding: PaddingValues = PaddingValues(),
    playlistViewModel: PlaylistViewModel = hiltViewModel(),
    libraryViewModel: LibraryViewModel = hiltViewModel(),
    handoff: LibraryHandoffViewModel = hiltViewModel(),
) {
    val playlistsState by playlistViewModel.playlists.collectAsStateWithLifecycle()
    val importState by playlistViewModel.importState.collectAsStateWithLifecycle()
    val youtubeMusicConnection by playlistViewModel.youtubeMusicConnection.collectAsStateWithLifecycle()
    val youtubeMusicDetail by playlistViewModel.youtubeMusicDetail.collectAsStateWithLifecycle()
    val playlists = (playlistsState as? UiState.Content)?.data.orEmpty()
    LaunchedEffect(Unit) { playlistViewModel.refreshYouTubeMusic() }
    youtubeMusicDetail.playlist?.let { playlist ->
        YouTubeMusicPlaylistContent(
            playlist = playlist,
            state = youtubeMusicDetail,
            onBack = playlistViewModel::closeYouTubeMusicPlaylist,
            onPlay = playlistViewModel::playYouTubeMusicTrack,
            onPlayAll = playlistViewModel::playYouTubeMusicAll,
            onShuffle = playlistViewModel::playYouTubeMusicShuffled,
            onToggleLibrary = playlistViewModel::toggleYouTubeMusicPlaylistLibrary,
            onRetry = { playlistViewModel.openYouTubeMusicPlaylist(playlist) },
            modifier = Modifier.fillMaxSize(),
        )
        return
    }
    val youtubeMusicPlaylists =
        (youtubeMusicConnection as? YouTubeMusicConnection.Connected)?.library?.playlists.orEmpty()
    val tracksState by libraryViewModel.tracks.collectAsStateWithLifecycle()
    val tracks = (tracksState as? UiState.Content)?.data.orEmpty()
    val localSongs = remember(tracks) {
        tracks.filter { it.source == com.tanos.inami.model.SongSource.LOCAL }
    }
    var showCreate by remember { mutableStateOf(false) }
    var showLocalFiles by rememberSaveable { mutableStateOf(false) }

    if (showLocalFiles) {
        LazyColumn(Modifier.fillMaxSize(), contentPadding = contentPadding) {
            item {
                ListItem(
                    modifier = Modifier.clickable { showLocalFiles = false },
                    colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                    headlineContent = { Text("Local Files") },
                    supportingContent = {
                        Text(
                            text = "Playlist • ${localSongs.size} tracks",
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    },
                    leadingContent = {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    },
                )
            }
            items(localSongs, key = { it.id }) { song ->
                ListItem(
                    modifier = Modifier.clickable { handoff.playSong(song.id) },
                    colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                    headlineContent = {
                        Text(song.title, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    },
                    supportingContent = {
                        Text(
                            text = song.artist,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    },
                    leadingContent = {
                        ArtworkImage(
                            model = song.artworkUri,
                            contentDescription = null,
                            modifier = Modifier.size(48.dp),
                            shape = RoundedCornerShape(2.dp),
                        )
                    },
                )
            }
        }
        return
    }

    LazyColumn(Modifier.fillMaxSize(), contentPadding = contentPadding) {
        item {
            ListItem(
                modifier = Modifier.clickable { showCreate = true },
                colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                headlineContent = { Text("Add a playlist") },
                leadingContent = {
                    Box(
                        modifier = Modifier
                            .size(48.dp)
                            .background(
                                MaterialTheme.colorScheme.surfaceContainerHighest,
                                RoundedCornerShape(2.dp),
                            ),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(Icons.Filled.Add, contentDescription = null)
                    }
                },
            )
        }
        item {
            ListItem(
                modifier = Modifier.clickable { showLocalFiles = true },
                colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                headlineContent = { Text("Local Files") },
                supportingContent = {
                    Text(
                        text = "Playlist • ${localSongs.size} tracks",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                },
                leadingContent = {
                    localSongs.firstOrNull()?.artworkUri?.let { art ->
                        ArtworkImage(
                            model = art,
                            contentDescription = null,
                            modifier = Modifier.size(48.dp),
                            shape = RoundedCornerShape(2.dp),
                        )
                    } ?: Box(
                        modifier = Modifier
                            .size(48.dp)
                            .background(
                                MaterialTheme.colorScheme.surfaceContainerHighest,
                                RoundedCornerShape(2.dp),
                            ),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(Icons.Filled.Folder, contentDescription = null)
                    }
                },
            )
        }
        items(youtubeMusicPlaylists, key = { "ytm-${it.id}" }) { playlist ->
            YouTubeMusicPlaylistRow(
                playlist = playlist,
                onClick = {
                    playlistViewModel.openYouTubeMusicPlaylist(playlist)
                },
            )
        }
        items(playlists, key = { it.id }) { playlist ->
            ListItem(
                modifier = Modifier.clickable {
                    if (playlist.isSmart) onOpenSmartPlaylist(playlist.id) else onOpenPlaylist(playlist.id)
                },
                colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                headlineContent = {
                    Text(playlist.name, maxLines = 1, overflow = TextOverflow.Ellipsis)
                },
                supportingContent = {
                    Text(
                        text = "Playlist • ${playlist.trackCount} tracks",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                },
                leadingContent = {
                    PlaylistArtworkCollage(
                        artworkUris = playlist.artworkUris,
                        modifier = Modifier.size(48.dp),
                        shape = RoundedCornerShape(2.dp),
                    )
                },
                trailingContent = {
                    Icon(
                        imageVector = Icons.Filled.MoreVert,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                },
            )
        }
        if (playlists.isEmpty()) {
            item {
                Text(
                    text = "No playlists yet — add one above.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(16.dp),
                )
            }
        }
    }

    if (showCreate) {
        CreatePlaylistDialog(
            onDismiss = { showCreate = false },
            onCreate = { name ->
                showCreate = false
                playlistViewModel.createPlaylist(name) { id -> onOpenPlaylist(id) }
            },
            onImport = { name, sourceName, content ->
                showCreate = false
                playlistViewModel.importPlaylist(name, sourceName, content)
            },
            onError = { message ->
                showCreate = false
                playlistViewModel.reportImportError(message)
            },
        )
    }

    val importSettings by playlistViewModel.settings.collectAsStateWithLifecycle()
    PlaylistImportStateDialog(
        state = importState,
        onDismiss = playlistViewModel::clearImportState,
        onOpenPlaylist = onOpenPlaylist,
        onResolveNotFound = if (importSettings.streamingEnabled || importSettings.soulseekSearchEnabled) {
            playlistViewModel::startResolveNotFound
        } else {
            null
        },
    )
}
