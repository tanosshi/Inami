package com.tanos.inami.feature.shell.uipresets

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.SwapVert
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tanos.inami.designsystem.component.ArtworkImage
import com.tanos.inami.feature.library.browse.LibraryViewModel
import com.tanos.inami.feature.library.model.UiState
import com.tanos.inami.feature.library.playlist.PlaylistViewModel
import com.tanos.inami.feature.library.playlist.YouTubeMusicPlaylistContent
import com.tanos.inami.data.YouTubeMusicConnection
import com.tanos.inami.feature.shell.LibraryHandoffViewModel
import com.tanos.inami.model.SongSource


private enum class LibraryFilter(val label: String) {
    PLAYLISTS("Playlists"),
    ARTISTS("Artists"),
    SONGS("Songs"),
    LOCAL_FILES("Local Files"),
}

@Composable
fun SpotifyLibraryScreen(
    avatarUrl: String?,
    profileLetter: String,
    onOpenProfile: () -> Unit,
    showProfileAction: Boolean = true,
    onOpenPlaylist: (Long) -> Unit,
    onOpenSmartPlaylist: (Long) -> Unit,
    onOpenArtist: (String) -> Unit,
    contentPadding: PaddingValues = PaddingValues(),
    libraryViewModel: LibraryViewModel = hiltViewModel(),
    playlistViewModel: PlaylistViewModel = hiltViewModel(),
    handoff: LibraryHandoffViewModel = hiltViewModel(),
) {
    var filter by rememberSaveable { mutableStateOf(LibraryFilter.PLAYLISTS) }
    val playlists by playlistViewModel.playlists.collectAsStateWithLifecycle()
    val artists by libraryViewModel.artists.collectAsStateWithLifecycle()
    val tracks by libraryViewModel.tracks.collectAsStateWithLifecycle()
    val youtubeMusicConnection by playlistViewModel.youtubeMusicConnection.collectAsStateWithLifecycle()
    val youtubeMusicDetail by playlistViewModel.youtubeMusicDetail.collectAsStateWithLifecycle()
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

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(contentPadding)
            .padding(start = 4.dp, end = 10.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(start = 16.dp, top = 16.dp, bottom = 8.dp)) {
            if (showProfileAction) {
                ArtworkImage(
                    model = avatarUrl,
                    contentDescription = "Last.fm profile",
                    modifier = Modifier
                        .size(34.dp)
                        .clickable(onClick = onOpenProfile),
                    shape = CircleShape,
                    fallbackIcon = {
                        Text(
                            profileLetter,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                        )
                    },
                )
            }
            Text(
                text = "Your Library",
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(start = if (showProfileAction) 12.dp else 0.dp),
            )
            Box(Modifier.weight(1f))
            Icon(Icons.Filled.Search, contentDescription = "Search library", modifier = Modifier.size(28.dp))
            Icon(
                Icons.Filled.Add,
                contentDescription = "Create playlist",
                modifier = Modifier.padding(start = 18.dp).size(30.dp),
            )
        }

        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.horizontalScroll(rememberScrollState()),
        ) {
            LibraryFilter.entries.forEach { f ->
                FilterChip(
                    modifier = Modifier.height(34.dp),
                    selected = filter == f,
                    onClick = { filter = f },
                    label = { Text(f.label, style = MaterialTheme.typography.labelMedium) },
                    shape = RoundedCornerShape(16.dp),
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = MaterialTheme.colorScheme.primary,
                        selectedLabelColor = MaterialTheme.colorScheme.onPrimary,
                    ),
                )
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth().padding(top = 16.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(Icons.Filled.SwapVert, contentDescription = null, modifier = Modifier.size(20.dp))
            Text(
                text = "Recents",
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(start = 8.dp).weight(1f),
            )
            Icon(Icons.Filled.GridView, contentDescription = "Grid view", modifier = Modifier.size(22.dp))
        }

        when (filter) {
            LibraryFilter.PLAYLISTS -> {
                val data = (playlists as? UiState.Content)?.data.orEmpty()
                val youtubeMusicPlaylists =
                    (youtubeMusicConnection as? YouTubeMusicConnection.Connected)?.library?.playlists.orEmpty()
                val localCount = (tracks as? UiState.Content)?.data.orEmpty()
                    .count { it.source == SongSource.LOCAL }
                val localArt = (tracks as? UiState.Content)?.data.orEmpty()
                    .firstOrNull { it.source == SongSource.LOCAL }?.artworkUri
                SpotifyRow(
                    title = "Local Files",
                    subtitle = "Playlist • $localCount tracks",
                    artworkUri = localArt,
                    circular = false,
                    onClick = { filter = LibraryFilter.LOCAL_FILES },
                )
                youtubeMusicPlaylists.forEach { playlist ->
                    SpotifyRow(
                        title = playlist.title,
                        subtitle = playlist.trackCount?.let { "YouTube Music • $it tracks" }
                            ?: "YouTube Music playlist",
                        artworkUri = playlist.thumbnailUrl,
                        circular = false,
                        onClick = {
                            playlistViewModel.openYouTubeMusicPlaylist(playlist)
                        },
                    )
                }
                data.forEach { playlist ->
                    SpotifyRow(
                        title = playlist.name,
                        subtitle = "Playlist • ${playlist.trackCount} tracks",
                        artworkUris = playlist.artworkUris,
                        circular = false,
                        onClick = {
                            if (playlist.isSmart) {
                                onOpenSmartPlaylist(playlist.id)
                            } else {
                                onOpenPlaylist(playlist.id)
                            }
                        },
                    )
                }
            }
            LibraryFilter.ARTISTS -> {
                val data = (artists as? UiState.Content)?.data.orEmpty()
                data.forEach { artist ->
                    SpotifyRow(
                        title = artist.name,
                        subtitle = "Artist",
                        artworkUri = artist.imageUri,
                        circular = true,
                        onClick = { onOpenArtist(artist.id.toString()) },
                    )
                }
            }
            LibraryFilter.SONGS -> {
                val data = (tracks as? UiState.Content)?.data.orEmpty()
                data.forEach { song ->
                    SpotifyRow(
                        title = song.title,
                        subtitle = "Song • ${song.artist}",
                        artworkUri = song.artworkUri,
                        circular = false,
                        onClick = { handoff.playSong(song.id) },
                    )
                }
            }
            LibraryFilter.LOCAL_FILES -> {
                val data = (tracks as? UiState.Content)?.data.orEmpty()
                    .filter { it.source == SongSource.LOCAL }
                Text(
                    text = "Music on this device",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(vertical = 8.dp),
                )
                data.forEach { song ->
                    SpotifyRow(
                        title = song.title,
                        subtitle = "Local file • ${song.artist}",
                        artworkUri = song.artworkUri,
                        circular = false,
                        onClick = { handoff.playSong(song.id) },
                    )
                }
            }
        }
    }
}

