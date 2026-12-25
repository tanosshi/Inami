package com.tanos.inami.designsystem.component

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RevealPositionsTest {
    private fun heightOf(vararg sizes: Int) = revealPositions(sizes, SPACING, IntArray(sizes.size))

    @Test
    fun `children at rest sit like in a spaced column`() {
        val positions = IntArray(3)
        assertEquals(190, revealPositions(intArrayOf(50, 40, 60), SPACING, positions))
        assertArrayEquals(intArrayOf(0, 70, 130), positions)
    }

    @Test
    fun `a collapsed child leaves nothing behind wherever it sits`() {
        assertEquals(heightOf(50, 60), heightOf(0, 50, 60))
        assertEquals(heightOf(50, 60), heightOf(50, 0, 60))
        assertEquals(heightOf(50, 60), heightOf(50, 60, 0))
        assertEquals(heightOf(50, 60), heightOf(50, 0, 0, 60))
    }

    @Test
    fun `shrinking never jumps`() {
        for (place in 0..2) {
            val heights = (100 downTo 0).map { size ->
                heightOf(*IntArray(3) { if (it == place) size else 50 })
            }
            heights.zipWithNext { before, after -> assertTrue("$place: $before to $after", before - after in 0..3) }
        }
    }

    private companion object {
        const val SPACING = 20f
    }
}
