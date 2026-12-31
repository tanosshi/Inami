package com.tanos.inami.feature.shell.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.DownloadDone
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Radio
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tanos.inami.designsystem.InamiTheme
import com.tanos.inami.designsystem.PagerSwipeHaptics
import com.tanos.inami.designsystem.component.ArtworkImage
import com.tanos.inami.designsystem.component.InamiArtworkShapes
import com.tanos.inami.designsystem.component.InamiTooltip
import com.tanos.inami.designsystem.theme.cardShapes
import com.tanos.inami.designsystem.util.RemoteTrackSaver
import com.tanos.inami.feature.library.browse.FavouritesViewModel
import com.tanos.inami.feature.library.browse.LibraryViewModel
import com.tanos.inami.feature.library.browse.SongActionsSheet
import com.tanos.inami.feature.library.detail.ArtistDetailPresentation
import com.tanos.inami.feature.library.model.UiState
import com.tanos.inami.feature.shell.ArtistDetailViewModel
import com.tanos.inami.feature.shell.LibraryHandoffViewModel
import com.tanos.inami.feature.shell.artistSongPages
import com.tanos.inami.feature.shell.nav.ArtistDetail
import com.tanos.inami.feature.shell.nav.EntryFlowCache
import com.tanos.inami.feature.shell.nav.entryViewModel
import com.tanos.inami.model.RemoteTrack
import com.tanos.inami.model.Song
import com.tanos.inami.model.SongSource
import kotlinx.coroutines.launch

internal fun artistDetailSubtitle(
    albumCount: Int,
    localSongCount: Int,
    onlineSongCount: Int,
    showOnline: Boolean,
): String = buildList {
    if (albumCount > 0) add(if (albumCount == 1) "1 album" else "$albumCount albums")
    if (localSongCount > 0) add("$localSongCount local")
    if (showOnline && onlineSongCount > 0) add("$onlineSongCount online")
}.joinToString(" • ").ifEmpty { "Artist" }

