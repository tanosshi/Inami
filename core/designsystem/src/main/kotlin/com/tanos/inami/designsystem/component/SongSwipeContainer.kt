package com.tanos.inami.designsystem.component

import androidx.compose.animation.core.Animatable
import com.tanos.inami.designsystem.InamiMotion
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
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.tanos.inami.model.Song
import kotlinx.coroutines.launch
import kotlinx.coroutines.delay
import kotlin.math.abs

enum class SwipeSkipDirection { NEXT, PREVIOUS }

/**
 * Horizontal swipe-to-change-song: dragging slides the current [content] aside while the
 * adjacent song's [previewContent] follows into view; releasing past the threshold (or a
 * fling) commits the skip via [onCommit]. Directions without an adjacent song are walls.
 *
 * The visible and incoming songs stay snapshotted through a commit so queue updates cannot
 * replace either side during handoff.
 */
@Composable
fun SongSwipeContainer(
    nextSong: Song?,
    previousSong: Song?,
    currentSong: Song?,
    onCommit: (SwipeSkipDirection) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    previewContent: @Composable (Song) -> Unit,
    content: @Composable (Song?) -> Unit,
) {
    var widthPx by remember { mutableFloatStateOf(0f) }
    val offset = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()
    val motion = InamiMotion.current
    val latestCurrentSong by rememberUpdatedState(currentSong)
    var displayedSong by remember { mutableStateOf(currentSong) }
    var pendingCommit by remember { mutableStateOf<SwipeSkipDirection?>(null) }
    var pendingSong by remember { mutableStateOf<Song?>(null) }
    var dragDirection by remember { mutableStateOf<SwipeSkipDirection?>(null) }

    // Logic to sync displayed song and offset when the background currentSong changes
    LaunchedEffect(currentSong) {
        val target = pendingSong
        if (target != null && isSongSwipeTargetCurrent(target.id, currentSong?.id)) {
            // We are already animating to this song, let the animation finish or settle.
            // If the animation is not running (e.g. it was very fast), settle now.
            if (!offset.isRunning) {
                displayedSong = currentSong
                offset.snapTo(0f)
                pendingCommit = null
                pendingSong = null
                dragDirection = null
            }
        } else if (pendingCommit == null) {
            // Normal song change without a swipe commit in progress
            displayedSong = currentSong
            offset.snapTo(0f)
        }
    }

    LaunchedEffect(pendingCommit) {
        val inFlight = pendingCommit ?: return@LaunchedEffect
        delay(COMMIT_TIMEOUT_MS)
        if (pendingCommit == inFlight) {
            // Timeout reached, forced reset
            offset.animateTo(0f, motion.spatial())
            displayedSong = latestCurrentSong
            pendingCommit = null
            pendingSong = null
            dragDirection = null
        }
    }

    Box(
        modifier = modifier
            .onSizeChanged { widthPx = it.width.toFloat() }
            .clipToBounds()
            .draggable(
                orientation = Orientation.Horizontal,
                enabled = enabled && currentSong != null && pendingCommit == null &&
                    (nextSong != null || previousSong != null),
                state = rememberDraggableState { delta ->
                    val min = if (nextSong != null) -widthPx else 0f
                    val max = if (previousSong != null) widthPx else 0f
                    val target = (offset.value + delta).coerceIn(min, max)
                    val direction = when {
                        target < 0f -> SwipeSkipDirection.NEXT
                        target > 0f -> SwipeSkipDirection.PREVIOUS
                        else -> null
                    }
                    if (dragDirection != direction) dragDirection = direction
                    scope.launch { offset.snapTo(target) }
                },
                onDragStopped = { velocity ->
                    val width = widthPx
                    val currentOffset = offset.value
                    val commitNext = nextSong != null && currentOffset < 0f &&
                        (abs(currentOffset) > width * COMMIT_FRACTION || velocity < -COMMIT_VELOCITY_PX_S)
                    val commitPrevious = previousSong != null && currentOffset > 0f &&
                        (abs(currentOffset) > width * COMMIT_FRACTION || velocity > COMMIT_VELOCITY_PX_S)
                    
                    scope.launch {
                        when {
                            width <= 0f -> {
                                offset.animateTo(0f, motion.spatial())
                                dragDirection = null
                            }
                            commitNext -> {
                                pendingCommit = SwipeSkipDirection.NEXT
                                pendingSong = nextSong
                                onCommit(SwipeSkipDirection.NEXT)
                                offset.animateTo(-width, motion.fastSpatial(), initialVelocity = velocity)
                                displayedSong = latestCurrentSong
                                offset.snapTo(0f)
                                pendingCommit = null
                                pendingSong = null
                                dragDirection = null
                            }
                            commitPrevious -> {
                                pendingCommit = SwipeSkipDirection.PREVIOUS
                                pendingSong = previousSong
                                onCommit(SwipeSkipDirection.PREVIOUS)
                                offset.animateTo(width, motion.fastSpatial(), initialVelocity = velocity)
                                displayedSong = latestCurrentSong
                                offset.snapTo(0f)
                                pendingCommit = null
                                pendingSong = null
                                dragDirection = null
                            }
                            else -> {
                                offset.animateTo(0f, motion.spatial(), initialVelocity = velocity)
                                dragDirection = null
                            }
                        }
                    }
                },
            ),
    ) {
        Box(Modifier.graphicsLayer { translationX = offset.value }) { content(displayedSong) }
        val previewDirection = pendingCommit ?: dragDirection
        val next = if (pendingCommit == SwipeSkipDirection.NEXT) pendingSong else nextSong
        if (next != null && previewDirection == SwipeSkipDirection.NEXT) {
            Box(
                Modifier
                    .matchParentSize()
                    .graphicsLayer { translationX = offset.value + widthPx },
            ) { previewContent(next) }
        }
        val previous = if (pendingCommit == SwipeSkipDirection.PREVIOUS) pendingSong else previousSong
        if (previous != null && previewDirection == SwipeSkipDirection.PREVIOUS) {
            Box(
                Modifier
                    .matchParentSize()
                    .graphicsLayer { translationX = offset.value - widthPx },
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
                crossfade = false,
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

internal fun isSongSwipeTargetCurrent(targetSongId: Long?, currentSongId: Long?): Boolean =
    targetSongId != null && targetSongId == currentSongId

private const val COMMIT_FRACTION = 0.35f
private const val COMMIT_VELOCITY_PX_S = 2200f
private const val COMMIT_TIMEOUT_MS = 800L
