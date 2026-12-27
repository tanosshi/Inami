package com.tanos.inami.feature.library.browse

import com.tanos.inami.designsystem.component.InamiTooltip
import com.tanos.inami.designsystem.InamiMotion
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MoreHoriz
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.SmallExtendedFloatingActionButton
import androidx.compose.runtime.derivedStateOf
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.paging.LoadState
import androidx.paging.compose.LazyPagingItems
import androidx.paging.compose.itemContentType
import androidx.paging.compose.itemKey
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.designsystem.component.scrollTopFade
import com.tanos.inami.model.SongListItem
import com.tanos.inami.feature.library.playlist.AnimatedSelectionActionBar
import com.tanos.inami.feature.library.playlist.RowMenuSlot

@Composable
internal fun PagedTracksContent(
    songs: LazyPagingItems<SongListItem>,
    sortField: LibrarySortField,
    sortKey: Any = sortField,
    selectedIds: Set<Long>,
    currentSongId: Long?,
    onSongClick: (Long) -> Unit,
    onSongOptions: (Long) -> Unit,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(),
    onOpenFolderPicker: () -> Unit = {},
    onShuffle: () -> Unit = {},
    miniPlayerActive: Boolean = false,
    /** Set while a filter is on, so an empty list isn't taken for an empty library. */
    onClearFilters: (() -> Unit)? = null,
    selectionActive: Boolean = false,
    selectionActions: @Composable BoxScope.() -> Unit = {},
) {
    val refreshState = songs.loadState.refresh
    when {
        refreshState is LoadState.Loading && songs.itemCount == 0 -> LoadingState(modifier)
        refreshState is LoadState.Error && songs.itemCount == 0 -> EmptyState(
            message = "Couldn't load tracks",
            hint = "Your library is unchanged. Try loading it again.",
            actionLabel = "Retry",
            onAction = songs::retry,
            modifier = modifier,
        )
        refreshState is LoadState.NotLoading && songs.itemCount == 0 && onClearFilters != null -> EmptyState(
            message = "Nothing matches these filters",
            hint = "Your songs are still here.",
            actionLabel = "Clear filters",
            onAction = onClearFilters,
            modifier = modifier,
        )
        refreshState is LoadState.NotLoading && songs.itemCount == 0 -> EmptyState(
            message = "No tracks yet",
            hint = "Pick a folder or run a scan to index your music.",
            actionLabel = "Add music folder",
            onAction = onOpenFolderPicker,
            modifier = modifier,
        )
        else -> PagedTrackList(
            songs = songs,
            sortField = sortField,
            sortKey = sortKey,
            selectedIds = selectedIds,
            currentSongId = currentSongId,
            onSongClick = onSongClick,
            onSongOptions = onSongOptions,
            contentPadding = contentPadding,
            onShuffle = onShuffle,
            miniPlayerActive = miniPlayerActive,
            selectionActive = selectionActive,
            selectionActions = selectionActions,
            modifier = modifier,
        )
    }
}