@Composable
fun ArtistDetailScreen(
    key: ArtistDetail,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(),
    onNavigateUp: () -> Unit = {},
    onOpenAlbum: (Long) -> Unit = {},
    onOpenProperties: (Long) -> Unit = {},
    onOpenLocalSongs: (Long, String) -> Unit = { _, _ -> },
    onOpenArtistByName: (String) -> Unit = {},
    onOpenOnlineSongs: (name: String, imageUrl: String?) -> Unit = { _, _ -> },
    onOpenOnlineSongProperties: (RemoteTrack) -> Unit = {},
    handoff: LibraryHandoffViewModel = hiltViewModel(),
    libraryViewModel: LibraryViewModel = hiltViewModel(),
    favouritesViewModel: FavouritesViewModel = hiltViewModel(),
    artistDetailViewModel: ArtistDetailViewModel = entryViewModel(),
    flowCache: EntryFlowCache = entryViewModel(),
) {
    var onlineOptions by rememberSaveable(stateSaver = RemoteTrackSaver) { mutableStateOf<RemoteTrack?>(null) }
    val artistsState by libraryViewModel.artists.collectAsStateWithLifecycle()
    val localArtists = (artistsState as? UiState.Content)?.data.orEmpty()
    val artistId = remember(key, localArtists) {
        val byId = key.artistId.toLongOrNull()?.let { id -> localArtists.firstOrNull { it.id == id || id in it.mergedIds } }
        val wanted = key.artistName?.let(::artistMatchKey)
        val wantedLead = key.artistName?.let { artistMatchKey(com.tanos.inami.model.ArtistCredit.primary(it)) }
        fun lead(name: String) = artistMatchKey(com.tanos.inami.model.ArtistCredit.primary(name))
        when {
            byId != null && (wanted == null || artistMatchKey(byId.name) == wanted || lead(byId.name) == wantedLead) -> byId.id
            wanted != null -> localArtists.firstOrNull { artistMatchKey(it.name) == wanted }?.id
                ?: localArtists.firstOrNull { lead(it.name) == wanted }?.id
                ?: localArtists.firstOrNull { lead(it.name) == wantedLead }?.id
                ?: byId?.id
            else -> key.artistId.toLongOrNull()
        }
    }
    val tracksFlow = remember(artistId, libraryViewModel, flowCache) {
        flowCache.stateOf("artistTracks:$artistId", UiState.Loading) {
            artistId?.let(libraryViewModel::observeArtistTracks)
                ?: kotlinx.coroutines.flow.flowOf<UiState<List<Song>>>(UiState.Empty)
        }
    }
    val tracksState by tracksFlow.collectAsStateWithLifecycle()
    val favoriteSongIds by favouritesViewModel.favoriteIds.collectAsStateWithLifecycle()
    val onlineState by artistDetailViewModel.state.collectAsStateWithLifecycle()
    var sheetSong by remember { mutableStateOf<Song?>(null) }
    val artist = (artistsState as? UiState.Content)?.data?.firstOrNull { it.id == artistId }
    val artistName = artist?.name ?: key.artistName
    val tracks = (tracksState as? UiState.Content)?.data.orEmpty()
    val grouped = (artist?.mergedIds?.size ?: 0) > 1
    val songs = remember(tracks, artistName, grouped) { com.tanos.inami.feature.shell.artistPageSongs(tracks, artistName, grouped) }

    // The name the page was opened with: a library artist matched later ("SHINSEI KAMATTE CHAN" for
    // "Shinsei Kamattechan") must not restart the online search or rename the page.
    val onlineName = key.artistName?.takeIf(String::isNotBlank) ?: artist?.name
    LaunchedEffect(onlineName) { onlineName?.let(artistDetailViewModel::load) }
    val backdropUri = remember(artist?.imageUri, key.imageUrl, onlineState.imageUrl, songs, artistId) {
        artist?.imageUri?.takeIf { it.isNotBlank() }
            ?: key.imageUrl?.takeIf { it.isNotBlank() }
            ?: onlineState.imageUrl?.takeIf { it.isNotBlank() }
            ?: run {
                val covers = songs.mapNotNull { it.artworkUri?.takeIf { uri -> uri.isNotBlank() } }.distinct()
                if (covers.isEmpty()) {
                    null
                } else {
                    val seed = artistId ?: 0L
                    covers[(seed.mod(covers.size.toLong())).toInt()]
                }
            }
    }

    val pageTitle = (onlineState.displayName ?: onlineName)?.let(com.tanos.inami.model.ArtistCredit::billedAct) ?: "Artist"
    val pageSubtitle = artistDetailSubtitle(
        albumCount = artist?.albumCount ?: 0,
        localSongCount = songs.size,
        onlineSongCount = onlineState.songs.size,
        showOnline = onlineState.settingsLoaded && !onlineState.offlineMode,
    )
    val artistFooter: (@Composable () -> Unit)? = (onlineState.displayName ?: onlineName)?.takeIf(String::isNotBlank)?.let { name ->
        { com.tanos.inami.feature.library.lastfm.LastFmArtistCard(artist = name, onOpenArtist = onOpenArtistByName) }
    }

    Box(modifier.fillMaxSize()) {
        ArtistDetailPresentation(
            modifier = Modifier.fillMaxSize(),
            contentPadding = contentPadding,
            backdropUri = backdropUri,
            title = pageTitle,
            subtitle = pageSubtitle,
            onPlay = { artistDetailViewModel.playAll(songs) },
            onShuffle = { artistDetailViewModel.playAll(songs, shuffle = true) },
            leadingActions = {
                ArtistLikeButton(
                    names = listOf(
                        artist?.name,
                        onlineState.displayName?.let(com.tanos.inami.model.ArtistCredit::billedAct),
                        onlineName?.let(com.tanos.inami.model.ArtistCredit::billedAct),
                    ),
                    imageUrl = backdropUri,
                    viewModel = favouritesViewModel,
                )
            },
            songs = songs,
            favoriteSongIds = favoriteSongIds,
            onSongClick = { handoff.playSong(it.id) },
            onSongSelect = { sheetSong = it },
            onSongOptions = { sheetSong = it },
            onOpenLocalSongs = {
                if (artistId != null && artistName != null) onOpenLocalSongs(artistId, artistName)
            },
            onlineSongs = onlineState.songs,
            onlineLoading = onlineState.isLoading,
            onOnlineSongClick = { artistDetailViewModel.play(it) },
            onOnlineSongOptions = { onlineOptions = it },
            onOpenOnlineSongs = (onlineState.displayName ?: onlineName)
                ?.takeIf { onlineState.onlineSongsEnabled && it.isNotBlank() }
                ?.let { name -> { onOpenOnlineSongs(name, backdropUri) } },
            onlineResolvingIds = onlineState.resolvingIds,
            onNavigateUp = onNavigateUp,
            footer = artistFooter,
        )
    }
    onlineOptions?.let { track ->
        OnlineTrackActionsSheet(
            track = track,
            onDismiss = { onlineOptions = null },
            onPlay = { artistDetailViewModel.play(track) },
            onEnqueue = { artistDetailViewModel.enqueue(track) },
            onOpenProperties = { onOpenOnlineSongProperties(track) },
        )
    }
    sheetSong?.let { song ->
        SongActionsSheet(
            song = song,
            onDismiss = { sheetSong = null },
            onOpenArtist = null,
            onOpenAlbum = onOpenAlbum,
            onOpenProperties = onOpenProperties,
        )
    }
}

