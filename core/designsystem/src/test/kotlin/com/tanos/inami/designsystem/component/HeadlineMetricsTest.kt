package com.tanos.inami.designsystem.component

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class HeadlineMetricsTest {

    private fun metrics(vararg labels: Int, viewport: Int = 360) =
        headlineMetrics(labels.toList(), padding = 11, margin = 16, viewport = viewport)

    @Test
    fun `names that fit never scroll`() {
        val metrics = metrics(120, 140)
        assertEquals(360, metrics.contentWidth)
        assertEquals(0, metrics.scrollAt(1f))
    }

    @Test
    fun `every name can reach the start edge`() {
        val metrics = metrics(120, 140, 150, 190)
        val furthest = metrics.contentWidth - 360
        metrics.starts.forEachIndexed { index, start ->
            assertEquals(metrics.starts[0], start - metrics.scrollAt(index.toFloat()))
            assertTrue(metrics.scrollAt(index.toFloat()) <= furthest)
        }
    }

    @Test
    fun `halfway through a swipe lies halfway between two names`() {
        val metrics = metrics(120, 140, 150, 190)
        assertEquals((metrics.scrollAt(1f) + metrics.scrollAt(2f)) / 2, metrics.scrollAt(1.5f))
    }

    @Test
    fun `a name wider than the screen is cut to it`() {
        val metrics = metrics(600, 140, viewport = 320)
        assertEquals(320 - 16 * 2 + 11 * 2, metrics.widths[0])
    }
}
