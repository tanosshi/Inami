package com.tanos.inami.feature.streaming.search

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
import androidx.compose.runtime.rememberUpdatedState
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

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SearchScreen(
    modifier: Modifier = Modifier,
    onOpenDownloads: () -> Unit = {},
    showBackendBadge: Boolean = false,
    onOpenArtist: (RemoteArtist) -> Unit = {},
    onOpenPlaylist: (YouTubeMusicPlaylist) -> Unit = {},
    searchViewModel: SearchViewModel = hiltViewModel(),
    downloadsViewModel: DownloadsViewModel = hiltViewModel(),
) {
    val state by searchViewModel.uiState.collectAsStateWithLifecycle()
    val downloadState by downloadsViewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val context = LocalContext.current
    val currentOnOpenPlaylist by rememberUpdatedState(onOpenPlaylist)
    val downloadedTitles = remember(downloadState.items) {
        downloadState.items
            .asSequence()
            .filter { it.state is DownloadState.Completed }
            .map { it.title }
            .toSet()
    }
    var pendingDownload by remember { mutableStateOf<PendingDownload?>(null) }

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

    LaunchedEffect(searchViewModel) {
        searchViewModel.playlistNavigation.collect { currentOnOpenPlaylist(it) }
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

    if (state.hasEnabledOnlineSearch && !state.disclaimerAccepted) {
        LegalDisclaimerDialog(onAccept = searchViewModel::acceptDisclaimer)
    }

    pendingDownload?.let {
        AlertDialog(
            onDismissRequest = { pendingDownload = null },
            title = { Text("Choose a download folder") },
            text = { Text("Select where songs downloaded from online search should be saved.") },
            confirmButton = {
                TextButton(onClick = { downloadTreePicker.launch(null) }) {
                    Text("Choose folder")
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingDownload = null }) {
                    Text("Cancel")
                }
            },
        )
    }

    Scaffold(
        modifier = modifier,
        contentWindowInsets = WindowInsets(0),
        snackbarHost = { SnackbarHost(snackbarHostState) },
    ) { padding ->
        SearchScaffoldContent(
            state = state,
            downloadActivityStatus = downloadState.activityStatus,
            downloadedTitles = downloadedTitles,
            onQueryChange = searchViewModel::onQueryChange,
            onClearQuery = searchViewModel::clearQuery,
            onOpenDownloads = onOpenDownloads,
            onPlay = searchViewModel::play,
            onPlayLocal = searchViewModel::playLocal,
            onEnqueue = searchViewModel::enqueue,
            onDownload = { track, format ->
                if (downloadState.downloadTreeUri.isNullOrBlank()) {
                    pendingDownload = PendingDownload(track, format)
                } else {
                    downloadsViewModel.download(track, format)
                }
            },
            onOpenArtist = onOpenArtist,
            onOpenPlaylist = onOpenPlaylist,
            showBackendBadge = showBackendBadge,
            modifier = Modifier.fillMaxSize().padding(padding),
        )
    }
}

