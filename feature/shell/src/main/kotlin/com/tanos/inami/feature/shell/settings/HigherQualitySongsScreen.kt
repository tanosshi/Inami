package com.tanos.inami.feature.shell.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.HighQuality
import androidx.compose.material3.Button
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tanos.inami.designsystem.component.ArtworkImage
import com.tanos.inami.designsystem.component.scrollTopFade
import com.tanos.inami.model.Song

@Composable
fun HigherQualitySongsScreen(
    onNavigateUp: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: HigherQualitySongsViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    LaunchedEffect(state.message) {
        val message = state.message ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(message)
        viewModel.consumeMessage()
    }

    Scaffold(
        modifier = modifier,
        topBar = {
            TopAppBar(
                title = { Text("Redownload higher quality songs") },
                navigationIcon = {
                    IconButton(onClick = onNavigateUp, shapes = IconButtonDefaults.shapes()) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
            )
        },
        snackbarHost = { SnackbarHost(snackbarHostState) },
    ) { innerPadding ->
        val listState = rememberLazyListState()
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(innerPadding).scrollTopFade(listState),
            state = listState,
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item {
                QualityWorkflowHeader(
                    state = state,
                    onScan = viewModel::scan,
                    onResolve = viewModel::resolveSongs,
                )
            }
            if (state.hasScanned && state.candidates.isEmpty() && !state.isResolving) {
                item {
                    Text(
                        text = if (state.replacements.isEmpty()) {
                            "No lower quality songs found."
                        } else {
                            "Every queued song has been resolved."
                        },
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(vertical = 20.dp),
                    )
                }
            }
            if (state.candidates.isNotEmpty()) {
                item {
                    Text(
                        "${state.candidates.size} lower quality songs",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(top = 8.dp),
                    )
                }
                items(state.candidates, key = { "candidate:${it.id}" }) { song ->
                    QualitySongRow(song = song, resolving = state.currentTitle == song.title)
                }
            }
            if (state.replacements.isNotEmpty()) {
                item {
                    Text(
                        "Enriched replacements",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(top = 12.dp),
                    )
                }
                items(state.replacements, key = { "replacement:${it.id}" }) { song ->
                    QualitySongRow(song = song, resolving = false)
                }
            }
        }
    }
}

@Composable
private fun QualityWorkflowHeader(
    state: HigherQualitySongsState,
    onScan: () -> Unit,
    onResolve: () -> Unit,
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            "Find lossy or unknown-quality library files, replace them with lossless Soulseek downloads, enrich them, then move the originals to the recycling bin.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (state.isScanning || state.isResolving) {
            val progress = when {
                state.total <= 0 -> 0f
                state.isScanning -> state.scanned.toFloat() / state.total
                else -> state.completed.toFloat() / state.total
            }
            LinearProgressIndicator(
                progress = { progress.coerceIn(0f, 1f) },
                modifier = Modifier.fillMaxWidth(),
            )
            Text(
                state.currentTitle ?: if (state.isScanning) "Scanning library…" else "Resolving songs…",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        when {
            !state.hasScanned -> Button(onClick = onScan, enabled = !state.isScanning, shapes = ButtonDefaults.shapes()) {
                if (state.isScanning) {
                    CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                } else {
                    Text("Scan for lower quality songs")
                }
            }
            state.candidates.isNotEmpty() -> Button(
                onClick = onResolve,
                enabled = !state.isResolving,
                shapes = ButtonDefaults.shapes(),
            ) {
                if (state.isResolving) {
                    CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                } else {
                    Text("Resolve songs")
                }
            }
        }
    }
}

@Composable
private fun QualitySongRow(
    song: Song,
    resolving: Boolean,
) {
    ListItem(
        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
        headlineContent = {
            Text(song.title, maxLines = 1, overflow = TextOverflow.Ellipsis)
        },
        supportingContent = {
            Text(
                "${song.artist} • ${song.qualityLabel()}",
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        },
        leadingContent = {
            ArtworkImage(
                model = song.artworkUri,
                contentDescription = null,
                modifier = Modifier.size(48.dp),
            )
        },
        trailingContent = {
            Box(Modifier.size(40.dp), contentAlignment = Alignment.Center) {
                if (resolving) {
                    LoadingIndicator(Modifier.size(22.dp))
                } else {
                    Icon(
                        Icons.Filled.HighQuality,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                    )
                }
            }
        },
    )
}
