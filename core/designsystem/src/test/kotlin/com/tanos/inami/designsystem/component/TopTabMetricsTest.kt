package com.tanos.inami.designsystem.component

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TopTabMetricsTest {
    private fun metrics(labels: List<Int>, viewport: Int, maxGroupWidth: Int = 10_000) = topTabMetrics(
        labelWidths = labels,
        padding = 32,
        iconWidth = 28,
        minWidth = 48,
        gap = 2,
        margin = 16,
        viewport = viewport,
        maxGroupWidth = maxGroupWidth,
    )

    @Test
    fun `two tabs span the row and have room for icons`() {
        val tabs = metrics(listOf(40, 51), viewport = 360)
        assertTrue(tabs.showsIcons)
        assertEquals(360, tabs.contentWidth)
        assertEquals(16, tabs.starts.first())
        assertEquals(360 - 16, tabs.starts.last() + tabs.widths.last())
        assertEquals(tabs.starts[0] + tabs.widths[0] + 2, tabs.starts[1])
    }

    @Test
    fun `tabs that don't fit drop their icons and scroll`() {
        val tabs = metrics(listOf(42, 44, 50, 44, 58), viewport = 360)
        assertFalse(tabs.showsIcons)
        assertArrayEquals(intArrayOf(74, 76, 82, 76, 90), tabs.widths)
        assertEquals(398 + 8 + 32, tabs.contentWidth)
    }

    @Test
    fun `a wide window centres the group instead of stretching it`() {
        val tabs = metrics(listOf(40, 40), viewport = 1_000, maxGroupWidth = 600)
        assertEquals(600, tabs.widths.sum() + 2)
        assertEquals(200, tabs.starts.first())
    }
}
