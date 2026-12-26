package com.tanos.inami.feature.player.expressive

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.input.pointer.pointerInput
import com.tanos.inami.feature.player.LocalPlayerDragLock
import kotlin.math.atan2

/** Where a touch on a seek picture lands in the song, and how it goes on from there. */
internal interface SeekTouch {
    /** The part of the song under [at], or null when the touch means something else. */
    fun PointerInputScope.begin(at: Offset): Float?

    fun PointerInputScope.move(from: Offset, to: Offset, fraction: Float): Float
}

/** Seeking for pictures with a shape of their own. */
@Composable
internal fun Modifier.seekDrag(seek: LookSeek, touch: SeekTouch): Modifier {
    val lock = LocalPlayerDragLock.current
    val current by rememberUpdatedState(touch)
    return pointerInput(seek, lock) {
        if (!seek.enabled) return@pointerInput
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false)
            var fraction = with(current) { begin(down.position) } ?: return@awaitEachGesture
            // From the first touch, or closing the player would win the race for a downward slide.
            lock?.hold()
            var finished = false
            var last = down.position
            try {
                down.consume()
                seek.hold(fraction)
                while (true) {
                    val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                    if (!change.pressed) {
                        change.consume()
                        finished = true
                        break
                    }
                    fraction = with(current) { move(last, change.position, fraction) }.coerceIn(0f, 1f)
                    last = change.position
                    seek.hold(fraction)
                    change.consume()
                }
            } finally {
                lock?.release()
                if (finished) seek.release() else seek.cancel()
            }
        }
    }
}

/** Degrees clockwise from the top. */
internal fun angleAround(center: Offset, point: Offset): Float =
    (Math.toDegrees(atan2((point.y - center.y).toDouble(), (point.x - center.x).toDouble())).toFloat() + 450f) % 360f

/** The short way round, so crossing the top never jumps. */
internal fun turnBetween(center: Offset, from: Offset, to: Offset): Float =
    (angleAround(center, to) - angleAround(center, from) + 540f) % 360f - 180f