private data class PendingDownload(
    val track: RemoteTrack,
    val format: DownloadFormat,
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SearchScaffoldContent(
    state: SearchUiState,
    downloadActivityStatus: String?,
    downloadedTitles: Set<String>,
    onQueryChange: (String) -> Unit,
    onClearQuery: () -> Unit,
    onOpenDownloads: () -> Unit,
    onPlay: (RemoteTrack) -> Unit,
    onPlayLocal: (Song) -> Unit,
    onEnqueue: (RemoteTrack) -> Unit,
    onDownload: (RemoteTrack, DownloadFormat) -> Unit,
    onOpenArtist: (RemoteArtist) -> Unit,
    onOpenPlaylist: (YouTubeMusicPlaylist) -> Unit = {},
    showBackendBadge: Boolean,
    modifier: Modifier = Modifier,
) {
    var selectedFilter by remember { mutableStateOf(SearchFilter.All) }
    val availableFilters = remember(
        state.soulseekFilterEnabled,
        state.soundCloudFilterEnabled,
        state.youtubeMusicFilterEnabled,
    ) {
        SearchFilter.entries.filter { filter ->
            when (filter) {
                SearchFilter.Soulseek -> state.soulseekFilterEnabled
                SearchFilter.SoundCloud -> state.soundCloudFilterEnabled
                SearchFilter.YouTubeMusic -> state.youtubeMusicFilterEnabled
                else -> true
            }
        }
    }

    LaunchedEffect(availableFilters, selectedFilter) {
        if (selectedFilter !in availableFilters) selectedFilter = SearchFilter.All
    }

    Column(modifier = modifier) {
        OutlinedTextField(
            value = state.query,
            onValueChange = onQueryChange,
            placeholder = { Text("Search for tracks, artists etc.") },
            leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
            trailingIcon = {
                if (state.query.isNotEmpty()) {
                    IconButton(onClick = onClearQuery) {
                        Icon(Icons.Filled.Close, contentDescription = "Clear search")
                    }
                } else {
                    IconButton(onClick = onOpenDownloads) {
                        Icon(Icons.Filled.Download, contentDescription = "Open downloads")
                    }
                }
            },
            singleLine = true,
            shape = RoundedCornerShape(28.dp),
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
            colors = OutlinedTextFieldDefaults.colors(
                focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                focusedBorderColor = Color.Transparent,
                unfocusedBorderColor = Color.Transparent,
            ),
        )
        SearchFilters(
            selected = selectedFilter,
            onSelected = { selectedFilter = it },
            filters = availableFilters,
        )
        state.activityStatus?.let { status ->
            ActionStatusText(status)
        }
        downloadActivityStatus?.let { status ->
            ActionStatusText(status)
        }
        Box(Modifier.weight(1f)) {
            AnimatedContent(
                targetState = selectedFilter,
                transitionSpec = {
                    val direction = if (targetState.ordinal >= initialState.ordinal) 1 else -1
                    (fadeIn(tween(170, delayMillis = 35)) +
                        slideInHorizontally(tween(220, easing = FastOutSlowInEasing)) { direction * it / 10 })
                        .togetherWith(
                            fadeOut(tween(120)) +
                                slideOutHorizontally(tween(180, easing = FastOutSlowInEasing)) { -direction * it / 12 },
                        )
                },
                label = "search category results",
            ) { filter ->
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
                    modifier = Modifier.fillMaxSize(),
                    showBackendBadge = showBackendBadge,
                    filter = filter,
                    searchQuery = state.query,
                    lyricsQuery = state.lyricsQuery,
                    matchedLyrics = state.matchedLyrics,
                )
            }
        }
    }
}

enum class SearchFilter(val label: String) {
    All("All"),
    Songs("Songs"),
    Artists("Artists"),
    Library("Library"),
    Soulseek("Soulseek"),
    SoundCloud("SoundCloud"),
    YouTubeMusic("YTM"),
}

@Composable
private fun SearchFilters(
    selected: SearchFilter,
    onSelected: (SearchFilter) -> Unit,
    filters: List<SearchFilter>,
) {
    LazyRow(
        contentPadding = PaddingValues(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        items(
            items = filters,
            key = SearchFilter::name,
            contentType = { "search-filter" },
        ) { filter ->
            val isSelected = selected == filter
            val containerColor by animateColorAsState(
                targetValue = if (isSelected) {
                    MaterialTheme.colorScheme.primaryContainer
                } else {
                    Color.Transparent
                },
                animationSpec = tween(180, easing = FastOutSlowInEasing),
                label = "${filter.label} chip color",
            )
            val labelColor by animateColorAsState(
                targetValue = if (isSelected) {
                    MaterialTheme.colorScheme.onPrimaryContainer
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
                animationSpec = tween(180, easing = FastOutSlowInEasing),
                label = "${filter.label} chip label color",
            )
            FilterChip(
                selected = isSelected,
                onClick = { onSelected(filter) },
                label = { Text(filter.label) },
                shape = RoundedCornerShape(32.dp),
                colors = FilterChipDefaults.filterChipColors(
                    containerColor = containerColor,
                    labelColor = labelColor,
                    selectedContainerColor = containerColor,
                    selectedLabelColor = labelColor,
                ),
            )
        }
    }
}

@Composable
private fun ActionStatusText(status: String) {
    Text(
        text = status,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp),
    )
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
            downloadActivityStatus = null,
            downloadedTitles = emptySet(),
            onQueryChange = {},
            onClearQuery = {},
            onOpenDownloads = {},
            onPlay = {},
            onPlayLocal = {},
            onEnqueue = {},
            onDownload = { _, _ -> },
            onOpenArtist = {},
            showBackendBadge = false
        )
    }
}
