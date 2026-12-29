package com.tanos.inami.feature.streaming.search

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.tooling.preview.Preview
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tanos.inami.data.DownloadFolderProblem
import com.tanos.inami.data.downloadFolderPickerStart
import com.tanos.inami.designsystem.InamiTheme
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.designsystem.component.SnackbarHost
import com.tanos.inami.feature.streaming.download.DownloadSummary
import com.tanos.inami.feature.streaming.download.DownloadsViewModel
import com.tanos.inami.feature.streaming.download.downloadSummary
import com.tanos.inami.feature.streaming.recognition.SongRecognition
import com.tanos.inami.feature.streaming.recognition.SongRecognitionViewModel
import com.tanos.inami.model.DownloadState
import com.tanos.inami.model.RemoteArtist
import com.tanos.inami.model.RemoteTrack
import com.tanos.inami.model.Song
import com.tanos.inami.model.YouTubeMusicPlaylist
import com.tanos.inami.provider.ProviderCapability
import com.tanos.inami.provider.ui.LocalProviders

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SearchScreen(
    modifier: Modifier = Modifier,
    onOpenDownloads: () -> Unit = {},
    onOpenArtist: (RemoteArtist) -> Unit = {},
    onOpenPlaylist: (YouTubeMusicPlaylist) -> Unit = {},
    onOpenPlaylistLink: (SearchPlaylistLink) -> Unit = {},
    /** Full song sheet for a streamable result; null keeps the compact row menu. */
    trackOptionsSheet: (@Composable (RemoteTrackOptions) -> Unit)? = null,
    searchViewModel: SearchViewModel = hiltViewModel(),
    downloadsViewModel: DownloadsViewModel = hiltViewModel(),
    recognitionViewModel: SongRecognitionViewModel = hiltViewModel(),
) {
    val haptic = LocalHapticController.current
    val state by searchViewModel.uiState.collectAsStateWithLifecycle()
    val queryText by searchViewModel.queryText.collectAsStateWithLifecycle()
    val downloadState by downloadsViewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val context = LocalContext.current
    val downloadedTitles = remember(downloadState.items) {
        downloadState.items
            .asSequence()
            .filter { it.state is DownloadState.Completed }
            .map { it.title }
            .toSet()
    }
    val downloadSummary = remember(downloadState.items) { downloadSummary(downloadState.items) }
    var pendingDownload by remember { mutableStateOf<RemoteTrack?>(null) }
    var optionsTrack by remember { mutableStateOf<RemoteTrack?>(null) }
    val download: (RemoteTrack) -> Unit = { track ->
        if (!downloadState.folderReady) {
            pendingDownload = track
        } else {
            downloadsViewModel.download(track)
        }
    }

    val downloadTreePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree(),
    ) { uri: Uri? ->
        val pending = pendingDownload
        pendingDownload = null
        if (uri != null && pending != null) {
            runCatching {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION,
                )
            }
            downloadsViewModel.downloadToFolder(
                track = pending,
                folderUri = uri.toString(),
            )
        }
    }

    LaunchedEffect(state.message) {
        state.message?.let {
            // A snackbar would be hidden behind the open sheet.
            if (!recognitionViewModel.onPlayFailed(it)) snackbarHostState.showSnackbar(it)
            searchViewModel.consumeMessage()
        }
    }

    LaunchedEffect(downloadState.message) {
        downloadState.message?.let {
            snackbarHostState.showSnackbar(it)
            downloadsViewModel.consumeMessage()
        }
    }

    if (LocalProviders.current.hasProviders && state.hasEnabledOnlineSearch && !state.disclaimerAccepted) {
        LegalDisclaimerDialog(onAccept = searchViewModel::acceptDisclaimer)
    }

    pendingDownload?.let {
        AlertDialog(
            onDismissRequest = { pendingDownload = null },
            title = { Text("Choose a download folder") },
            text = { Text(downloadState.folderProblem?.takeIf { it != DownloadFolderProblem.NOT_CHOSEN }?.let { "${it.reason} Choose where songs should be saved." } ?: "Select where songs downloaded from online search should be saved.") },
            confirmButton = {
                TextButton(onClick = { haptic.quickClick(); downloadTreePicker.launch(downloadFolderPickerStart(downloadState.downloadTreeUri)) }, shapes = ButtonDefaults.shapes()) {
                    Text("Choose folder")
                }
            },
            dismissButton = {
                TextButton(onClick = { haptic.quickClick(); pendingDownload = null }, shapes = ButtonDefaults.shapes()) {
                    Text("Cancel")
                }
            },
        )
    }

    val canIdentifySongs = LocalProviders.current.supports(ProviderCapability.RECOGNITION)
    val suggestions by searchViewModel.suggestions.collectAsStateWithLifecycle()
    Scaffold(
        modifier = modifier,
        contentWindowInsets = WindowInsets(0),
        snackbarHost = { SnackbarHost(snackbarHostState) },
    ) { padding ->
        SearchScaffoldContent(
            state = state,
            queryText = queryText,
            downloadActivityStatus = downloadState.activityStatus,
            downloadSummary = downloadSummary,
            downloadedTitles = downloadedTitles,
            onQueryChange = searchViewModel::onQueryChange,
            onClearQuery = searchViewModel::clearQuery,
            onSubmit = searchViewModel::submitTypedQuery,
            suggestions = suggestions,
            onSuggestion = searchViewModel::applySuggestion,
            onRemoveRecentSearch = searchViewModel::removeRecentSearch,
            onClearRecentSearches = searchViewModel::clearRecentSearches,
            onRefresh = searchViewModel::refresh,
            onRetryLyrics = searchViewModel::retryLyricsSearch,
            onOpenDownloads = onOpenDownloads,
            onIdentifySong = recognitionViewModel::open.takeIf { canIdentifySongs },
            onPlay = searchViewModel::play,
            onPlayLocal = searchViewModel::playLocal,
            onEnqueue = searchViewModel::enqueue,
            onDownload = download,
            onTrackOptions = trackOptionsSheet?.let { { track: RemoteTrack -> optionsTrack = track } },
            onOpenArtist = { artist ->
                searchViewModel.submitQuery()
                onOpenArtist(artist)
            },
            onOpenPlaylist = { playlist ->
                searchViewModel.submitQuery()
                onOpenPlaylist(playlist)
            },
            onOpenPlaylistLink = onOpenPlaylistLink,
            modifier = Modifier.fillMaxSize().padding(padding),
        )
    }
    if (canIdentifySongs) {
        SongRecognition(
            viewModel = recognitionViewModel,
            onPlayLocal = searchViewModel::playLocal,
            onPlayOnline = searchViewModel::play,
            onSearch = searchViewModel::applySuggestion,
        )
    }
    val sheet = trackOptionsSheet
    optionsTrack?.let { track ->
        if (sheet != null) {
            sheet(
                RemoteTrackOptions(
                    track = track,
                    onPlay = { searchViewModel.play(track) },
                    onEnqueue = { searchViewModel.enqueue(track) },
                    onDownload = { download(track) },
                    onDismiss = { optionsTrack = null },
                ),
            )
        }
    }
}

