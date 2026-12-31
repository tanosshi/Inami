package com.tanos.inami.feature.shell.activity

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.PlaylistAddCheck
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.Dns
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Healing
import androidx.compose.material.icons.filled.HighQuality
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material.icons.filled.Lyrics
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Translate
import androidx.compose.material.icons.rounded.SignalCellularAlt
import androidx.compose.material3.CircularWavyProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.designsystem.component.InamiTooltip
import com.tanos.inami.designsystem.component.SegmentedListItem
import com.tanos.inami.designsystem.component.tabularFigures
import com.tanos.inami.designsystem.theme.cardShapes
import kotlinx.coroutines.delay

internal fun ActivityKind.icon(): ImageVector = when (this) {
    ActivityKind.QUALITY_UPGRADE -> Icons.Filled.HighQuality
    ActivityKind.DOWNLOADS -> Icons.Filled.Download
    ActivityKind.SOULSEEK -> Icons.Filled.CloudDownload
    ActivityKind.PLAYLIST_RESOLVE -> Icons.AutoMirrored.Filled.PlaylistAddCheck
    ActivityKind.ENRICHMENT -> Icons.Filled.AutoAwesome
    ActivityKind.METADATA_APPLY -> Icons.Filled.Save
    ActivityKind.LIBRARY_SCAN -> Icons.Filled.LibraryMusic
    ActivityKind.TRANSLATION -> Icons.Filled.Translate
    ActivityKind.LYRICS_INDEX -> Icons.Filled.Lyrics
    ActivityKind.LAST_FM -> Icons.Filled.GraphicEq
    ActivityKind.SERVER_LIBRARY -> Icons.Filled.Dns
    ActivityKind.STREAMING_REPAIR -> Icons.Filled.Healing
}

/** Each kind keeps one colour family everywhere it appears; problems always switch to the error family. */
@Immutable
internal data class ActivityTint(val container: Color, val content: Color, val accent: Color)

@Composable
internal fun ActivityTask.tint(): ActivityTint {
    val scheme = MaterialTheme.colorScheme
    if (phase == ActivityPhase.ATTENTION || phase == ActivityPhase.BLOCKED) {
        return ActivityTint(scheme.errorContainer, scheme.onErrorContainer, scheme.error)
    }
    return when (kind) {
        ActivityKind.QUALITY_UPGRADE, ActivityKind.DOWNLOADS, ActivityKind.SOULSEEK ->
            ActivityTint(scheme.primaryContainer, scheme.onPrimaryContainer, scheme.primary)
        ActivityKind.ENRICHMENT, ActivityKind.METADATA_APPLY, ActivityKind.TRANSLATION, ActivityKind.STREAMING_REPAIR ->
            ActivityTint(scheme.tertiaryContainer, scheme.onTertiaryContainer, scheme.tertiary)
        ActivityKind.LIBRARY_SCAN, ActivityKind.LYRICS_INDEX, ActivityKind.PLAYLIST_RESOLVE, ActivityKind.LAST_FM,
        ActivityKind.SERVER_LIBRARY,
        ->
            ActivityTint(scheme.secondaryContainer, scheme.onSecondaryContainer, scheme.secondary)
    }
}

internal fun ActivityTask.spokenSummary(): String = buildString {
    append(title)
    if (total > 0) append(", ").append(completed).append(" of ").append(total)
    detail?.let { append(", ").append(it) }
}

internal fun List<ActivityTask>.spokenSummary(): String =
    if (isEmpty()) "No background activity" else joinToString(". ") { it.spokenSummary() }

internal fun List<ActivityTask>.headline(): String {
    val running = count { it.phase.active }
    val problems = count { it.phase == ActivityPhase.ATTENTION || it.phase == ActivityPhase.BLOCKED }
    return when {
        size == 1 -> first().let { task -> task.counter?.let { "${task.title} · $it" } ?: task.title }
        running > 0 && problems > 0 -> "$running running · $problems need attention"
        running > 0 -> "$running running"
        problems > 0 -> "$problems need attention"
        else -> "$size finished"
    }
}

/** Index that steps through [count] items every few seconds, so compact views can show each task in turn. */
@Composable
internal fun rememberCycledIndex(count: Int): Int {
    var index by remember { mutableIntStateOf(0) }
    LaunchedEffect(count) {
        index = 0
        if (count < 2) return@LaunchedEffect
        while (true) {
            delay(CYCLE_INTERVAL_MS)
            index = (index + 1) % count
        }
    }
    return index.coerceIn(0, (count - 1).coerceAtLeast(0))
}

/** Ring around the task's icon: determinate when the amount of work is known, wavy and endless otherwise. */
@Composable
internal fun ActivityRing(task: ActivityTask, size: Dp, color: Color, modifier: Modifier = Modifier) {
    val motion = InamiMotion.current
    val target = task.progress
    Box(modifier.size(size), contentAlignment = Alignment.Center) {
        when {
            !task.phase.active -> Unit
            target != null -> {
                val progress by animateFloatAsState(target, motion.slowSpatial(), label = "activityRing")
                CircularWavyProgressIndicator(
                    progress = { progress },
                    modifier = Modifier.size(size),
                    color = color,
                    trackColor = color.copy(alpha = 0.2f),
                )
            }
            task.phase == ActivityPhase.RUNNING -> CircularWavyProgressIndicator(
                modifier = Modifier.size(size),
                color = color,
                trackColor = color.copy(alpha = 0.2f),
            )
        }
        AnimatedContent(
            targetState = task.kind,
            transitionSpec = {
                (fadeIn(motion.effects()) + slideInVertically(motion.spatial()) { it / 2 }) togetherWith
                    (fadeOut(motion.fastEffects()) + slideOutVertically(motion.fastSpatial()) { -it / 2 })
            },
            label = "activityRingIcon",
        ) { kind ->
            Icon(kind.icon(), contentDescription = null, tint = color, modifier = Modifier.size(size * 0.46f))
        }
    }
}

