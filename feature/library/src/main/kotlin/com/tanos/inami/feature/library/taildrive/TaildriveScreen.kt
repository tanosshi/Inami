package com.tanos.inami.feature.library.taildrive

import com.tanos.inami.data.downloadFolderPickerStart
import com.tanos.inami.designsystem.component.InamiDropdownMenuItem
import com.tanos.inami.designsystem.component.InamiDropdownMenu
import com.tanos.inami.designsystem.component.InamiTooltip
import android.content.Context
import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.PlaylistPlay
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.DownloadDone
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.SaveAlt
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LargeFlexibleTopAppBar
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.PullToRefreshDefaults
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tanos.inami.data.TaildriveFailure
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.designsystem.component.ArtworkImage
import com.tanos.inami.designsystem.component.InamiArtworkShapes
import com.tanos.inami.designsystem.component.InamiDecorativeShape
import com.tanos.inami.designsystem.component.SegmentedListDefaults
import com.tanos.inami.designsystem.component.SegmentedListHeader
import com.tanos.inami.model.TaildriveFolder
import com.tanos.inami.model.TaildriveFolderKind
import com.tanos.inami.model.TaildrivePath
import com.tanos.inami.model.TaildriveTransfer
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun TaildriveScreen(
    onNavigateUp: () -> Unit,
    onOpenDownloads: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: TaildriveViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val haptic = LocalHapticController.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    var askForDownloadFolder by rememberSaveable { mutableStateOf(false) }
    var songSheet by remember { mutableStateOf<TaildriveSongItem?>(null) }
    var folderSheet by remember { mutableStateOf<TaildriveFolder?>(null) }
    var menuOpen by remember { mutableStateOf(false) }
    var showAddressDialog by rememberSaveable { mutableStateOf(false) }
    val enterAddress = {
        haptic.accordionUnfold()
        showAddressDialog = true
    }
    val copyPolicy: () -> Unit = {
        copyTaildrivePolicy(context)
        scope.launch {
            snackbarHostState.currentSnackbarData?.dismiss()
            snackbarHostState.showSnackbar("Policy example copied. Paste it into your tailnet policy file.")
        }
    }
    val scrollPositions = remember { HashMap<String, Pair<Int, Int>>() }

    val folderPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        val granted = uri != null && runCatching {
            context.contentResolver.takePersistableUriPermission(
                uri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION,
            )
        }.isSuccess
        if (granted) viewModel.onDownloadFolderChosen(uri.toString()) else viewModel.onDownloadFolderDeclined()
    }

    LaunchedEffect(viewModel) {
        viewModel.events.collect { event ->
            when (event) {
                is TaildriveEvent.Message -> scope.launch {
                    snackbarHostState.currentSnackbarData?.dismiss()
                    val result = snackbarHostState.showSnackbar(
                        message = event.text,
                        actionLabel = if (event.opensDownloads) "View" else null,
                        withDismissAction = !event.opensDownloads,
                        duration = SnackbarDuration.Short,
                    )
                    if (result == SnackbarResult.ActionPerformed) onOpenDownloads()
                }
                TaildriveEvent.ChooseDownloadFolder -> askForDownloadFolder = true
            }
        }
    }

    BackHandler(enabled = state.canGoBack) {
        haptic.quickClick()
        viewModel.back()
    }

    val path = state.path
    Scaffold(
        modifier = modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        topBar = {
            LargeFlexibleTopAppBar(
                title = {
                    Text(
                        text = if (path == null || path.depth == 0) "Taildrive" else path.name,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                },
                subtitle = { Text(subtitleFor(path), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                navigationIcon = {
                    InamiTooltip("Back") {
                        IconButton(onClick = onNavigateUp, shapes = IconButtonDefaults.shapes()) {
                            Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                        }
                    }
                },
                actions = {
                    InamiTooltip("Refresh") {
                        IconButton(
                            onClick = {
                                haptic.quickClick()
                                viewModel.refresh()
                            },
                            enabled = path != null && !state.refreshing,
                            shapes = IconButtonDefaults.shapes(),
                        ) {
                            Icon(Icons.Rounded.Refresh, contentDescription = "Refresh")
                        }
                    }
                    Box {
                        InamiTooltip("More options") {
                            IconButton(
                                onClick = {
                                    haptic.quickClick()
                                    menuOpen = true
                                },
                                shapes = IconButtonDefaults.shapes(),
                            ) {
                                Icon(Icons.Rounded.MoreVert, contentDescription = "More options")
                            }
                        }
                        val isStartFolder = path != null && state.settings.startFolder == path
                        InamiDropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                            InamiDropdownMenuItem(
                                text = "Go to address",
                                leadingIcon = { Icon(Icons.Rounded.Link, contentDescription = null) },
                                onClick = {
                                    menuOpen = false
                                    enterAddress()
                                },
                            )
                            InamiDropdownMenuItem(
                                text = if (isStartFolder) "Stop opening here" else "Open here by default",
                                leadingIcon = { Icon(Icons.Rounded.PushPin, contentDescription = null) },
                                enabled = path != null && (path.depth > 0 || isStartFolder),
                                onClick = {
                                    menuOpen = false
                                    viewModel.setStartFolder(if (isStartFolder) null else path)
                                },
                            )
                            if (path?.isInsideShare == true) {
                                InamiDropdownMenuItem(
                                    text = "Save this folder",
                                    leadingIcon = { Icon(Icons.Rounded.SaveAlt, contentDescription = null) },
                                    onClick = {
                                        menuOpen = false
                                        viewModel.saveFolder()
                                    },
                                )
                            }
                            InamiDropdownMenuItem(
                                text = "Downloads",
                                leadingIcon = { Icon(Icons.Rounded.Download, contentDescription = null) },
                                onClick = {
                                    menuOpen = false
                                    onOpenDownloads()
                                },
                            )
                        }
                    }
                },
                scrollBehavior = scrollBehavior,
            )
        },
        snackbarHost = { SnackbarHost(snackbarHostState) },
    ) { innerPadding ->
        val pullState = rememberPullToRefreshState()
        PullToRefreshBox(
            isRefreshing = state.refreshing,
            onRefresh = {
                haptic.pullRefreshRelease()
                viewModel.refresh()
            },
            state = pullState,
            modifier = Modifier.padding(innerPadding).fillMaxSize(),
            indicator = {
                PullToRefreshDefaults.LoadingIndicator(
                    state = pullState,
                    isRefreshing = state.refreshing,
                    modifier = Modifier.align(Alignment.TopCenter),
                )
            },
        ) {
            val motion = InamiMotion.current
            AnimatedContent(
                targetState = BrowserFrame(path, state.content),
                contentKey = { it.path to it.content::class },
                transitionSpec = {
                    val from = initialState.path
                    val to = targetState.path
                    if (from == null || to == null || from == to) {
                        fadeIn(motion.effects()) togetherWith fadeOut(motion.fastEffects())
                    } else {
                        val forward = to.depth >= from.depth
                        (slideInHorizontally(motion.spatial()) { width -> if (forward) width / 6 else -width / 6 } +
                            fadeIn(motion.effects())) togetherWith
                            (slideOutHorizontally(motion.spatial()) { width -> if (forward) -width / 6 else width / 6 } +
                                fadeOut(motion.fastEffects()))
                    }
                },
                label = "taildriveFolder",
                modifier = Modifier.fillMaxSize(),
            ) { frame ->
                val framePath = frame.path
                when (val content = frame.content) {
                    TaildriveContent.Loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        LoadingIndicator()
                    }
                    is TaildriveContent.Failed -> TaildriveFailureState(
                        content = content,
                        atTop = framePath == null || framePath.depth == 0,
                        onRetry = {
                            haptic.quickClick()
                            viewModel.refresh()
                        },
                        onGoToTop = { viewModel.jumpTo(TaildrivePath.ROOT) },
                        onEnterAddress = enterAddress,
                        onCopyPolicy = copyPolicy,
                    )
                    is TaildriveContent.Loaded -> {
                        val key = content.listing.path.key
                        val listState = rememberLazyListState(
                            initialFirstVisibleItemIndex = scrollPositions[key]?.first ?: 0,
                            initialFirstVisibleItemScrollOffset = scrollPositions[key]?.second ?: 0,
                        )
                        DisposableEffect(key) {
                            onDispose {
                                scrollPositions[key] = listState.firstVisibleItemIndex to listState.firstVisibleItemScrollOffset
                            }
                        }
                        TaildriveListingContent(
                            content = content,
                            state = state,
                            listState = listState,
                            onJump = viewModel::jumpTo,
                            onOpenFolder = { folder ->
                                haptic.quickClick()
                                viewModel.open(folder)
                            },
                            onFolderMore = { folder ->
                                haptic.accordionUnfold()
                                folderSheet = folder
                            },
                            onSongClick = { song ->
                                haptic.microDialPrecision()
                                viewModel.onSongClick(song)
                            },
                            onSongMore = { song ->
                                haptic.accordionUnfold()
                                songSheet = song
                            },
                            onPlayAll = { viewModel.playAll(shuffle = false) },
                            onShuffle = { viewModel.playAll(shuffle = true) },
                            onSaveFolder = { viewModel.saveFolder() },
                            onCancelFolder = { viewModel.cancelTransfer(content.listing.path) },
                            onOpenDownloads = onOpenDownloads,
                            onEnterAddress = enterAddress,
                            onCopyPolicy = copyPolicy,
                        )
                    }
                }
            }
        }
    }

    if (showAddressDialog) {
        TaildriveAddressDialog(
            current = path,
            onOpen = viewModel::openAddress,
            onDismiss = { showAddressDialog = false },
        )
    }

    songSheet?.let { song ->
        val artworkUrl = (state.content as? TaildriveContent.Loaded)?.listing?.artworkUrl
        TaildriveSongSheet(
            song = song,
            artworkUrl = artworkUrl,
            saved = song.key in state.savedSongs,
            transfer = state.transfers[song.key],
            preparing = state.preparingSong == song.key,
            onDismiss = { songSheet = null },
            onStream = { viewModel.stream(song) },
            onSaveAndPlay = { viewModel.saveAndPlay(song) },
            onPlayNext = { viewModel.playNext(song) },
            onSave = { viewModel.save(song) },
            onCancel = { viewModel.cancelTransfer(song.file.path) },
        )
    }

    folderSheet?.let { folder ->
        val isStartFolder = state.settings.startFolder == folder.path
        TaildriveFolderSheet(
            folder = folder,
            transfer = state.transfers[folder.path.key],
            isStartFolder = isStartFolder,
            onDismiss = { folderSheet = null },
            onOpen = { viewModel.open(folder) },
            onSave = { viewModel.saveFolder(folder.path) },
            onCancel = { viewModel.cancelTransfer(folder.path) },
            onToggleStart = { viewModel.setStartFolder(if (isStartFolder) null else folder.path) },
        )
    }

    if (askForDownloadFolder) {
        AlertDialog(
            onDismissRequest = {
                askForDownloadFolder = false
                viewModel.onDownloadFolderDeclined()
            },
            icon = { Icon(Icons.Rounded.FolderOpen, contentDescription = null) },
            title = { Text("Choose a download folder") },
            text = {
                Text(
                    "Saved Taildrive songs go into a Taildrive folder inside it, laid out like the share. " +
                        "You can change it later in Settings › Downloads.",
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        askForDownloadFolder = false
                        folderPicker.launch(downloadFolderPickerStart(viewModel.currentDownloadFolder.value))
                    },
                    shapes = ButtonDefaults.shapes(),
                ) { Text("Choose folder") }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        askForDownloadFolder = false
                        viewModel.onDownloadFolderDeclined()
                    },
                    shapes = ButtonDefaults.shapes(),
                ) { Text("Not now") }
            },
        )
    }
}

