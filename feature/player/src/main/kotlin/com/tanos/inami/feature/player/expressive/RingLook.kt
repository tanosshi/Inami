package com.tanos.inami.feature.player.expressive

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import com.tanos.inami.feature.player.LocalPlayerDragLock
import com.tanos.inami.feature.player.PlayerPreviewTarget
import com.tanos.inami.feature.player.rememberEasedClock
import com.tanos.inami.feature.player.reportPlayerRegion
import com.tanos.inami.model.LyricLinePosition
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

/** The cover inside its own seek ring. The played part ripples while playing and lies flat while paused. */
@Composable
internal fun RingPicture(modifier: Modifier) {
    val look = LocalLook.current
    val seek = look.seek
    val colors = LocalLookColors.current
    val played = colors.barColor
    val rest = LocalContentColor.current.copy(alpha = RingTrackInk)
    val focused = LocalWindowInfo.current.isWindowFocused
    val clock = rememberEasedClock(running = look.state.isPlaying && focused, wrapSeconds = RingWavePeriod)
    val path = remember { Path() }
    val shape = rememberLookShape(look.style, look.playing, look.song.id, pausedCorner = 0.32f, cover = look.model.coverTurn)
    BoxWithConstraints(modifier, contentAlignment = Alignment.Center) {
        val side = minOf(maxWidth, maxHeight, RingLargest) * (look.style.pictureSizePercent / 100f)
        Box(
            Modifier
                .size(side)
                .reportPlayerRegion(PlayerPreviewTarget.PROGRESS)
                .seekSemantics(seek)
                .ringDrag(seek)
                .drawBehind {
                    val stroke = RingStroke.toPx()
                    val swing = RingSwing.toPx()
                    val radius = size.minDimension / 2f - stroke / 2f - swing
                    drawRing(path, seek.shown, radius, stroke, swing * look.playing.value.coerceIn(0f, 1f), clock.floatValue / RingWavePeriod, played, rest)
                },
            contentAlignment = Alignment.Center,
        ) {
            LookCover(Modifier.size((side - (RingStroke + RingSwing * 2 + RingAir) * 2).coerceAtLeast(0.dp)), reach = shape.reach) {
                this.shape = shape.current
                clip = true
                // The corners of the paused square have to stay inside the ring.
                val scale = lerp(PausedRingCover, 1f, look.playing.value)
                scaleX = scale
                scaleY = scale
                translationX = look.swipe.offset.value * 0.3f
            }
        }
    }
}

private fun DrawScope.drawRing(
    path: Path,
    fraction: Float,
    radius: Float,
    stroke: Float,
    swing: Float,
    phase: Float,
    played: androidx.compose.ui.graphics.Color,
    rest: androidx.compose.ui.graphics.Color,
) {
    if (radius <= 0f) return
    val sweep = 360f * fraction
    // Round caps reach half a stroke past each end; the gap is what stays free between them.
    val gap = Math.toDegrees(((stroke * 2f) / radius).toDouble()).toFloat()
    val restSweep = 360f - sweep - gap * 2f
    if (restSweep > 0f) {
        drawArc(
            color = rest,
            startAngle = -90f + sweep + gap,
            sweepAngle = restSweep,
            useCenter = false,
            topLeft = Offset(center.x - radius, center.y - radius),
            size = Size(radius * 2f, radius * 2f),
            style = Stroke(stroke, cap = StrokeCap.Round),
        )
    }
    path.reset()
    var angle = 0f
    while (true) {
        val at = angle.coerceAtMost(sweep)
        // The wave fades out towards both ends, so the line starts and stops on the ring itself.
        val ease = (minOf(at, sweep - at) / WaveFadeDegrees).coerceIn(0f, 1f)
        val wave = swing * ease * sin((at / 360f * RingWaves + phase) * 2f * PI.toFloat())
        val radians = (at - 90f) * PI.toFloat() / 180f
        val x = center.x + (radius + wave) * cos(radians)
        val y = center.y + (radius + wave) * sin(radians)
        if (angle == 0f) path.moveTo(x, y) else path.lineTo(x, y)
        if (at >= sweep) break
        angle += RingStepDegrees
    }
    // A path of one point draws nothing; right at the start the ring still shows where it begins.
    if (sweep < 0.5f) {
        drawCircle(played, stroke / 2f, Offset(center.x, center.y - radius))
    } else {
        drawPath(path, played, style = Stroke(stroke, cap = StrokeCap.Round, join = StrokeJoin.Round))
    }
}

/** Only the ring itself seeks, the cover keeps its own gestures. Pulling the finger outwards makes the same turn finer. */
@Composable
private fun Modifier.ringDrag(seek: LookSeek): Modifier {
    val lock = LocalPlayerDragLock.current
    return pointerInput(seek, lock) {
        if (!seek.enabled) return@pointerInput
        fun angleOf(point: Offset): Float =
            (Math.toDegrees(atan2((point.y - size.height / 2f).toDouble(), (point.x - size.width / 2f).toDouble())).toFloat() + 450f) % 360f
        fun reach(point: Offset): Float = hypot(point.x - size.width / 2f, point.y - size.height / 2f)
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false)
            val rim = minOf(size.width, size.height) / 2f
            if (abs(reach(down.position) - rim) > RingTouch.toPx()) return@awaitEachGesture
            down.consume()
            lock?.hold()
            var finished = false
            try {
                var last = angleOf(down.position)
                var fraction = last / 360f
                seek.hold(fraction)
                while (true) {
                    val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                    if (!change.pressed) {
                        finished = true
                        break
                    }
                    val angle = angleOf(change.position)
                    // The short way round, so crossing the top never jumps from the end to the start.
                    val turned = (angle - last + 540f) % 360f - 180f
                    val outside = ((reach(change.position) - rim) / FineDistance.toPx()).coerceAtLeast(0f)
                    fraction = (fraction + turned / 360f / (1f + outside)).coerceIn(0f, 1f)
                    last = angle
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

@Composable
internal fun RingTimes() {
    val look = LocalLook.current
    Column(Modifier.fillMaxWidth().reportPlayerRegion(PlayerPreviewTarget.PROGRESS)) {
        LyricLine(LyricLinePosition.ABOVE_PROGRESS)
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            ElapsedText(look.seek, MaterialTheme.typography.displayMediumEmphasized, color = LocalLookColors.current.barColor)
            Box(Modifier.weight(1f).padding(horizontal = 8.dp), contentAlignment = Alignment.Center) { UnderProgress() }
            TotalText(look.seek, look.model.style.remainingTime, MaterialTheme.typography.titleLarge)
        }
    }
}

private val RingLargest = 420.dp
private val RingStroke = 10.dp
private val RingSwing = 5.dp
private val RingAir = 12.dp
private val RingTouch: Dp = 36.dp
private val FineDistance = 72.dp
private const val PausedRingCover = 0.84f
private const val RingWaves = 26
private const val RingWavePeriod = 1.6f
private const val RingStepDegrees = 1.5f
private const val WaveFadeDegrees = 10f
private const val RingTrackInk = 0.18f
