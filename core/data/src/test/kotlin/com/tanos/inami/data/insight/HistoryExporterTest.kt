package com.tanos.inami.data.insight

import com.tanos.inami.database.HistoryExportRow
import java.time.ZoneOffset
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class HistoryExporterTest {
    @Test
    fun `commas quotes and line breaks stay inside their own column`() = runTest {
        val out = StringBuilder()
        val rows = listOf(row(1).copy(title = "Hello, \"World\"", artist = "A\nB", album = null))
        assertEquals(1, writeHistory(out, ZoneOffset.UTC) { _, _ -> rows })
        assertEquals("1970-01-01T00:00:01Z,\"Hello, \"\"World\"\"\",\"A\nB\",,61,200,yes,", out.split("\r\n")[1])
    }

    @Test
    fun `a long history is written page by page without a gap`() = runTest {
        val all = (1L..2_500L).map(::row)
        val out = StringBuilder()
        val written = writeHistory(out, ZoneOffset.UTC) { after, limit -> all.filter { it.id > after }.take(limit) }
        assertEquals(2_500, written)
        val lines = out.trimEnd().split("\r\n").drop(1)
        assertEquals(all.map { "Song ${it.id}" }, lines.map { it.split(",")[1] })
    }

    @Test
    fun `an empty history still has its column names`() = runTest {
        val out = StringBuilder()
        assertEquals(0, writeHistory(out, ZoneOffset.UTC) { _, _ -> emptyList() })
        assertTrue(out.contains("played_at,title,artist"))
    }

    private fun row(id: Long) = HistoryExportRow(id, id, "Song $id", "Artist", "Album", 61_000, 200_000, true, null)
}
