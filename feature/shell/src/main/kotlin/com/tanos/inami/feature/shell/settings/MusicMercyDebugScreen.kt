package com.tanos.inami.feature.shell.settings

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tanos.inami.data.LastFmHistoryImportState
import com.tanos.inami.data.MusicMercyResult
import com.tanos.inami.designsystem.component.InamiTooltip
import com.tanos.inami.designsystem.component.scrollTopFade
import com.tanos.inami.designsystem.theme.cardShapes
import com.tanos.inami.feature.shell.profile.MusicMercyStatus
import com.tanos.inami.feature.shell.profile.MusicMercyViewModel
import java.text.DateFormat
import java.util.Date
import java.util.Locale

@Composable
internal fun MusicMercyDebugDialog(
    username: String?,
    connected: Boolean,
    onDismiss: () -> Unit,
    viewModel: MusicMercyViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    LaunchedEffect(username, connected) { viewModel.load(username, connected) }
    BackHandler(onBack = onDismiss)

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
    ) {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surface) {
            Column {
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    InamiTooltip("Back") {
                        IconButton(onClick = onDismiss, shapes = IconButtonDefaults.shapes()) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                        }
                    }
                    Text(
                        "Mercy debug",
                        modifier = Modifier.semantics { heading() },
                        style = MaterialTheme.typography.headlineSmallEmphasized,
                    )
                }
                val listState = rememberLazyListState()
                LazyColumn(
                    modifier = Modifier.fillMaxSize().scrollTopFade(listState),
                    state = listState,
                    contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    item {
                        Button(
                            onClick = viewModel::gamble,
                            enabled = state.summary?.state is LastFmHistoryImportState.Completed &&
                                state.status !in setOf(MusicMercyStatus.Loading, MusicMercyStatus.Building),
                            modifier = Modifier.fillMaxWidth(),
                            shapes = ButtonDefaults.shapes(),
                        ) { Text("Gamble") }
                    }
                    item {
                        DebugSection("Pipeline") {
                            DebugValue("Username", username ?: "Not connected")
                            DebugValue("Import state", state.summary?.state?.debugLabel() ?: state.status.name)
                            DebugValue("Downloaded", state.summary?.downloaded?.toString() ?: "0")
                            DebugValue("Chunks", state.summary?.chunks?.toString() ?: "0")
                            DebugValue("Aggregate version", state.selection?.aggregateVersion?.toString() ?: "—")
                            DebugValue("Candidate count", state.selection?.candidateCount?.toString() ?: "—")
                            DebugValue("Seed", state.selection?.seed?.toString() ?: "—")
                            DebugValue("Calculation time", state.selection?.let { "${it.calculationTimeMs} ms" } ?: "—")
                            state.message?.let { DebugValue("Error", it) }
                        }
                    }
                    val results = state.selection?.results.orEmpty()
                    items(results, key = MusicMercyResult::trackKey) { result -> MercyDebugResult(result) }
                    if (results.size < 6) {
                        item {
                            DebugSection("Why fewer than six") {
                                val reasons = state.selection?.filteringReasons.orEmpty()
                                if (reasons.isEmpty()) {
                                    Text("No eligible candidates were produced by the current import state.")
                                } else {
                                    reasons.toSortedMap().forEach { (reason, count) -> DebugValue(reason, count.toString()) }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MercyDebugResult(result: MusicMercyResult) {
    DebugSection("${result.title} — ${result.artist}") {
        DebugValue("Confidence", formatMetric(result.confidence))
        DebugValue("Last played", formatDate(result.lastPlayedEpochSec))
        DebugValue("Total scrobbles", result.totalScrobbles.toString())
        DebugValue("Historical strength", formatMetric(result.historicalStrength))
        DebugValue("Regularity", formatMetric(result.regularity))
        DebugValue("Dormancy", formatMetric(result.dormancy))
        DebugValue("Listening drop", formatMetric(result.listeningDrop))
        DebugValue("Loved signal", formatMetric(result.lovedSignal))
        DebugValue("Penalties", formatMetric(result.penalties))
        DebugValue("Track key", result.trackKey)
        DebugValue("Local match", result.localSongId?.toString() ?: "None")
        DebugValue("Locally unavailable", result.localUnavailable.toString())
    }
}

@Composable
private fun DebugSection(title: String, content: @Composable () -> Unit) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        color = MaterialTheme.colorScheme.surfaceContainer,
        shape = cardShapes.large,
    ) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(title, style = MaterialTheme.typography.titleSmallEmphasized)
            HorizontalDivider()
            content()
        }
    }
}

@Composable
private fun DebugValue(label: String, value: String) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
        Text(
            value,
            Modifier.weight(1.4f),
            style = MaterialTheme.typography.bodySmall,
            fontFamily = FontFamily.Monospace,
        )
    }
}

private fun LastFmHistoryImportState.debugLabel(): String = when (this) {
    LastFmHistoryImportState.NotDownloaded -> "Not downloaded"
    is LastFmHistoryImportState.Preparing -> "Preparing"
    is LastFmHistoryImportState.WaitingForNetwork -> "Waiting for network"
    is LastFmHistoryImportState.Downloading -> "Downloading"
    is LastFmHistoryImportState.Paused -> "Paused"
    is LastFmHistoryImportState.Retrying -> "Retrying"
    is LastFmHistoryImportState.Building -> "Building"
    is LastFmHistoryImportState.Partial -> "Partial / repair needed"
    is LastFmHistoryImportState.Completed -> "Completed"
    is LastFmHistoryImportState.Failed -> "Failed: ${failure.name.lowercase().replace('_', ' ')}"
}

private fun formatMetric(value: Double): String = String.format(Locale.ROOT, "%.4f", value)

private fun formatDate(epochSec: Long): String = DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT)
    .format(Date(epochSec * 1_000L))
