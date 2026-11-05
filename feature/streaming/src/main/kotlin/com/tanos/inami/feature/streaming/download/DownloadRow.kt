package com.tanos.inami.feature.streaming.download

import com.tanos.inami.designsystem.component.InamiTooltip
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Cancel
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.model.DownloadPhase
import com.tanos.inami.model.DownloadState

@Composable
fun DownloadRow(
    item: DownloadItem,
    onCancel: () -> Unit,
    onRetry: () -> Unit,
    onRecoverPermission: () -> Unit = onRetry,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                text = item.title,
                style = MaterialTheme.typography.bodyLarge,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            when (val state = item.state) {
                DownloadState.Queued ->
                    StatusLine("Queued", MaterialTheme.colorScheme.onSurfaceVariant)

                is DownloadState.Running -> {
                    val animated by animateFloatAsState(
                        targetValue = state.progress.coerceIn(0f, 1f),
                        label = "downloadProgress",
                    )
                    if (state.totalBytes == null || state.progress <= 0f) {
                        LinearWavyProgressIndicator(modifier = Modifier.fillMaxWidth())
                    } else {
                        LinearWavyProgressIndicator(
                            progress = { animated },
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    val pct = (state.progress.coerceIn(0f, 1f) * 100).toInt()
                    val eta = state.etaSeconds.takeIf { it > 0 }?.let { " · ${it}s left" }.orEmpty()
                    val transfer = buildString {
                        if (state.bytesReceived > 0L) append(" · ${formatBytes(state.bytesReceived)} received")
                        if (state.bytesPerSecond > 0L) append(" · ${formatBytes(state.bytesPerSecond)}/s")
                    }
                    val progressText = if (state.totalBytes == null) transfer.removePrefix(" · ") else "$pct%$eta$transfer"
                    StatusLine(
                        text = "${state.phase.label()}${progressText.takeIf(String::isNotBlank)?.let { " · $it" }.orEmpty()}",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }

                is DownloadState.WaitingForPermission ->
                    StatusLine("${state.reason} · ${state.recoveryAction}", MaterialTheme.colorScheme.error)

                is DownloadState.Completed ->
                    StatusLine("Saved to ${state.libraryUri}", MaterialTheme.colorScheme.primary)

                is DownloadState.Failed ->
                    StatusLine("Failed: ${state.reason}", MaterialTheme.colorScheme.error)

                DownloadState.Cancelled ->
                    StatusLine("Cancelled", MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }

        DownloadActions(
            state = item.state,
            onCancel = onCancel,
            onRetry = onRetry,
            onRecoverPermission = onRecoverPermission,
        )
    }
}

@Composable
private fun DownloadActions(
    state: DownloadState,
    onCancel: () -> Unit,
    onRetry: () -> Unit,
    onRecoverPermission: () -> Unit,
) {
    val haptic = LocalHapticController.current
    when (state) {
        DownloadState.Queued, is DownloadState.Running ->
            InamiTooltip("Cancel download") {
                IconButton(onClick = { haptic.quickClick(); onCancel() }, shapes = IconButtonDefaults.shapes()) {
                    Icon(Icons.Filled.Cancel, contentDescription = "Cancel download")
                }
            }

        is DownloadState.WaitingForPermission ->
            InamiTooltip("Choose download folder") {
                IconButton(onClick = onRecoverPermission, shapes = IconButtonDefaults.shapes()) {
                    Icon(Icons.Filled.Refresh, contentDescription = "Choose download folder")
                }
            }

        is DownloadState.Failed,
        DownloadState.Cancelled,
        -> IconButton(onClick = { haptic.quickClick(); onRetry() }, shapes = IconButtonDefaults.shapes()) {
            Icon(Icons.Filled.Refresh, contentDescription = "Retry download")
        }

        is DownloadState.Completed ->
            Icon(
                Icons.Filled.CheckCircle,
                contentDescription = "Completed",
                tint = MaterialTheme.colorScheme.primary,
            )
    }
}

@Composable
private fun StatusLine(text: String, color: androidx.compose.ui.graphics.Color) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodyMedium,
        color = color,
        maxLines = 2,
        overflow = TextOverflow.Ellipsis,
    )
}

internal fun DownloadPhase.label(): String = when (this) {
    DownloadPhase.PREPARING -> "Preparing"
    DownloadPhase.RESOLVING -> "Resolving source"
    DownloadPhase.CONNECTING -> "Connecting"
    DownloadPhase.DOWNLOADING -> "Downloading"
    DownloadPhase.PROCESSING -> "Processing"
    DownloadPhase.TAGGING -> "Writing tags"
    DownloadPhase.MOVING_TO_DESTINATION -> "Moving to destination"
}

internal fun formatBytes(bytes: Long): String {
    val safe = bytes.coerceAtLeast(0L)
    return when {
        safe >= 1_073_741_824L -> "%.1f GiB".format(safe / 1_073_741_824.0)
        safe >= 1_048_576L -> "%.1f MiB".format(safe / 1_048_576.0)
        safe >= 1_024L -> "%.1f KiB".format(safe / 1_024.0)
        else -> "$safe B"
    }
}

@Composable
internal fun FailedIcon(modifier: Modifier = Modifier) {
    Icon(
        Icons.Filled.ErrorOutline,
        contentDescription = null,
        tint = MaterialTheme.colorScheme.error,
        modifier = modifier,
    )
}
