package com.tanos.inami.designsystem.component

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.model.Song
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.abs

enum class SwipeSkipDirection { NEXT, PREVIOUS }

/**
 * Horizontal swipe-to-change-song: dragging slides the current [content] aside while the
 * adjacent song's [previewContent] follows into view; releasing past the threshold (or a
 * fling) commits the skip via [onCommit]. Directions without an adjacent song are walls.
 *
 * The commit dance avoids a double-jump: the skip fires while the old content animates
 * off-screen (the preview — already showing the incoming song — is what's visible), then
 * the offset snaps back to zero the moment [currentSongId] changes and the content
 * recomposes as that same song.
 */
@Composable
fun SongSwipeContainer(
    nextSong: Song?,
    previousSong: Song?,
    currentSongId: Long?,
    onCommit: (SwipeSkipDirection) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    previewContent: @Composable (Song) -> Unit,
    content: @Composable () -> Unit,
) {
    val haptics = LocalHapticController.current
    val scope = rememberCoroutineScope()
    var widthPx by remember { mutableFloatStateOf(0f) }
    val offsetX = remember { Animatable(0f) }
    var pendingCommit by remember { mutableStateOf<SwipeSkipDirection?>(null) }
    var thresholdCrossed by remember { mutableStateOf(false) }

    // The song changed while a commit was in flight: the preview already showed it, so the
    // new content can appear at rest with no visible jump.
    LaunchedEffect(currentSongId) {
        if (pendingCommit != null) {
            offsetX.snapTo(0f)
            pendingCommit = null
        }
    }
    // Skip never landed (end of queue race, player error) — glide back and re-enable input.
    LaunchedEffect(pendingCommit) {
        val inFlight = pendingCommit ?: return@LaunchedEffect
        delay(COMMIT_TIMEOUT_MS)
        if (pendingCommit == inFlight) {
            offsetX.animateTo(0f, tween(220))
            pendingCommit = null
        }
    }

    Box(
        modifier = modifier
            .onSizeChanged { widthPx = it.width.toFloat() }
            .clipToBounds()
            .draggable(
                orientation = Orientation.Horizontal,
                enabled = enabled && pendingCommit == null && (nextSong != null || previousSong != null),
                state = rememberDraggableState { delta ->
                    val min = if (nextSong != null) -widthPx else 0f
                    val max = if (previousSong != null) widthPx else 0f
                    val target = (offsetX.value + delta).coerceIn(min, max)
                    if (widthPx > 0f) {
                        val progress = abs(target) / widthPx
                        val crossed = progress > COMMIT_FRACTION
                        if (crossed && !thresholdCrossed) haptics.dockIconMagnetismSoft(progress)
                        thresholdCrossed = crossed
                    }
                    scope.launch { offsetX.snapTo(target) }
                },
                onDragStarted = {
                    thresholdCrossed = false
                    haptics.quickClick()
                },
                onDragStopped = { velocity ->
                    val width = widthPx
                    val offset = offsetX.value
                    val commitNext = nextSong != null && offset < 0f &&
                        (abs(offset) > width * COMMIT_FRACTION || velocity < -COMMIT_VELOCITY_PX_S)
                    val commitPrevious = previousSong != null && offset > 0f &&
                        (abs(offset) > width * COMMIT_FRACTION || velocity > COMMIT_VELOCITY_PX_S)
                    when {
                        width <= 0f -> offsetX.snapTo(0f)
                        commitNext -> {
                            pendingCommit = SwipeSkipDirection.NEXT
                            haptics.successPulse()
                            onCommit(SwipeSkipDirection.NEXT)
                            offsetX.animateTo(-width, tween(200))
                        }
                        commitPrevious -> {
                            pendingCommit = SwipeSkipDirection.PREVIOUS
                            haptics.successPulse()
                            onCommit(SwipeSkipDirection.PREVIOUS)
                            offsetX.animateTo(width, tween(200))
                        }
                        else -> offsetX.animateTo(0f, spring(stiffness = Spring.StiffnessMediumLow))
                    }
                },
            ),
    ) {
        Box(Modifier.graphicsLayer { translationX = offsetX.value }) { content() }
        val next = nextSong
        if (next != null && offsetX.value < 0f) {
            Box(
                Modifier
                    .matchParentSize()
                    .graphicsLayer { translationX = offsetX.value + widthPx },
            ) { previewContent(next) }
        }
        val previous = previousSong
        if (previous != null && offsetX.value > 0f) {
            Box(
                Modifier
                    .matchParentSize()
                    .graphicsLayer { translationX = offsetX.value - widthPx },
            ) { previewContent(previous) }
        }
    }
}

/** Compact incoming-song card for miniplayer swipes: 52dp artwork + title/artist. */
@Composable
fun MiniSongSwipePreview(
    song: Song,
    modifier: Modifier = Modifier,
    color: Color = MaterialTheme.colorScheme.surfaceContainer,
) {
    Surface(modifier = modifier.fillMaxSize(), color = color) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            ArtworkImage(
                model = song.artworkUri,
                contentDescription = null,
                modifier = Modifier
                    .padding(start = 12.dp)
                    .size(52.dp),
            )
            Column(Modifier.padding(horizontal = 12.dp)) {
                Text(
                    text = song.title,
                    style = MaterialTheme.typography.bodyMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = song.artist,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

private const val COMMIT_FRACTION = 0.35f
private const val COMMIT_VELOCITY_PX_S = 2200f
private const val COMMIT_TIMEOUT_MS = 800L