@Composable
internal fun ActivityTaskRow(
    task: ActivityTask,
    index: Int,
    count: Int,
    actions: ActivityActions,
    modifier: Modifier = Modifier,
    containerColor: Color = MaterialTheme.colorScheme.surfaceContainerHighest,
) {
    val haptic = LocalHapticController.current
    val motion = InamiMotion.current
    val tint = task.tint()
    SegmentedListItem(
        index = index,
        count = count,
        modifier = modifier.semantics(mergeDescendants = true) {},
        onClick = {
            haptic.quickClick()
            actions.onOpen(task)
        },
        onClickLabel = "Open details",
        containerColor = containerColor,
        contentPadding = PaddingValues(start = 12.dp, end = 4.dp, top = 10.dp, bottom = 10.dp),
    ) {
        Box(
            modifier = Modifier
                .size(44.dp)
                .background(tint.container, cardShapes.large),
            contentAlignment = Alignment.Center,
        ) {
            Icon(task.kind.icon(), contentDescription = null, tint = tint.content, modifier = Modifier.size(22.dp))
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    task.title,
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                task.counter?.takeIf { task.phase.active }?.let { counter ->
                    Text(
                        counter,
                        style = MaterialTheme.typography.labelMedium.tabularFigures(),
                        color = tint.accent,
                    )
                }
            }
            task.detail?.let { detail ->
                Text(
                    detail,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (task.phase == ActivityPhase.RUNNING) {
                val target = task.progress
                if (target != null) {
                    val progress by animateFloatAsState(target, motion.slowSpatial(), label = "activityRowProgress")
                    LinearWavyProgressIndicator(
                        progress = { progress },
                        modifier = Modifier.fillMaxWidth().padding(top = 6.dp, end = 8.dp),
                        color = tint.accent,
                        trackColor = tint.accent.copy(alpha = 0.2f),
                    )
                } else {
                    LinearWavyProgressIndicator(
                        modifier = Modifier.fillMaxWidth().padding(top = 6.dp, end = 8.dp),
                        color = tint.accent,
                        trackColor = tint.accent.copy(alpha = 0.2f),
                    )
                }
            }
        }
        if (task.phase == ActivityPhase.WAITING && task.canStartNow) {
            InamiTooltip("Download now on mobile data") {
                IconButton(onClick = { haptic.quickClick(); actions.onResume(task) }, shapes = IconButtonDefaults.shapes()) {
                    Icon(Icons.Rounded.SignalCellularAlt, contentDescription = "Download now on mobile data")
                }
            }
        } else if (task.phase == ActivityPhase.PAUSED && task.canResume) {
            InamiTooltip("Resume ${task.title}") {
                IconButton(onClick = { haptic.quickClick(); actions.onResume(task) }, shapes = IconButtonDefaults.shapes()) {
                    Icon(Icons.Filled.PlayArrow, contentDescription = "Resume ${task.title}")
                }
            }
        } else if (task.phase.active && task.canPause) {
            InamiTooltip("Pause ${task.title}") {
                IconButton(onClick = { haptic.quickClick(); actions.onPause(task) }, shapes = IconButtonDefaults.shapes()) {
                    Icon(Icons.Filled.Pause, contentDescription = "Pause ${task.title}")
                }
            }
        }
        if (task.phase.active && task.phase != ActivityPhase.BLOCKED && task.canCancel) {
            InamiTooltip("Stop ${task.title}") {
                IconButton(onClick = { haptic.quickClick(); actions.onCancel(task) }, shapes = IconButtonDefaults.shapes()) {
                    Icon(Icons.Filled.Close, contentDescription = "Stop ${task.title}")
                }
            }
        }
        if (!task.phase.active || task.phase == ActivityPhase.BLOCKED) {
            if (task.canRetry) {
                InamiTooltip("Retry ${task.title}") {
                    IconButton(onClick = { haptic.quickClick(); actions.onRetry(task) }, shapes = IconButtonDefaults.shapes()) {
                        Icon(Icons.Filled.Refresh, contentDescription = "Retry ${task.title}")
                    }
                }
            }
            InamiTooltip("Dismiss ${task.title}") {
                IconButton(onClick = { haptic.quickClick(); actions.onDismiss(task) }, shapes = IconButtonDefaults.shapes()) {
                    Icon(Icons.Filled.Close, contentDescription = "Dismiss ${task.title}")
                }
            }
        }
    }
}

@Immutable
internal class ActivityActions(
    val onOpen: (ActivityTask) -> Unit,
    val onCancel: (ActivityTask) -> Unit,
    val onPause: (ActivityTask) -> Unit,
    val onResume: (ActivityTask) -> Unit,
    val onRetry: (ActivityTask) -> Unit,
    val onDismiss: (ActivityTask) -> Unit,
    val onDismissFinished: () -> Unit,
    val onMute: () -> Unit = {},
)

private const val CYCLE_INTERVAL_MS = 3_000L
