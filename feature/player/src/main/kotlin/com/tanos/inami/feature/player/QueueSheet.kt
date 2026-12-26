package com.tanos.inami.feature.player

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.VisibilityThreshold
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Radio
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.filled.RepeatOne
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.tanos.inami.designsystem.component.ReorderState
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.Color
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.designsystem.component.ArtworkImage
import com.tanos.inami.designsystem.component.InamiArtworkShapes
import com.tanos.inami.designsystem.component.InamiTooltip
import com.tanos.inami.designsystem.component.ModalBottomSheet
import com.tanos.inami.designsystem.component.NowPlayingBars
import com.tanos.inami.designsystem.component.ReorderHandle
import com.tanos.inami.designsystem.component.holdAction
import com.tanos.inami.designsystem.component.rememberModalBottomSheetState
import com.tanos.inami.designsystem.component.rememberReorderState
import com.tanos.inami.designsystem.component.reorderableRow
import com.tanos.inami.designsystem.theme.cardShapes
import com.tanos.inami.model.PlaybackErrorSummary
import com.tanos.inami.model.Song

private val QUEUE_ROW_HEIGHT = 64.dp
private const val PLAYED_ALPHA = 0.6f

@Composable
internal fun queuePlacementSpring(): FiniteAnimationSpec<IntOffset> = InamiMotion.current.tuned(
    dampingRatio = Spring.DampingRatioNoBouncy,
    stiffness = Spring.StiffnessMediumLow,
    visibilityThreshold = IntOffset.VisibilityThreshold,
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun QueueSheet(
    state: PlayerUiState,
    onDismiss: () -> Unit,
    onPlayIndex: (Int) -> Unit,
    onMove: (Int, Int) -> Unit,
    onRemove: (Int) -> Unit,
    onRetry: () -> Unit = {},
    onRetryRadio: () -> Unit = {},
    onKeepPlaying: () -> Unit = {},
    onRemoveQueueEndSongs: () -> Unit = {},
    onToggleShuffle: (() -> Unit)? = null,
    onHoldShuffle: () -> Unit = {},
    onCycleRepeat: (() -> Unit)? = null,
    saveState: QueueSaveState = QueueSaveState.Idle,
    onSaveQueue: ((String) -> Unit)? = null,
    onQueueSaveFailureSeen: () -> Unit = {},
) {
    val reorder = rememberReorderState()
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        sheetGesturesEnabled = reorder.draggingIndex == null,
        containerColor = MaterialTheme.colorScheme.surface,
    ) {
        QueuePanel(
            state = state,
            onPlayIndex = onPlayIndex,
            onMove = onMove,
            onRemove = onRemove,
            modifier = Modifier.fillMaxWidth().navigationBarsPadding().padding(bottom = 12.dp),
            onRetry = onRetry,
            onRetryRadio = onRetryRadio,
            onKeepPlaying = onKeepPlaying,
            onRemoveQueueEndSongs = onRemoveQueueEndSongs,
            onToggleShuffle = onToggleShuffle,
            onHoldShuffle = onHoldShuffle,
            onCycleRepeat = onCycleRepeat,
            saveState = saveState,
            onSaveQueue = onSaveQueue,
            onQueueSaveFailureSeen = onQueueSaveFailureSeen,
            reorder = reorder,
        )
    }
}

