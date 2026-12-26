package com.tanos.inami.feature.player.expressive

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Matrix
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.coerceAtMost
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import com.tanos.inami.feature.player.PlayerPreviewTarget
import com.tanos.inami.feature.player.reportPlayerRegion
import kotlin.math.abs

/** The rows of a winding path: how many fit into [height] and how far apart they lie. */
internal fun trailRows(height: Float, wantedGap: Float): Pair<Int, Float> {
    val rows = ((height / wantedGap).toInt() + 1).coerceIn(2, MostRows)
    return rows to height / (rows - 1)
}

/** The part of the song whose point in [samples] lies closest to [at], searching only [reach] around [near]. */
internal fun closestOnTrail(samples: List<Offset>, at: Offset, near: Float? = null, reach: Float = 1f): Float {
    val last = samples.lastIndex
    val from = near?.let { ((it - reach) * last).toInt().coerceIn(0, last) } ?: 0
    val to = near?.let { ((it + reach) * last).toInt().coerceIn(from, last) } ?: last
    val best = (from..to).minBy { (samples[it] - at).getDistanceSquared() }
    return best / last.toFloat()
}

private class Trail(width: Float, height: Float, margin: Float, wantedGap: Float, mirrored: Boolean) {
    val path = Path()
    private val measure = PathMeasure()
    val samples: List<Offset>

    init {
        val (rows, gap) = trailRows((height - margin * 2f).coerceAtLeast(1f), wantedGap)
        val radius = (gap / 2f).coerceAtMost((width - margin * 2f).coerceAtLeast(0f) / 2f)
        val left = margin + radius
        val right = (width - margin - radius).coerceAtLeast(left)
        path.moveTo(margin, margin)
        for (row in 0 until rows) {
            val y = margin + row * gap
            val rightwards = row % 2 == 0
            val end = row == rows - 1
            path.lineTo(if (rightwards) (if (end) width - margin else right) else (if (end) margin else left), y)
            if (end) break
            val x = if (rightwards) right else left
            path.arcTo(Rect(x - radius, y, x + radius, y + gap), -90f, if (rightwards) 180f else -180f, false)
        }
        if (mirrored) {
            path.transform(
                Matrix().apply {
                    translate(width, 0f)
                    scale(-1f, 1f)
                },
            )
        }
        measure.setPath(path, false)
        samples = List(Samples + 1) { at(it / Samples.toFloat()) }
    }

    fun at(fraction: Float): Offset = measure.getPosition((measure.length * fraction).coerceIn(0f, measure.length))

    fun walkedInto(target: Path, fraction: Float) {
        target.rewind()
        // Right at the start there is still a dot to see, or the path would look untouched.
        measure.getSegment(0f, (measure.length * fraction).coerceAtLeast(0.5f), target, true)
    }
}

/** The song as a winding path, with the cover walking along it. */
@Composable
internal fun TrailPicture(modifier: Modifier) {
    val look = LocalLook.current
    val seek = look.seek
    val colors = LocalLookColors.current
    val density = LocalDensity.current
    val shape = rememberLookShape(look.style, look.playing, look.song.id, pausedCorner = 0.3f, cover = look.model.coverTurn)
    BoxWithConstraints(modifier.reportPlayerRegion(PlayerPreviewTarget.PROGRESS)) {
        val width = constraints.maxWidth.toFloat()
        val height = constraints.maxHeight.toFloat()
        val marker = (TrailMarker * (look.style.pictureSizePercent / 100f)).coerceAtMost(maxHeight / 2)
        val trail = remember(width, height, marker, look.style.mirrored, density) {
            with(density) { Trail(width, height, marker.toPx() / 2f, TrailGap.toPx(), look.style.mirrored) }
        }
        val walked = remember { Path() }
        val touch = remember(trail) { TrailTouch(trail) }
        Box(
            Modifier
                .fillMaxSize()
                .seekSemantics(seek)
                .seekDrag(seek, touch)
                .drawBehind {
                    val stroke = Stroke(
                        lerp(TrailResting.toPx(), TrailStroke.toPx(), look.playing.value).coerceAtLeast(1f),
                        cap = StrokeCap.Round,
                    )
                    drawPath(trail.path, colors.card.container, style = stroke)
                    trail.walkedInto(walked, seek.shown)
                    drawPath(walked, colors.accent.container, style = stroke)
                },
        )
        // It moves inside its own layer, which the flight from the mini player could not follow.
        LookCover(Modifier.size(marker), shared = false, reach = shape.reach) {
            val at = trail.at(seek.shown)
            translationX = at.x - size.width / 2f
            translationY = at.y - size.height / 2f
            this.shape = shape.current
            clip = true
        }
    }
}

private class TrailTouch(private val trail: Trail) : SeekTouch {
    override fun PointerInputScope.begin(at: Offset): Float? {
        val fraction = closestOnTrail(trail.samples, at)
        return fraction.takeIf { (trail.at(it) - at).getDistance() <= TrailReach.toPx() }
    }

    // Only a stretch around the finger's last place counts, so it never jumps over to the next row.
    override fun PointerInputScope.move(from: Offset, to: Offset, fraction: Float): Float {
        val next = closestOnTrail(trail.samples, to, near = fraction, reach = TrailLookAhead)
        return if (abs(next - fraction) < 1f / Samples) fraction else next
    }
}

private val TrailMarker = 104.dp
private val TrailGap = 92.dp
private val TrailStroke = 40.dp
private val TrailResting = 24.dp
private val TrailReach = 40.dp
private const val TrailLookAhead = 0.08f
private const val Samples = 400
private const val MostRows = 6
