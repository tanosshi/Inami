package com.tanos.inami.feature.player.expressive

import androidx.compose.ui.geometry.Offset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SeekPicturesTest {

    @Test
    fun `a path keeps to the row the finger is on`() {
        val rows = List(101) { Offset(if (it <= 50) it.toFloat() else 100f - it, if (it <= 50) 0f else 10f) }
        assertEquals(0.3f, closestOnTrail(rows, Offset(30f, 0f)), 0.001f)
        assertEquals(0.33f, closestOnTrail(rows, Offset(30f, 10f), near = 0.3f, reach = 0.03f), 0.031f)
        assertEquals(0.7f, closestOnTrail(rows, Offset(30f, 10f)), 0.001f)
    }

    @Test
    fun `a path always has at least two rows`() {
        listOf(1f, 90f, 400f, 5_000f).forEach { height ->
            val (rows, gap) = trailRows(height, wantedGap = 92f)
            assertTrue(rows in 2..6)
            assertEquals(height, gap * (rows - 1), 0.01f)
        }
    }

    @Test
    fun `dots fit their space and a touch finds its dot`() {
        listOf(24, 48, 96).forEach { count ->
            listOf(364f to 280f, 200f to 500f, 700f to 120f).forEach { (width, height) ->
                val grid = DotGrid.fit(count, width, height)
                assertTrue(grid.cell * grid.columns <= width + 0.01f && grid.cell * grid.rows <= height + 0.01f)
                (0 until count).forEach { index ->
                    assertEquals(index, (grid.fractionAt(grid.center(index)) * count).toInt())
                }
            }
        }
    }

    @Test
    fun `a dot grows only while its part of the song plays`() {
        assertEquals(1f, dotGrowth(0, 10, 0.5f), 0.001f)
        assertEquals(0.5f, dotGrowth(5, 10, 0.55f), 0.001f)
        assertEquals(0f, dotGrowth(6, 10, 0.55f), 0.001f)
    }

    @Test
    fun `the dial never gets crowded`() {
        listOf(20_000L, 200_000L, 600_000L, 3_600_000L).forEach { duration ->
            val (step, long) = dialScale(duration)
            assertTrue(duration / 1000 / step <= 40)
            assertEquals(0, long % step)
        }
    }

    @Test
    fun `turning over the top takes the short way`() {
        val center = Offset(0f, 0f)
        assertEquals(20f, turnBetween(center, Offset(-1.76327f, -10f), Offset(1.76327f, -10f)), 0.1f)
        assertEquals(-20f, turnBetween(center, Offset(1.76327f, -10f), Offset(-1.76327f, -10f)), 0.1f)
    }
}
