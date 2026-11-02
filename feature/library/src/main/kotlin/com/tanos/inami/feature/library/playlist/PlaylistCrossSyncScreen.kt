package com.tanos.inami.feature.library.playlist

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.PauseCircle
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tanos.inami.data.PendingCrossSyncState
import com.tanos.inami.data.PendingPlaylistTrack
import com.tanos.inami.data.CrossSyncPrimary
import com.tanos.inami.designsystem.component.InamiTopBar
import com.tanos.inami.designsystem.component.WorkflowSection
import com.tanos.inami.designsystem.component.WorkflowStatusCard
import com.tanos.inami.model.CrossSyncStrategy
import java.text.DateFormat
import java.util.Date
import com.tanos.inami.designsystem.LocalHapticController

@Composable
fun PlaylistCrossSyncScreen(
    playlistId: Long,
    onNavigateUp: () -> Unit,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(),
    viewModel: PlaylistCrossSyncViewModel = hiltViewModel(),
) {
    LaunchedEffect(playlistId) { viewModel.load(playlistId) }
    val state by viewModel.uiState.collectAsStateWithLifecycle()

    PlaylistCrossSyncContent(
        state = state,
        onNavigateUp = onNavigateUp,
        onSetPrimary = viewModel::setPrimary,
        onSyncNow = viewModel::syncNow,
        onSyncBasedOnDateModified = viewModel::syncBasedOnDateModified,
        modifier = modifier,
        contentPadding = contentPadding,
    )
}

