package com.tanos.inami.data.internal

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TelemetryEventLogTest {

    private val log = TelemetryEventLog()

    @Test
    fun `quick repeats share one row`() {
        repeat(4) { log.add("playerAction", "seek", 1, 1_000L + it * 1_000L) }
        val batch = log.drain(5_000L)
        assertEquals(1, batch.inserted.size)
        val row = batch.inserted.single()
        assertEquals(4, row.count)
        assertEquals(4L, row.value)
        assertEquals(1_000L, row.atMs)
        assertEquals(4_000L, row.lastAtMs)
    }

    @Test
    fun `a pause longer than the repeat gap starts a new row`() {
        log.add("playerAction", "next", 1, 0L)
        log.add("playerAction", "next", 1, TelemetryEventLog.REPEAT_GAP_MS + 1)
        val rows = log.drain(TelemetryEventLog.REPEAT_GAP_MS + 1).inserted
        assertEquals(2, rows.size)
        assertTrue(rows.all { it.count == 1 && it.lastAtMs == 0L })
    }

    @Test
    fun `background lookups merge for the whole window`() {
        repeat(500) { log.add("lyricsProvider", "LRCLIB:hit", 1, it * 1_000L) }
        val row = log.drain(500_000L).inserted.single()
        assertEquals(500, row.count)
    }

    @Test
    fun `duplicated listen rows stay counters only`() {
        log.add("listen", "totalMs", 60_000, 0L)
        log.add("listenHour", "21", 60_000, 0L)
        log.add("listenDay", "Fri", 60_000, 0L)
        log.add("listen", "source:LOCAL", 60_000, 0L)
        val rows = log.drain(1L).inserted
        assertEquals(listOf("source:LOCAL"), rows.map { it.key })
    }

    @Test
    fun `a written merged row is updated instead of inserted again`() {
        log.add("metadataProvider", "deezer:hit", 1, 0L)
        val first = log.drain(10L)
        log.written(first, listOf(42L))
        log.add("metadataProvider", "deezer:hit", 1, 20L)
        val second = log.drain(30L)
        assertTrue(second.inserted.isEmpty())
        assertEquals(42L, second.updated.single().id)
        assertEquals(2, second.updated.single().count)
    }

    @Test
    fun `nothing changed drains empty`() {
        log.add("metadataProvider", "deezer:hit", 1, 0L)
        log.written(log.drain(10L), listOf(7L))
        assertTrue(log.drain(20L).isEmpty)
    }

    @Test
    fun `a failed write is retried on the next drain`() {
        log.add("pageOpen", "Settings", 1, 0L)
        log.failed(log.drain(10L))
        assertEquals(1, log.drain(20L).inserted.size)
    }

    @Test
    fun `a superseded row is still written`() {
        log.add("pageOpen", "Settings", 1, 0L)
        log.add("pageOpen", "Settings", 1, TelemetryEventLog.REPEAT_GAP_MS * 2)
        assertEquals(2, log.drain(TelemetryEventLog.REPEAT_GAP_MS * 2).inserted.size)
    }
}