/** The queue without a sheet around it. [fillHeight] is for a panel with a height of its own, beside the player. */
@Composable
fun QueuePanel(
    state: PlayerUiState,
    onPlayIndex: (Int) -> Unit,
    onMove: (Int, Int) -> Unit,
    onRemove: (Int) -> Unit,
    modifier: Modifier = Modifier,
    onRetry: () -> Unit = {},
    onRetryRadio: () -> Unit = {},
    onKeepPlaying: () -> Unit = {},
    onRemoveQueueEndSongs: () -> Unit = {},
    onToggleShuffle: (() -> Unit)? = null,
    onHoldShuffle: () -> Unit = {},
    onCycleRepeat: (() -> Unit)? = null,
    saveState: QueueSaveState = QueueSaveState.Idle,
    onSaveQueue: ((String) -> Unit)? = null,
    onQueueSaveFailureSeen: () -> Unit = {},
    reorder: ReorderState = rememberReorderState(),
    fillHeight: Boolean = false,
    rowColor: Color = MaterialTheme.colorScheme.surface,
) {
    val haptic = LocalHapticController.current
    val queue = state.queue
    var showSaveDialog by remember { mutableStateOf(false) }
    val savePlan = remember(queue) { planQueueSave(queue) }
    val queueIds = remember(queue) { queue.map(Song::id) }
    val savedAs = (saveState as? QueueSaveState.Saved)?.takeIf { it.queueIds == queueIds }?.name
    if (showSaveDialog && onSaveQueue != null) {
        QueueSaveDialog(
            plan = savePlan,
            saveState = saveState,
            onSave = onSaveQueue,
            onNameEdited = onQueueSaveFailureSeen,
            onDismiss = {
                showSaveDialog = false
                onQueueSaveFailureSeen()
            },
        )
    }
    Column(modifier) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            QueueSheetHeading(
                title = state.radioTitle ?: "Playing queue",
                countLabel = "${queue.size} ${if (queue.size == 1) "song" else "songs"}",
                status = listOfNotNull(state.radioSubtitle, savedAs?.let { "Saved as $it" })
                    .joinToString(" · ")
                    .ifEmpty { null },
                isBuilding = state.isRadioBuilding,
                modifier = Modifier.weight(1f),
            )
            if (onSaveQueue != null && queue.isNotEmpty()) {
                QueueSaveButton(
                    saved = savedAs != null,
                    enabled = savePlan.savable > 0 && saveState != QueueSaveState.Saving && !state.smartQueuePreparing,
                    onClick = { showSaveDialog = true },
                )
            }
            if (onToggleShuffle != null) {
                androidx.compose.material3.FilledTonalIconToggleButton(
                    checked = state.shuffleEnabled,
                    onCheckedChange = { haptic.toggleSwitch(); onToggleShuffle() },
                    modifier = Modifier.holdAction(
                        HOLD_SHUFFLE_LABEL,
                        state.holdForRadio {
                            haptic.successPulse()
                            onHoldShuffle()
                        },
                    ),
                    shapes = androidx.compose.material3.IconButtonDefaults.toggleableShapes(),
                ) {
                    androidx.compose.material3.Icon(
                        if (state.onlineRadioShuffle) {
                            androidx.compose.material.icons.Icons.Filled.Radio
                        } else {
                            androidx.compose.material.icons.Icons.Filled.Shuffle
                        },
                        contentDescription = when {
                            state.onlineRadioShuffle -> "Online radio shuffle on"
                            state.shuffleEnabled -> "Shuffle on"
                            else -> "Shuffle off"
                        },
                    )
                }
            }
            if (onCycleRepeat != null) {
                androidx.compose.material3.FilledTonalIconToggleButton(
                    checked = state.repeatMode != com.tanos.inami.model.RepeatMode.OFF,
                    onCheckedChange = { haptic.toggleSwitch(); onCycleRepeat() },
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
        AnimatedVisibility(
            visible = state.canRetryRadio,
            enter = expandVertically(InamiMotion.current.spatial()) + fadeIn(InamiMotion.current.effects()),
            exit = shrinkVertically(InamiMotion.current.spatial()) + fadeOut(InamiMotion.current.effects()),
        ) {
            Row(
                modifier = Modifier.padding(start = 20.dp, end = 20.dp, bottom = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                FilledTonalButton(
                    onClick = { haptic.quickClick(); onRetryRadio() },
                    shapes = ButtonDefaults.shapes(),
                    contentPadding = ButtonDefaults.SmallContentPadding,
                    modifier = Modifier.heightIn(min = ButtonDefaults.MinHeight),
                ) { Text("Retry") }
                TextButton(
                    onClick = { haptic.quickClick(); onKeepPlaying() },
                    shapes = ButtonDefaults.shapes(),
                    contentPadding = ButtonDefaults.SmallContentPadding,
                ) { Text("Keep playing") }
            }
        }
        if (state.smartQueuePreparing) {
            QueuePreparingState(Modifier.fillMaxWidth())
            return@Column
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
        val shuffleOn = state.playback.shuffleEnabled
        // Whole queue in the order it plays (shuffle-aware), so already-played songs stay visible. A snapshot that
        // is not a complete permutation (the queue and the timeline briefly disagree) never replaces the order on
        // screen: falling back to raw indices for one frame re-keys every row and looks like the queue scrambling.
        val playOrder = state.playback.playOrder
        val liveOrder = remember(playOrder, queue.size) {
            playOrder.takeIf { order ->
                order.size == queue.size &&
                    order.toSet().size == queue.size &&
                    order.all { it in queue.indices }
            }
        }
        var lastValidOrder by remember { mutableStateOf<List<Int>?>(null) }
        SideEffect { if (liveOrder != null && liveOrder !== lastValidOrder) lastValidOrder = liveOrder }
        val order = liveOrder
            ?: lastValidOrder?.takeIf { it.size == queue.size }
            ?: queue.indices.toList()
        val currentPosition = order.indexOf(state.currentIndex)
        val addedIds = state.playback.queueEndSongIds
        val firstAddedPosition = remember(order, addedIds, queue, currentPosition) {
            if (addedIds.isEmpty()) {
                -1
            } else {
                (currentPosition + 1 until order.size).firstOrNull { queue[order[it]].id in addedIds } ?: -1
            }
        }
        val listState = rememberLazyListState(
            initialFirstVisibleItemIndex = (currentPosition - 1).coerceAtLeast(0),
        )
        LaunchedEffect(currentPosition) {
            if (currentPosition >= 0 && listState.layoutInfo.visibleItemsInfo.none { it.index == currentPosition }) {
                listState.animateScrollToItem((currentPosition - 1).coerceAtLeast(0))
            }
        }
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxWidth().then(if (fillHeight) Modifier.weight(1f) else Modifier.heightIn(max = 520.dp)),
        ) {
            itemsIndexed(order, key = { _, actual -> actual }) { pos, actual ->
                // New Smart Shuffle picks fade in and the rows below make room, instead of jumping.
                Column(Modifier.animateItem(placementSpec = if (reorder.draggingIndex == null) queuePlacementSpring() else null)) {
                    if (pos == firstAddedPosition) QueueEndHeader(onRemove = onRemoveQueueEndSongs)
                    QueueSheetRow(
                        song = queue[actual],
                        isCurrent = actual == state.currentIndex,
                        isPlayed = currentPosition >= 0 && pos < currentPosition,
                        isPlaying = state.isPlaying,
                        mixedIn = queue[actual].id in state.playback.mixedInSongIds,
                        failure = if (actual == state.currentIndex) {
                            state.playback.playbackError?.let(PlaybackErrorSummary::from)
                        } else {
                            null
                        },
                        onRetry = onRetry,
                        onClick = { onPlayIndex(actual) },
                        onRemove = { onRemove(actual) },
                        // A see-through row would show the ones it is dragged across.
                        containerColor = if (reorder.draggingIndex == actual) rowColor.compositeOver(MaterialTheme.colorScheme.surfaceContainerHigh) else rowColor,
                        modifier = Modifier.reorderableRow(reorder, actual),
                        dragHandle = {
                            if (!shuffleOn) {
                                ReorderHandle(reorder, actual, queue.size, rowHeightPx, onMove)
                            }
                        },
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun QueueSheetHeading(
    title: String,
    countLabel: String,
    status: String?,
    isBuilding: Boolean,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    Column(modifier) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleLarge,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Row(verticalAlignment = Alignment.CenterVertically) {
            AnimatedVisibility(
                visible = isBuilding,
                enter = fadeIn(InamiMotion.current.effects()) + expandHorizontally(InamiMotion.current.spatial()),
                exit = fadeOut(InamiMotion.current.effects()) + shrinkHorizontally(InamiMotion.current.spatial()),
            ) {
                LoadingIndicator(
                    modifier = Modifier.padding(end = 4.dp).size(18.dp),
                    color = colors.primary,
                )
            }
            Text(
                text = if (status != null) "$countLabel · $status" else countLabel,
                style = MaterialTheme.typography.bodySmall,
                color = colors.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/**
 * Shown instead of the rows while Smart Shuffle is still ordering the queue: the list on screen is not the order
 * that will play, so it stays hidden rather than visibly rearranging itself.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun QueuePreparingState(modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    Surface(
        modifier = modifier.padding(horizontal = 20.dp, vertical = 24.dp),
        shape = cardShapes.extraLarge,
        color = colors.surfaceContainerHigh,
        contentColor = colors.onSurface,
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 40.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            LoadingIndicator(
                modifier = Modifier.size(56.dp).semantics { contentDescription = "Building the queue" },
                color = colors.primary,
            )
            Text(
                text = "Building your queue",
                style = MaterialTheme.typography.titleMediumEmphasized,
                color = colors.onSurface,
                textAlign = TextAlign.Center,
            )
            Text(
                text = "Smart Shuffle is lining up what plays next. Playback picks up as soon as it's ready.",
                style = MaterialTheme.typography.bodyMedium,
                color = colors.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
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
    isPlayed: Boolean = false,
    mixedIn: Boolean = false,
    failure: PlaybackErrorSummary? = null,
    onRetry: () -> Unit = {},
    containerColor: Color = MaterialTheme.colorScheme.surface,
) {
    val haptic = LocalHapticController.current
    val colors = MaterialTheme.colorScheme
    val titleColor by animateColorAsState(if (isCurrent) colors.primary else colors.onSurface, label = "queueTitle")
    val artistColor by animateColorAsState(
        if (isCurrent) colors.primary.copy(alpha = 0.8f) else colors.onSurfaceVariant,
        label = "queueArtist",
    )
    Surface(
        color = containerColor,
        contentColor = colors.onSurface,
        modifier = modifier
            .fillMaxWidth()
            .semantics {
                selected = isCurrent
                if (isCurrent) stateDescription = failure?.let { "Playback failed: ${it.title}" } ?: "Currently playing"
            }
            .clickable(role = Role.Button, onClick = { haptic.raindropSplashClean(); onClick() }),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            ArtworkImage(
                model = song.artworkUri,
                contentDescription = null,
                modifier = Modifier.size(44.dp).alpha(if (isPlayed) PLAYED_ALPHA else 1f),
                shape = InamiArtworkShapes.thumbnail,
            )
            Column(Modifier.weight(1f).alpha(if (isPlayed) PLAYED_ALPHA else 1f)) {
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
                if (failure == null) {
                    Text(
                        text = song.artist,
                        style = MaterialTheme.typography.bodySmall,
                        color = artistColor,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                } else {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Filled.ErrorOutline,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.error,
                            modifier = Modifier.size(14.dp),
                        )
                        Text(
                            text = failure.title,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
            if (failure != null) {
                TextButton(
                    onClick = { haptic.quickClick(); onRetry() },
                    shapes = ButtonDefaults.shapes(),
                    contentPadding = ButtonDefaults.SmallContentPadding,
                ) { Text("Retry") }
            } else if (isCurrent) {
                NowPlayingBars(
                    playing = isPlaying,
                    modifier = Modifier
                        .size(20.dp)
                        .semantics { contentDescription = if (isPlaying) "Now playing" else "Paused" },
                )
            }
            InamiTooltip("Remove from queue") {
                IconButton(onClick = { haptic.quickClick(); onRemove() }, shapes = IconButtonDefaults.shapes()) {
                    Icon(
                        imageVector = Icons.Filled.Close,
                        contentDescription = "Remove from queue",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            dragHandle()
        }
    }
}
