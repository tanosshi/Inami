package com.tanos.inami.feature.library.home.styles

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.ParentDataModifier
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.coerceAtLeast
import androidx.compose.ui.unit.coerceIn
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt

/** Where a tile sits in a [BlockGrid], in cells. */
internal data class BlockCell(val column: Int, val row: Int, val columns: Int = 1, val rows: Int = 1) : ParentDataModifier {
    override fun Density.modifyParentData(parentData: Any?): Any = this@BlockCell
}

/**
 * A mosaic whose tiles share one set of grid lines. The grid is as tall as [squareRows] rows of square cells, or taller
 * when large text needs [minHeight]; [rows] then divides that height.
 */
@Composable
internal fun BlockGrid(
    columns: Int,
    rows: Int,
    modifier: Modifier = Modifier,
    squareRows: Int = rows,
    minHeight: Dp = 0.dp,
    gap: Dp = BlockGap,
    content: @Composable () -> Unit,
) {
    Layout(content, modifier) { measurables, constraints ->
        val space = gap.roundToPx()
        val width = constraints.maxWidth
        val cell = (width - space * (columns - 1)) / columns.toFloat()
        val height = maxOf(cell * squareRows + space * (squareRows - 1), minHeight.toPx()).roundToInt()
        val cellHeight = (height - space * (rows - 1)) / rows.toFloat()
        val placed = measurables.mapNotNull { measurable ->
            val at = measurable.parentData as? BlockCell ?: return@mapNotNull null
            val left = (at.column * (cell + space)).roundToInt()
            val top = (at.row * (cellHeight + space)).roundToInt()
            val right = ((at.column + at.columns) * (cell + space) - space).roundToInt()
            val bottom = ((at.row + at.rows) * (cellHeight + space) - space).roundToInt()
            Triple(measurable.measure(Constraints.fixed((right - left).coerceAtLeast(0), (bottom - top).coerceAtLeast(0))), left, top)
        }
        layout(width, height) { placed.forEach { (tile, left, top) -> tile.placeRelative(left, top) } }
    }
}

/**
 * Fills rows of [columns] with tiles that would like to be [spans] wide, in order. The last tile of a row that would
 * leave a hole grows into it, so any set of sections ends in a closed rectangle.
 */
internal fun packRows(spans: List<Int>, columns: Int): List<List<IndexedValue<Int>>> {
    val rows = mutableListOf<MutableList<IndexedValue<Int>>>()
    var used = columns
    spans.forEachIndexed { index, wanted ->
        val span = wanted.coerceIn(1, columns)
        if (used + span > columns) {
            rows.lastOrNull()?.growLast(columns - used)
            rows += mutableListOf<IndexedValue<Int>>()
            used = 0
        }
        rows.last() += IndexedValue(index, span)
        used += span
    }
    rows.lastOrNull()?.growLast(columns - used)
    return rows
}

private fun MutableList<IndexedValue<Int>>.growLast(by: Int) {
    if (by > 0) this[lastIndex] = last().copy(value = last().value + by)
}

/** Cells for up to [MosaicSize] covers on three columns, without holes. [mirrored] puts the large one on the other side. */
internal fun mosaicCells(count: Int, mirrored: Boolean, lead: Boolean): List<BlockCell> {
    val big = if (mirrored) 1 else 0
    val side = if (mirrored) 0 else 2
    return when {
        count <= 0 -> emptyList()
        count == 1 -> listOf(BlockCell(0, 0, 3, if (lead) 3 else 2))
        count == 2 -> listOf(BlockCell(big, 0, 2, 2), BlockCell(side, 0, 1, 2))
        else -> listOf(BlockCell(big, 0, 2, 2), BlockCell(side, 0), BlockCell(side, 1)) + when (count) {
            3 -> emptyList()
            4 -> listOf(BlockCell(0, 2, 3))
            5 -> listOf(BlockCell(0, 2, 2), BlockCell(2, 2))
            else -> List(3) { BlockCell(it, 2) }
        }
    }
}

internal const val MosaicSize = 6

internal enum class ToneKind { PRIMARY, SECONDARY, TERTIARY, QUIET, SOLID }

/** One colour for each block, never the same as one of the two before it. */
internal fun blockTones(blocks: List<HomeBlock>): List<ToneKind> {
    val cycle = listOf(ToneKind.PRIMARY, ToneKind.QUIET, ToneKind.TERTIARY, ToneKind.SECONDARY)
    val tones = ArrayList<ToneKind>(blocks.size)
    var next = 0
    blocks.forEach { block ->
        val near = tones.takeLast(2)
        val wanted = when {
            block.bars.isNotEmpty() -> ToneKind.SOLID
            block.quote != null -> ToneKind.TERTIARY
            else -> null
        }
        tones += wanted?.takeIf { it !in near } ?: generateSequence { cycle[next++ % cycle.size] }.first { it !in near }
    }
    return tones
}

internal val BlockGap = 8.dp
