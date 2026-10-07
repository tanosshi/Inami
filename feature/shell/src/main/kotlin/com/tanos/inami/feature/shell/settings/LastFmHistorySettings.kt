package com.tanos.inami.feature.shell.settings

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tanos.inami.data.LastFmHistoryImportState
import com.tanos.inami.data.LastFmImportNetworkPolicy
import java.text.NumberFormat

@Composable
internal fun LastFmHistorySettings(
    username: String?,
    connected: Boolean,
    modifier: Modifier = Modifier,
    viewModel: LastFmHistorySettingsViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    var showDeleteConfirmation by rememberSaveable { mutableStateOf(false) }
    var showRestartConfirmation by rememberSaveable { mutableStateOf(false) }
    var showMercyDebug by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(username) { viewModel.load(username) }

    Column(modifier, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        FilledTonalButton(
            onClick = { username?.let(viewModel::prepare) },
            enabled = connected && username != null && !state.preparing,
            modifier = Modifier
                .fillMaxWidth()
                .semantics {
                    role = Role.Button
                    stateDescription = when {
                        !connected -> "Disabled. Last.fm is not connected"
                        state.preparing -> "Preparing download estimate"
                        else -> "Ready"
                    }
                },
            shapes = ButtonDefaults.shapes(),
        ) {
            if (state.preparing) {
                CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
            } else {
                Icon(Icons.Filled.CloudDownload, contentDescription = null)
            }
            Spacer(Modifier.width(8.dp))
            Text("Download all data")
        }
        Text(
            text = if (connected) {
                "Download your complete Last.fm listening history to this device. This enables Music Mercy and improves listening-based features. The download may take a while, use significant data, and can be deleted later."
            } else {
                "Connect Last.fm before downloading your listening history."
            },
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        AnimatedContent(
            targetState = state.importState,
            transitionSpec = { fadeIn() togetherWith fadeOut() using SizeTransform(clip = false) },
            label = "Last.fm history state",
        ) { importState ->
            HistoryStateContent(
                state = importState,
                onPause = { username?.let(viewModel::pause) },
                onResume = { username?.let(viewModel::resume) },
                onCancel = { username?.let(viewModel::cancel) },
                onRepair = { username?.let(viewModel::repair) },
                onRestart = { showRestartConfirmation = true },
                onDelete = { showDeleteConfirmation = true },
            )
        }

        OutlinedButton(
            onClick = { showMercyDebug = true },
            modifier = Modifier.fillMaxWidth(),
            shapes = ButtonDefaults.shapes(),
        ) {
            Text("Mercy debug")
        }

        state.errorMessage?.let { message ->
            Surface(
                color = MaterialTheme.colorScheme.errorContainer,
                contentColor = MaterialTheme.colorScheme.onErrorContainer,
                shape = MaterialTheme.shapes.medium,
            ) {
                Row(
                    Modifier.fillMaxWidth().padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(message, Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
                    TextButton(onClick = viewModel::clearError, shapes = ButtonDefaults.shapes()) { Text("Dismiss") }
                }
            }
        }
    }

    if (state.confirmationVisible && username != null) {
        DownloadConfirmationSheet(
            username = username,
            state = state,
            onDismiss = viewModel::dismissConfirmation,
            onDownloadNow = { viewModel.start(username, LastFmImportNetworkPolicy.ANY) },
            onWaitForWifi = { viewModel.start(username, LastFmImportNetworkPolicy.UNMETERED) },
        )
    }
    if (showDeleteConfirmation && username != null) {
        DestructiveHistorySheet(
            title = "Delete downloaded history?",
            body = "All imported Last.fm chunks, aggregates, and Music Mercy selections for $username will be removed. Local music, playlists, and Inami play history stay unchanged.",
            actionLabel = "Delete history",
            onDismiss = { showDeleteConfirmation = false },
            onConfirm = {
                showDeleteConfirmation = false
                viewModel.delete(username)
            },
        )
    }
    if (showRestartConfirmation && username != null) {
        DestructiveHistorySheet(
            title = "Restart history download?",
            body = "Downloaded Last.fm history for $username will be removed before a new complete download begins. Local music and Inami play history stay unchanged.",
            actionLabel = "Restart download",
            onDismiss = { showRestartConfirmation = false },
            onConfirm = {
                showRestartConfirmation = false
                viewModel.restart(username, LastFmImportNetworkPolicy.ANY)
            },
        )
    }
    if (showMercyDebug) {
        MusicMercyDebugDialog(
            username = username,
            connected = connected,
            onDismiss = { showMercyDebug = false },
        )
    }
}

@Composable
private fun HistoryStateContent(
    state: LastFmHistoryImportState,
    onPause: () -> Unit,
    onResume: () -> Unit,
    onCancel: () -> Unit,
    onRepair: () -> Unit,
    onRestart: () -> Unit,
    onDelete: () -> Unit,
) {
    when (state) {
        LastFmHistoryImportState.NotDownloaded,
        is LastFmHistoryImportState.Preparing,
        is LastFmHistoryImportState.WaitingForNetwork,
        -> Unit
        is LastFmHistoryImportState.Building -> HistoryActions(
            title = "Building Music Mercy",
            detail = "${formatCount(state.downloaded)} scrobbles across ${state.completedChunks} chunks are being summarized locally.",
            primaryLabel = "Pause",
            primaryIcon = Icons.Filled.Pause,
            onPrimary = onPause,
            onCancel = onCancel,
        )
        is LastFmHistoryImportState.Downloading -> HistoryProgress(
            title = "Downloading ${formatCount(state.downloaded)}" +
                (state.expectedTotal?.let { " of ${formatCount(it)}" } ?: " scrobbles"),
            downloaded = state.downloaded,
            expected = state.expectedTotal,
            detail = "${state.completedChunks} chunks saved • ${state.connectionLabel}",
            primaryLabel = "Pause",
            primaryIcon = Icons.Filled.Pause,
            onPrimary = onPause,
            onCancel = onCancel,
        )
        is LastFmHistoryImportState.Paused -> HistoryActions(
            title = "Download paused",
            detail = "${formatCount(state.downloaded)}" + (state.expectedTotal?.let { " of ${formatCount(it)} scrobbles saved" } ?: " scrobbles saved"),
            primaryLabel = "Resume",
            primaryIcon = Icons.Filled.PlayArrow,
            onPrimary = onResume,
            onCancel = onCancel,
        )
        is LastFmHistoryImportState.Retrying -> HistoryActions(
            title = "Waiting to retry",
            detail = "Saved progress is safe. Inami will retry after the temporary failure.",
            primaryLabel = "Pause",
            primaryIcon = Icons.Filled.Pause,
            onPrimary = onPause,
            onCancel = onCancel,
        )
        is LastFmHistoryImportState.Partial -> HistoryManagement(
            title = "Downloaded with missing data",
            detail = "${formatCount(state.downloaded)} scrobbles saved • ${state.missingRanges} range needs repair",
            onUpdate = onRepair,
            onRestart = onRestart,
            onDelete = onDelete,
        )
        is LastFmHistoryImportState.Completed -> HistoryManagement(
            title = "Complete history downloaded",
            detail = "${formatCount(state.downloaded)} scrobbles • ${state.chunks} chunks • ${formatBytes(state.storedBytes)}",
            onUpdate = onRepair,
            onRestart = onRestart,
            onDelete = onDelete,
        )
        is LastFmHistoryImportState.Failed -> HistoryActions(
            title = if (state.failure == com.tanos.inami.data.LastFmImportFailure.CANCELLED) "Download cancelled" else "Download stopped",
            detail = "Saved chunks were preserved. ${if (state.canResume) "Resume or restart when ready." else "Review the account or app configuration."}",
            primaryLabel = if (state.canResume) "Resume" else "Restart",
            primaryIcon = Icons.Filled.Refresh,
            onPrimary = if (state.canResume) onResume else onRestart,
            onCancel = onDelete,
            cancelLabel = "Delete",
        )
    }
}

@Composable
private fun HistoryProgress(
    title: String,
    downloaded: Long,
    expected: Long?,
    detail: String,
    primaryLabel: String,
    primaryIcon: androidx.compose.ui.graphics.vector.ImageVector,
    onPrimary: () -> Unit,
    onCancel: () -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(title, style = MaterialTheme.typography.titleSmall)
        if (expected != null && expected > 0) {
            LinearProgressIndicator(
                progress = { downloaded.toFloat().div(expected).coerceIn(0f, 1f) },
                modifier = Modifier.fillMaxWidth(),
            )
        } else {
            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
        }
        HistoryActions(
            title = "",
            detail = detail,
            primaryLabel = primaryLabel,
            primaryIcon = primaryIcon,
            onPrimary = onPrimary,
            onCancel = onCancel,
        )
    }
}

@Composable
private fun HistoryActions(
    title: String,
    detail: String,
    primaryLabel: String,
    primaryIcon: androidx.compose.ui.graphics.vector.ImageVector,
    onPrimary: () -> Unit,
    onCancel: () -> Unit,
    cancelLabel: String = "Cancel",
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (title.isNotEmpty()) Text(title, style = MaterialTheme.typography.titleSmall)
        Text(detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = onPrimary, shapes = ButtonDefaults.shapes()) {
                Icon(primaryIcon, contentDescription = null)
                Spacer(Modifier.width(6.dp))
                Text(primaryLabel)
            }
            TextButton(onClick = onCancel, shapes = ButtonDefaults.shapes()) { Text(cancelLabel) }
        }
    }
}