/** A search result's song sheet and the search screen's own ways to play, queue and download it. */
class RemoteTrackOptions(
    val track: RemoteTrack,
    val onPlay: () -> Unit,
    val onEnqueue: () -> Unit,
    val onDownload: () -> Unit,
    val onDismiss: () -> Unit,
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SearchScaffoldContent(
    state: SearchUiState,
    queryText: String,
    downloadActivityStatus: String?,
    downloadSummary: DownloadSummary? = null,
    downloadedTitles: Set<String>,
    onQueryChange: (String) -> Unit,
    onClearQuery: () -> Unit,
    onSubmit: () -> Unit,
    onRemoveRecentSearch: (String) -> Unit,
    onClearRecentSearches: () -> Unit,
    onRefresh: () -> Unit,
    onRetryLyrics: () -> Unit = {},
    onOpenDownloads: () -> Unit,
    onIdentifySong: (() -> Unit)? = null,
    onPlay: (RemoteTrack) -> Unit,
    onPlayLocal: (Song) -> Unit,
    onEnqueue: (RemoteTrack) -> Unit,
    onDownload: (RemoteTrack) -> Unit,
    onOpenArtist: (RemoteArtist) -> Unit,
    onOpenPlaylist: (YouTubeMusicPlaylist) -> Unit = {},
    onOpenPlaylistLink: (SearchPlaylistLink) -> Unit = {},
    onTrackOptions: ((RemoteTrack) -> Unit)? = null,
    suggestions: List<String> = emptyList(),
    onSuggestion: (String) -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val providers = LocalProviders.current
    val availableFilters = remember(
        providers,
        state.soulseekFilterEnabled,
        state.soundCloudFilterEnabled,
        state.youtubeMusicFilterEnabled,
    ) {
        SearchFilter.entries.filter { filter ->
            filter.providerId?.let(providers::has) != false && when (filter) {
                SearchFilter.Artists -> providers.supports(ProviderCapability.SEARCH)
                SearchFilter.Soulseek -> state.soulseekFilterEnabled
                SearchFilter.SoundCloud -> state.soundCloudFilterEnabled
                SearchFilter.Playlists, SearchFilter.YouTubeMusic -> state.youtubeMusicFilterEnabled
                else -> true
            }
        }
    }
    InamiSearchPresentation(
        query = queryText,
        onQueryChange = onQueryChange,
        onClearQuery = onClearQuery,
        onOpenDownloads = onOpenDownloads,
        onIdentifySong = onIdentifySong,
        onSubmit = onSubmit,
        suggestions = suggestions,
        onSuggestionClick = onSuggestion,
        filters = availableFilters,
        startFilter = if (state.soulseekFirst) SearchFilter.Soulseek else SearchFilter.All,
        activityStatus = state.activityStatus,
        downloadActivityStatus = downloadActivityStatus,
        downloadSummary = downloadSummary,
        modifier = modifier,
    ) { filter, applyQuery ->
        SearchRefreshBox(
            isRefreshing = state.isRefreshing,
            onRefresh = onRefresh,
            enabled = filter != SearchFilter.Library &&
                state.phase !is SearchPhase.Idle &&
                state.phase !is SearchPhase.PlaylistLink,
        ) {
            StreamResultsList(
                phase = state.phase,
                localResults = state.localResults,
                favoriteSongIds = state.favoriteSongIds,
                downloadedTitles = downloadedTitles,
                resolvingIds = state.resolvingIds,
                onPlay = onPlay,
                onPlayLocal = onPlayLocal,
                onEnqueue = onEnqueue,
                onDownload = onDownload,
                onOpenArtist = onOpenArtist,
                onOpenPlaylist = onOpenPlaylist,
                onOpenPlaylistLink = onOpenPlaylistLink,
                modifier = Modifier.fillMaxSize(),
                filter = filter,
                searchQuery = state.query,
                lyricsQuery = state.lyricsQuery,
                matchedLyrics = state.matchedLyrics,
                lyricsSearchStatus = state.lyricsSearchStatus,
                onRetryLyrics = onRetryLyrics,
                idle = state.idle,
                onApplyQuery = applyQuery,
                onRemoveRecentSearch = onRemoveRecentSearch,
                onClearRecentSearches = onClearRecentSearches,
                onProviderReady = onRefresh,
                hiddenMusic = state.hiddenMusic,
                onlineSourceOn = state.soulseekFilterEnabled || state.soundCloudFilterEnabled || state.youtubeMusicFilterEnabled,
                onTrackOptions = onTrackOptions,
            )
        }
    }
}

@Preview(showBackground = true)
@Composable
private fun SearchScaffoldContentPreview() {
    InamiTheme {
        SearchScaffoldContent(
            state = SearchUiState(
                query = "TWICE",
                phase = SearchPhase.Idle
            ),
            queryText = "TWICE",
            downloadActivityStatus = null,
            downloadedTitles = emptySet(),
            onQueryChange = {},
            onClearQuery = {},
            onSubmit = {},
            onRemoveRecentSearch = {},
            onClearRecentSearches = {},
            onRefresh = {},
            onOpenDownloads = {},
            onPlay = {},
            onPlayLocal = {},
            onEnqueue = {},
            onDownload = {},
            onOpenArtist = {},
        )
    }
}
