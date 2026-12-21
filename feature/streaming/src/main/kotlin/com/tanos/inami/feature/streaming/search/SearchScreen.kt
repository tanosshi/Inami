package com.tanos.inami.feature.streaming.search

import com.tanos.inami.provider.ProviderCapability
import com.tanos.inami.provider.ui.LocalProviders
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.SnackbarHost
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.ui.tooling.preview.Preview
import com.tanos.inami.designsystem.InamiTheme
import com.tanos.inami.feature.streaming.download.DownloadsViewModel
import com.tanos.inami.model.DownloadFormat
import com.tanos.inami.model.DownloadState
import com.tanos.inami.model.RemoteTrack
import com.tanos.inami.model.RemoteArtist
import com.tanos.inami.model.Song
import com.tanos.inami.model.YouTubeMusicPlaylist
import com.tanos.inami.designsystem.LocalHapticController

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
    var pendingDownload by remember { mutableStateOf<PendingDownload?>(null) }
    var optionsTrack by remember { mutableStateOf<RemoteTrack?>(null) }
    val download: (RemoteTrack, DownloadFormat) -> Unit = { track, format ->
        if (downloadState.downloadTreeUri.isNullOrBlank()) {
            pendingDownload = PendingDownload(track, format)
        } else {
            downloadsViewModel.download(track, format)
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
                track = pending.track,
                format = pending.format,
                folderUri = uri.toString(),
            )
        }
    }

    LaunchedEffect(state.message) {
        state.message?.let {
            snackbarHostState.showSnackbar(it)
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
            text = { Text("Select where songs downloaded from online search should be saved.") },
            confirmButton = {
                TextButton(onClick = { haptic.quickClick(); downloadTreePicker.launch(null) }, shapes = ButtonDefaults.shapes()) {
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
            downloadedTitles = downloadedTitles,
            onQueryChange = searchViewModel::onQueryChange,
            onClearQuery = searchViewModel::clearQuery,
            onSubmit = searchViewModel::submitQuery,
            suggestions = suggestions,
            onSuggestion = searchViewModel::applySuggestion,
            onRemoveRecentSearch = searchViewModel::removeRecentSearch,
            onClearRecentSearches = searchViewModel::clearRecentSearches,
            onRefresh = searchViewModel::refresh,
            onOpenDownloads = onOpenDownloads,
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
    val sheet = trackOptionsSheet
    optionsTrack?.let { track ->
        if (sheet != null) {
            sheet(
                RemoteTrackOptions(
                    track = track,
                    onPlay = { searchViewModel.play(track) },
                    onEnqueue = { searchViewModel.enqueue(track) },
                    onDownload = { format -> download(track, format) },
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
    val onDownload: (DownloadFormat) -> Unit,
    val onDismiss: () -> Unit,
)

private data class PendingDownload(
    val track: RemoteTrack,
    val format: DownloadFormat,
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SearchScaffoldContent(
    state: SearchUiState,
    queryText: String,
    downloadActivityStatus: String?,
    downloadedTitles: Set<String>,
    onQueryChange: (String) -> Unit,
    onClearQuery: () -> Unit,
    onSubmit: () -> Unit,
    onRemoveRecentSearch: (String) -> Unit,
    onClearRecentSearches: () -> Unit,
    onRefresh: () -> Unit,
    onOpenDownloads: () -> Unit,
    onPlay: (RemoteTrack) -> Unit,
    onPlayLocal: (Song) -> Unit,
    onEnqueue: (RemoteTrack) -> Unit,
    onDownload: (RemoteTrack, DownloadFormat) -> Unit,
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
        onSubmit = onSubmit,
        suggestions = suggestions,
        onSuggestionClick = onSuggestion,
        filters = availableFilters,
        activityStatus = state.activityStatus,
        downloadActivityStatus = downloadActivityStatus,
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
                idle = state.idle,
                onApplyQuery = applyQuery,
                onRemoveRecentSearch = onRemoveRecentSearch,
                onClearRecentSearches = onClearRecentSearches,
                onProviderReady = onRefresh,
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
            onDownload = { _, _ -> },
            onOpenArtist = {},
        )
    }
}
