package com.tanos.inami.feature.library.home

import androidx.compose.runtime.saveable.rememberSaveable
import com.tanos.inami.designsystem.component.AppMessages
import androidx.compose.foundation.layout.PaddingValues
import androidx.activity.compose.ReportDrawnWhen
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.tanos.inami.app.LocalBackendUiPolicy
import com.tanos.inami.feature.library.browse.SongActionsSheet
import com.tanos.inami.feature.library.home.styles.HomeStyleSheet
import com.tanos.inami.model.Song

@Composable
fun HomeDashboardScreen(
    onSongClick: (Long) -> Unit,
    onArtistClick: (Long) -> Unit,
    onOpenRecentlyAdded: () -> Unit,
    onOpenRecentlyPlayed: () -> Unit,
    onOpenMostPlayed: () -> Unit,
    onOpenFavourites: () -> Unit,
    onGenreClick: (Long, String) -> Unit,
    onOpenGenres: () -> Unit,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(),
    onOpenArtistByName: (String) -> Unit = {},
    onOpenPlaylist: (com.tanos.inami.model.Playlist) -> Unit = {},
    onPlaySongs: (List<Song>, Long?) -> Unit = { _, _ -> },
    onOpenOnThisDay: () -> Unit = {},
    onOpenAlbum: (Long) -> Unit = {},
    onOpenSongProperties: ((Long) -> Unit)? = null,
    onOpenAmbience: () -> Unit = {},
    onEditHome: () -> Unit = {},
    emptyLibrary: @Composable (Modifier) -> Unit = {},
    relaxingSounds: @Composable (PaddingValues) -> Unit = {},
    viewModel: HomeViewModel = hiltViewModel(),
    lastFmViewModel: LastFmHomeViewModel = hiltViewModel(),
    memoriesViewModel: ListeningMemoriesViewModel = hiltViewModel(),
    rangeViewModel: HomeRangeViewModel = hiltViewModel(),
    highlightsViewModel: HomeHighlightsViewModel = hiltViewModel(),
) {
    val rangeOverride by rangeViewModel.range.collectAsStateWithLifecycle()
    val onThisDay by memoriesViewModel.onThisDay.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    LaunchedEffect(memoriesViewModel) {
        memoriesViewModel.eventFlow.collect { event ->
            when (event) {
                is MemoriesEvent.Failed -> snackbarHostState.showSnackbar(event.message)
                is MemoriesEvent.Saved -> Unit
            }
        }
    }
    LaunchedEffect(highlightsViewModel) { highlightsViewModel.messageFlow.collect { snackbarHostState.showSnackbar(it) } }
    // The history is this phone's, so another device's library never makes Home grow.
    val remote = LocalBackendUiPolicy.current.remote
    LifecycleStartEffect(highlightsViewModel, remote) {
        if (!remote) highlightsViewModel.growHome()
        onStopOrDispose {}
    }
    val highlights by highlightsViewModel.state.collectAsStateWithLifecycle()
    val memories = remember(onThisDay) { HomeMemoriesState(onThisDay) }
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    ReportDrawnWhen { state.isLoaded }
    val layout by viewModel.layout.collectAsStateWithLifecycle()
    val lastFmState by lastFmViewModel.uiState.collectAsStateWithLifecycle()
    val currentOnSongClick by androidx.compose.runtime.rememberUpdatedState(onSongClick)
    val currentOnOpenAlbum by androidx.compose.runtime.rememberUpdatedState(onOpenAlbum)
    androidx.compose.runtime.LaunchedEffect(lastFmViewModel) {
        lastFmViewModel.eventFlow.collect { event ->
            when (event) {
                is LastFmHomeEvent.PlayLocal -> currentOnSongClick(event.songId)
                is LastFmHomeEvent.Message -> AppMessages.show(event.text)
            }
        }
    }
    val currentOnEditHome by androidx.compose.runtime.rememberUpdatedState(onEditHome)
    val lastFmActions = androidx.compose.runtime.remember(lastFmViewModel, onOpenArtistByName) {
        LastFmHomeActions(
            onPlay = lastFmViewModel::play,
            onOpenArtist = onOpenArtistByName,
            onRefresh = lastFmViewModel::refresh,
        )
    }
    LaunchedEffect(viewModel) {
        viewModel.eventFlow.collect { event ->
            when (event) {
                is HomeEvent.PlayLocal -> currentOnSongClick(event.songId)
                is HomeEvent.OpenAlbum -> currentOnOpenAlbum(event.albumId)
                is HomeEvent.Message -> snackbarHostState.showSnackbar(event.text)
                is HomeEvent.ReleasesDismissed -> {
                    val count = event.catalogIds.size
                    val result = snackbarHostState.showSnackbar(
                        message = if (count == 1) "New release marked as seen" else "$count new releases marked as seen",
                        actionLabel = "Undo",
                        duration = SnackbarDuration.Short,
                    )
                    if (result == SnackbarResult.ActionPerformed) viewModel.restoreNewReleases(event.catalogIds)
                }
                is HomeEvent.SectionHidden -> {
                    val result = snackbarHostState.showSnackbar(
                        message = "${event.section.label} is hidden",
                        actionLabel = "Undo",
                        duration = SnackbarDuration.Short,
                    )
                    if (result == SnackbarResult.ActionPerformed) viewModel.showSection(event.section)
                }
            }
        }
    }
    var pickStyle by rememberSaveable { mutableStateOf(false) }
    val actions = HomeDashboardActions(
        onSongClick = { songId -> if (!viewModel.playOnline(songId)) onSongClick(songId) },
        onArtistClick = onArtistClick,
        onOpenRecentlyAdded = onOpenRecentlyAdded,
        onOpenRecentlyPlayed = onOpenRecentlyPlayed,
        onOpenMostPlayed = onOpenMostPlayed,
        onOpenFavourites = onOpenFavourites,
        onGenreClick = onGenreClick,
        onOpenGenres = onOpenGenres,
        onOpenPlaylist = onOpenPlaylist,
        onRefresh = {
            viewModel.refresh()
            lastFmViewModel.refresh()
            memoriesViewModel.refresh()
        },
        onPlaySongs = onPlaySongs,
        onOpenOnThisDay = onOpenOnThisDay,
        onOpenRelease = viewModel::openRelease,
        onDismissReleases = viewModel::dismissNewReleases,
        onOpenArtistByName = onOpenArtistByName,
        onOpenAmbience = onOpenAmbience,
        arrange = remember(viewModel) {
            HomeArrangeActions(viewModel::moveSection, viewModel::hideSection, onEditHome = { currentOnEditHome() }, onKeep = viewModel::keepNewSection, onPickStyle = { pickStyle = true })
        },
    )
    val releaseSheet by viewModel.newReleaseSheet.collectAsStateWithLifecycle()
    releaseSheet?.let { sheet ->
        NewReleaseSheet(
            state = sheet,
            onDismiss = viewModel::dismissReleaseSheet,
            onPlayTrack = viewModel::playReleaseTrack,
            onRetry = { viewModel.openRelease(sheet.release) },
            onOpenArtist = onOpenArtistByName,
        )
    }
    var songMenu by remember { mutableStateOf<HomeSongMenu?>(null) }
    val openSongMenu = remember { { menu: HomeSongMenu -> songMenu = menu } }
    CompositionLocalProvider(LocalHomeSongMenu provides openSongMenu) {
        HomeDashboardContent(
            state = state,
            layout = layout,
            actions = actions,
            modifier = modifier,
            contentPadding = contentPadding,
            lastFm = lastFmState,
            lastFmActions = lastFmActions,
            memories = memories,
            highlights = highlights,
            highlightActions = highlightsViewModel.actions,
            snackbarHostState = snackbarHostState,
            rangeOverride = rangeOverride,
            onClearRangeOverride = { rangeViewModel.set(null) },
            emptyLibrary = emptyLibrary,
            relaxingSounds = relaxingSounds,
            sentences = viewModel.sentences,
        )
    }
    if (pickStyle) HomeStyleSheet(layout.style, viewModel::setStyle, onDismiss = { pickStyle = false })
    songMenu?.let { menu ->
        SongActionsSheet(
            song = menu.song,
            onDismiss = { songMenu = null },
            onOpenArtist = onArtistClick,
            onOpenAlbum = onOpenAlbum,
            onOpenProperties = onOpenSongProperties,
            onPlay = menu.play,
            onOpenArtistByName = onOpenArtistByName,
        )
    }
}

internal data class SuggestionMosaicLayout(val visibleCount: Int, val compactCount: Int, val bottomCount: Int)

internal fun suggestionMosaicLayout(itemCount: Int): SuggestionMosaicLayout {
    val count = itemCount.coerceIn(0, 9)
    return if (count < 4) SuggestionMosaicLayout(count, count, 0) else SuggestionMosaicLayout(count, 0, count - 4)
}
