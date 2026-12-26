package com.tanos.inami.feature.player.expressive

import androidx.compose.foundation.layout.Box
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.toPath
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.util.lerp
import androidx.graphics.shapes.Morph
import com.tanos.inami.feature.player.PlayerPreviewTarget
import com.tanos.inami.feature.player.reportPlayerRegion
import com.tanos.inami.model.ExpressiveShape

/** A grid of [count] cells, as large as they get in the space they are given. */
internal class DotGrid(val columns: Int, val rows: Int, val cell: Float, private val left: Float, private val top: Float, val count: Int) {
    fun center(index: Int): Offset = Offset(left + (index % columns + 0.5f) * cell, top + (index / columns + 0.5f) * cell)

    /** The part of the song a touch at [at] points to; rows are read like lines of text. */
    fun fractionAt(at: Offset): Float {
        val row = ((at.y - top) / cell).toInt().coerceIn(0, rows - 1)
        val column = ((at.x - left) / cell).coerceIn(0f, columns.toFloat())
        return ((row * columns + column) / count).coerceIn(0f, 1f)
    }

    companion object {
        fun fit(count: Int, width: Float, height: Float): DotGrid {
            var best = 1
            var bestCell = 0f
            for (columns in 1..count) {
                val rows = (count + columns - 1) / columns
                val cell = minOf(width / columns, height / rows)
                // A last row that isn't full looks unfinished, so it has to win by a clear margin.
                val worth = if (count % columns == 0) cell * FullRowBonus else cell
                if (worth > bestCell) {
                    bestCell = worth
                    best = columns
                }
            }
            val rows = (count + best - 1) / best
            val cell = minOf(width / best, height / rows)
            return DotGrid(best, rows, cell, (width - cell * best) / 2f, (height - cell * rows) / 2f, count)
        }
    }
}

/** How far dot [index] of [count] has grown when [shown] of the song has played. */
internal fun dotGrowth(index: Int, count: Int, shown: Float): Float = (shown * count - index).coerceIn(0f, 1f)

private class DotShapes(shape: ExpressiveShape) {
    private val morphs = (if (shape == ExpressiveShape.AUTO) MixedDots else listOf(shape))
        .map { Morph(it.polygon(), ExpressiveShape.CIRCLE.polygon()) }
    private val paths = List(morphs.size) { Path() }
    private var calm = -1f

    /** Unit-sized outlines, round while paused. They are only rebuilt while that changes. */
    fun at(index: Int, calmness: Float): Path {
        if (calmness != calm) {
            calm = calmness
            morphs.forEachIndexed { at, morph -> morph.toPath(calmness, paths[at]) }
        }
        // Steps through the mix without ever putting two alike next to or under each other.
        return paths[(index * 3 + index / 8) % paths.size]
    }
}

/** One dot for every stretch of the song. Played ones grow into little shapes until the page is full. */
@Composable
internal fun DotsPicture(modifier: Modifier) {
    val look = LocalLook.current
    val seek = look.seek
    val colors = LocalLookColors.current
    val rest = LocalContentColor.current.copy(alpha = RestInk)
    val count = look.style.barCount * DotsPerBar
    val shapes = remember(look.style.shape) { DotShapes(look.style.shape) }
    val touch = remember(count) { DotsTouch(count) }
    Box(
        modifier
            .reportPlayerRegion(PlayerPreviewTarget.PROGRESS)
            .seekSemantics(seek)
            .seekDrag(seek, touch)
            .drawBehind {
                val grid = touch.grid(size)
                val shown = seek.shown
                val awake = look.playing.value.coerceIn(0f, 1f)
                val full = grid.cell * lerp(PausedDot, PlayedDot, awake)
                val small = grid.cell * RestingDot
                val current = (shown * count).toInt().coerceAtMost(count - 1)
                for (index in 0 until count) {
                    val center = grid.center(index)
                    val grown = dotGrowth(index, count, shown)
                    if (index > current || grown == 0f) {
                        drawCircle(rest, small / 2f, center)
                        continue
                    }
                    val side = lerp(small, full, if (index == current) grown.coerceAtLeast(CurrentDot) else grown)
                    withTransform({
                        translate(center.x - side / 2f, center.y - side / 2f)
                        scale(side, side, Offset.Zero)
                    }) {
                        drawPath(shapes.at(index, 1f - awake), if (index == current) colors.pointer else colors.accent.container)
                    }
                }
            },
    )
}

private class DotsTouch(private val count: Int) : SeekTouch {
    private var size = Size.Zero
    private var grid = DotGrid.fit(count, 1f, 1f)

    fun grid(size: Size): DotGrid {
        if (size != this.size) {
            this.size = size
            grid = DotGrid.fit(count, size.width, size.height)
        }
        return grid
    }

    override fun PointerInputScope.begin(at: Offset): Float = grid.fractionAt(at)
    override fun PointerInputScope.move(from: Offset, to: Offset, fraction: Float): Float = grid.fractionAt(to)
}

private val MixedDots = listOf(
    ExpressiveShape.COOKIE,
    ExpressiveShape.CIRCLE,
    ExpressiveShape.CLOVER,
    ExpressiveShape.SQUARE,
    ExpressiveShape.SUNNY,
)

/** Two dots for one sound bar, so both layouts share the same setting. */
const val DotsPerBar = 2
private const val PlayedDot = 0.88f
private const val PausedDot = 0.66f
private const val RestingDot = 0.3f
private const val CurrentDot = 0.55f
private const val RestInk = 0.24f
private const val FullRowBonus = 1.12f