@Composable
private fun ArtistHero(
    backdropUri: String?,
    title: String,
    subtitle: String,
    playEnabled: Boolean,
    onPlay: () -> Unit,
    onRadio: () -> Unit,
    songs: List<Song>,
    favoriteSongIds: Set<Long>,
    onSongClick: (Long) -> Unit,
    onSongOptions: (Song) -> Unit,
    onOpenLocalSongs: () -> Unit,
    onlineSongs: List<RemoteTrack>,
    onlineLoading: Boolean,
    onlineHasMore: Boolean,
    onOnlineSongClick: (RemoteTrack) -> Unit,
    onLoadMoreOnlineSongs: () -> Unit,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(),
    onNavigateUp: (() -> Unit)? = null,
) {
    val background = MaterialTheme.colorScheme.background
    val songPages = remember(songs, favoriteSongIds) {
        songs.artistSongPages(favoriteSongIds)
    }
    val songPagerState = rememberPagerState(pageCount = { songPages.size })
    PagerSwipeHaptics(songPagerState)
    val scope = rememberCoroutineScope()

    LaunchedEffect(songPages.size) {
        if (songPages.isNotEmpty() && songPagerState.currentPage > songPages.lastIndex) {
            songPagerState.scrollToPage(songPages.lastIndex)
        }
    }

    LazyColumn(
        modifier = modifier.fillMaxSize().background(background),
        contentPadding = PaddingValues(bottom = contentPadding.calculateBottomPadding()),
    ) {
        item {
            Box(modifier = Modifier.fillMaxWidth().height(360.dp)) {
                ArtworkImage(
                    model = backdropUri,
                    contentDescription = null,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(360.dp),
                    shape = RoundedCornerShape(0.dp),
                    contentScale = ContentScale.Crop,
                )
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                colorStops = arrayOf(
                                    0.0f to background.copy(alpha = 0.15f),
                                    0.55f to background.copy(alpha = 0.55f),
                                    1.0f to background,
                                ),
                            ),
                        ),
                )
                if (onNavigateUp != null) {
                    InamiTooltip("Back", modifier = Modifier.align(Alignment.TopStart).padding(8.dp)) {
                        IconButton(onClick = onNavigateUp, shapes = IconButtonDefaults.shapes()) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                        }
                    }
                }
                Column(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .fillMaxWidth()
                        .padding(horizontal = 24.dp, vertical = 16.dp),
                ) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.headlineLargeEmphasized,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 4.dp),
                    )
                }
            }
        }
        item {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 14.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Button(
                    onClick = onPlay,
                    enabled = playEnabled,
                    modifier = Modifier.weight(1f).heightIn(min = 46.dp),
                    shape = cardShapes.largeIncreased,
                ) {
                    Icon(Icons.Filled.PlayArrow, contentDescription = null, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Play", style = MaterialTheme.typography.titleMedium)
                }
                OutlinedButton(
                    onClick = onRadio,
                    enabled = playEnabled,
                    modifier = Modifier.weight(1f).heightIn(min = 46.dp),
                    shape = cardShapes.largeIncreased,
                ) {
                    Icon(Icons.Filled.Radio, contentDescription = null, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Radio", style = MaterialTheme.typography.titleMedium)
                }
            }
        }
        if (songs.isNotEmpty()) {
            item { ArtistSectionHeader(title = "Songs", onClick = onOpenLocalSongs) }
            item {
                HorizontalPager(
                    state = songPagerState,
                    modifier = Modifier.fillMaxWidth().height((songPages.first().size * 78).dp),
                    beyondViewportPageCount = 1,
                ) { page ->
                    Column(Modifier.fillMaxWidth()) {
                        songPages.getOrNull(page).orEmpty().forEach { song ->
                            ArtistSongRow(
                                song = song,
                                isFavorite = song.id in favoriteSongIds,
                                onClick = { onSongClick(song.id) },
                                onOptions = { onSongOptions(song) },
                            )
                        }
                    }
                }
            }
            if (songPages.size > 1) {
                item {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center,
                    ) {
                        InamiTooltip("Previous songs") {
                            IconButton(
                                enabled = songPagerState.currentPage > 0,
                                onClick = {
                                    scope.launch { songPagerState.animateScrollToPage(songPagerState.currentPage - 1) }
                                },
                                shapes = IconButtonDefaults.shapes(),
                            ) {
                                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Previous songs")
                            }
                        }
                        Text(
                            text = "${songPagerState.currentPage + 1}/${songPages.size}",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 12.dp),
                        )
                        InamiTooltip("Next songs") {
                            IconButton(
                                enabled = songPagerState.currentPage < songPages.lastIndex,
                                onClick = {
                                    scope.launch { songPagerState.animateScrollToPage(songPagerState.currentPage + 1) }
                                },
                                shapes = IconButtonDefaults.shapes(),
                            ) {
                                Icon(Icons.AutoMirrored.Filled.ArrowForward, contentDescription = "Next songs")
                            }
                        }
                    }
                }
            }
        }
        if (onlineSongs.isNotEmpty()) {
            item { ArtistSectionHeader(title = "Online songs") }
            items(
                items = onlineSongs,
                key = { "online:${it.backend}:${it.sourceId}" },
            ) { track ->
                OnlineArtistSongRow(track = track, onClick = { onOnlineSongClick(track) })
            }
            item {
                Box(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    when {
                        onlineLoading -> LoadingIndicator(modifier = Modifier.size(28.dp))
                        onlineHasMore -> Button(onClick = onLoadMoreOnlineSongs, shapes = ButtonDefaults.shapes()) { Text("Load more") }
                        else -> Text(
                            text = "No more songs to show",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        } else if (onlineLoading) {
            item {
                Box(Modifier.fillMaxWidth().padding(20.dp), contentAlignment = Alignment.Center) {
                    LoadingIndicator(modifier = Modifier.size(32.dp))
                }
            }
        }
        if (songs.isEmpty() && onlineSongs.isEmpty() && !onlineLoading) {
            item {
                Text(
                    text = "No songs found for this artist.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(24.dp),
                )
            }
        }
    }
}

@Composable
private fun ArtistSectionHeader(title: String, onClick: (() -> Unit)? = null) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(start = 12.dp, end = 6.dp, top = 10.dp, bottom = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.headlineSmallEmphasized,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.weight(1f),
        )
        if (onClick != null) {
            InamiTooltip("Show more $title") {
                IconButton(onClick = onClick, shapes = IconButtonDefaults.shapes()) {
                    Icon(Icons.AutoMirrored.Filled.ArrowForward, contentDescription = "Show more $title")
                }
            }
        }
    }
}