@Composable
internal fun PlaylistCrossSyncContent(
    state: PlaylistCrossSyncUiState,
    onNavigateUp: () -> Unit,
    onSetPrimary: (CrossSyncPrimary) -> Unit,
    onSyncNow: () -> Unit,
    onSyncBasedOnDateModified: () -> Unit,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(),
) {
    val haptic = LocalHapticController.current
    val presentation = playlistCrossSyncPresentation(state)
    val running = state.runState is PlaylistCrossSyncRunState.Running
    Scaffold(
        modifier = modifier,
        topBar = { InamiTopBar(title = "Cross-sync", onNavigateUp = onNavigateUp) },
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                start = 16.dp,
                top = innerPadding.calculateTopPadding() + 16.dp,
                end = 16.dp,
                bottom = contentPadding.calculateBottomPadding() + 16.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            item {
                WorkflowStatusCard(
                    statusKey = presentation.key,
                    icon = presentation.icon,
                    title = presentation.title,
                    supportingText = presentation.supportingText,
                    animationSpeed = state.animationSpeed,
                    indeterminateProgress = running,
                )
            }
            if (state.link != null) {
                item {
                    WorkflowSection(
                        title = "Source and target",
                        supportingText = "The primary playlist is the source of truth. The secondary playlist receives its changes.",
                        animationSpeed = state.animationSpeed,
                    ) {
                        PrimaryPlaylistChoice(
                            title = state.playlistName,
                            provider = "On device",
                            selected = state.link.primary == CrossSyncPrimary.LOCAL,
                            enabled = !running && !state.primaryUpdating,
                            onClick = { onSetPrimary(CrossSyncPrimary.LOCAL) },
                        )
                        PrimaryPlaylistChoice(
                            title = state.remotePlaylistName,
                            provider = "YouTube Music",
                            selected = state.link.primary == CrossSyncPrimary.YOUTUBE_MUSIC,
                            enabled = !running && !state.primaryUpdating,
                            onClick = { onSetPrimary(CrossSyncPrimary.YOUTUBE_MUSIC) },
                        )
                    }
                }
                item {
                    WorkflowSection(
                        title = "Run sync",
                        supportingText = "Standard sync mirrors the selected source of truth. Date-modified sync uses the recorded song add and removal timeline.",
                        animationSpeed = state.animationSpeed,
                    ) {
                        Button(
                            onClick = { haptic.quickClick(); onSyncNow() },
                            enabled = state.connected && !running && !state.primaryUpdating,
                            modifier = Modifier.fillMaxWidth(),
                            shapes = ButtonDefaults.shapes(),
                        ) {
                            Text("Sync now")
                        }
                        Button(
                            onClick = { haptic.quickClick(); onSyncBasedOnDateModified() },
                            enabled = state.connected && !running && !state.primaryUpdating,
                            modifier = Modifier.fillMaxWidth(),
                            shapes = ButtonDefaults.shapes(),
                        ) {
                            if ((state.runState as? PlaylistCrossSyncRunState.Running)?.strategy == CrossSyncStrategy.ADDED_DATE) {
                                CircularProgressIndicator(
                                    modifier = Modifier.padding(end = 8.dp),
                                    strokeWidth = 2.dp,
                                )
                            }
                            Text("Sync based off date modified")
                        }
                        Text(
                            "Last sync: ${formatLastSync(state.link.lastSyncedAtSec)}",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
            if (state.failedDownloads.isNotEmpty()) {
                item(key = "download-errors") {
                    WorkflowSection(
                        title = "Download errors",
                        supportingText = "Songs this playlist couldn't download. Retry or remove them from the playlist.",
                        animationSpeed = state.animationSpeed,
                    ) {
                        SelectionContainer {
                            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                state.failedDownloads.forEach { failed -> DownloadErrorEntry(failed) }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PrimaryPlaylistChoice(
    title: String,
    provider: String,
    selected: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    val haptic = LocalHapticController.current
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(enabled = enabled, onClick = { haptic.quickClick(); onClick() }),
        shape = MaterialTheme.shapes.large,
        color = if (selected) {
            MaterialTheme.colorScheme.primaryContainer
        } else {
            MaterialTheme.colorScheme.surfaceContainerHigh
        },
    ) {
        Row(
            modifier = Modifier.padding(14.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            RadioButton(selected = selected, onClick = null, enabled = enabled)
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleSmall)
                Text(
                    "$provider · ${if (selected) "Primary · source of truth" else "Secondary · sync target"}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

internal data class PlaylistCrossSyncPresentation(
    val key: String,
    val icon: ImageVector,
    val title: String,
    val supportingText: String,
)

internal fun playlistCrossSyncPresentation(state: PlaylistCrossSyncUiState): PlaylistCrossSyncPresentation = when {
    state.link == null -> PlaylistCrossSyncPresentation(
        key = "unavailable",
        icon = Icons.Filled.ErrorOutline,
        title = "Cross-sync unavailable",
        supportingText = "This playlist is no longer linked for cross-sync.",
    )
    !state.connected -> PlaylistCrossSyncPresentation(
        key = "disconnected",
        icon = Icons.Filled.ErrorOutline,
        title = "YouTube Music is disconnected",
        supportingText = "Reconnect YouTube Music before syncing this playlist.",
    )
    state.runState is PlaylistCrossSyncRunState.Running -> PlaylistCrossSyncPresentation(
        key = "running",
        icon = Icons.Filled.Sync,
        title = if (state.runState.strategy == CrossSyncStrategy.ADDED_DATE) {
            "Syncing by date modified"
        } else {
            "Syncing from source of truth"
        },
        supportingText = "${state.playlistName} and ${state.remotePlaylistName} are being reconciled.",
    )
    state.runState is PlaylistCrossSyncRunState.Complete && state.runState.report.downloadsPaused > 0 ->
        PlaylistCrossSyncPresentation(
            key = "downloads-paused",
            icon = Icons.Filled.PauseCircle,
            title = "Synced, downloads paused",
            supportingText = with(state.runState.report) {
                "$tracksMatched matched · $downloadsPaused missing songs waiting. ${downloadsPausedReason.orEmpty()}"
            },
        )
    state.runState is PlaylistCrossSyncRunState.Complete -> PlaylistCrossSyncPresentation(
        key = "complete",
        icon = Icons.Filled.CheckCircle,
        title = "Playlist synced",
        supportingText = with(state.runState.report) {
            "$tracksMatched matched · $tracksNotFound not found · $downloadsQueued downloads queued"
        },
    )
    state.runState is PlaylistCrossSyncRunState.Error -> PlaylistCrossSyncPresentation(
        key = "error",
        icon = Icons.Filled.ErrorOutline,
        title = "Sync needs attention",
        supportingText = state.runState.message,
    )
    else -> PlaylistCrossSyncPresentation(
        key = "ready",
        icon = Icons.Filled.Sync,
        title = "Ready to sync",
        supportingText = "Choose the source of truth, then sync this playlist pair.",
    )
}

@Composable
private fun DownloadErrorEntry(failed: PendingPlaylistTrack) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
            text = failed.remoteTrack.title,
            style = MaterialTheme.typography.titleSmall,
        )
        Text(
            text = listOfNotNull(failed.remoteTrack.artist, "Tried ${formatLastSync(failed.createdAtSec)}").joinToString(" · "),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            text = when (failed.state) {
                PendingCrossSyncState.CANCELLED -> "Download cancelled"
                else -> failed.errorReason ?: "The download failed without a reason."
            },
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.error,
        )
    }
}

private fun formatLastSync(epochSec: Long?): String = epochSec?.let {
    DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(it * 1_000))
} ?: "Never"
