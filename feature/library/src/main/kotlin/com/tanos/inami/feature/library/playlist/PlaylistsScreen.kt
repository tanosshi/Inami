package com.tanos.inami.feature.library.playlist

import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.Icons
import com.tanos.inami.designsystem.component.InamiConfirmDialog
import com.tanos.inami.common.timeAgo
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.designsystem.LocalHapticController
import androidx.compose.animation.Crossfade
import com.tanos.inami.feature.library.browse.LibraryStateHost
import com.tanos.inami.feature.library.browse.FavouritesViewModel
import com.tanos.inami.feature.library.browse.LibrarySortField
import com.tanos.inami.feature.library.browse.LibraryViewModel
import com.tanos.inami.feature.library.browse.LibraryCollection
import com.tanos.inami.model.CollectionLayout
import com.tanos.inami.feature.library.browse.playlistListFastScrollLabel
import com.tanos.inami.model.Playlist
import com.tanos.inami.model.YouTubeMusicPlaylist
import com.tanos.inami.model.isLibrarySongs
import com.tanos.inami.data.YouTubeMusicConnection
import com.tanos.inami.feature.library.model.UiState
import kotlinx.coroutines.launch
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import com.tanos.inami.designsystem.component.AppMessages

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
    PlaylistsTab(
        onOpenPlaylist, onOpenSmartPlaylist, onOpenLikedSongs, modifier, contentPadding, onOpenOnlinePlaylist, onOpenCrossSync,
        onOpenBulkImport, viewModel, libraryViewModel, favouritesViewModel, hiltViewModel(),
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PlaylistsTab(
    onOpenPlaylist: (Long) -> Unit,
    onOpenSmartPlaylist: (Long) -> Unit,
    onOpenLikedSongs: (() -> Unit)?,
    modifier: Modifier,
    contentPadding: PaddingValues,
    onOpenOnlinePlaylist: (YouTubeMusicPlaylist) -> Unit,
    onOpenCrossSync: (Long) -> Unit,
    onOpenBulkImport: () -> Unit,
    viewModel: PlaylistViewModel,
    libraryViewModel: LibraryViewModel,
    favouritesViewModel: FavouritesViewModel,
    pinsViewModel: PlaylistPinsViewModel,
) {
    val pins by pinsViewModel.pins.collectAsStateWithLifecycle()
    val rawState by viewModel.playlists.collectAsStateWithLifecycle()
    val sortFilter by libraryViewModel.playlistSortFilterState.collectAsStateWithLifecycle()
    val habitScores by libraryViewModel.playlistHabitScores.collectAsStateWithLifecycle()
    val favoriteIds by favouritesViewModel.favoritePlaylistIds.collectAsStateWithLifecycle()
    val importState by viewModel.importState.collectAsStateWithLifecycle()
    val youtubeMusicConnection by viewModel.youtubeMusicConnection.collectAsStateWithLifecycle()
    var showCreate by rememberSaveable { mutableStateOf(false) }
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
    // Ids, saved: a rotation or a long stay in the file picker must not lose what was being done to which playlist.
    var shareId by rememberSaveable { mutableStateOf<Long?>(null) }
    var onlineShareId by rememberSaveable { mutableStateOf<String?>(null) }
    var renameId by rememberSaveable { mutableStateOf<Long?>(null) }
    var deleteId by rememberSaveable { mutableStateOf<Long?>(null) }
    var onlineDeleteId by rememberSaveable { mutableStateOf<String?>(null) }
    var coverTargetId by rememberSaveable { mutableStateOf<Long?>(null) }
    val deletingOnline by viewModel.deletingOnline.collectAsStateWithLifecycle()
    LaunchedEffect(viewModel) { viewModel.notices.collect(AppMessages::show) }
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
        remember(entries, crossSyncLinks, favoriteIds, sortFilter, autoPlaylistIds, pins) {
            combinedPlaylistItems(
                entries = entries,
                links = crossSyncLinks,
                favoriteLocalIds = favoriteIds,
                state = sortFilter,
                autoPlaylistIds = autoPlaylistIds,
                pins = pins,
            )
        }
    } else {
        remember(entries, crossSyncLinks, favoriteIds, sortFilter, habitScores, autoPlaylistIds, pins) {
            combinedPlaylistItems(
                entries = entries,
                links = crossSyncLinks,
                favoriteLocalIds = favoriteIds,
                state = sortFilter,
                habitScores = habitScores,
                autoPlaylistIds = autoPlaylistIds,
                pins = pins,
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
            // The shell draws the page colour, which changes during a swipe.
            containerColor = Color.Transparent,
            contentColor = MaterialTheme.colorScheme.onSurface,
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
                                        lastPlayedSec = item.lastPlayedSec(pins),
                                    )
                                },
                                sortKey = Triple(sortFilter, activeKind, pins.order),
                                contentPadding = listPadding,
                                fadeInset = 0.dp,
                                testTag = "playlists_list",
                                contentType = { item -> item::class },
                                animateMoves = true,
                            ) { item, index ->
                                val haptic = LocalHapticController.current
                                val pinned = item.isPinned(pins)
                                val played = if (sortFilter.field == LibrarySortField.LAST_PLAYED) {
                                    item.lastPlayedSec(pins)?.let { "Played ${timeAgo(it * 1_000)}" } ?: "Not played yet"
                                } else {
                                    null
                                }
                                when (item) {
                                    is LikedSongsItem -> {
                                        val open: () -> Unit = { onOpenLikedSongs?.invoke() }
                                        if (layout == CollectionLayout.LIST) {
                                            LikedSongsListRow(
                                                item = item,
                                                pinned = pinned,
                                                played = played,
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
                                                pinned = pinned,
                                                played = played,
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
                                                pinned = pinned,
                                                played = played,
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
                                                pinned = pinned,
                                                played = played,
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
                                                pinned = pinned,
                                                played = played,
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
                                                pinned = pinned,
                                                played = played,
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
        val id = playlist.id.toString()
        PlaylistActionsSheet(
            playlist = playlist,
            pin = PlaylistPinAction(pins.isPinned(id), onToggle = { pinsViewModel.toggle(id) }),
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
            onShuffle = { viewModel.playPlaylist(playlist.id, shuffled = true) },
            onRename = { renameId = playlist.id },
            onChangeCover = {
                coverTargetId = playlist.id
                coverPicker.launch(arrayOf("image/*"))
            },
            onCrossSync = { onOpenCrossSync(playlist.id) },
            onShare = { shareId = playlist.id },
            onDelete = { deleteId = playlist.id },
            onDismiss = { selectedPlaylist = null },
        )
    }

    selectedOnlinePlaylist?.let { playlist ->
        val link = crossSyncLinks.firstOrNull {
            it.remotePlaylistId.removePrefix("VL") == playlist.id.removePrefix("VL")
        }
        OnlinePlaylistActionsSheet(
            title = playlist.title,
            pin = PlaylistPinAction(pins.isPinned(playlist.id), onToggle = { pinsViewModel.toggle(playlist.id) }),
            songCount = playlist.trackCount,
            artworkModel = playlist.thumbnailUrl,
            download = when {
                !downloadsAvailable || playlist.trackCount == 0 -> null
                link?.keepsOffline == true -> PlaylistDownloadChoice.STOP_KEEPING_OFFLINE
                else -> PlaylistDownloadChoice.KEEP_OFFLINE
            },
            crossSyncEnabled = link != null && !link.autoLinked,
            deleteAvailable = !playlist.isLikedSongs && !playlist.isLibrarySongs,
            onPlay = { viewModel.playYouTubeMusicPlaylist(playlist) },
            onShuffle = { viewModel.playYouTubeMusicPlaylist(playlist, shuffled = true) },
            onDownload = { choice ->
                if (choice.startsDownloads) viewModel.keepOnlinePlaylistOffline(playlist)
                else link?.let { viewModel.setKeepOffline(it.localPlaylistId, enabled = false) }
            },
            onCrossSync = { link?.let { onOpenCrossSync(it.localPlaylistId) } },
            onShare = { onlineShareId = playlist.id },
            onDelete = { onlineDeleteId = playlist.id },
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

    fun local(id: Long?): Playlist? = id?.let { entries.local.firstOrNull { playlist -> playlist.id == it } }
    fun online(id: String?): YouTubeMusicPlaylist? =
        id?.let { (entries.online.asSequence() + accountPlaylists).firstOrNull { playlist -> playlist.id == it } }

    local(shareId)?.let { playlist ->
        LibraryPlaylistShareSheet(playlist, viewModel, onDismiss = { shareId = null })
    }

    online(onlineShareId)?.let { playlist ->
        OnlineLibraryPlaylistShareSheet(playlist, viewModel, onDismiss = { onlineShareId = null })
    }

    local(renameId)?.let { playlist ->
        RenamePlaylistDialog(
            name = playlist.name,
            onRename = { name -> viewModel.renamePlaylist(playlist.id, name) },
            onDismiss = { renameId = null },
        )
    }

    local(deleteId)?.let { playlist ->
        val link = crossSyncLinks.firstOrNull { it.localPlaylistId == playlist.id }
        InamiConfirmDialog(
            title = "Delete “${playlist.name}”?",
            text = if (link != null && link.fromYouTubeMusic && link.editsOnline) {
                link.service.deleteEverywhereText()
            } else if (link != null) {
                "This deletes the playlist from this phone. Songs stay in your library, and the playlist stays on ${link.service.label}."
            } else {
                "The playlist is gone for good. Its songs stay in your library."
            },
            confirmLabel = "Delete",
            onConfirm = {
                viewModel.deletePlaylist(playlist.id, onFailed = viewModel::showDeleteProblem)
                deleteId = null
            },
            onDismiss = { deleteId = null },
            icon = Icons.Rounded.Delete,
            destructive = true,
        )
    }

    online(onlineDeleteId)?.let { playlist ->
        val linked = crossSyncLinks.any {
            !it.fromYouTubeMusic && it.remotePlaylistId.removePrefix("VL") == playlist.id.removePrefix("VL")
        }
        val deleting = deletingOnline == playlist.id
        InamiConfirmDialog(
            title = "Delete “${playlist.title}” online?",
            confirmLabel = "Delete",
            onConfirm = {
                viewModel.deleteYouTubeMusicPlaylist(
                    playlist,
                    onDeleted = { onlineDeleteId = null },
                    onFailed = { problem ->
                        onlineDeleteId = null
                        viewModel.showDeleteProblem(problem)
                    },
                )
            },
            onDismiss = { if (!deleting) onlineDeleteId = null },
            icon = Icons.Rounded.Delete,
            destructive = true,
            confirmEnabled = deletingOnline == null,
            dismissEnabled = !deleting,
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(playlist.service.deleteOnlineText(localStays = linked))
                AnimatedVisibility(
                    visible = deleting,
                    enter = fadeIn(InamiMotion.current.effects()) + expandVertically(InamiMotion.current.spatial()),
                    exit = fadeOut(InamiMotion.current.effects()) + shrinkVertically(InamiMotion.current.spatial()),
                ) {
                    LoadingIndicator(Modifier.padding(top = 16.dp).size(48.dp).semantics { contentDescription = "Deleting" })
                }
            }
        }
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
