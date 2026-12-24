package com.tanos.inami.feature.library.playlist

import com.tanos.inami.model.service
import com.tanos.inami.data.canOnlyFollow
import com.tanos.inami.provider.ui.LocalProviders
import com.tanos.inami.provider.ProviderCapability

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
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
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tanos.inami.designsystem.component.scrollTopFade
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.designsystem.LocalHapticController
import androidx.compose.animation.Crossfade
import com.tanos.inami.feature.library.browse.LibraryStateHost
import com.tanos.inami.feature.library.browse.FavouritesViewModel
import com.tanos.inami.feature.library.browse.LibrarySortField
import com.tanos.inami.feature.library.browse.LibraryViewModel
import com.tanos.inami.feature.library.browse.InamiFastScrollbar
import com.tanos.inami.feature.library.browse.LibraryCollection
import com.tanos.inami.model.CollectionLayout
import com.tanos.inami.feature.library.browse.ScrollToTopOnSortChange
import com.tanos.inami.feature.library.browse.playlistListFastScrollLabel
import com.tanos.inami.model.Playlist
import com.tanos.inami.model.PlaylistImportLog
import com.tanos.inami.model.YouTubeMusicPlaylist
import com.tanos.inami.data.YouTubeMusicConnection
import com.tanos.inami.feature.library.model.UiState
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PlaylistsScreen(
    onOpenPlaylist: (Long) -> Unit,
    onOpenSmartPlaylist: (Long) -> Unit,
    /** Opens the liked songs of all accounts together; null lists each account's own. */
    onOpenLikedSongs: (() -> Unit)?,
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
    val importFile = rememberPlaylistFileImporter(
        onImport = viewModel::importPlaylist,
        onError = viewModel::reportImportError,
    )
    val crossSyncLinks by viewModel.crossSyncLinks.collectAsStateWithLifecycle()
    val syncedWith = remember(crossSyncLinks) { crossSyncLinks.filterNot { it.autoLinked }.associate { it.localPlaylistId to it.service } }
    val onlineSources = remember(crossSyncLinks) {
        crossSyncLinks.filter { it.synced && it.fromYouTubeMusic }.associate { it.localPlaylistId to it.service }
    }
    val onlineCopies by viewModel.onlineCopies.collectAsStateWithLifecycle()
    val choice by viewModel.onlineChoice.collectAsStateWithLifecycle()
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    var choiceTarget by remember { mutableStateOf<YouTubeMusicPlaylist?>(null) }
    val autoPlaylistIds by viewModel.autoPlaylistIds.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) { viewModel.refreshLinkedOnlinePlaylistsOnce() }
    val display by libraryViewModel.libraryDisplay.collectAsStateWithLifecycle()
    val playlistsLayout = display?.playlistsLayout ?: CollectionLayout.LIST
    val context = LocalContext.current
    var selectedPlaylist by remember { mutableStateOf<Playlist?>(null) }
    var selectedOnlinePlaylist by remember { mutableStateOf<YouTubeMusicPlaylist?>(null) }
    var likedOptions by remember { mutableStateOf<List<LikedSongsSide>>(emptyList()) }
    var shareTarget by remember { mutableStateOf<Playlist?>(null) }
    var onlineShareTarget by remember { mutableStateOf<YouTubeMusicPlaylist?>(null) }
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

    val accountPlaylists = (youtubeMusicConnection as? YouTubeMusicConnection.Connected)?.library?.playlists.orEmpty()
    val entries = playlistListEntries(
        playlists = (rawState as? UiState.Content)?.data.orEmpty(),
        links = crossSyncLinks,
        accountPlaylists = accountPlaylists.filterNot { it.title.contains("Episodes for later", ignoreCase = true) },
        copies = onlineCopies,
    )
    val playlistItems = if (sortFilter.field == LibrarySortField.SHUFFLED) {
        remember(entries, crossSyncLinks, favoriteIds, sortFilter, autoPlaylistIds) {
            combinedPlaylistItems(
                entries = entries,
                links = crossSyncLinks,
                favoriteLocalIds = favoriteIds,
                state = sortFilter,
                autoPlaylistIds = autoPlaylistIds,
            )
        }
    } else {
        remember(entries, crossSyncLinks, favoriteIds, sortFilter, habitScores, autoPlaylistIds) {
            combinedPlaylistItems(
                entries = entries,
                links = crossSyncLinks,
                favoriteLocalIds = favoriteIds,
                state = sortFilter,
                habitScores = habitScores,
                autoPlaylistIds = autoPlaylistIds,
            )
        }
    }
    val filteredEmpty = sortFilter.filters.isNotEmpty() &&
        playlistItems.isEmpty() &&
        (entries.local.isNotEmpty() || entries.online.isNotEmpty())
    var kindFilter by rememberSaveable { mutableStateOf<PlaylistKind?>(null) }
    val availableKinds = remember(playlistItems, autoPlaylistIds, onlineSources) {
        playlistItems.mapTo(HashSet()) { it.kind(autoPlaylistIds, onlineSources) }.sortedBy(PlaylistKind::ordinal)
    }
    val activeKind = kindFilter?.takeIf { it in availableKinds }
    val visibleItems: List<PlaylistTabItem> = remember(playlistItems, activeKind, autoPlaylistIds, onlineSources, crossSyncLinks, accountPlaylists) {
        when {
            activeKind != null -> playlistItems.filter { it.kind(autoPlaylistIds, onlineSources) == activeKind }
            onOpenLikedSongs != null -> playlistItems.withOneLikedSongs(crossSyncLinks, accountPlaylists)
            else -> playlistItems
        }
    }

    Box(modifier) {
        Scaffold(
            modifier = Modifier.fillMaxSize(),
            contentWindowInsets = WindowInsets(0, 0, 0, 0),
        ) { innerPadding ->
            val listPadding = PaddingValues(bottom = contentPadding.calculateBottomPadding())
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
                if (availableKinds.size > 1) {
                    PlaylistsTabHeader(
                        kinds = availableKinds,
                        selectedKind = activeKind,
                        onKindChange = { kindFilter = it },
                    )
                }
                PlaylistRefreshBox(
                    isRefreshing = refreshing || repositoryRefreshing,
                    onRefresh = {
                        refreshing = true
                        viewModel.refreshPlaylists { refreshing = false }
                    },
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                ) {
                    if (playlistItems.isNotEmpty()) {
                        Crossfade(targetState = playlistsLayout, animationSpec = InamiMotion.current.effects(), label = "playlistsLayout") { layout ->
                            LibraryCollection(
                                layout = layout,
                                items = visibleItems,
                                itemKey = PlaylistTabItem::key,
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
                                sortKey = sortFilter to activeKind,
                                contentPadding = listPadding,
                                fadeInset = 0.dp,
                                contentType = { item -> item::class },
                            ) { item, index ->
                                val haptic = LocalHapticController.current
                                when (item) {
                                    is LikedSongsItem -> {
                                        val open: () -> Unit = { onOpenLikedSongs?.invoke() }
                                        if (layout == CollectionLayout.LIST) {
                                            LikedSongsListRow(
                                                item = item,
                                                onClick = {
                                                    haptic.microDialPrecision()
                                                    open()
                                                },
                                                onOptions = {
                                                    haptic.sectionOpen()
                                                    likedOptions = item.sides
                                                },
                                            )
                                        } else {
                                            LikedSongsCollectionTile(
                                                item = item,
                                                layout = layout,
                                                index = index,
                                                count = visibleItems.size,
                                                onClick = open,
                                                onOptions = { likedOptions = item.sides },
                                            )
                                        }
                                    }
                                    is PlaylistListItem.Local -> {
                                        val playlist = item.playlist
                                        val open: () -> Unit = {
                                            if (playlist.isSmart) onOpenSmartPlaylist(playlist.id) else onOpenPlaylist(playlist.id)
                                        }
                                        val options: () -> Unit = {
                                            if (playlist.isSmart) onOpenSmartPlaylist(playlist.id) else selectedPlaylist = playlist
                                        }
                                        if (layout == CollectionLayout.LIST) {
                                            LocalPlaylistListRow(
                                                playlist = playlist,
                                                auto = playlist.id in autoPlaylistIds,
                                                syncedWith = syncedWith[playlist.id],
                                                source = onlineSources[playlist.id],
                                                onClick = {
                                                    haptic.microDialPrecision()
                                                    open()
                                                },
                                                onOptions = {
                                                    haptic.sectionOpen()
                                                    options()
                                                },
                                            )
                                        } else {
                                            PlaylistCollectionTile(
                                                playlist = playlist,
                                                auto = playlist.id in autoPlaylistIds,
                                                syncedWith = syncedWith[playlist.id],
                                                source = onlineSources[playlist.id],
                                                layout = layout,
                                                index = index,
                                                count = visibleItems.size,
                                                onClick = open,
                                                onOptions = options,
                                            )
                                        }
                                    }
                                    is PlaylistListItem.Online -> {
                                        val playlist = item.playlist
                                        if (layout == CollectionLayout.LIST) {
                                            OnlinePlaylistListRow(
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
                                        } else {
                                            OnlinePlaylistCollectionTile(
                                                playlist = playlist,
                                                layout = layout,
                                                index = index,
                                                count = visibleItems.size,
                                                onClick = { onOpenOnlinePlaylist(playlist) },
                                                onOptions = { selectedOnlinePlaylist = playlist },
                                            )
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
                            emptyVerticalBias = if (filteredEmpty) 0.5f else 0.42f,
                            modifier = Modifier.fillMaxSize(),
                        ) { _ -> }
                    }
                }
            }
        }
        // Outside the Scaffold slot: the menu already pads itself 16 dp from the edge, the slot would add 16 dp more.
        PlaylistCreateFabMenu(
            onNewPlaylist = { showCreate = true },
            onImportFile = importFile,
            onBulkImport = if (LocalProviders.current.supports(ProviderCapability.STREAM)) onOpenBulkImport else null,
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(bottom = contentPadding.calculateBottomPadding()),
        )
    }

    if (showCreate) {
        CreatePlaylistDialog(
            onDismiss = { showCreate = false },
            onCreate = { name ->
                showCreate = false
                viewModel.createPlaylist(name) { id -> onOpenPlaylist(id) }
            },
        )
    }

    val downloadsAvailable = LocalProviders.current.supports(ProviderCapability.DOWNLOAD)
    if (likedOptions.isNotEmpty()) {
        LikedSongsOptionsSheet(
            sides = likedOptions,
            onPick = { side ->
                likedOptions = emptyList()
                when (val item = side.item) {
                    is PlaylistListItem.Local -> selectedPlaylist = item.playlist
                    is PlaylistListItem.Online -> selectedOnlinePlaylist = item.playlist
                }
            },
            onDismiss = { likedOptions = emptyList() },
        )
    }

    selectedPlaylist?.let { playlist ->
        val link = crossSyncLinks.firstOrNull { it.localPlaylistId == playlist.id }
        PlaylistActionsSheet(
            playlist = playlist,
            download = when {
                !downloadsAvailable || playlist.isSmart || playlist.id in autoPlaylistIds -> null
                link?.keepsOffline == true -> PlaylistDownloadChoice.STOP_KEEPING_OFFLINE
                link != null -> PlaylistDownloadChoice.KEEP_OFFLINE
                playlist.onlineTrackCount > 0 -> PlaylistDownloadChoice.DOWNLOAD
                else -> null
            },
            onDownload = { viewModel.setKeepOffline(playlist.id, it.startsDownloads) },
            crossSyncEnabled = !playlist.isSmart && playlist.id !in autoPlaylistIds &&
                LocalProviders.current.supports(ProviderCapability.STREAM),
            onPlay = { viewModel.playPlaylist(playlist.id) },
            onRename = { renameTarget = playlist },
            onChangeCover = {
                coverTargetId = playlist.id
                coverPicker.launch(arrayOf("image/*"))
            },
            onCrossSync = { onOpenCrossSync(playlist.id) },
            onShare = { shareTarget = playlist },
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
            download = when {
                !downloadsAvailable || playlist.trackCount == 0 -> null
                link?.keepsOffline == true -> PlaylistDownloadChoice.STOP_KEEPING_OFFLINE
                else -> PlaylistDownloadChoice.KEEP_OFFLINE
            },
            crossSyncEnabled = link != null && !link.autoLinked,
            deleteAvailable = !playlist.isLikedSongs,
            onPlay = { viewModel.playYouTubeMusicPlaylist(playlist) },
            onDownload = { choice ->
                if (choice.startsDownloads) viewModel.keepOnlinePlaylistOffline(playlist)
                else link?.let { viewModel.setKeepOffline(it.localPlaylistId, enabled = false) }
            },
            onCrossSync = { link?.let { onOpenCrossSync(it.localPlaylistId) } },
            onShare = { onlineShareTarget = playlist },
            onDelete = { onlineDeleteTarget = playlist },
            onDismiss = { selectedOnlinePlaylist = null },
            onChooseKind = {
                viewModel.resetOnlineChoice()
                choiceTarget = playlist
            }.takeIf {
                link?.synced != true && (youtubeMusicConnection as? YouTubeMusicConnection.Connected)?.library?.playlists
                    ?.any { it.id.removePrefix("VL") == playlist.id.removePrefix("VL") } == true
            },
        )
    }

    choiceTarget?.let { playlist ->
        OnlinePlaylistChoiceSheet(
            title = playlist.title,
            service = playlist.service,
            ui = choice,
            followOnly = (youtubeMusicConnection as? YouTubeMusicConnection.Connected)?.library?.canOnlyFollow(playlist.id) == true,
            syncOn = settings.crossSyncEnabled,
            onDecide = { decision -> viewModel.decideOnlinePlaylist(playlist, decision) { choiceTarget = null } },
            onDismiss = { choiceTarget = null },
        )
    }

    shareTarget?.let { playlist ->
        LibraryPlaylistShareSheet(playlist, viewModel, onDismiss = { shareTarget = null })
    }

    onlineShareTarget?.let { playlist ->
        OnlineLibraryPlaylistShareSheet(playlist, viewModel, onDismiss = { onlineShareTarget = null })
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
        val link = crossSyncLinks.firstOrNull { it.localPlaylistId == playlist.id }
        AlertDialog(
            onDismissRequest = { deleteTarget = null },
            title = { Text("Delete playlist?") },
            text = {
                Text(
                    if (link != null && link.fromYouTubeMusic && link.editsOnline) {
                        link.service.deleteEverywhereText()
                    } else if (link != null) {
                        "This deletes the playlist from this phone. Songs stay in your library, and the playlist stays on ${link.service.label}."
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
            !it.fromYouTubeMusic && it.remotePlaylistId.removePrefix("VL") == playlist.id.removePrefix("VL")
        }
        AlertDialog(
            onDismissRequest = { onlineDeleteTarget = null },
            title = { Text("Delete online playlist?") },
            text = {
                Text(
                    playlist.service.deleteOnlineText(localStays = linked),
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
        onResolveNotFound = if (importSettings.streamingEnabled || importSettings.soulseekEnabled) {
            viewModel::startResolveNotFound
        } else {
            null
        },
    )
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
            title = { Text(current.title) },
            text = { Text(current.message) },
            confirmButton = { TextButton(onClick = onDismiss, shapes = ButtonDefaults.shapes()) { Text("OK") } },
        )
    }
}


@Composable
fun CreatePlaylistDialog(
    onDismiss: () -> Unit,
    onCreate: (String) -> Unit,
) {
    var name by remember { mutableStateOf("") }
    var submitted by remember { mutableStateOf(false) }
    val focusRequester = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    // The dialog closes a frame after Create; a second tap inside that frame would make a second playlist.
    fun submit() {
        if (submitted || name.isBlank()) return
        submitted = true
        onCreate(name)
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
                    onDone = { submit() },
                ),
            )
        },
        confirmButton = {
            TextButton(onClick = ::submit, enabled = name.isNotBlank() && !submitted, shapes = ButtonDefaults.shapes()) { Text("Create") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, shapes = ButtonDefaults.shapes()) { Text("Cancel") }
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
