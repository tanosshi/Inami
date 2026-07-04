package com.tanos.inami.feature.shell.settings

import org.junit.Assert.assertEquals
import org.junit.Test

class ProviderReorderLogicTest {

    private val rowHeight = 100f

    @Test
    fun `small drags keep the current slot`() {
        assertEquals(2, computeReorderTarget(2, 0f, rowHeight, 5))
        assertEquals(2, computeReorderTarget(2, 40f, rowHeight, 5))
        assertEquals(2, computeReorderTarget(2, -40f, rowHeight, 5))
    }

    @Test
    fun `dragging past half a row moves one slot`() {
        assertEquals(3, computeReorderTarget(2, 60f, rowHeight, 5))
        assertEquals(1, computeReorderTarget(2, -60f, rowHeight, 5))
    }

    @Test
    fun `long drags move multiple slots`() {
        assertEquals(4, computeReorderTarget(1, 320f, rowHeight, 5))
        assertEquals(0, computeReorderTarget(4, -390f, rowHeight, 5))
    }

    @Test
    fun `targets clamp to the list bounds`() {
        assertEquals(4, computeReorderTarget(3, 900f, rowHeight, 5))
        assertEquals(0, computeReorderTarget(1, -900f, rowHeight, 5))
    }

    @Test
    fun `zero row height is inert`() {
        assertEquals(2, computeReorderTarget(2, 500f, 0f, 5))
    }

    @Test
    fun `empty list is inert`() {
        assertEquals(1, computeReorderTarget(1, 100f, rowHeight, 0))
    }

    @Test
    fun `two-row list swaps and clamps`() {
        assertEquals(1, computeReorderTarget(0, 70f, rowHeight, 2))
        assertEquals(1, computeReorderTarget(0, 700f, rowHeight, 2))
        assertEquals(0, computeReorderTarget(1, -70f, rowHeight, 2))
    }
}
