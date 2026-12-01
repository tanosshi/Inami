package com.tanos.inami.feature.player

import com.tanos.inami.designsystem.InamiMotion
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.VisibilityThreshold
import androidx.compose.runtime.remember
import androidx.compose.ui.unit.IntOffset
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.tanos.inami.designsystem.component.ArtworkImage
import com.tanos.inami.designsystem.component.InamiArtworkShapes
import com.tanos.inami.designsystem.component.NowPlayingBars
import com.tanos.inami.designsystem.component.InamiTopBar
import com.tanos.inami.designsystem.component.ReorderHandle
import com.tanos.inami.designsystem.component.reorderableRow
import com.tanos.inami.designsystem.component.rememberReorderState
import com.tanos.inami.model.Song
import com.tanos.inami.designsystem.LocalHapticController

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun QueueScreen(
    state: PlayerUiState,
    onNavigateUp: () -> Unit,
    onPlayIndex: (Int) -> Unit,
    onRetryRadio: () -> Unit = {},
    onKeepPlaying: () -> Unit = {},
    modifier: Modifier = Modifier,
    /** Null hides the drag handles, e.g. when the active device does not allow queue editing. */
    onMove: ((from: Int, to: Int) -> Unit)? = null,
) {
    val haptic = LocalHapticController.current
    Scaffold(
        modifier = modifier.fillMaxSize(),
        topBar = {
            InamiTopBar(
                title = state.radioTitle ?: "Playing queue",
                onNavigateUp = onNavigateUp,
            )
        },
    ) { innerPadding ->
        val queue = state.queue
        if (queue.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = "The queue is empty",
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            return@Scaffold
        }

        if (state.smartQueuePreparing) {
            Box(
                modifier = Modifier.fillMaxSize().padding(innerPadding),
                contentAlignment = Alignment.Center,
            ) {
                QueuePreparingState()
            }
            return@Scaffold
        }

        val listState = rememberLazyListState()
        val reorder = rememberReorderState()
        // Keyed by song and occurrence so a song added mid-queue animates in instead of re-keying every row.
        val rowKeys = remember(queue) {
            val seen = HashMap<Long, Int>()
            queue.map { song -> "queue-${song.id}-${seen.merge(song.id, 1, Int::plus)}" }
        }
        val rowHeightPx = with(LocalDensity.current) { QUEUE_ROW_HEIGHT.toPx() }
        LaunchedEffect(state.currentIndex) {
            if (state.currentIndex >= 0) {
                listState.animateScrollToItem(state.currentIndex.coerceAtMost(queue.lastIndex))
            }
        }

        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                top = innerPadding.calculateTopPadding(),
                bottom = innerPadding.calculateBottomPadding() + 16.dp,
            ),
        ) {
            state.radioSubtitle?.let { subtitle ->
                item(key = "song-radio-status") {
                    Text(
                        text = subtitle,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            if (state.canRetryRadio) {
                item(key = "song-radio-actions") {
                    Row(Modifier.padding(horizontal = 8.dp)) {
                        TextButton(onClick = { haptic.quickClick(); onRetryRadio() }, shapes = ButtonDefaults.shapes()) { Text("Retry") }
                        TextButton(onClick = { haptic.quickClick(); onKeepPlaying() }, shapes = ButtonDefaults.shapes()) { Text("Keep playing") }
                    }
                }
            }
            itemsIndexed(
                items = queue,
                key = { index, _ -> rowKeys[index] },
            ) { index, song ->
                QueueRow(
                    song = song,
                    isCurrent = index == state.currentIndex,
                    isPlaying = state.isPlaying,
                    mixedIn = song.id in state.playback.mixedInSongIds,
                    onClick = { onPlayIndex(index) },
                    modifier = Modifier
                        .animateItem(placementSpec = if (reorder.draggingIndex == null) queuePlacementSpring() else null)
                        .reorderableRow(reorder, index),
                    handle = onMove?.let { move ->
                        { ReorderHandle(reorder, index, queue.size, rowHeightPx, move) }
                    },
                )
            }
        }
    }
}

@Composable
internal fun queuePlacementSpring(): FiniteAnimationSpec<IntOffset> = InamiMotion.current.tuned(
    dampingRatio = Spring.DampingRatioNoBouncy,
    stiffness = Spring.StiffnessMediumLow,
    visibilityThreshold = IntOffset.VisibilityThreshold,
)

@Composable
internal fun QueueRow(
    song: Song,
    isCurrent: Boolean,
    isPlaying: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    handle: (@Composable () -> Unit)? = null,
    mixedIn: Boolean = false,
) {
    val haptic = LocalHapticController.current
    val colors = MaterialTheme.colorScheme
    val titleColor by animateColorAsState(if (isCurrent) colors.primary else colors.onSurface, label = "queueTitle")
    val artistColor by animateColorAsState(
        if (isCurrent) colors.primary.copy(alpha = 0.8f) else colors.onSurfaceVariant,
        label = "queueArtist",
    )
    Surface(
        color = colors.surface,
        contentColor = colors.onSurface,
        modifier = modifier
            .fillMaxWidth()
            .semantics {
                selected = isCurrent
                if (isCurrent) stateDescription = "Currently playing"
            }
            .clickable(enabled = com.tanos.inami.app.LocalBackendUiPolicy.current.playback, role = Role.Button, onClick = { haptic.raindropSplashClean(); onClick() }),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            ArtworkImage(
                model = song.artworkUri,
                contentDescription = null,
                modifier = Modifier.size(48.dp),
                shape = InamiArtworkShapes.thumbnail,
            )
            Column(Modifier.weight(1f)) {
                QueueSongTitle(
                    title = song.title,
                    style = if (isCurrent) {
                        MaterialTheme.typography.titleSmallEmphasized
                    } else {
                        MaterialTheme.typography.titleSmall
                    },
                    color = titleColor,
                    mixedIn = mixedIn,
                )
                Text(
                    text = song.artist,
                    style = MaterialTheme.typography.bodySmall,
                    color = artistColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (isCurrent) {
                NowPlayingBars(
                    playing = isPlaying,
                    modifier = Modifier
                        .size(20.dp)
                        .semantics { contentDescription = if (isPlaying) "Now playing" else "Paused" },
                )
            } else {
                Text(
                    text = formatTime(song.durationMs),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            handle?.invoke()
        }
    }
}

/** Artwork plus vertical padding; drag distance is converted to positions with it. */
private val QUEUE_ROW_HEIGHT = 64.dp

