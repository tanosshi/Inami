package com.tanos.inami.feature.shell.settings

import android.content.ClipData
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.paging.LoadState
import androidx.paging.compose.collectAsLazyPagingItems
import com.tanos.inami.data.MetadataInspectorSummary
import com.tanos.inami.data.metadata.MetadataResult
import com.tanos.inami.data.metadata.toJson
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.designsystem.component.InamiTooltip
import com.tanos.inami.designsystem.component.scrollTopFade
import com.tanos.inami.designsystem.theme.cardShapes
import com.tanos.inami.feature.shell.R
import kotlinx.coroutines.launch

@Composable
fun MetadataInspectorScreen(
    onNavigateUp: () -> Unit,
    viewModel: MetadataInspectorViewModel = hiltViewModel(),
) {
    val haptic = LocalHapticController.current
    val state by viewModel.state.collectAsStateWithLifecycle()
    val rows = viewModel.summaries.collectAsLazyPagingItems()

    state.selection?.let { selected ->
        JsonDialog(result = selected.result, onDismiss = viewModel::closeDetails)
    }

    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            InamiTooltip(stringResource(R.string.shell_back)) {
                IconButton(onClick = { haptic.quickClick(); onNavigateUp() }, shapes = IconButtonDefaults.shapes()) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.shell_back))
                }
            }
            Text(
                text = stringResource(R.string.settings_look_inside_a_songs_info),
                style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.weight(1f).padding(start = 4.dp),
            )
            OutlinedButton(
                onClick = { haptic.quickClick(); viewModel.refreshAll() },
                enabled = !state.isRefreshingAll,
                shapes = ButtonDefaults.shapes(),
            ) {
                Text(if (state.isRefreshingAll) stringResource(R.string.settings_starting) else stringResource(R.string.settings_refresh_all))
            }
        }

        StatusPanel(
            currentlyProcessing = state.currentlyProcessing,
            verboseLog = state.verboseLog,
            onClearLog = viewModel::clearLog,
        )

        val listState = rememberLazyListState()
        LazyColumn(
            modifier = Modifier.fillMaxSize().scrollTopFade(listState),
            state = listState,
            contentPadding = PaddingValues(12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            items(
                count = rows.itemCount,
                key = { index -> rows.peek(index)?.songId ?: "metadata-placeholder-$index" },
            ) { index ->
                rows[index]?.let { row ->
                    MetadataRow(
                        row = row,
                        isRefreshing = row.songId in state.refreshingIds,
                        onViewDetails = { viewModel.openDetails(row.songId) },
                        onRefresh = { viewModel.refresh(row.songId) },
                    )
                }
            }
            if (rows.loadState.append is LoadState.Loading) {
                item(key = "metadata-append-progress") {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
                        LoadingIndicator()
                    }
                }
            }
        }
    }
}

@Composable
private fun StatusPanel(
    currentlyProcessing: String?,
    verboseLog: List<String>,
    onClearLog: () -> Unit,
) {
    val haptic = LocalHapticController.current
    Surface(
        tonalElevation = 2.dp,
        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp),
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = currentlyProcessing?.let { stringResource(R.string.settings_processing, it) } ?: stringResource(R.string.settings_idle),
                    style = MaterialTheme.typography.labelLarge,
                    modifier = Modifier.weight(1f),
                )
                if (verboseLog.isNotEmpty()) {
                    OutlinedButton(onClick = { haptic.quickClick(); onClearLog() }, shapes = ButtonDefaults.shapes()) { Text(stringResource(R.string.settings_clear_log)) }
                }
            }
            if (verboseLog.isNotEmpty()) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 160.dp)
                        .verticalScroll(rememberScrollState())
                        .padding(top = 8.dp),
                ) {
                    verboseLog.takeLast(60).forEach { line ->
                        Text(line, style = MaterialTheme.typography.bodySmall, fontFamily = FontFamily.Monospace)
                    }
                }
            }
        }
    }
}

@Composable
private fun MetadataRow(
    row: MetadataInspectorSummary,
    isRefreshing: Boolean,
    onViewDetails: () -> Unit,
    onRefresh: () -> Unit,
) {
    val haptic = LocalHapticController.current
    Surface(tonalElevation = 1.dp, modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(row.title, style = MaterialTheme.typography.titleMedium)
                    Text(
                        text = row.artist,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                TextButton(onClick = { haptic.quickClick(); onViewDetails() }, shapes = ButtonDefaults.shapes()) { Text(stringResource(R.string.settings_view_json)) }
                if (isRefreshing) {
                    LoadingIndicator(modifier = Modifier.padding(end = 8.dp))
                } else {
                    InamiTooltip(stringResource(R.string.settings_look_up_again)) {
                        IconButton(onClick = { haptic.quickClick(); onRefresh() }, shapes = IconButtonDefaults.shapes()) {
                            Icon(Icons.Default.Refresh, contentDescription = stringResource(R.string.settings_look_up_again))
                        }
                    }
                }
            }
            Row(
                modifier = Modifier.padding(top = 8.dp).fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                MetadataStatus(stringResource(R.string.settings_info), row.hasMetadata)
                MetadataStatus(stringResource(R.string.settings_enriched), row.enriched)
                MetadataStatus(stringResource(R.string.settings_artwork), row.hasArtwork)
                MetadataStatus(stringResource(R.string.shell_lyrics), row.hasLyrics)
            }
        }
    }
}

@Composable
private fun MetadataStatus(label: String, present: Boolean) {
    val color = if (present) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
    Surface(shape = cardShapes.small, color = color.copy(alpha = 0.12f)) {
        Text(
            text = label,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
            color = color,
            style = MaterialTheme.typography.labelLarge,
        )
    }
}

@Composable
private fun JsonDialog(result: MetadataResult?, onDismiss: () -> Unit) {
    val haptic = LocalHapticController.current
    val clipboard = LocalClipboard.current
    val scope = rememberCoroutineScope()
    val json = remember(result) { result?.toJson(pretty = true) ?: "Nothing found yet. Look this song up first" }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.settings_everything_inami_knows), style = MaterialTheme.typography.headlineSmallEmphasized) },
        text = {
            SelectionContainer {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 420.dp)
                        .verticalScroll(rememberScrollState())
                        .horizontalScroll(rememberScrollState()),
                ) {
                    Text(text = json, fontFamily = FontFamily.Monospace, fontSize = 11.sp)
                }
            }
        },
        confirmButton = { TextButton(onClick = { haptic.quickClick(); onDismiss() }, shapes = ButtonDefaults.shapes()) { Text(stringResource(R.string.shell_close)) } },
        dismissButton = {
            if (result != null) {
                TextButton(
                    onClick = {
                        haptic.quickClick()
                        scope.launch { clipboard.setClipEntry(ClipEntry(ClipData.newPlainText("song metadata", json))) }
                    },
                    shapes = ButtonDefaults.shapes(),
                ) { Text(stringResource(R.string.shell_copy)) }
            }
        },
    )
}
