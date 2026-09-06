package com.tanos.inami.feature.library.home

import kotlin.math.cos
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

data class CloudTagSize(val width: Int, val height: Int)
data class CloudTagPosition(val x: Int, val y: Int)
data class CloudLayoutResult(val positions: List<CloudTagPosition>, val height: Int)

/** Shared Android/desktop packing. An ellipse uses the available width instead of a narrow circle. */
fun packGenreCloud(
    width: Int,
    height: Int,
    sizes: List<CloudTagSize>,
    gap: Int,
    edge: Int,
    maxCandidates: Int = 900,
): List<CloudTagPosition> {
    if (width <= edge * 2 || height <= edge * 2 || maxCandidates <= 0) return emptyList()
    val positions = ArrayList<CloudTagPosition>(sizes.size)
    sizes.forEach { size ->
        val horizontalRoom = (width - edge * 2 - size.width) / 2f
        val verticalRoom = (height - edge * 2 - size.height) / 2f
        if (horizontalRoom < 0 || verticalRoom < 0) return positions
        var accepted: CloudTagPosition? = null
        for (candidate in 0 until maxCandidates) {
            val angle = candidate * 2.3999632f
            val radius = sqrt(candidate.toFloat() / (maxCandidates - 1).coerceAtLeast(1))
            val x = (width / 2f + radius * cos(angle) * horizontalRoom - size.width / 2f).roundToInt()
            val y = (height / 2f + radius * sin(angle) * verticalRoom - size.height / 2f).roundToInt()
            if (positions.indices.none { index ->
                    val other = positions[index]
                    val otherSize = sizes[index]
                    x < other.x + otherSize.width + gap && x + size.width + gap > other.x &&
                        y < other.y + otherSize.height + gap && y + size.height + gap > other.y
                }) {
                accepted = CloudTagPosition(x, y)
                break
            }
        }
        positions += accepted ?: return positions
    }
    return positions
}

/** Grow the cloud before resorting to rows for narrow or unusually large accessibility text. */
fun layoutGenreCloud(
    width: Int,
    minimumHeight: Int,
    sizes: List<CloudTagSize>,
    gap: Int,
    edge: Int,
    maximumHeight: Int = Int.MAX_VALUE,
): CloudLayoutResult {
    var height = max(minimumHeight, (sizes.maxOfOrNull { it.height } ?: 0) + edge * 2)
        .coerceAtMost(maximumHeight)
    repeat(6) {
        val positions = packGenreCloud(width, height, sizes, gap, edge)
        if (positions.size == sizes.size) return CloudLayoutResult(positions, height)
        height = (height.toLong() + max(24, minimumHeight / 4)).coerceAtMost(maximumHeight.toLong()).toInt()
    }
    return packGenreRows(width, sizes, gap, edge)
}

fun packGenreRows(width: Int, sizes: List<CloudTagSize>, gap: Int, edge: Int): CloudLayoutResult {
    val rows = mutableListOf<MutableList<Int>>()
    val rowWidths = mutableListOf<Int>()
    val rowHeights = mutableListOf<Int>()
    sizes.forEachIndexed { index, size ->
        if (rows.isEmpty() || rowWidths.last() + gap + size.width > width - edge * 2) {
            rows += mutableListOf(index)
            rowWidths += size.width
            rowHeights += size.height
        } else {
            rows.last() += index
            rowWidths[rowWidths.lastIndex] += gap + size.width
            rowHeights[rowHeights.lastIndex] = max(rowHeights.last(), size.height)
        }
    }
    val positions = MutableList(sizes.size) { CloudTagPosition(0, 0) }
    var y = edge
    rows.forEachIndexed { row, indices ->
        var x = ((width - rowWidths[row]) / 2).coerceAtLeast(edge)
        indices.forEach { index ->
            val size = sizes[index]
            positions[index] = CloudTagPosition(x, y + (rowHeights[row] - size.height) / 2)
            x += size.width + gap
        }
        y += rowHeights[row] + gap
    }
    return CloudLayoutResult(positions, (y - gap + edge).coerceAtLeast(edge * 2))
}
