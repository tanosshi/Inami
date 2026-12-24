package com.tanos.inami.feature.lyrics

import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.AnimationState
import androidx.compose.animation.core.animateTo
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import kotlin.math.abs
import kotlin.math.exp
import kotlinx.coroutines.delay

/**
 * Moves the lyrics list to a line. A new target while it is still moving keeps the current speed, so following a
 * finger on the seek bar is one motion instead of a chain of starts and stops.
 */
@Stable
internal class LyricsScroller(private val listState: LazyListState) {
    private var velocity = 0f

    /** Pixels until line [index] rests [anchorPx] below the list's start, estimated while that line is off screen. */
    fun distanceTo(index: Int, anchorPx: Float = 0f): Float {
        val visible = listState.layoutInfo.visibleItemsInfo
        val first = visible.firstOrNull() ?: return 0f
        visible.firstOrNull { it.index == index }?.let { return it.offset - anchorPx }
        val edge = if (index < first.index) first else visible.last()
        return edge.offset + (index - edge.index) * rowPitch() - anchorPx
    }

    fun rowSize(index: Int): Int? = listState.layoutInfo.visibleItemsInfo.firstOrNull { it.index == index }?.size

    /** Scrolling through a whole song would lay out every line, so a far jump starts a few screens short of the target. */
    suspend fun shortenJump(index: Int) {
        val reach = listState.layoutInfo.viewportSize.height * MAX_JUMP_SCREENS
        val distance = distanceTo(index)
        if (reach <= 0f || abs(distance) <= reach) return
        val rows = (reach / rowPitch()).toInt().coerceAtLeast(1)
        listState.scrollToItem((if (distance > 0f) index - rows else index + rows).coerceIn(0, listState.layoutInfo.totalItemsCount - 1))
    }

    suspend fun animateTo(index: Int, spec: AnimationSpec<Float>, anchorPx: Float = 0f) {
        shortenJump(index)
        listState.scroll {
            var target = distanceTo(index, anchorPx)
            while (abs(target) >= 1f) {
                var travelled = 0f
                var correction = 0f
                AnimationState(0f, velocity).animateTo(target, spec, sequentialAnimation = velocity != 0f) {
                    val step = value - travelled
                    val moved = scrollBy(step)
                    travelled = value
                    this@LyricsScroller.velocity = this.velocity
                    val blocked = abs(step) > 0.5f && abs(moved) < abs(step) * 0.5f
                    val remaining = distanceTo(index, anchorPx)
                    when {
                        blocked -> cancelAnimation()
                        // Only a line on screen has a real position; correcting estimates would restart every frame.
                        rowSize(index) != null && abs(remaining - (target - value)) > 1.5f -> {
                            correction = remaining
                            cancelAnimation()
                        }
                    }
                }
                target = correction
            }
        }
        velocity = 0f
    }

    /** One frame of a critically damped chase after a target that itself moves. */
    fun chase(distance: Float, seconds: Float) {
        val decay = exp(-CHASE_FREQUENCY * seconds)
        val pull = CHASE_FREQUENCY * distance - velocity
        val left = (distance + pull * seconds) * decay
        velocity = (velocity + pull * CHASE_FREQUENCY * seconds) * decay
        listState.dispatchRawDelta(distance - left)
    }

    fun jump(distance: Float) {
        velocity = 0f
        if (abs(distance) > 0.5f) listState.dispatchRawDelta(distance)
    }

    fun isSettled(distance: Float): Boolean = abs(distance) < 0.5f && abs(velocity) < 2f

    fun rest() {
        velocity = 0f
    }

    private fun rowPitch(): Float {
        val visible = listState.layoutInfo.visibleItemsInfo
        val first = visible.firstOrNull() ?: return 1f
        val last = visible.last()
        val pitch = if (last.index > first.index) (last.offset - first.offset).toFloat() / (last.index - first.index) else first.size.toFloat()
        return pitch.coerceAtLeast(1f)
    }

    private companion object {
        const val MAX_JUMP_SCREENS = 3f
        const val CHASE_FREQUENCY = 14f
    }
}

/** Following stops while a finger moves the list and for a moment after, unless a tapped line asks for it back. */
@Stable
internal class LyricsFollow {
    var paused by mutableStateOf(false)
}

@Composable
internal fun rememberLyricsFollow(listState: LazyListState): LyricsFollow {
    val follow = remember(listState) { LyricsFollow() }
    val dragged by listState.interactionSource.collectIsDraggedAsState()
    LaunchedEffect(follow, dragged) {
        if (dragged) {
            follow.paused = true
        } else if (follow.paused) {
            delay(RESUME_FOLLOW_DELAY_MS)
            follow.paused = false
        }
    }
    return follow
}

private const val RESUME_FOLLOW_DELAY_MS = 2_500L
