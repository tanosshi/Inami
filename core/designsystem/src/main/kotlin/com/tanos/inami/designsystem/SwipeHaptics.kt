package com.tanos.inami.designsystem

import android.os.Build
import android.view.HapticFeedbackConstants
import android.view.View
import androidx.compose.foundation.interaction.DragInteraction
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.pager.PagerState
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.carousel.CarouselState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.platform.LocalView
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt

private const val TicksPerPage = 10

private fun View.frequentTick() {
    performHapticFeedback(
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            HapticFeedbackConstants.SEGMENT_FREQUENT_TICK
        } else {
            HapticFeedbackConstants.CLOCK_TICK
        },
    )
}

/**
 * Detent feel for swiping between tabs: a frequent segment tick every tenth of a page while the
 * finger (or its fling) moves the pager, and a firmer key click once the next page takes over.
 * Programmatic page changes stay silent; their callers already play their own tap haptic.
 */
@Composable
fun PagerSwipeHaptics(pagerState: PagerState) {
    val view = LocalView.current
    val haptics = LocalHapticController.current
    LaunchedEffect(pagerState, view, haptics) {
        var userSwipe = false
        launch {
            pagerState.interactionSource.interactions.collect { interaction ->
                if (interaction is DragInteraction.Start) userSwipe = true
            }
        }
        launch {
            snapshotFlow { pagerState.isScrollInProgress }.collect { scrolling ->
                if (!scrolling) userSwipe = false
            }
        }
        launch {
            var lastBucket = 0
            snapshotFlow { pagerState.currentPageOffsetFraction }.collect { offset ->
                val fraction = abs(offset)
                val bucket = (fraction * TicksPerPage).toInt()
                if (bucket == lastBucket) return@collect
                lastBucket = bucket
                if (userSwipe && fraction > 0f && haptics.enabled) view.frequentTick()
            }
        }
        snapshotFlow { pagerState.currentPage }.drop(1).collect {
            if (userSwipe && haptics.enabled) view.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
        }
    }
}

/** One light tick each time a scrolling row brings the next item to its leading edge. */
@Composable
fun ScrollItemHaptics(state: LazyListState) {
    ItemTicks(state, isScrolling = { state.isScrollInProgress }, item = { state.firstVisibleItemIndex })
}

/** One light tick each time a carousel moves its focus to the next card. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ScrollItemHaptics(state: CarouselState) {
    ItemTicks(state, isScrolling = { state.isScrollInProgress }, item = { state.currentItem })
}

@Composable
private fun ItemTicks(key: Any, isScrolling: () -> Boolean, item: () -> Int) {
    val view = LocalView.current
    val haptics = LocalHapticController.current
    LaunchedEffect(key, view, haptics) {
        snapshotFlow(item).drop(1).collect {
            if (isScrolling() && haptics.enabled) view.frequentTick()
        }
    }
}

/**
 * Detent feel for a continuous slider: returns a callback to invoke from `onValueChange` that plays a
 * light tick each time the value crosses one of [detents] equal divisions of [range].
 */
@Composable
fun rememberSliderDetentHaptics(range: ClosedFloatingPointRange<Float>, detents: Int = 20): (Float) -> Unit {
    val haptics = LocalHapticController.current
    return remember(range, detents, haptics) {
        var lastBucket = Int.MIN_VALUE
        val span = range.endInclusive - range.start
        { value ->
            if (span > 0f) {
                val bucket = (((value - range.start) / span) * detents).roundToInt()
                if (lastBucket != Int.MIN_VALUE && bucket != lastBucket) haptics.microDialPrecision()
                lastBucket = bucket
            }
        }
    }
}
