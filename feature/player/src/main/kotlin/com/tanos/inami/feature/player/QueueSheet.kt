package com.tanos.inami.feature.player

import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.filled.RepeatOne
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.filled.DragHandle
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import com.tanos.inami.designsystem.component.InamiArtworkShapes
import com.tanos.inami.designsystem.component.NowPlayingBars
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.tanos.inami.designsystem.component.ArtworkImage
import com.tanos.inami.model.Song

private val QUEUE_ROW_HEIGHT = 64.dp

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun QueueSheet(
    state: PlayerUiState,
    onDismiss: () -> Unit,
    onPlayIndex: (Int) -> Unit,
    onMove: (Int, Int) -> Unit,
    onRemove: (Int) -> Unit,
    onRetryRadio: () -> Unit = {},
    onKeepPlaying: () -> Unit = {},
    onToggleShuffle: (() -> Unit)? = null,
    onCycleRepeat: (() -> Unit)? = null,
) {
    val queue = state.queue
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = MaterialTheme.colorScheme.surface,
    ) {
        Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(bottom = 12.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(state.radioTitle ?: "Playing queue", style = MaterialTheme.typography.titleLarge)
                Text(
                    text = "${queue.size} ${if (queue.size == 1) "song" else "songs"}",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f),
                )
                if (onToggleShuffle != null) {
                    androidx.compose.material3.FilledTonalIconToggleButton(
                        checked = state.shuffleEnabled,
                        onCheckedChange = { onToggleShuffle() },
                        shapes = androidx.compose.material3.IconButtonDefaults.toggleableShapes(),
                    ) {
                        androidx.compose.material3.Icon(
                            androidx.compose.material.icons.Icons.Filled.Shuffle,
                            contentDescription = if (state.shuffleEnabled) "Shuffle on" else "Shuffle off",
                        )
                    }
                }
                if (onCycleRepeat != null) {
                    androidx.compose.material3.FilledTonalIconToggleButton(
                        checked = state.repeatMode != com.tanos.inami.model.RepeatMode.OFF,
                        onCheckedChange = { onCycleRepeat() },
                        shapes = androidx.compose.material3.IconButtonDefaults.toggleableShapes(),
                    ) {
                        androidx.compose.material3.Icon(
                            if (state.repeatMode == com.tanos.inami.model.RepeatMode.ONE) {
                                androidx.compose.material.icons.Icons.Filled.RepeatOne
                            } else {
                                androidx.compose.material.icons.Icons.Filled.Repeat
                            },
                            contentDescription = when (state.repeatMode) {
                                com.tanos.inami.model.RepeatMode.OFF -> "Repeat off"
                                com.tanos.inami.model.RepeatMode.ALL -> "Repeat all"
                                com.tanos.inami.model.RepeatMode.ONE -> "Repeat one"
                            },
                        )
                    }
                }
            }
            state.radioSubtitle?.let { subtitle ->
                Text(
                    text = subtitle,
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 2.dp),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (state.canRetryRadio) {
                Row(Modifier.padding(horizontal = 12.dp)) {
                    TextButton(onClick = onRetryRadio, shapes = ButtonDefaults.shapes()) { Text("Retry") }
                    TextButton(onClick = onKeepPlaying, shapes = ButtonDefaults.shapes()) { Text("Keep playing") }
                }
            }
            if (queue.isEmpty()) {
                Box(Modifier.fillMaxWidth().padding(40.dp), contentAlignment = Alignment.Center) {
                    Text(
                        "The queue is empty",
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                return@Column
            }

            val rowHeightPx = with(LocalDensity.current) { QUEUE_ROW_HEIGHT.toPx() }
            var dragIndex by remember { mutableIntStateOf(-1) }
            var dragOffset by remember { mutableFloatStateOf(0f) }
            val shuffleOn = state.playback.shuffleEnabled
            // Upcoming songs in the order they will actually play (shuffle-aware),
            // starting at the current song — already-played entries stay hidden.
            val order = remember(state.playback.playOrder, queue.size, state.currentIndex, shuffleOn) {
                val walked = state.playback.playOrder.filter { it in queue.indices }
                when {
                    walked.isNotEmpty() -> walked
                    state.currentIndex in queue.indices -> (state.currentIndex..queue.lastIndex).toList()
                    else -> queue.indices.toList()
                }
            }

            LazyColumn(modifier = Modifier.fillMaxWidth().heightIn(max = 520.dp)) {
                itemsIndexed(order, key = { _, actual -> actual }) { pos, actual ->
                    val song = queue[actual]
                    val dragging = pos == dragIndex
                    QueueSheetRow(
                        song = song,
                        isCurrent = actual == state.currentIndex,
                        isPlaying = state.isPlaying,
                        onClick = { onPlayIndex(actual) },
                        onRemove = { onRemove(actual) },
                        modifier = Modifier
                            .then(if (dragging) Modifier.zIndex(1f) else Modifier)
                            .graphicsLayer { translationY = if (dragging) dragOffset else 0f },
                        dragHandle = {
                            if (!shuffleOn) {
                                Icon(
                                    imageVector = Icons.Filled.DragHandle,
                                    contentDescription = "Reorder",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier
                                        .size(24.dp)
                                        .pointerInput(Unit) {
                                            detectDragGesturesAfterLongPress(
                                                onDragStart = { dragIndex = pos; dragOffset = 0f },
                                                onDragEnd = { dragIndex = -1; dragOffset = 0f },
                                                onDragCancel = { dragIndex = -1; dragOffset = 0f },
                                                onDrag = { change, delta ->
                                                    change.consume()
                                                    dragOffset += delta.y
                                                    val cur = dragIndex
                                                    if (cur < 0) return@detectDragGesturesAfterLongPress
                                                    if (dragOffset > rowHeightPx / 2 && cur < order.lastIndex) {
                                                        onMove(order[cur], order[cur + 1])
                                                        dragIndex = cur + 1
                                                        dragOffset -= rowHeightPx
                                                    } else if (dragOffset < -rowHeightPx / 2 && cur > 0) {
                                                        onMove(order[cur], order[cur - 1])
                                                        dragIndex = cur - 1
                                                        dragOffset += rowHeightPx
                                                    }
                                                },
                                            )
                                        },
                                )
                            }
                        },
                    )
                }
            }
        }
    }
}

