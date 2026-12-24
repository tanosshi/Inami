package com.tanos.inami.designsystem.component

import androidx.compose.foundation.gestures.ScrollScope
import androidx.compose.foundation.gestures.TargetedFlingBehavior
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerDefaults
import androidx.compose.foundation.pager.PagerScope
import androidx.compose.foundation.pager.PagerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.platform.ViewConfiguration
import androidx.compose.ui.unit.dp
import kotlin.math.abs

/**
 * Sideways travel needed before the pager takes a drag, relative to the pages' own slop. A list crosses its
 * vertical slop first for anything steeper than about 30 degrees, the angle Compose itself calls horizontal.
 */
private const val PagerSlopFactor = 1.75f

/** Compose turns the page from 400 dp/s, which the sideways drift of a hard vertical fling can reach. */
private val MinPageFlingVelocity = 600.dp

/**
 * A pager for tabs whose pages scroll vertically. It is slightly stiffer than a plain [HorizontalPager], so a
 * hard or curved scroll stays in the list instead of dragging in the neighbouring tab.
 */
@Composable
fun InamiTabPager(
    state: PagerState,
    modifier: Modifier = Modifier,
    beyondViewportPageCount: Int = PagerDefaults.BeyondViewportPageCount,
    userScrollEnabled: Boolean = true,
    key: ((index: Int) -> Any)? = null,
    pageContent: @Composable PagerScope.(page: Int) -> Unit,
) {
    val pageConfiguration = LocalViewConfiguration.current
    val pagerConfiguration = remember(pageConfiguration) { StiffViewConfiguration(pageConfiguration) }
    val snap = PagerDefaults.flingBehavior(state)
    val minVelocity = with(LocalDensity.current) { MinPageFlingVelocity.toPx() }
    val fling = remember(snap, minVelocity) { DeliberateFlingBehavior(snap, minVelocity) }
    CompositionLocalProvider(LocalViewConfiguration provides pagerConfiguration) {
        HorizontalPager(
            state = state,
            modifier = modifier,
            beyondViewportPageCount = beyondViewportPageCount,
            userScrollEnabled = userScrollEnabled,
            flingBehavior = fling,
            key = key,
        ) { page ->
            CompositionLocalProvider(LocalViewConfiguration provides pageConfiguration) {
                pageContent(page)
            }
        }
    }
}

private class StiffViewConfiguration(private val base: ViewConfiguration) : ViewConfiguration by base {
    override val touchSlop: Float get() = base.touchSlop * PagerSlopFactor
}

/** Releases slower than [minVelocity] settle by position, so they only change page past the halfway point. */
private class DeliberateFlingBehavior(
    private val snap: TargetedFlingBehavior,
    private val minVelocity: Float,
) : TargetedFlingBehavior {
    override suspend fun ScrollScope.performFling(
        initialVelocity: Float,
        onRemainingDistanceUpdated: (Float) -> Unit,
    ): Float = with(snap) {
        performFling(if (abs(initialVelocity) < minVelocity) 0f else initialVelocity, onRemainingDistanceUpdated)
    }
}
