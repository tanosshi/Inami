package com.tanos.inami.feature.library.playlist

import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.common.userMessage

import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.PlaylistPlay
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.LibraryAdd
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.AutoMode
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import com.tanos.inami.feature.library.browse.PlaylistLeadingArtwork
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.IconButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tanos.inami.designsystem.component.ArtworkImage
import com.tanos.inami.designsystem.component.scrollTopFade
import com.tanos.inami.designsystem.component.InamiArtworkShapes
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.feature.library.browse.LibraryStateHost
import com.tanos.inami.feature.library.browse.FavouritesViewModel
import com.tanos.inami.feature.library.browse.LibrarySortField
import com.tanos.inami.feature.library.browse.LibraryViewModel
import com.tanos.inami.feature.library.browse.InamiFastScrollbar
import com.tanos.inami.feature.library.browse.playlistListFastScrollLabel
import com.tanos.inami.feature.library.browse.unicodeBucket
import com.tanos.inami.model.Playlist
import com.tanos.inami.model.PlaylistImportLog
import com.tanos.inami.model.YouTubeMusicPlaylist
import com.tanos.inami.data.YouTubeMusicConnection
import com.tanos.inami.feature.library.model.UiState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PlaylistsScreen(
    onOpenPlaylist: (Long) -> Unit,
    onOpenSmartPlaylist: (Long) -> Unit,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(),
    onOpenOnlinePlaylist: (com.tanos.inami.model.YouTubeMusicPlaylist) -> Unit = {},
    onOpenCrossSync: (Long) -> Unit = {},
    onOpenBulkImport: () -> Unit = {},
    viewModel: PlaylistViewModel = hiltViewModel(),
    libraryViewModel: LibraryViewModel = hiltViewModel(),
    favouritesViewModel: FavouritesViewModel = hiltViewModel(),
) {
    val rawState by viewModel.playlists.collectAsStateWithLifecycle()
    val sortFilter by libraryViewModel.sortFilterState.collectAsStateWithLifecycle()
    val habitScores by libraryViewModel.playlistHabitScores.collectAsStateWithLifecycle()
    val favoriteIds by favouritesViewModel.favoritePlaylistIds.collectAsStateWithLifecycle()
    val importState by viewModel.importState.collectAsStateWithLifecycle()
    val youtubeMusicConnection by viewModel.youtubeMusicConnection.collectAsStateWithLifecycle()
    var showCreate by remember { mutableStateOf(false) }
    val crossSyncLinks by viewModel.crossSyncLinks.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var selectedPlaylist by remember { mutableStateOf<Playlist?>(null) }
    var selectedOnlinePlaylist by remember { mutableStateOf<YouTubeMusicPlaylist?>(null) }
    var renameTarget by remember { mutableStateOf<Playlist?>(null) }
    var deleteTarget by remember { mutableStateOf<Playlist?>(null) }
    var onlineDeleteTarget by remember { mutableStateOf<YouTubeMusicPlaylist?>(null) }
    var coverTargetId by remember { mutableStateOf<Long?>(null) }
    val coverPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        val playlistId = coverTargetId
        if (uri != null && playlistId != null) {
            runCatching {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION,
                )
            }
            viewModel.setPlaylistCover(playlistId, uri.toString())
        }
        coverTargetId = null
    }

    val entries = playlistListEntries(
        playlists = (rawState as? UiState.Content)?.data.orEmpty(),
        links = crossSyncLinks,
        accountPlaylists = (youtubeMusicConnection as? YouTubeMusicConnection.Connected)
            ?.library?.playlists.orEmpty()
            .filterNot { it.title.contains("Episodes for later", ignoreCase = true) },
    )
    val playlistItems = if (sortFilter.field == LibrarySortField.SHUFFLED) {
        remember(entries, crossSyncLinks, favoriteIds, sortFilter) {
            combinedPlaylistItems(
                entries = entries,
                links = crossSyncLinks,
                favoriteLocalIds = favoriteIds,
                state = sortFilter,
            )
        }
    } else {
        combinedPlaylistItems(
            entries = entries,
            links = crossSyncLinks,
            favoriteLocalIds = favoriteIds,
            state = sortFilter,
            habitScores = habitScores,
        )
    }
    val filteredEmpty = sortFilter.filters.isNotEmpty() &&
        playlistItems.isEmpty() &&
        (entries.local.isNotEmpty() || entries.online.isNotEmpty())

    Scaffold(
        modifier = modifier,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        floatingActionButton = {
            val haptic = LocalHapticController.current
            ExtendedFloatingActionButton(
                onClick = {
                    haptic.sectionOpen()
                    showCreate = true
                },
                icon = { Icon(Icons.Filled.Add, contentDescription = null) },
                text = { Text("New playlist") },
                modifier = Modifier.padding(bottom = contentPadding.calculateBottomPadding()),
            )
        },
    ) { innerPadding ->
        val listPadding = PaddingValues(bottom = contentPadding.calculateBottomPadding())
        val listState = rememberLazyListState()
        val locale = LocalConfiguration.current.locales[0]
        var refreshing by remember { mutableStateOf(false) }
        val repositoryRefreshing = youtubeMusicConnection is YouTubeMusicConnection.Loading ||
            (youtubeMusicConnection as? YouTubeMusicConnection.Connected)?.isRefreshing == true
        Column(
            modifier = Modifier
                .padding(innerPadding)
                .padding(top = contentPadding.calculateTopPadding())
                .fillMaxSize(),
        ) {
            PlaylistRefreshBox(
                isRefreshing = refreshing || repositoryRefreshing,
                onRefresh = {
                    refreshing = true
                    viewModel.refreshPlaylists { refreshing = false }
                },
                modifier = Modifier.weight(1f).fillMaxWidth(),
            ) {
                if (playlistItems.isNotEmpty()) {
                    Box(Modifier.fillMaxSize()) {
                    InamiFastScrollbar(
                        listState = listState,
                        items = playlistItems,
                        itemKey = PlaylistListItem::key,
                        labelForItem = { item, index, totalCount ->
                            playlistListFastScrollLabel(
                                title = item.title,
                                createdAtSec = item.createdAtSec,
                                field = sortFilter.field,
                                index = index,
                                totalCount = totalCount,
                                locale = locale,
                            )
                        },
                        contentPadding = listPadding,
                        modifier = Modifier.fillMaxSize(),
                    ) {
                    LazyColumn(
                        state = listState,
                        modifier = Modifier
                            .fillMaxSize()
                            .scrollTopFade(listState),
                        contentPadding = listPadding,
                    ) {
                        items(
                            items = playlistItems,
                            key = PlaylistListItem::key,
                            contentType = { item -> item::class },
                        ) { item ->
                            Box(Modifier) {
                                val haptic = LocalHapticController.current
                                when (item) {
                                    is PlaylistListItem.Local -> {
                                        val playlist = item.playlist
                                        PlaylistRow(
                                            playlist = playlist,
                                            onClick = {
                                                haptic.microDialPrecision()
                                                if (playlist.isSmart) onOpenSmartPlaylist(playlist.id)
                                                else onOpenPlaylist(playlist.id)
                                            },
                                            onOptions = {
                                                haptic.sectionOpen()
                                                if (playlist.isSmart) onOpenSmartPlaylist(playlist.id)
                                                else selectedPlaylist = playlist
                                            },
                                        )
                                    }
                                    is PlaylistListItem.Online -> {
                                        val playlist = item.playlist
                                        YouTubeMusicPlaylistRow(
                                            playlist = playlist,
                                            onClick = {
                                                haptic.microDialPrecision()
                                                onOpenOnlinePlaylist(playlist)
                                            },
                                            onOptions = {
                                                haptic.sectionOpen()
                                                selectedOnlinePlaylist = playlist
                                            },
                                        )
                                    }
                                }
                            }
                        }
                    }
                    }
                    }
                } else if (youtubeMusicConnection is YouTubeMusicConnection.Loading) {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text("Loading playlists…", color = MaterialTheme.colorScheme.onSurfaceVariant)
                            LoadingIndicator(modifier = Modifier.padding(top = 16.dp))
                        }
                    }
                } else {
                    LibraryStateHost(
                        state = if (filteredEmpty) UiState.Empty else rawState,
                        emptyMessage = if (filteredEmpty) "No matching playlists" else "No playlists yet",
                        emptyHint = if (filteredEmpty) {
                            "Try changing the active filters."
                        } else {
                            "Collect songs into playlists to find them faster."
                        },
                        emptyActionLabel = if (filteredEmpty) null else "Create new playlist",
                        onEmptyAction = { showCreate = true },
                        modifier = Modifier.fillMaxSize(),
                    ) { _ -> }
                }
            }
        }
    }

    if (showCreate) {
        CreatePlaylistDialog(
            onDismiss = { showCreate = false },
            onCreate = { name ->
                showCreate = false
                viewModel.createPlaylist(name) { id -> onOpenPlaylist(id) }
            },
            onImport = { name, sourceName, content ->
                showCreate = false
                viewModel.importPlaylist(name, sourceName, content)
            },
            onBulkImport = {
                showCreate = false
                onOpenBulkImport()
            },
            onError = { message ->
                showCreate = false
                viewModel.reportImportError(message)
            },
        )
    }

    selectedPlaylist?.let { playlist ->
        val linked = crossSyncLinks.any { it.localPlaylistId == playlist.id && !it.autoLinked }
        PlaylistActionsSheet(
            playlist = playlist,
            crossSyncEnabled = linked,
            onPlay = { viewModel.playPlaylist(playlist.id) },
            onRename = { renameTarget = playlist },
            onChangeCover = {
                coverTargetId = playlist.id
                coverPicker.launch(arrayOf("image/*"))
            },
            onCrossSync = { onOpenCrossSync(playlist.id) },
            onShare = {
                viewModel.sharePlaylist(playlist) { text ->
                    sharePlaylistText(context, playlist.name, text)
                }
            },
            onDelete = { deleteTarget = playlist },
            onDismiss = { selectedPlaylist = null },
        )
    }

    selectedOnlinePlaylist?.let { playlist ->
        val link = crossSyncLinks.firstOrNull {
            it.remotePlaylistId.removePrefix("VL") == playlist.id.removePrefix("VL")
        }
        OnlinePlaylistActionsSheet(
            title = playlist.title,
            songCount = playlist.trackCount,
            artworkModel = playlist.thumbnailUrl,
            downloadAvailable = playlist.trackCount != 0,
            crossSyncEnabled = link != null && !link.autoLinked,
            deleteAvailable = true,
            onPlay = { viewModel.playYouTubeMusicPlaylist(playlist) },
            onDownload = { viewModel.downloadYouTubeMusicPlaylist(playlist) },
            onCrossSync = { link?.let { onOpenCrossSync(it.localPlaylistId) } },
            onShare = { shareOnlinePlaylist(context, playlist) },
            onDelete = { onlineDeleteTarget = playlist },
            onDismiss = { selectedOnlinePlaylist = null },
        )
    }

    renameTarget?.let { playlist ->
        var name by remember(playlist.id) { mutableStateOf(playlist.name) }
        AlertDialog(
            onDismissRequest = { renameTarget = null },
            title = { Text("Rename playlist") },
            text = {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    singleLine = true,
                    label = { Text("Playlist name") },
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.renamePlaylist(playlist.id, name)
                        renameTarget = null
                    },
                    enabled = name.isNotBlank(),
                    shapes = ButtonDefaults.shapes(),
                ) {
                    Text("Rename")
                }
            },
            dismissButton = {
                TextButton(onClick = { renameTarget = null }, shapes = ButtonDefaults.shapes()) { Text("Cancel") }
            },
        )
    }

    deleteTarget?.let { playlist ->
        val linked = crossSyncLinks.any { it.localPlaylistId == playlist.id }
        AlertDialog(
            onDismissRequest = { deleteTarget = null },
            title = { Text("Delete playlist?") },
            text = {
                Text(
                    if (linked) {
                        "Cross-sync will be detached before the playlist is permanently deleted."
                    } else {
                        "The playlist will be permanently deleted. Songs remain in your library."
                    },
                )
            },
            confirmButton = {
                Button(onClick = {
                    viewModel.deletePlaylist(playlist.id)
                    deleteTarget = null
                },
                    shapes = ButtonDefaults.shapes(),) {
                    Text("Delete")
                }
            },
            dismissButton = {
                TextButton(onClick = { deleteTarget = null }, shapes = ButtonDefaults.shapes()) { Text("Cancel") }
            },
        )
    }

    onlineDeleteTarget?.let { playlist ->
        val linked = crossSyncLinks.any {
            it.remotePlaylistId.removePrefix("VL") == playlist.id.removePrefix("VL")
        }
        AlertDialog(
            onDismissRequest = { onlineDeleteTarget = null },
            title = { Text("Delete online playlist?") },
            text = {
                Text(
                    if (linked) {
                        "Cross-sync will be detached first, then the YouTube Music playlist will be permanently deleted. Downloaded songs stay in your library."
                    } else {
                        "This YouTube Music playlist will be permanently deleted. Downloaded songs stay in your library."
                    },
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.deleteYouTubeMusicPlaylist(playlist) {
                            onlineDeleteTarget = null
                        }
                    },
                    shapes = ButtonDefaults.shapes(),
                ) {
                    Text("Delete")
                }
            },
            dismissButton = {
                TextButton(onClick = { onlineDeleteTarget = null }, shapes = ButtonDefaults.shapes()) { Text("Cancel") }
            },
        )
    }

    val importSettings by viewModel.settings.collectAsStateWithLifecycle()
    PlaylistImportStateDialog(
        state = importState,
        onDismiss = viewModel::clearImportState,
        onOpenPlaylist = onOpenPlaylist,
        onResolveNotFound = if (importSettings.streamingEnabled || importSettings.soulseekSearchEnabled) {
            viewModel::startResolveNotFound
        } else {
            null
        },
    )
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun YouTubeMusicPlaylistRow(
    playlist: YouTubeMusicPlaylist,
    onClick: () -> Unit,
    onOptions: () -> Unit = {},
) {
    ListItem(
        modifier = Modifier.combinedClickable(onClick = onClick, onLongClick = onOptions),
        headlineContent = { Text(playlist.title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        supportingContent = {
            Text(playlist.trackCount?.let { "$it songs" } ?: "YouTube Music playlist")
        },
        leadingContent = {
            if (playlist.thumbnailUrl != null) {
                ArtworkImage(
                    model = playlist.thumbnailUrl,
                    contentDescription = null,
                    modifier = Modifier.size(48.dp),
                    shape = InamiArtworkShapes.thumbnail,
                    crossfade = false,
                )
            } else {
                Surface(
                    modifier = Modifier.size(48.dp),
                    shape = InamiArtworkShapes.thumbnail,
                    color = if (playlist.isLikedSongs) {
                        MaterialTheme.colorScheme.tertiaryContainer
                    } else {
                        MaterialTheme.colorScheme.surfaceContainerHighest
                    },
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            if (playlist.isLikedSongs) Icons.Filled.Favorite else Icons.Filled.Cloud,
                            contentDescription = null,
                            modifier = Modifier.size(28.dp),
                            tint = if (playlist.isLikedSongs) {
                                MaterialTheme.colorScheme.onTertiaryContainer
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                        )
                    }
                }
            }
        },
    )
}

@Composable
fun YouTubeMusicPlaylistContent(
    playlist: YouTubeMusicPlaylist,
    state: YouTubeMusicPlaylistDetailState,
    onBack: () -> Unit,
    onPlay: (com.tanos.inami.model.RemoteTrack) -> Unit,
    onPlayAll: () -> Unit = {},
    onShuffle: () -> Unit = {},
    onToggleLibrary: () -> Unit = {},
    onRetry: () -> Unit = {},
    playingVideoId: String? = null,
    contentPadding: PaddingValues = PaddingValues(),
    modifier: Modifier = Modifier,
) {
    val motion = InamiMotion.current
    val listState = rememberLazyListState()
    val locale = LocalConfiguration.current.locales[0]
    var isFastScrollbarDragging by remember { mutableStateOf(false) }
    Scaffold(
        modifier = modifier,
        topBar = {
            TopAppBar(
                title = { Text(playlist.title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                navigationIcon = {
                    IconButton(onClick = onBack, shapes = IconButtonDefaults.shapes()) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    val haptic = LocalHapticController.current
                    if (state.tracks.isNotEmpty()) {
                        IconButton(onClick = {
                            haptic.successPulse()
                            onPlayAll()
                        },
                            shapes = IconButtonDefaults.shapes(),) {
                            Icon(Icons.Filled.PlayArrow, contentDescription = "Play all")
                        }
                    }
                    if (state.isAccountLibraryPlaylist) {
                        if (state.tracks.isNotEmpty()) {
                            AnimatedVisibility(
                                visible = !isFastScrollbarDragging,
                                enter = fadeIn(InamiMotion.current.effects()) + scaleIn(InamiMotion.current.spatial(), initialScale = 0.92f),
                                exit = fadeOut(InamiMotion.current.fastEffects()) + scaleOut(InamiMotion.current.fastSpatial(), targetScale = 0.92f),
                            ) {
                                IconButton(onClick = {
                                    haptic.successPulse()
                                    onShuffle()
                                },
                                    shapes = IconButtonDefaults.shapes(),) {
                                    Icon(Icons.Filled.Shuffle, contentDescription = "Shuffle")
                                }
                            }
                        }
                    } else {
                        TextButton(
                            onClick = {
                                haptic.successPulse()
                                onToggleLibrary()
                            },
                            enabled = !state.libraryUpdating,
                            shapes = ButtonDefaults.shapes(),
                        ) {
                            AnimatedContent(
                                targetState = state.isInLibrary,
                                transitionSpec = { fadeIn(motion.effects()) togetherWith fadeOut(motion.fastEffects()) },
                                label = "online playlist library state",
                            ) { isInLibrary ->
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(
                                        imageVector = if (isInLibrary) Icons.Filled.Check else Icons.Filled.LibraryAdd,
                                        contentDescription = null,
                                    )
                                    Spacer(Modifier.width(6.dp))
                                    Text(if (isInLibrary) "In Library" else "Add")
                                }
                            }
                        }
                    }
                },
                windowInsets = WindowInsets(0, 0, 0, 0),
            )
        },
    ) { padding ->
        when {
            state.loading -> YouTubeMusicPlaylistSkeleton(
                modifier = Modifier.padding(padding).fillMaxSize(),
            )
            state.error != null && state.tracks.isEmpty() -> Box(
                Modifier.padding(padding).fillMaxSize().padding(24.dp),
                contentAlignment = Alignment.Center,
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(state.error)
                    Button(onClick = onRetry, modifier = Modifier.padding(top = 16.dp), shapes = ButtonDefaults.shapes()) {
                        Text("Retry")
                    }
                }
            }
            else -> Box(Modifier.padding(padding).fillMaxSize()) {
                val listPadding = PaddingValues(bottom = contentPadding.calculateBottomPadding())
                InamiFastScrollbar(
                    listState = listState,
                    items = state.tracks,
                    itemKey = { it.sourceId },
                    labelForItem = { track, _, _ -> unicodeBucket(track.title, locale) },
                    onDraggingChanged = { isFastScrollbarDragging = it },
                    contentPadding = listPadding,
                    modifier = Modifier.fillMaxSize(),
                ) {
                LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = listPadding,
                ) {
                    itemsIndexed(state.tracks, key = { _, track -> track.sourceId }) { index, track ->
                        val haptic = LocalHapticController.current
                        ListItem(
                            modifier = Modifier.clickable {
                                haptic.microDialPrecision()
                                onPlay(track)
                            },
                            headlineContent = {
                                Text(
                                    text = track.title,
                                    fontWeight = playlistTrackFontWeight(track.sourceId == playingVideoId),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            },
                            supportingContent = { Text(track.artist.orEmpty(), maxLines = 1) },
                            leadingContent = {
                                if (track.thumbnailUrl != null) {
                                    ArtworkImage(
                                        model = track.thumbnailUrl,
                                        contentDescription = null,
                                        modifier = Modifier.size(48.dp),
                                        shape = InamiArtworkShapes.thumbnail,
                                        crossfade = false,
                                    )
                                } else Text("${index + 1}")
                            },
                            trailingContent = {
                                when {
                                    track.sourceId in state.resolvingIds ->
                                        LoadingIndicator(Modifier.size(20.dp))
                                    else -> Icon(Icons.Filled.PlayArrow, contentDescription = "Play")
                                }
                            },
                        )
                    }
                    state.error?.let { message -> item("error") { Text(message, Modifier.padding(16.dp)) } }
                }
                }
            }
        }
    }
}

@Composable
private fun YouTubeMusicPlaylistSkeleton(modifier: Modifier = Modifier) {
    LazyColumn(modifier = modifier, userScrollEnabled = false) {
        items(10, key = { "skeleton_$it" }) {
            ListItem(
                headlineContent = {
                    Surface(
                        modifier = Modifier.width(190.dp).height(16.dp),
                        shape = RoundedCornerShape(8.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerHighest,
                    ) {}
                },
                supportingContent = {
                    Surface(
                        modifier = Modifier.padding(top = 7.dp).width(120.dp).height(12.dp),
                        shape = RoundedCornerShape(6.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    ) {}
                },
                leadingContent = {
                    Surface(
                        modifier = Modifier.size(48.dp),
                        shape = InamiArtworkShapes.thumbnail,
                        color = MaterialTheme.colorScheme.surfaceContainerHighest,
                    ) {}
                },
                trailingContent = {
                    Surface(
                        modifier = Modifier.size(20.dp),
                        shape = RoundedCornerShape(10.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    ) {}
                },
            )
        }
    }
}

@Composable
fun PlaylistImportStateDialog(
    state: PlaylistImportState,
    onDismiss: () -> Unit,
    onOpenPlaylist: (Long) -> Unit,
    onResolveNotFound: ((Long, PlaylistImportLog) -> Unit)? = null,
) {
    when (val current = state) {
        PlaylistImportState.Idle -> Unit
        PlaylistImportState.Importing -> AlertDialog(
            onDismissRequest = {},
            title = { Text("Importing playlist") },
            text = { Row { LoadingIndicator(modifier = Modifier.size(24.dp)); Text("  Matching songs in your library…") } },
            confirmButton = {},
        )
        is PlaylistImportState.Complete -> PlaylistImportReportDialog(
            playlistName = current.playlistName,
            log = current.log,
            onDismiss = onDismiss,
            onOpenPlaylist = {
                onDismiss()
                onOpenPlaylist(current.playlistId)
            },
            onResolveNotFound = if (onResolveNotFound != null && current.log.notFound.isNotEmpty()) {
                {
                    onResolveNotFound(current.playlistId, current.log)
                    onDismiss()
                }
            } else {
                null
            },
        )
        is PlaylistImportState.Error -> AlertDialog(
            onDismissRequest = onDismiss,
            title = { Text("Import failed") },
            text = { Text(current.message) },
            confirmButton = { TextButton(onClick = onDismiss, shapes = ButtonDefaults.shapes()) { Text("OK") } },
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun PlaylistRow(
    playlist: Playlist,
    onClick: () -> Unit,
    onOptions: () -> Unit,
) {
    ListItem(
        modifier = Modifier.combinedClickable(onClick = onClick, onLongClick = onOptions),
        headlineContent = { Text(playlist.name, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        supportingContent = {
            Text(
                playlist.trackCount.toString() + " " +
                    if (playlist.trackCount == 1) "song" else "songs",
            )
        },
        leadingContent = { PlaylistLeadingArtwork(playlist) },
        trailingContent = {
            if (playlist.isSmart) {
                Icon(Icons.Filled.AutoMode, contentDescription = "Smart playlist")
            }
        },
    )
}

private fun shareOnlinePlaylist(context: android.content.Context, playlist: YouTubeMusicPlaylist) {
    val playlistId = playlist.id.removePrefix("VL")
    sharePlaylistText(
        context = context,
        title = playlist.title,
        text = "${playlist.title}\n\nhttps://music.youtube.com/playlist?list=$playlistId",
    )
}

private fun sharePlaylistText(context: android.content.Context, title: String, text: String) {
    val intent = android.content.Intent(android.content.Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(android.content.Intent.EXTRA_SUBJECT, title)
        putExtra(android.content.Intent.EXTRA_TEXT, text)
    }
    context.startActivity(android.content.Intent.createChooser(intent, "Share playlist"))
}

@Composable
fun CreatePlaylistDialog(
    onDismiss: () -> Unit,
    onCreate: (String) -> Unit,
    onImport: (name: String, sourceName: String, content: String) -> Unit,
    onError: (String) -> Unit,
    onBulkImport: () -> Unit = {},
) {
    var name by remember { mutableStateOf("") }
    var showImportChoice by remember { mutableStateOf(false) }
    val focusRequester = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val importer = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) scope.launch {
            runCatching {
                withContext(Dispatchers.IO) {
                    val sourceName = context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                        ?.use { cursor ->
                            if (cursor.moveToFirst()) cursor.getString(0) else null
                        } ?: "Imported playlist.m3u"
                    val content = context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
                        ?: error("The selected file could not be read")
                    Triple(name.ifBlank { sourceName.substringBeforeLast('.').ifBlank { "Imported playlist" } }, sourceName, content)
                }
            }.onSuccess { (playlistName, sourceName, content) ->
                onImport(playlistName, sourceName, content)
            }.onFailure { onError(it.userMessage ?: "The selected file could not be read") }
        }
    }
    if (showImportChoice) {
        AlertDialog(
            onDismissRequest = { showImportChoice = false },
            title = { Text("Import playlist") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "Choose a file from this device or add several public YouTube Music playlists.",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Button(
                        onClick = {
                            showImportChoice = false
                            importer.launch(
                                arrayOf(
                                    "audio/x-mpegurl",
                                    "audio/mpegurl",
                                    "application/vnd.apple.mpegurl",
                                    "text/plain",
                                    "*/*",
                                ),
                            )
                        },
                        modifier = Modifier.fillMaxWidth(),
                        shapes = ButtonDefaults.shapes(),
                    ) {
                        Text("Import M3U file")
                    }
                    Button(
                        onClick = onBulkImport,
                        modifier = Modifier.fillMaxWidth(),
                        shapes = ButtonDefaults.shapes(),
                    ) {
                        Text("Bulk playlist URLs")
                    }
                }
            },
            confirmButton = {},
            dismissButton = {
                TextButton(onClick = { showImportChoice = false }, shapes = ButtonDefaults.shapes()) { Text("Back") }
            },
        )
        return
    }

    LaunchedEffect(Unit) {
        focusRequester.requestFocus()
        keyboard?.show()
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("New playlist") },
        text = {
            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                label = { Text("Name") },
                singleLine = true,
                modifier = Modifier.focusRequester(focusRequester),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(
                    onDone = { if (name.isNotBlank()) onCreate(name) },
                ),
            )
        },
        confirmButton = {
            TextButton(onClick = { onCreate(name) }, enabled = name.isNotBlank(), shapes = ButtonDefaults.shapes()) { Text("Create") }
        },
        dismissButton = {
            Row {
                TextButton(
                    onClick = {
                        keyboard?.hide()
                        showImportChoice = true
                    },
                    shapes = ButtonDefaults.shapes(),
                ) {
                    Text("Import")
                }
                TextButton(onClick = onDismiss, shapes = ButtonDefaults.shapes()) { Text("Cancel") }
            }
        },
    )
}

@Composable
fun PlaylistImportReportDialog(
    playlistName: String,
    log: PlaylistImportLog,
    onDismiss: () -> Unit,
    onOpenPlaylist: (() -> Unit)? = null,
    onResolveNotFound: (() -> Unit)? = null,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Import complete") },
        text = {
            LazyColumn {
                item {
                    Text("From ${log.sourceName}\n$playlistName: ${log.added.size} added, ${log.notFound.size} not found")
                }
                if (log.added.isNotEmpty()) {
                    item { Text("Added", style = androidx.compose.material3.MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 16.dp)) }
                    itemsIndexed(log.added, key = { index, _ -> "added_$index" }) { _, item ->
                        ListItem(
                            headlineContent = { Text(item.matchedTitle.orEmpty(), maxLines = 1) },
                            supportingContent = { Text(item.matchedArtist.orEmpty(), maxLines = 1) },
                        )
                    }
                }
                if (log.notFound.isNotEmpty()) {
                    item { Text("Not found", style = androidx.compose.material3.MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 16.dp)) }
                    itemsIndexed(log.notFound, key = { index, _ -> "missing_$index" }) { _, item ->
                        ListItem(headlineContent = { Text(item.sourceEntry.substringAfterLast('/').substringAfterLast('\\'), maxLines = 2) })
                    }
                }
            }
        },
        confirmButton = {
            if (onOpenPlaylist != null) TextButton(onClick = onOpenPlaylist, shapes = ButtonDefaults.shapes()) { Text("View playlist") }
            else {
                Row {
                    if (onResolveNotFound != null) {
                        TextButton(onClick = onResolveNotFound, shapes = ButtonDefaults.shapes()) { Text("Resolve not found") }
                    }
                    TextButton(onClick = onDismiss, shapes = ButtonDefaults.shapes()) { Text("Done") }
                }
            }
        },
        dismissButton = if (onOpenPlaylist != null) {
            {
                Row {
                    if (onResolveNotFound != null) {
                        TextButton(onClick = onResolveNotFound, shapes = ButtonDefaults.shapes()) { Text("Resolve not found") }
                    }
                    TextButton(onClick = onDismiss, shapes = ButtonDefaults.shapes()) { Text("Done") }
                }
            }
        } else null,
    )
}