@Composable
private fun HistoryManagement(
    title: String,
    detail: String,
    onUpdate: () -> Unit,
    onRestart: () -> Unit,
    onDelete: () -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        HorizontalDivider()
        Text(title, style = MaterialTheme.typography.titleSmall)
        Text(detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            OutlinedButton(onClick = onUpdate, modifier = Modifier.weight(1f), shapes = ButtonDefaults.shapes()) { Text("Download missing data") }
            TextButton(onClick = onRestart, shapes = ButtonDefaults.shapes()) { Text("Restart") }
            TextButton(onClick = onDelete, shapes = ButtonDefaults.shapes()) { Icon(Icons.Filled.Delete, "Delete history") }
        }
    }
}

@Composable
private fun DownloadConfirmationSheet(
    username: String,
    state: LastFmHistorySettingsUiState,
    onDismiss: () -> Unit,
    onDownloadNow: () -> Unit,
    onWaitForWifi: () -> Unit,
) {
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(
            Modifier.fillMaxWidth().padding(horizontal = 24.dp).padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text("Download complete Last.fm history?", style = MaterialTheme.typography.headlineSmall)
            Text(
                if (state.metered) {
                    "You are using mobile or metered data. A complete Last.fm history can require hundreds of API requests and may use a noticeable amount of your data allowance. The exact amount depends on the size of your listening history. You can continue now, wait for Wi-Fi, or require an unmetered connection before the download begins. Progress is saved, so waiting will not delete completed chunks."
                } else {
                    "Inami will download the complete listening history for $username from Last.fm. Large accounts can contain tens of thousands of scrobbles, so this may take a while. The download continues in the background and can be paused or resumed. Only lightweight listening records are stored; artwork and full provider responses are not downloaded."
                },
                style = MaterialTheme.typography.bodyMedium,
            )
            EstimateRow("Account", username)
            EstimateRow("Reported scrobbles", state.estimate?.reportedScrobbles?.let(::formatCount) ?: "Unknown")
            EstimateRow("Estimated requests", state.estimate?.estimatedRequests?.let { "About $it" } ?: "Unknown")
            EstimateRow("Estimated stored size", state.estimate?.estimatedStoredBytes?.let { "About ${formatBytes(it)}" } ?: "Unknown")
            EstimateRow("Current connection", state.connectionLabel)
            Spacer(Modifier.height(4.dp))
            Button(onClick = onDownloadNow, modifier = Modifier.fillMaxWidth(), shapes = ButtonDefaults.shapes()) { Text("Download now") }
            OutlinedButton(onClick = onWaitForWifi, modifier = Modifier.fillMaxWidth(), shapes = ButtonDefaults.shapes()) { Text("Wait for Wi-Fi") }
            TextButton(onClick = onDismiss, modifier = Modifier.fillMaxWidth(), shapes = ButtonDefaults.shapes()) { Text("Cancel") }
        }
    }
}

@Composable
private fun EstimateRow(label: String, value: String) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.bodySmall)
    }
}

@Composable
private fun DestructiveHistorySheet(
    title: String,
    body: String,
    actionLabel: String,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
) {
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(
            Modifier.fillMaxWidth().padding(horizontal = 24.dp).padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(title, style = MaterialTheme.typography.headlineSmall)
            Text(body, style = MaterialTheme.typography.bodyMedium)
            Button(onClick = onConfirm, modifier = Modifier.fillMaxWidth(), shapes = ButtonDefaults.shapes()) { Text(actionLabel) }
            TextButton(onClick = onDismiss, modifier = Modifier.fillMaxWidth(), shapes = ButtonDefaults.shapes()) { Text("Cancel") }
        }
    }
}

private fun formatCount(value: Long): String = NumberFormat.getIntegerInstance().format(value)

private fun formatBytes(bytes: Long): String = when {
    bytes >= 1_000_000 -> "%.1f MB".format(bytes / 1_000_000.0)
    bytes >= 1_000 -> "%.1f KB".format(bytes / 1_000.0)
    else -> "$bytes B"
}
