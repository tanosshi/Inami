package com.tanos.inami.feature.library.home

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class GenreCloudLayoutTest {

    @Test
    fun packGenreCloud_placesAll30TagsInOrganicCloudForm() {
        val sizes = List(30) { index ->
            CloudTagSize(width = 50 + (30 - index) * 2, height = 20 + (30 - index) / 3)
        }
        val containerWidth = 360
        val targetHeight = 220
        val gap = 6
        val edge = 10

        val result = layoutGenreCloud(
            width = containerWidth,
            targetHeight = targetHeight,
            sizes = sizes,
            gap = gap,
            edge = edge,
        )

        assertEquals(sizes.size, result.positions.size)

        val tag0Pos = result.positions[0]
        val tag0CenterX = tag0Pos.x + sizes[0].width / 2f
        assertEquals(180f, tag0CenterX, 40f)

        for (i in result.positions.indices) {
            val posA = result.positions[i]
            val sizeA = sizes[i]
            assertTrue("Tag $i left edge within bounds", posA.x >= edge)
            assertTrue("Tag $i right edge within bounds", posA.x + sizeA.width <= containerWidth - edge)

            for (j in i + 1 until result.positions.size) {
                val posB = result.positions[j]
                val sizeB = sizes[j]
                val overlaps = posA.x < posB.x + sizeB.width + gap &&
                    posA.x + sizeA.width + gap > posB.x &&
                    posA.y < posB.y + sizeB.height + gap &&
                    posA.y + sizeA.height + gap > posB.y
                assertTrue("Tags $i and $j should not overlap", !overlaps)
            }
        }

        val yCoords = result.positions.map { it.y }
        val uniqueYCoords = yCoords.distinct().size
        assertTrue("Cloud layout should have varied Y coordinates ($uniqueYCoords unique out of 30)", uniqueYCoords > 15)

        val xCenters = result.positions.indices.map { result.positions[it].x + sizes[it].width / 2f }
        val leftTags = xCenters.count { it < 130 }
        val middleTags = xCenters.count { it in 130.0..230.0 }
        val rightTags = xCenters.count { it > 230 }

        assertTrue("Should have tags on left side ($leftTags)", leftTags > 0)
        assertTrue("Should have tags in middle ($middleTags)", middleTags > 0)
        assertTrue("Should have tags on right side ($rightTags)", rightTags > 0)
    }

    @Test
    fun layoutGenreCloud_alwaysGuaranteesPositionCountMatchesSizes() {
        val sizes = List(40) { CloudTagSize(100 + (it % 5) * 20, 30) }
        val result = layoutGenreCloud(width = 300, targetHeight = 150, sizes = sizes, gap = 5, edge = 10)

        assertEquals(sizes.size, result.positions.size)
    }

    @Test
    fun layoutGenreCloud_large32TagCloudStaysCloudAndIsDeterministic() {
        val sizes = List(32) { index -> CloudTagSize(width = 60 + (index * 37) % 140, height = 48 - index) }
        val first = layoutGenreCloud(width = 1000, targetHeight = 800, sizes = sizes, gap = 15, edge = 24, seed = 42L)
        val second = layoutGenreCloud(width = 1000, targetHeight = 800, sizes = sizes, gap = 15, edge = 24, seed = 42L)

        assertEquals(first, second)
        val rowsFallback = packGenreRows(1000, sizes, 15, 24)
        assertTrue("Large cloud must not fall back to rows", first.positions != rowsFallback.positions)
        assertTrue(first.positions.map { it.y }.distinct().size > 20)
    }

    @Test
    fun layoutGenreCloud_handlesEmptySizes() {
        val result = layoutGenreCloud(360, 200, emptyList(), gap = 5, edge = 10)
        assertEquals(0, result.positions.size)
        assertTrue(result.height >= 20)
    }
}