@Composable
internal fun QueueSheetRow(
    song: Song,
    isCurrent: Boolean,
    isPlaying: Boolean,
    onClick: () -> Unit,
    onRemove: () -> Unit,
    dragHandle: @Composable () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        color = if (isCurrent) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surface,
        contentColor = if (isCurrent) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onSurface,
        modifier = modifier
            .fillMaxWidth()
            .semantics {
                selected = isCurrent
                if (isCurrent) stateDescription = "Currently playing"
            }
            .clickable(role = Role.Button, onClick = onClick),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            ArtworkImage(
                model = song.artworkUri,
                contentDescription = null,
                modifier = Modifier.size(44.dp),
                shape = InamiArtworkShapes.thumbnail,
            )
            Column(Modifier.weight(1f)) {
                Text(
                    text = song.title,
                    style = if (isCurrent) {
                        MaterialTheme.typography.titleSmallEmphasized
                    } else {
                        MaterialTheme.typography.titleSmall
                    },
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
            if (isCurrent) {
                NowPlayingBars(
                    playing = isPlaying,
                    modifier = Modifier
                        .size(20.dp)
                        .semantics { contentDescription = if (isPlaying) "Now playing" else "Paused" },
                )
            }
            IconButton(onClick = onRemove, shapes = IconButtonDefaults.shapes()) {
                Icon(
                    imageVector = Icons.Filled.Close,
                    contentDescription = "Remove from queue",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            dragHandle()
        }
    }
}