private data class BrowserFrame(val path: TaildrivePath?, val content: TaildriveContent)

@Composable
private fun TaildriveListingContent(
    content: TaildriveContent.Loaded,
    state: TaildriveUiState,
    listState: LazyListState,
    onJump: (TaildrivePath) -> Unit,
    onOpenFolder: (TaildriveFolder) -> Unit,
    onFolderMore: (TaildriveFolder) -> Unit,
    onSongClick: (TaildriveSongItem) -> Unit,
    onSongMore: (TaildriveSongItem) -> Unit,
    onPlayAll: () -> Unit,
    onShuffle: () -> Unit,
    onSaveFolder: () -> Unit,
    onCancelFolder: () -> Unit,
    onOpenDownloads: () -> Unit,
    onEnterAddress: () -> Unit,
    onCopyPolicy: () -> Unit,
) {
    val listing = content.listing
    val folderTransfer = state.transfers[listing.path.key]
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize().widthIn(max = ContentMaxWidth),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(SegmentedListDefaults.Gap),
        ) {
            if (listing.path.depth > 0) {
                item(key = "crumbs", contentType = "crumbs") { TaildriveBreadcrumbs(listing.path, onJump) }
            }
            item(key = "transfer", contentType = "transfer") {
                TaildriveFolderTransferCard(
                    transfer = folderTransfer,
                    onCancel = onCancelFolder,
                    onRetry = onSaveFolder,
                    onOpenDownloads = onOpenDownloads,
                    modifier = Modifier.padding(bottom = 4.dp),
                )
            }
            if (content.songs.isNotEmpty()) {
                item(key = "header", contentType = "header") {
                    TaildriveFolderHeader(
                        title = listing.path.name,
                        songCount = content.songs.size,
                        artworkUrl = listing.artworkUrl,
                        folderTransfer = folderTransfer,
                        onPlay = onPlayAll,
                        onShuffle = onShuffle,
                        onSaveFolder = onSaveFolder,
                    )
                }
            }
            if (listing.folders.isNotEmpty()) {
                item(key = "folders-title", contentType = "title") { SegmentedListHeader(foldersTitle(listing.path)) }
                itemsIndexed(listing.folders, key = { _, folder -> "folder:${folder.path.key}" }, contentType = { _, _ -> "folder" }) { index, folder ->
                    TaildriveFolderRow(
                        folder = folder,
                        index = index,
                        count = listing.folders.size,
                        transfer = state.transfers[folder.path.key],
                        onOpen = { onOpenFolder(folder) },
                        onMore = { onFolderMore(folder) },
                        modifier = Modifier.animateItem(fadeInSpec = InamiMotion.current.effects(), placementSpec = InamiMotion.current.spatial(), fadeOutSpec = InamiMotion.current.effects()),
                    )
                }
            }
            if (content.songs.isNotEmpty()) {
                item(key = "songs-title", contentType = "title") { SegmentedListHeader("Songs") }
                itemsIndexed(content.songs, key = { _, song -> "song:${song.key}" }, contentType = { _, _ -> "song" }) { index, song ->
                    TaildriveSongRow(
                        song = song,
                        index = index,
                        count = content.songs.size,
                        artworkUrl = listing.artworkUrl,
                        saved = song.key in state.savedSongs,
                        transfer = state.transfers[song.key],
                        preparing = state.preparingSong == song.key,
                        playing = state.playingId == song.playbackId,
                        isPlaying = state.isPlaying,
                        onClick = { onSongClick(song) },
                        onMore = { onSongMore(song) },
                        modifier = Modifier.animateItem(fadeInSpec = InamiMotion.current.effects(), placementSpec = InamiMotion.current.spatial(), fadeOutSpec = InamiMotion.current.effects()),
                    )
                }
            }
            if (listing.folders.isEmpty() && content.songs.isEmpty()) {
                item(key = "empty", contentType = "empty") {
                    TaildriveEmptyState(
                        path = listing.path,
                        onEnterAddress = onEnterAddress,
                        onCopyPolicy = onCopyPolicy,
                        modifier = Modifier.padding(top = 24.dp),
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TaildriveSongSheet(
    song: TaildriveSongItem,
    artworkUrl: String?,
    saved: Boolean,
    transfer: TaildriveTransfer?,
    preparing: Boolean,
    onDismiss: () -> Unit,
    onStream: () -> Unit,
    onSaveAndPlay: () -> Unit,
    onPlayNext: () -> Unit,
    onSave: () -> Unit,
    onCancel: () -> Unit,
) {
    val active = preparing || transfer is TaildriveTransfer.Queued || transfer is TaildriveTransfer.Running
    val actions = buildList {
        add(SheetAction(if (saved) "Play" else "Stream now", Icons.Rounded.PlayArrow, run = onStream))
        if (!saved && !active) add(SheetAction("Save, then play", Icons.Rounded.SaveAlt, run = onSaveAndPlay))
        add(SheetAction("Play next", Icons.AutoMirrored.Rounded.PlaylistPlay, run = onPlayNext))
        when {
            active -> add(SheetAction("Cancel saving", Icons.Rounded.Close, run = onCancel))
            saved -> add(SheetAction("Saved on this device", Icons.Rounded.DownloadDone, enabled = false) {})
            else -> add(SheetAction("Save to this device", Icons.Rounded.Download, run = onSave))
        }
    }
    TaildriveActionSheet(
        title = song.label.title,
        subtitle = listOf(song.label.artist, song.label.album).filter(String::isNotBlank).joinToString(" · "),
        leading = {
            ArtworkImage(
                model = artworkUrl,
                contentDescription = null,
                shape = InamiArtworkShapes.thumbnail,
                modifier = Modifier.size(56.dp),
            )
        },
        actions = actions,
        onDismiss = onDismiss,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TaildriveFolderSheet(
    folder: TaildriveFolder,
    transfer: TaildriveTransfer?,
    isStartFolder: Boolean,
    onDismiss: () -> Unit,
    onOpen: () -> Unit,
    onSave: () -> Unit,
    onCancel: () -> Unit,
    onToggleStart: () -> Unit,
) {
    val active = transfer is TaildriveTransfer.Queued || transfer is TaildriveTransfer.Running
    val actions = buildList {
        add(SheetAction("Open", Icons.Rounded.FolderOpen, run = onOpen))
        if (folder.path.isInsideShare) {
            if (active) {
                add(SheetAction("Cancel saving", Icons.Rounded.Close, run = onCancel))
            } else {
                add(SheetAction("Save to this device", Icons.Rounded.SaveAlt, run = onSave))
            }
        }
        add(
            SheetAction(
                if (isStartFolder) "Stop opening here" else "Open here by default",
                Icons.Rounded.PushPin,
                run = onToggleStart,
            ),
        )
    }
    TaildriveActionSheet(
        title = folder.name,
        subtitle = if (folder.kind == TaildriveFolderKind.FOLDER || folder.kind == TaildriveFolderKind.SHARE) {
            "${folder.kind.label} on ${folder.path.machine.orEmpty()}"
        } else {
            folder.kind.label
        },
        leading = {
            Box(
                modifier = Modifier.size(56.dp).background(MaterialTheme.colorScheme.secondaryContainer, MaterialTheme.shapes.large),
                contentAlignment = Alignment.Center,
            ) {
                Icon(folder.kind.icon, contentDescription = null, tint = MaterialTheme.colorScheme.onSecondaryContainer)
            }
        },
        actions = actions,
        onDismiss = onDismiss,
    )
}

private class SheetAction(
    val label: String,
    val icon: ImageVector,
    val enabled: Boolean = true,
    val run: () -> Unit,
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TaildriveActionSheet(
    title: String,
    subtitle: String,
    leading: @Composable () -> Unit,
    actions: List<SheetAction>,
    onDismiss: () -> Unit,
) {
    val haptic = LocalHapticController.current
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    ) {
        Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(bottom = 12.dp)) {
            Row(
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                leading()
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(title, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    if (subtitle.isNotBlank()) {
                        Text(
                            subtitle,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
            HorizontalDivider(Modifier.padding(vertical = 10.dp))
            actions.forEach { action ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .alpha(if (action.enabled) 1f else 0.6f)
                        .clickable(enabled = action.enabled) {
                            haptic.quickClick()
                            onDismiss()
                            action.run()
                        }
                        .padding(horizontal = 24.dp, vertical = 14.dp),
                    horizontalArrangement = Arrangement.spacedBy(20.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(action.icon, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(action.label, style = MaterialTheme.typography.bodyLarge)
                }
            }
        }
    }
}

private fun subtitleFor(path: TaildrivePath?): String = when {
    path == null || path.depth == 0 -> "Music shared over Tailscale"
    path.depth == 1 -> "Tailnet"
    path.depth == TaildrivePath.MACHINE_DEPTH -> "Device"
    else -> "On ${path.machine.orEmpty()}"
}

private fun foldersTitle(path: TaildrivePath): String = when (path.depth) {
    0 -> "Tailnets"
    1 -> "Devices"
    TaildrivePath.MACHINE_DEPTH -> "Shared folders"
    else -> "Folders"
}

private val ContentMaxWidth = 720.dp
