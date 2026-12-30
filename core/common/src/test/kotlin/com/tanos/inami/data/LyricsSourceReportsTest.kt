package com.tanos.inami.data

import com.tanos.inami.model.LyricsSourceAttempt
import com.tanos.inami.model.LyricsSourceReport
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LyricsSourceReportsTest {
    private val reports = LyricsSourceReports()
    private val found = LyricsSourceReport(listOf(LyricsSourceAttempt("LRCLIB", matched = true, accuracyPercent = 100)), chosen = "LRCLIB")

    @Test
    fun `preloading the next song leaves the report of the playing one`() = runBlocking {
        reports.publish(1, found)
        reports.started(2)
        assertEquals(found, reports.observe(1).first())
        assertTrue(reports.observe(2).first()!!.searching)
    }

    @Test
    fun `a new search keeps what is known and a stopped one stops searching`() = runBlocking {
        reports.publish(1, found)
        reports.started(1)
        assertEquals(found.copy(searching = true), reports.observe(1).first())
        reports.finished(1)
        assertFalse(reports.observe(1).first()!!.searching)
    }

    @Test
    fun `only the latest songs are kept`() = runBlocking {
        (1L..13L).forEach { reports.publish(it, found) }
        assertNull(reports.observe(1).first())
        assertEquals(found, reports.observe(13).first())
    }
}
