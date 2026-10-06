package com.tanos.inami.feature.library.home

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.random.Random

data class CloudTagSize(val width: Int, val height: Int)
data class CloudTagPosition(val x: Int, val y: Int)
data class CloudLayoutResult(val positions: List<CloudTagPosition>, val height: Int)

/**
 * Places tags along an elliptical Archimedean spiral, heaviest first, so the strongest tags
 * sit in the middle and lighter ones fill the gaps around them. The ellipse is stretched to the
 * target aspect ratio so the cloud fills the box instead of forming a circle. Each tag gets a
 * seeded start angle and winding direction: the result looks organic but stays identical for
 * the same input. Returns fewer positions than [sizes] only when a tag cannot fit anywhere.
 */
fun packGenreCloud(
    width: Int,
    targetHeight: Int,
    sizes: List<CloudTagSize>,
    gap: Int,
    edge: Int,
    seed: Long = 0L,
): List<CloudTagPosition> {
    val availableWidth = width - edge * 2
    if (availableWidth <= 0 || sizes.isEmpty()) return emptyList()

    val tallest = sizes.maxOf { it.height }
    val boxHeight = (targetHeight - edge * 2).coerceAtLeast(tallest)
    val stretch = (availableWidth.toFloat() / boxHeight).coerceIn(1f, 4f)
    val pitch = max(2f, sizes.minOf { it.height } / 2f)
    val growth = pitch / (2f * PI.toFloat())
    val maxRadius = (availableWidth + boxHeight * 4).toFloat()
    val centerX = width / 2f
    val random = Random(seed)

    val left = IntArray(sizes.size)
    val top = IntArray(sizes.size)
    val right = IntArray(sizes.size)
    val bottom = IntArray(sizes.size)
    val positions = ArrayList<CloudTagPosition>(sizes.size)

    for ((index, size) in sizes.withIndex()) {
        val phase = random.nextFloat() * 2f * PI.toFloat()
        val direction = if (random.nextBoolean()) 1f else -1f
        var lastHit = -1
        var t = 0f
        var accepted: CloudTagPosition? = null

        while (true) {
            val radius = growth * t
            if (radius > maxRadius) break
            val angle = phase + direction * t
            val x = (centerX + radius * cos(angle) * stretch - size.width / 2f).roundToInt()
            val y = (radius * sin(angle) - size.height / 2f).roundToInt()
            t += (SPIRAL_ARC_PX / (radius * stretch + 1f)).coerceIn(MIN_ANGLE_STEP, MAX_ANGLE_STEP)

            if (x < edge || x + size.width > width - edge) continue

            val r = x + size.width
            val b = y + size.height
            if (lastHit >= 0 && overlaps(x, y, r, b, left[lastHit], top[lastHit], right[lastHit], bottom[lastHit], gap)) {
                continue
            }
            lastHit = -1
            for (other in 0 until index) {
                if (overlaps(x, y, r, b, left[other], top[other], right[other], bottom[other], gap)) {
                    lastHit = other
                    break
                }
            }
            if (lastHit < 0) {
                accepted = CloudTagPosition(x, y)
                left[index] = x
                top[index] = y
                right[index] = r
                bottom[index] = b
                break
            }
        }

        positions += accepted ?: return positions
    }

    var minX = Int.MAX_VALUE
    var maxX = Int.MIN_VALUE
    var minY = Int.MAX_VALUE
    for (i in sizes.indices) {
        minX = min(minX, left[i])
        maxX = max(maxX, right[i])
        minY = min(minY, top[i])
    }
    val shiftX = (width - (maxX - minX)) / 2 - minX
    val shiftY = edge - minY
    return positions.map { CloudTagPosition(it.x + shiftX, it.y + shiftY) }
}

/**
 * Lays out tags as a cloud and reports the height the cloud actually needs.
 * Always returns one position per size; falls back to centred rows if the cloud cannot fit.
 */
fun layoutGenreCloud(
    width: Int,
    targetHeight: Int,
    sizes: List<CloudTagSize>,
    gap: Int,
    edge: Int,
    seed: Long = 0L,
): CloudLayoutResult {
    if (sizes.isEmpty()) return CloudLayoutResult(emptyList(), edge * 2)

    val positions = packGenreCloud(width, targetHeight, sizes, gap, edge, seed)
    if (positions.size == sizes.size) {
        val maxY = positions.indices.maxOf { i -> positions[i].y + sizes[i].height }
        return CloudLayoutResult(positions, maxY + edge)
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

private fun overlaps(
    left: Int,
    top: Int,
    right: Int,
    bottom: Int,
    otherLeft: Int,
    otherTop: Int,
    otherRight: Int,
    otherBottom: Int,
    gap: Int,
): Boolean = left < otherRight + gap && right + gap > otherLeft && top < otherBottom + gap && bottom + gap > otherTop

private const val SPIRAL_ARC_PX = 3f
private const val MIN_ANGLE_STEP = 0.02f
private const val MAX_ANGLE_STEP = 0.5f
