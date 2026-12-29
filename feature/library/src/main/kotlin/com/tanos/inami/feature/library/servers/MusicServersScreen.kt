package com.tanos.inami.feature.library.servers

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
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Sort
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LargeFlexibleTopAppBar
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.PullToRefreshDefaults
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tanos.inami.data.downloadFolderPickerStart
import com.tanos.inami.data.toSong
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.designsystem.component.InamiDropdownMenu
import com.tanos.inami.designsystem.component.InamiDropdownMenuItem
import com.tanos.inami.designsystem.component.InamiTooltip
import com.tanos.inami.designsystem.component.SnackbarHost
import com.tanos.inami.feature.library.browse.SongActionsSheet
import com.tanos.inami.model.MusicServer
import com.tanos.inami.provider.ProviderCapability
import com.tanos.inami.provider.ui.LocalProviders
import com.tanos.inami.model.ServerAlbumOrder
import com.tanos.inami.model.ServerSong
import kotlinx.coroutines.launch

/** The user's own Subsonic and Jellyfin servers: signing in, browsing, playing and saving. */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun MusicServersScreen(
    onNavigateUp: () -> Unit,
    onOpenDownloads: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: MusicServersViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val signIn by viewModel.signIn.collectAsStateWithLifecycle()
    val haptic = LocalHapticController.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    val barIsOpen by remember(scrollBehavior) { derivedStateOf { scrollBehavior.state.collapsedFraction < 0.5f } }
    var askForDownloadFolder by rememberSaveable { mutableStateOf(false) }
    var songSheet by remember { mutableStateOf<ServerSong?>(null) }
    var removing by remember { mutableStateOf<MusicServer?>(null) }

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
                is MusicServersEvent.Message -> scope.launch {
                    snackbarHostState.currentSnackbarData?.dismiss()
                    val result = snackbarHostState.showSnackbar(
                        message = event.text,
                        actionLabel = if (event.opensDownloads) "View" else null,
                        withDismissAction = !event.opensDownloads,
                        duration = SnackbarDuration.Short,
                    )
                    if (result == SnackbarResult.ActionPerformed) onOpenDownloads()
                }
                MusicServersEvent.ChooseDownloadFolder -> askForDownloadFolder = true
            }
        }
    }

    BackHandler(enabled = state.canGoBack) {
        haptic.quickClick()
        viewModel.back()
    }

    val place = state.place
    val server = state.server
    val actions = remember(viewModel, haptic) {
        ServerActions(
            onOpenServer = {
                haptic.quickClick()
                viewModel.openServer(it)
            },
            onAddServer = {
                haptic.sectionOpen()
                viewModel.openSignIn()
            },
            onSignInAgain = {
                haptic.sectionOpen()
                viewModel.openSignIn(it)
            },
            onTab = viewModel::selectTab,
            onSearch = viewModel::search,
            onOpenAlbum = viewModel::open,
            onOpenArtist = viewModel::open,
            onOpenPlaylist = viewModel::open,
            onPlay = viewModel::play,
            onShuffle = viewModel::shuffle,
            onShuffleServer = viewModel::shuffleServer,
            onDownload = viewModel::download,
            onSongMore = {
                haptic.screenTransition()
                songSheet = it
            },
            onLoadMore = viewModel::loadMore,
            onRetry = {
                haptic.quickClick()
                viewModel.retry()
            },
            onRetrySearch = viewModel::refresh,
        )
    }

    Scaffold(
        modifier = modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        topBar = {
            LargeFlexibleTopAppBar(
                title = {
                    Text(
                        when (place) {
                            ServerPlace.AllServers -> "Your servers"
                            is ServerPlace.Home -> server?.name.orEmpty()
                            is ServerPlace.Detail -> place.title
                        },
                        // Two lines while the bar is open; the collapsed bar only has room for one.
                        maxLines = if (barIsOpen) 2 else 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                },
                subtitle = {
                    Text(
                        when (place) {
                            ServerPlace.AllServers -> "Subsonic and Jellyfin"
                            is ServerPlace.Home -> server?.let { "${it.kind.label} · ${it.username}" }.orEmpty()
                            is ServerPlace.Detail -> place.subtitle.ifEmpty { "On ${server?.name.orEmpty()}" }
                        },
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                },
                navigationIcon = {
                    InamiTooltip("Back") {
                        IconButton(
                            onClick = { if (state.canGoBack) viewModel.back() else onNavigateUp() },
                            shapes = IconButtonDefaults.shapes(),
                        ) {
                            Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                        }
                    }
                },
                actions = {
                    if (server != null) {
                        ServerMenu(
                            server = server,
                            albumOrder = state.albumOrder.takeIf { place is ServerPlace.Home && state.tab == ServerTab.ALBUMS },
                            onAlbumOrder = viewModel::setAlbumOrder,
                            onAllServers = viewModel::openAllServers,
                            onEdit = { viewModel.openSignIn(server) },
                            onRemove = { removing = server },
                            onOpenDownloads = onOpenDownloads,
                        )
                    } else if (!state.servers.isNullOrEmpty()) {
                        InamiTooltip("Add server") {
                            IconButton(onClick = actions.onAddServer, shapes = IconButtonDefaults.shapes()) {
                                Icon(Icons.Rounded.Add, contentDescription = "Add server")
                            }
                        }
                    }
                },
                scrollBehavior = scrollBehavior,
            )
        },
        snackbarHost = { SnackbarHost(snackbarHostState) },
    ) { innerPadding ->
        val motion = InamiMotion.current
        val pullState = rememberPullToRefreshState()
        val savedPlaces = rememberSaveableStateHolder()
        val content = @Composable {
            AnimatedContent(
                targetState = place,
                transitionSpec = {
                    val forward = targetState.depth >= initialState.depth
                    (slideInHorizontally(motion.spatial()) { width -> if (forward) width / 6 else -width / 6 } + fadeIn(motion.effects())) togetherWith
                        (slideOutHorizontally(motion.spatial()) { width -> if (forward) -width / 6 else width / 6 } + fadeOut(motion.fastEffects()))
                },
                label = "serverPlace",
                modifier = Modifier.fillMaxSize(),
            ) { shown ->
                savedPlaces.SaveableStateProvider(shown.encode()) {
                    when (shown) {
                        ServerPlace.AllServers -> ServersContent(state.servers, actions, onEdit = viewModel::openSignIn, onRemove = { removing = it })
                        is ServerPlace.Home -> ServerHomeContent(state, actions)
                        is ServerPlace.Detail -> ServerDetailContent(shown, state, actions)
                    }
                }
            }
        }
        if (place == ServerPlace.AllServers) {
            Box(Modifier.padding(innerPadding).fillMaxSize()) { content() }
        } else {
            PullToRefreshBox(
                isRefreshing = state.list.refreshing,
                onRefresh = {
                    haptic.pullRefreshRelease()
                    viewModel.refresh()
                },
                state = pullState,
                modifier = Modifier.padding(innerPadding).fillMaxSize(),
                indicator = {
                    PullToRefreshDefaults.LoadingIndicator(
                        state = pullState,
                        isRefreshing = state.list.refreshing,
                        modifier = Modifier.align(Alignment.TopCenter),
                    )
                },
            ) { content() }
        }
    }

    signIn?.let { sheet ->
        ServerSignInSheet(
            state = sheet,
            onSignIn = viewModel::signIn,
            onEdited = viewModel::clearSignInProblem,
            onDismiss = viewModel::closeSignIn,
        )
    }

    songSheet?.let { song ->
        SongActionsSheet(
            song = remember(song) { song.toSong() },
            onDismiss = { songSheet = null },
            onOpenArtist = null,
            onOpenAlbum = null,
            onOpenProperties = null,
        )
    }

    removing?.let { target ->
        ConfirmDialog(
            icon = Icons.Rounded.DeleteOutline,
            title = "Remove ${target.name}?",
            text = "Inami forgets the sign-in, and its online songs leave your library. Nothing on the server changes and saved songs stay. " +
                if (LocalProviders.current.supports(ProviderCapability.SEARCH)) {
                    "Its songs stay in your playlists, marked. The menu of each one can re-add it as an online entry."
                } else {
                    "Songs from this server in your playlists won't play until you add it again."
                },
            confirm = "Remove",
            dismiss = "Cancel",
            onConfirm = {
                removing = null
                viewModel.remove(target)
            },
            onDismiss = { removing = null },
        )
    }

    if (askForDownloadFolder) {
        ConfirmDialog(
            icon = Icons.Rounded.FolderOpen,
            title = "Choose a download folder",
            text = "Songs from your server go into a folder with the server's name inside it. " +
                "You can change it later in Settings › Downloads.",
            confirm = "Choose folder",
            dismiss = "Not now",
            onConfirm = {
                askForDownloadFolder = false
                folderPicker.launch(downloadFolderPickerStart(viewModel.currentDownloadFolder.value))
            },
            onDismiss = {
                askForDownloadFolder = false
                viewModel.onDownloadFolderDeclined()
            },
        )
    }
}

private val ServerPlace.depth: Int
    get() = when (this) {
        ServerPlace.AllServers -> 0
        is ServerPlace.Home -> 1
        is ServerPlace.Detail -> if (kind == ServerPlace.Detail.Kind.ALBUM) 3 else 2
    }

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun ServerMenu(
    server: MusicServer,
    albumOrder: ServerAlbumOrder?,
    onAlbumOrder: (ServerAlbumOrder) -> Unit,
    onAllServers: () -> Unit,
    onEdit: () -> Unit,
    onRemove: () -> Unit,
    onOpenDownloads: () -> Unit,
) {
    val haptic = LocalHapticController.current
    var open by remember { mutableStateOf(false) }
    val pick = { action: () -> Unit ->
        open = false
        action()
    }
    Box {
        InamiTooltip("More options") {
            IconButton(
                onClick = {
                    haptic.quickClick()
                    open = true
                },
                shapes = IconButtonDefaults.shapes(),
            ) {
                Icon(Icons.Rounded.MoreVert, contentDescription = "More options for ${server.name}")
            }
        }
        InamiDropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            if (albumOrder != null) {
                val next = if (albumOrder == ServerAlbumOrder.NEWEST) ServerAlbumOrder.NAME else ServerAlbumOrder.NEWEST
                InamiDropdownMenuItem(
                    text = if (next == ServerAlbumOrder.NAME) "Sort albums by name" else "Newest albums first",
                    leadingIcon = { Icon(Icons.AutoMirrored.Rounded.Sort, contentDescription = null) },
                    onClick = { pick { onAlbumOrder(next) } },
                )
            }
            InamiDropdownMenuItem(
                text = "All servers",
                leadingIcon = { Icon(Icons.Rounded.Dns, contentDescription = null) },
                onClick = { pick(onAllServers) },
            )
            InamiDropdownMenuItem(
                text = "Downloads",
                leadingIcon = { Icon(Icons.Rounded.Download, contentDescription = null) },
                onClick = { pick(onOpenDownloads) },
            )
            InamiDropdownMenuItem(
                text = "Change address or sign-in",
                leadingIcon = { Icon(Icons.Rounded.Edit, contentDescription = null) },
                onClick = { pick(onEdit) },
            )
            InamiDropdownMenuItem(
                text = "Remove server",
                destructive = true,
                leadingIcon = { Icon(Icons.Rounded.DeleteOutline, contentDescription = null) },
                onClick = { pick(onRemove) },
            )
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun ConfirmDialog(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    text: String,
    confirm: String,
    dismiss: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(icon, contentDescription = null) },
        title = { Text(title) },
        text = { Text(text) },
        confirmButton = { TextButton(onClick = onConfirm, shapes = ButtonDefaults.shapes()) { Text(confirm) } },
        dismissButton = { TextButton(onClick = onDismiss, shapes = ButtonDefaults.shapes()) { Text(dismiss) } },
    )
}