@Composable
private fun OnlineArtistSongRow(track: RemoteTrack, onClick: () -> Unit) {
    ListItem(
        onClick = onClick,
        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
        supportingContent = {
            Text(
                listOfNotNull(track.artist, track.backend.name.replace('_', ' ')).joinToString(" • "),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        },
        leadingContent = {
            ArtworkImage(
                model = track.thumbnailUrl,
                contentDescription = null,
                modifier = Modifier.size(54.dp),
                shape = InamiArtworkShapes.compact,
            )
        },
    ) {
        Text(track.title, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun ArtistSongRow(
    song: Song,
    isFavorite: Boolean,
    onClick: () -> Unit,
    onOptions: () -> Unit = {},
) {
    ListItem(
        onClick = onClick,
        onLongClick = onOptions,
        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
        supportingContent = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                if (isFavorite) {
                    Icon(
                        Icons.Filled.Favorite,
                        contentDescription = "Liked",
                        tint = MaterialTheme.colorScheme.error,
                        modifier = Modifier.size(16.dp),
                    )
                }
                Icon(
                    Icons.Filled.DownloadDone,
                    contentDescription = "On this device",
                    modifier = Modifier.size(16.dp),
                )
                Text(
                    text = "${song.artist} • ${song.durationMs.asTrackDuration()}",
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        leadingContent = {
            ArtworkImage(
                model = song.artworkUri,
                contentDescription = null,
                modifier = Modifier.size(54.dp),
                shape = InamiArtworkShapes.compact,
            )
        },
        trailingContent = {
            InamiTooltip("Options for ${song.title}") {
                IconButton(onClick = onOptions, shapes = IconButtonDefaults.shapes()) {
                    Icon(Icons.Filled.MoreVert, contentDescription = "Options for ${song.title}")
                }
            }
        },
    ) {
        Text(
            text = song.title,
            style = MaterialTheme.typography.bodyLargeEmphasized,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Preview(showBackground = true)
@Composable
private fun ArtistHeroPreview() {
    val songs = listOf(
        Song(1L, "Moonlight Sunrise", "TWICE", "Ready to Be", 180_000L, sourceUri = "", source = SongSource.LOCAL),
        Song(2L, "Ditto", "NewJeans", "OMG", 186_000L, sourceUri = "", source = SongSource.LOCAL)
    )
    InamiTheme {
        ArtistHero(
            backdropUri = null,
            title = "NewJeans",
            subtitle = "1 albums • 2 tracks",
            playEnabled = true,
            onPlay = {},
            onRadio = {},
            songs = songs,
            favoriteSongIds = setOf(2L),
            onSongClick = {},
            onSongOptions = {},
            onOpenLocalSongs = {},
            onlineSongs = emptyList(),
            onlineLoading = false,
            onlineHasMore = false,
            onOnlineSongClick = {},
            onLoadMoreOnlineSongs = {},
        )
    }
}

private fun artistMatchKey(name: String): String = com.tanos.inami.common.TrackMatching.normalize(name)
    .replace(Regex("\\s*-\\s*topic$"), "")
    .replace(Regex("[^\\p{L}\\p{N}]+"), "")