@Composable
fun SpotifySearchScreen(
    avatarUrl: String?,
    profileLetter: String,
    onOpenProfile: () -> Unit,
    showProfileAction: Boolean = true,
    contentPadding: PaddingValues = PaddingValues(),
    libraryViewModel: LibraryViewModel = hiltViewModel(),
    handoff: LibraryHandoffViewModel = hiltViewModel(),
) {
    var query by rememberSaveable { mutableStateOf("") }
    val results by libraryViewModel.searchResults.collectAsStateWithLifecycle()

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(contentPadding)
            .padding(horizontal = 16.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(start = 16.dp, top = 16.dp, bottom = 8.dp)) {
            if (showProfileAction) {
                ArtworkImage(
                    model = avatarUrl,
                    contentDescription = "Last.fm profile",
                    modifier = Modifier
                        .size(34.dp)
                        .clickable(onClick = onOpenProfile),
                    shape = CircleShape,
                    fallbackIcon = {
                        Text(
                            profileLetter,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                        )
                    },
                )
            }
            Text(
                text = "Search",
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(start = if (showProfileAction) 12.dp else 0.dp).weight(1f),
            )
            Icon(Icons.Filled.CameraAlt, contentDescription = "Scan", modifier = Modifier.size(30.dp))
        }

        OutlinedTextField(
            value = query,
            onValueChange = {
                query = it
                libraryViewModel.onSearchQueryChange(it)
            },
            modifier = Modifier.fillMaxWidth(),
            placeholder = { Text("What do you want to listen to?", color = Color.DarkGray) },
            leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null, tint = Color.Black) },
            singleLine = true,
            shape = RoundedCornerShape(8.dp),
            colors = OutlinedTextFieldDefaults.colors(
                focusedContainerColor = Color.White,
                unfocusedContainerColor = Color.White,
                focusedTextColor = Color.Black,
                unfocusedTextColor = Color.Black,
                cursorColor = Color.Black,
                focusedBorderColor = Color.White,
                unfocusedBorderColor = Color.White,
            ),
        )

        if (query.isBlank()) {
            val allTracks = (libraryViewModel.tracks.collectAsStateWithLifecycle().value
                as? UiState.Content)?.data.orEmpty()
            Column(
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    text = "Start browsing",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(vertical = 16.dp),
                )
                val tiles = listOf(
                    "Music" to Color(0xFF273B76),
                    "Podcasts" to Color(0xFF28755F),
                    "Audiobooks" to Color(0xFF273B76),
                    "Live Events" to Color(0xFF7A08E8),
                )
                tiles.chunked(2).forEachIndexed { rowIndex, rowTiles ->
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp),
                    ) {
                        rowTiles.forEachIndexed { colIndex, (label, color) ->
                            val artwork = allTracks
                                .getOrNull(rowIndex * 2 + colIndex)?.artworkUri
                            SpotifyBrowseTile(
                                label = label,
                                color = color,
                                artworkUri = artwork,
                                modifier = Modifier.weight(1f),
                            )
                        }
                        if (rowTiles.size == 1) Box(Modifier.weight(1f))
                    }
                }

                val discover = remember(allTracks) {
                    allTracks.shuffled(kotlin.random.Random(42)).take(8)
                }
                if (discover.isNotEmpty()) {
                    Text(
                        text = "Discover something new",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(vertical = 16.dp),
                    )
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        modifier = Modifier
                            .horizontalScroll(rememberScrollState())
                            .padding(bottom = 24.dp),
                    ) {
                        discover.forEach { song ->
                            Column(
                                modifier = Modifier
                                    .width(132.dp)
                                    .clickable { handoff.playSong(song.id) },
                            ) {
                                ArtworkImage(
                                    model = song.artworkUri,
                                    contentDescription = null,
                                    modifier = Modifier.size(132.dp),
                                    shape = RoundedCornerShape(6.dp),
                                )
                                Text(
                                    text = song.title,
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.SemiBold,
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
        } else {
            val data = (results as? UiState.Content)?.data.orEmpty()
            Column(modifier = Modifier.padding(top = 8.dp)) {
                data.forEach { song ->
                    SpotifyRow(
                        title = song.title,
                        subtitle = "Song • ${song.artist}",
                        artworkUri = song.artworkUri,
                        circular = false,
                        onClick = { handoff.playSong(song.id) },
                    )
                }
                if (data.isEmpty()) {
                    Text(
                        text = "No results for \"$query\" in your library.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(16.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun SpotifyBrowseTile(
    label: String,
    color: Color,
    artworkUri: String?,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier.height(88.dp),
        shape = RoundedCornerShape(8.dp),
        color = color,
    ) {
        Box(Modifier.fillMaxSize()) {
            Text(
                text = label,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = Color.White,
                modifier = Modifier.padding(12.dp),
            )
            if (artworkUri != null) {
                ArtworkImage(
                    model = artworkUri,
                    contentDescription = null,
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .offset(x = 14.dp, y = 10.dp)
                        .size(56.dp)
                        .rotate(25f),
                    shape = RoundedCornerShape(4.dp),
                )
            }
        }
    }
}

@Composable
private fun SpotifyRow(
    title: String,
    subtitle: String,
    artworkUri: String? = null,
    artworkUris: List<String> = emptyList(),
    circular: Boolean,
    onClick: () -> Unit,
) {
    ListItem(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
        headlineContent = {
            Text(
                title,
                style = MaterialTheme.typography.titleMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        },
        supportingContent = {
            Text(
                text = subtitle,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        },
        leadingContent = {
            val shape = if (circular) CircleShape else RoundedCornerShape(2.dp)
            if (artworkUris.isNotEmpty()) {
                PlaylistArtworkCollage(
                    artworkUris = artworkUris,
                    modifier = Modifier.size(64.dp),
                    shape = shape,
                )
            } else {
                ArtworkImage(
                    model = artworkUri,
                    contentDescription = null,
                    modifier = Modifier.size(64.dp),
                    shape = shape,
                )
            }
        },
    )
}