@Composable
private fun PagedTrackList(
    songs: LazyPagingItems<SongListItem>,
    sortField: LibrarySortField,
    sortKey: Any,
    selectedIds: Set<Long>,
    currentSongId: Long?,
    onSongClick: (Long) -> Unit,
    onSongOptions: (Long) -> Unit,
    contentPadding: PaddingValues,
    onShuffle: () -> Unit,
    miniPlayerActive: Boolean,
    selectionActive: Boolean,
    selectionActions: @Composable BoxScope.() -> Unit,
    modifier: Modifier,
) {
    val listState = rememberLazyListState()
    val locale = LocalConfiguration.current.locales[0]
    val artworkSizePx = with(LocalDensity.current) { 48.dp.roundToPx() }
    var isFastScrollbarDragging by remember { mutableStateOf(false) }
    val itemSnapshot = songs.itemSnapshotList
    val fastScrollItems = remember(songs.itemCount, itemSnapshot) {
        object : AbstractList<SongListItem?>() {
            override val size: Int = songs.itemCount
            override fun get(index: Int): SongListItem? = songs.peek(index)
        }
    }
    // Only the head of the list identifies a new order; later page loads while scrolling must not count.
    val leadingIds = remember(itemSnapshot) {
        if (itemSnapshot.placeholdersBefore == 0) itemSnapshot.items.take(SortSignatureItems).map(SongListItem::id) else null
    }
    ScrollToTopOnSortChange(sortKey, leadingIds, listState)

    Box(modifier.fillMaxSize()) {
        InamiFastScrollbar(
            listState = listState,
            items = fastScrollItems,
            labelForItem = { song, index, totalCount ->
                song?.let { trackFastScrollLabel(it, sortField, index, totalCount, locale) }
                    ?: "${index + 1} / $totalCount"
            },
            onDraggingChanged = { isFastScrollbarDragging = it },
            contentPadding = contentPadding,
            modifier = Modifier.fillMaxSize(),
        ) {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .scrollTopFade(listState, contentPadding.calculateTopPadding()),
                state = listState,
                contentPadding = contentPadding,
            ) {
                items(
                    count = songs.itemCount,
                    key = songs.itemKey(SongListItem::id),
                    contentType = songs.itemContentType { "track" },
                ) { index ->
                    val song = songs[index]
                    if (song == null) {
                        SongRowPlaceholder()
                        return@items
                    }
                    val haptic = LocalHapticController.current
                    SongRow(
                        title = song.title,
                        artist = song.artist,
                        album = song.album,
                        artworkUri = song.artworkUri,
                        artworkRequestSizePx = artworkSizePx,
                        onClick = { onSongClick(song.id) },
                        onLongClick = { if (selectionActive) onSongClick(song.id) else onSongOptions(song.id) },
                        selected = song.id in selectedIds,
                        selectionRun = if (selectionActive) {
                            selectionRun(
                                selected = song.id in selectedIds,
                                previousSelected = index > 0 && songs.peek(index - 1)?.id in selectedIds,
                                nextSelected = index < songs.itemCount - 1 && songs.peek(index + 1)?.id in selectedIds,
                            )
                        } else {
                            SelectionRun.NONE
                        },
                        isCurrent = song.id == currentSongId,
                        trailing = {
                            RowMenuSlot(selecting = selectionActive) {
                                InamiTooltip("Song options") {
                                    IconButton(
                                        onClick = {
                                            haptic.accordionUnfold()
                                            onSongOptions(song.id)
                                        },
                                        shapes = IconButtonDefaults.shapes(),
                                    ) {
                                        Icon(Icons.Filled.MoreHoriz, contentDescription = "Song options")
                                    }
                                }
                            }
                        },
                    )
                }
                when (songs.loadState.append) {
                    is LoadState.Loading -> item(key = "paging-loading", contentType = "paging-state") {
                        Box(Modifier.fillParentMaxWidth().padding(16.dp), contentAlignment = Alignment.Center) {
                            LoadingIndicator()
                        }
                    }
                    is LoadState.Error -> item(key = "paging-error", contentType = "paging-state") {
                        Box(Modifier.fillParentMaxWidth().padding(8.dp), contentAlignment = Alignment.Center) {
                            TextButton(onClick = songs::retry, shapes = ButtonDefaults.shapes()) { Text("Couldn't load more tracks. Retry") }
                        }
                    }
                    is LoadState.NotLoading -> Unit
                }
                if (selectionActive) {
                    item(key = "selection-actions-space", contentType = "spacer") {
                        Spacer(Modifier.height(96.dp))
                    }
                }
            }
        }

        AnimatedVisibility(
            visible = !isFastScrollbarDragging && !selectionActive,
            enter = fadeIn(InamiMotion.current.effects()) + scaleIn(InamiMotion.current.spatial(), initialScale = 0.92f),
            exit = fadeOut(InamiMotion.current.fastEffects()) + scaleOut(InamiMotion.current.fastSpatial(), targetScale = 0.92f),
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(end = 20.dp, bottom = (contentPadding.calculateBottomPadding() + 12.dp).coerceAtLeast(20.dp)),
        ) {
            val haptic = LocalHapticController.current
            val atTop by remember(listState) {
                derivedStateOf { listState.firstVisibleItemIndex == 0 && listState.firstVisibleItemScrollOffset < ShuffleCollapseOffsetPx }
            }
            SmallExtendedFloatingActionButton(
                text = { Text("Shuffle") },
                icon = { Icon(Icons.Filled.Shuffle, contentDescription = null) },
                expanded = atTop,
                modifier = Modifier.semantics { contentDescription = "Shuffle all tracks" },
                onClick = {
                    haptic.successPulse()
                    onShuffle()
                },
                containerColor = MaterialTheme.colorScheme.primaryContainer,
                contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
            )
        }
        AnimatedSelectionActionBar(
            visible = selectionActive,
            modifier = Modifier.align(Alignment.BottomCenter),
        ) {
            Box { selectionActions() }
        }
    }
}

private const val ShuffleCollapseOffsetPx = 48
private const val SortSignatureItems = 20

@Composable
private fun SongRowPlaceholder() {
    SongRow(
        title = " ",
        artist = " ",
        album = "",
        artworkUri = null,
        modifier = Modifier,
        enabled = false,
    )
}
