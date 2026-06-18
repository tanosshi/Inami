package com.tanos.inami.feature.streaming.search

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.ui.tooling.preview.Preview
import com.tanos.inami.designsystem.InamiTheme
import com.tanos.inami.feature.streaming.download.DownloadsViewModel
import com.tanos.inami.model.DownloadFormat
import com.tanos.inami.model.RemoteTrack
import com.tanos.inami.model.Song

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SearchScreen(
    modifier: Modifier = Modifier,
    onOpenDownloads: () -> Unit = {},
    showBackendBadge: Boolean = false,
    searchViewModel: SearchViewModel = hiltViewModel(),
    downloadsViewModel: DownloadsViewModel = hiltViewModel(),
) {
    val state by searchViewModel.uiState.collectAsStateWithLifecycle()
    val downloadState by downloadsViewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }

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

    if (!state.disclaimerAccepted) {
        LegalDisclaimerDialog(onAccept = searchViewModel::acceptDisclaimer)
    }

    Scaffold(
        modifier = modifier,
        contentWindowInsets = WindowInsets(0),
        snackbarHost = { SnackbarHost(snackbarHostState) },
    ) { padding ->
        SearchScaffoldContent(
            state = state,
            downloadActivityStatus = downloadState.activityStatus,
            onQueryChange = searchViewModel::onQueryChange,
            onClearQuery = searchViewModel::clearQuery,
            onOpenDownloads = onOpenDownloads,
            onPlay = searchViewModel::play,
            onPlayLocal = searchViewModel::playLocal,
            onEnqueue = searchViewModel::enqueue,
            onDownload = { track, format -> downloadsViewModel.download(track, format) },
            showBackendBadge = showBackendBadge,
            modifier = Modifier.fillMaxSize().padding(padding),
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SearchScaffoldContent(
    state: SearchUiState,
    downloadActivityStatus: String?,
    onQueryChange: (String) -> Unit,
    onClearQuery: () -> Unit,
    onOpenDownloads: () -> Unit,
    onPlay: (RemoteTrack) -> Unit,
    onPlayLocal: (Song) -> Unit,
    onEnqueue: (RemoteTrack) -> Unit,
    onDownload: (RemoteTrack, DownloadFormat) -> Unit,
    showBackendBadge: Boolean,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier.padding(horizontal = 8.dp)) {
        OutlinedTextField(
            value = state.query,
            onValueChange = onQueryChange,
            placeholder = { Text("Search artists and tracks") },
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
            modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
            colors = OutlinedTextFieldDefaults.colors(
                focusedContainerColor = Color.Transparent,
                unfocusedContainerColor = Color.Transparent,
                focusedBorderColor = androidx.compose.material3.MaterialTheme.colorScheme.outline,
                unfocusedBorderColor = androidx.compose.material3.MaterialTheme.colorScheme.outline,
            ),
        )
        state.activityStatus?.let { status ->
            ActionStatusText(status)
        }
        downloadActivityStatus?.let { status ->
            ActionStatusText(status)
        }
        Box(Modifier.weight(1f)) {
            StreamResultsList(
                phase = state.phase,
                localResults = state.localResults,
                resolvingIds = state.resolvingIds,
                onPlay = onPlay,
                onPlayLocal = onPlayLocal,
                onEnqueue = onEnqueue,
                onDownload = onDownload,
                modifier = Modifier.fillMaxSize(),
                showBackendBadge = showBackendBadge,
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
            onQueryChange = {},
            onClearQuery = {},
            onOpenDownloads = {},
            onPlay = {},
            onPlayLocal = {},
            onEnqueue = {},
            onDownload = { _, _ -> },
            showBackendBadge = false
        )
    }
}
