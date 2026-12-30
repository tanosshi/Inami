package com.tanos.inami.feature.library.home.styles

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Dashboard
import androidx.compose.ui.unit.dp
import com.tanos.inami.feature.library.home.HomePart
import com.tanos.inami.model.HomeSection
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class HomeBlockLayoutTest {

    private fun block(section: HomeSection, covers: Int = 0, bars: Int = 0, quote: String? = null, links: Int = 0) = HomeBlock(
        part = HomePart(section),
        title = section.label,
        icon = Icons.Rounded.Dashboard,
        covers = List(covers) { BlockCover("$section-$it", "Song $it", "Artist", null, {}) },
        bars = List(bars) { BlockBar(1f, today = false, longest = false) },
        quote = quote,
        links = List(links) { BlockAction("Link $it", Icons.Rounded.Dashboard) {} },
    )

    /** Every cell of the rectangle is covered exactly once. */
    private fun assertClosed(cells: List<BlockCell>, columns: Int, offset: Int = 0) {
        val rows = cells.maxOf { it.row + it.rows }
        val filled = cells.flatMap { cell ->
            (cell.row until cell.row + cell.rows).flatMap { row -> (cell.column until cell.column + cell.columns).map { row to it } }
        }
        val wanted = (0 until rows).flatMap { row -> (offset until offset + columns).map { row to it } }
        assertEquals(wanted.toSet(), filled.toSet())
        assertEquals(wanted.size, filled.size)
    }

    @Test
    fun `rows are always full, whatever sections are on`() {
        val sizes = listOf(1, 2, 3)
        for (columns in 2..3) {
            for (a in sizes) for (b in sizes) for (c in sizes) for (d in sizes) for (count in 1..4) {
                val spans = listOf(a, b, c, d).take(count)
                val rows = packRows(spans, columns)
                rows.forEach { row -> assertEquals("$spans on $columns", columns, row.sumOf { it.value }) }
                assertEquals(spans.indices.toList(), rows.flatten().map { it.index })
            }
        }
        assertTrue(packRows(emptyList(), 3).isEmpty())
    }

    @Test
    fun `cover mosaics have no holes for any number of covers`() {
        for (count in 1..MosaicSize) for (mirrored in listOf(false, true)) for (lead in listOf(false, true)) {
            val cells = mosaicCells(count, mirrored, lead)
            assertEquals(count, cells.size)
            assertClosed(cells, columns = 3)
        }
    }

    @Test
    fun `neighbours never share a colour`() {
        val blocks = HomeSection.entries.map { section ->
            when (section) {
                HomeSection.YOUR_WEEK -> block(section, bars = 7)
                HomeSection.LINE_FOR_TODAY -> block(section, quote = "A line")
                else -> block(section, covers = 4)
            }
        }
        for (shift in blocks.indices) {
            val tones = blockTones(blocks.drop(shift) + blocks.take(shift))
            assertEquals(blocks.size, tones.size)
            tones.windowed(3).forEach { assertEquals("$tones", 3, it.toSet().size) }
        }
    }

    @Test
    fun `large text and narrow screens get fewer columns`() {
        assertEquals(2, columnCount(380.dp, 1f))
        assertEquals(1, columnCount(320.dp, 1f))
        assertEquals(1, columnCount(380.dp, 2f))
        assertEquals(4, columnCount(1200.dp, 1f))
    }
}
