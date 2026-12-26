package com.tanos.inami.feature.streaming.download

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DownloadDone
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Replay
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.WifiOff
import androidx.compose.material3.CircularWavyProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.designsystem.component.InamiTooltip
import com.tanos.inami.designsystem.component.SegmentedListItem
import com.tanos.inami.designsystem.component.tabularFigures
import com.tanos.inami.designsystem.theme.badgeShape
import com.tanos.inami.model.DownloadPhase
import com.tanos.inami.model.DownloadState

@Composable
fun DownloadRow(
    item: DownloadItem,
    index: Int,
    count: Int,
    onCancel: () -> Unit,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
    waitingForWifi: Boolean = false,
    onPause: () -> Unit = {},
    onResume: () -> Unit = {},
    onRecoverPermission: () -> Unit = onRetry,
) {
    val state = item.state
    SegmentedListItem(
        index = index,
        count = count,
        modifier = modifier,
        containerColor = if (state is DownloadState.Running) {
            MaterialTheme.colorScheme.surfaceContainerHigh
        } else {
            MaterialTheme.colorScheme.surfaceContainer
        },
    ) {
        DownloadStateBadge(state, waitingForWifi)
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = item.title,
                style = if (state is DownloadState.Running) {
                    MaterialTheme.typography.bodyLargeEmphasized
                } else {
                    MaterialTheme.typography.bodyLarge
                },
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            val (status, color) = statusFor(state, waitingForWifi)
            Text(
                text = status,
                style = MaterialTheme.typography.bodyMedium.tabularFigures(),
                color = color,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
        DownloadActions(
            state = state,
            onCancel = onCancel,
            onRetry = onRetry,
            onPause = onPause,
            onResume = onResume,
            onRecoverPermission = onRecoverPermission,
        )
    }
}

@Composable
private fun statusFor(state: DownloadState, waitingForWifi: Boolean): Pair<String, Color> {
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    return when (state) {
        DownloadState.Queued -> (if (waitingForWifi) "Waiting for Wi-Fi" else "Queued") to muted
        is DownloadState.Running -> {
            val parts = buildList {
                add(state.phase.label())
                if (state.totalBytes != null && state.progress > 0f) add("${(state.progress.coerceIn(0f, 1f) * 100).toInt()}%")
                if (state.bytesPerSecond > 0L) add("${formatBytes(state.bytesPerSecond)}/s")
                state.etaSeconds.takeIf { it > 0 }?.let { add(formatEta(it)) }
            }
            parts.joinToString(" · ") to MaterialTheme.colorScheme.primary
        }
        DownloadState.Paused -> "Paused" to MaterialTheme.colorScheme.tertiary
        is DownloadState.WaitingForPermission -> "${state.reason} · ${state.recoveryAction}" to MaterialTheme.colorScheme.error
        is DownloadState.Completed -> "Saved to your library" to muted
        is DownloadState.Failed -> state.reason to MaterialTheme.colorScheme.error
        DownloadState.Cancelled -> "Stopped" to muted
    }
}

private fun formatEta(seconds: Long): String =
    if (seconds >= 60) "${seconds / 60} min ${seconds % 60} s left" else "$seconds s left"

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun DownloadStateBadge(state: DownloadState, waitingForWifi: Boolean) {
    val motion = InamiMotion.current
    val scheme = MaterialTheme.colorScheme
    Box(Modifier.size(BadgeSize), contentAlignment = Alignment.Center) {
        AnimatedContent(
            targetState = state.badgeKind(waitingForWifi),
            transitionSpec = { (fadeIn(motion.effects()) + scaleIn(motion.fastSpatial(), initialScale = 0.8f)) togetherWith fadeOut(motion.fastEffects()) },
            label = "downloadBadge",
        ) { kind ->
            when (kind) {
                BadgeKind.PROGRESS -> {
                    val running = state as? DownloadState.Running
                    val known = running != null && running.totalBytes != null && running.progress > 0f
                    val progress by animateFloatAsState(
                        targetValue = running?.progress?.coerceIn(0f, 1f) ?: 0f,
                        animationSpec = motion.effects(),
                        label = "downloadRowProgress",
                    )
                    if (known) {
                        CircularWavyProgressIndicator(progress = { progress }, modifier = Modifier.size(BadgeSize))
                    } else {
                        CircularWavyProgressIndicator(modifier = Modifier.size(BadgeSize))
                    }
                }
                BadgeKind.QUEUED -> IconBadge(Icons.Rounded.Schedule, scheme.secondaryContainer, scheme.onSecondaryContainer)
                BadgeKind.WIFI -> IconBadge(Icons.Rounded.WifiOff, scheme.secondaryContainer, scheme.onSecondaryContainer)
                BadgeKind.PAUSED -> IconBadge(Icons.Rounded.Pause, scheme.tertiaryContainer, scheme.onTertiaryContainer)
                BadgeKind.SAVED -> IconBadge(Icons.Rounded.DownloadDone, scheme.primaryContainer, scheme.onPrimaryContainer)
                BadgeKind.FOLDER -> IconBadge(Icons.Rounded.FolderOpen, scheme.errorContainer, scheme.onErrorContainer)
                BadgeKind.FAILED -> IconBadge(Icons.Rounded.ErrorOutline, scheme.errorContainer, scheme.onErrorContainer)
                BadgeKind.STOPPED -> IconBadge(Icons.Rounded.Block, scheme.surfaceContainerHighest, scheme.onSurfaceVariant)
            }
        }
    }
}

private enum class BadgeKind { PROGRESS, QUEUED, WIFI, PAUSED, SAVED, FOLDER, FAILED, STOPPED }

private fun DownloadState.badgeKind(waitingForWifi: Boolean): BadgeKind = when (this) {
    is DownloadState.Running -> BadgeKind.PROGRESS
    DownloadState.Queued -> if (waitingForWifi) BadgeKind.WIFI else BadgeKind.QUEUED
    DownloadState.Paused -> BadgeKind.PAUSED
    is DownloadState.Completed -> BadgeKind.SAVED
    is DownloadState.WaitingForPermission -> BadgeKind.FOLDER
    is DownloadState.Failed -> BadgeKind.FAILED
    DownloadState.Cancelled -> BadgeKind.STOPPED
}

@Composable
private fun IconBadge(icon: ImageVector, container: Color, content: Color) {
    Surface(shape = badgeShape, color = container, contentColor = content, modifier = Modifier.size(BadgeSize)) {
        Box(contentAlignment = Alignment.Center) {
            Icon(icon, contentDescription = null, modifier = Modifier.size(22.dp))
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun DownloadActions(
    state: DownloadState,
    onCancel: () -> Unit,
    onRetry: () -> Unit,
    onPause: () -> Unit,
    onResume: () -> Unit,
    onRecoverPermission: () -> Unit,
) {
    val haptic = LocalHapticController.current
    Row(verticalAlignment = Alignment.CenterVertically) {
        when (state) {
            DownloadState.Queued, is DownloadState.Running -> {
                RowAction("Pause download", Icons.Rounded.Pause) { haptic.quickClick(); onPause() }
                RowAction("Stop download", Icons.Rounded.Close) { haptic.quickClick(); onCancel() }
            }
            DownloadState.Paused -> {
                InamiTooltip("Resume download") {
                    FilledTonalIconButton(onClick = { haptic.quickClick(); onResume() }, shapes = IconButtonDefaults.shapes()) {
                        Icon(Icons.Rounded.PlayArrow, contentDescription = "Resume download")
                    }
                }
                RowAction("Stop download", Icons.Rounded.Close) { haptic.quickClick(); onCancel() }
            }
            is DownloadState.WaitingForPermission ->
                RowAction("Choose download folder", Icons.Rounded.FolderOpen) { haptic.quickClick(); onRecoverPermission() }
            is DownloadState.Failed, DownloadState.Cancelled ->
                RowAction("Retry download", Icons.Rounded.Replay) { haptic.quickClick(); onRetry() }
            is DownloadState.Completed -> Unit
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun RowAction(label: String, icon: ImageVector, onClick: () -> Unit) {
    InamiTooltip(label) {
        IconButton(onClick = onClick, shapes = IconButtonDefaults.shapes()) {
            Icon(icon, contentDescription = label)
        }
    }
}

private val BadgeSize = 40.dp

internal fun DownloadPhase.label(): String = when (this) {
    DownloadPhase.PREPARING -> "Preparing"
    DownloadPhase.RESOLVING -> "Finding the song"
    DownloadPhase.SWITCHING_SOURCE -> "Trying another source"
    DownloadPhase.CONNECTING -> "Connecting"
    DownloadPhase.DOWNLOADING -> "Downloading"
    DownloadPhase.PROCESSING -> "Processing"
    DownloadPhase.TAGGING -> "Writing tags"
    DownloadPhase.MOVING_TO_DESTINATION -> "Saving to your folder"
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
