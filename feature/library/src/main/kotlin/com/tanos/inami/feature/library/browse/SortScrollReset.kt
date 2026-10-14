package com.tanos.inami.feature.library.browse

import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import kotlinx.coroutines.delay

/**
 * Lazy lists keep the first visible item in view by key, so a re-sorted list would stay parked on the same
 * song. When the re-sorted [content] lands, the scroll index is pinned for that measure pass, then animated
 * to the top.
 */
@Composable
internal fun ScrollToTopOnSortChange(sortKey: Any, content: Any?, state: LazyListState) {
    val tracker = remember { SortScrollTracker(sortKey, content) }
    if (tracker.onComposed(sortKey, content)) {
        state.requestScrollToItem(state.firstVisibleItemIndex, state.firstVisibleItemScrollOffset)
    }
    SortScrollEffects(tracker, sortKey) {
        if (state.firstVisibleItemIndex > SmoothScrollItems) state.scrollToItem(SmoothScrollItems)
        state.animateScrollToItem(0)
    }
}

@Composable
internal fun ScrollToTopOnSortChange(sortKey: Any, content: Any?, state: LazyGridState) {
    val tracker = remember { SortScrollTracker(sortKey, content) }
    if (tracker.onComposed(sortKey, content)) {
        state.requestScrollToItem(state.firstVisibleItemIndex, state.firstVisibleItemScrollOffset)
    }
    SortScrollEffects(tracker, sortKey) {
        if (state.firstVisibleItemIndex > SmoothScrollItems) state.scrollToItem(SmoothScrollItems)
        state.animateScrollToItem(0)
    }
}

@Composable
private fun SortScrollEffects(tracker: SortScrollTracker, sortKey: Any, scrollToTop: suspend () -> Unit) {
    LaunchedEffect(tracker.arrivals) {
        if (tracker.arrivals > 0) scrollToTop()
    }
    LaunchedEffect(sortKey) {
        if (!tracker.awaitingContent) return@LaunchedEffect
        delay(SettleWindowMs)
        val arrived = tracker.contentArrived
        tracker.settle()
        if (!arrived) scrollToTop()
    }
}

private class SortScrollTracker(private var sortKey: Any, private var content: Any?) {
    var awaitingContent = false
        private set
    var contentArrived = false
        private set
    var arrivals by mutableIntStateOf(0)
        private set

    fun onComposed(sortKey: Any, content: Any?): Boolean {
        if (sortKey != this.sortKey) {
            this.sortKey = sortKey
            awaitingContent = true
            contentArrived = false
        }
        if (content == this.content) return false
        this.content = content
        if (!awaitingContent) return false
        contentArrived = true
        arrivals++
        return true
    }

    fun settle() {
        awaitingContent = false
    }
}

private const val SmoothScrollItems = 12

private const val SettleWindowMs = 1_500L
