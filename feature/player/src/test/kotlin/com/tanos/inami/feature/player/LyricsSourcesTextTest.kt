package com.tanos.inami.feature.player

import com.tanos.inami.model.LyricsSourceAttempt
import com.tanos.inami.model.LyricsSourceReport
import com.tanos.inami.model.LyricsSourceState
import org.junit.Assert.assertEquals
import org.junit.Test

class LyricsSourcesTextTest {
    private val nothing = LyricsSourceAttempt("LRCLIB", matched = false, accuracyPercent = 0)
    private val checking = nothing.copy(source = "Musixmatch", state = LyricsSourceState.CHECKING)
    private val silent = nothing.copy(source = "Unison", state = LyricsSourceState.NO_ANSWER)

    @Test
    fun `there is something to read before anything was found`() {
        val none: LyricsSourceReport? = null
        assertEquals("Looking for lyrics", none.headline())
        assertEquals("Checking this phone first", none.explanation())
        val running = LyricsSourceReport(listOf(nothing, checking), chosen = null, searching = true)
        assertEquals("1 of 2 sources checked", running.explanation())
        assertEquals(listOf("Nothing found", "Checking…"), running.sourceRows().map { it.outcome(inUse = false) })
    }

    @Test
    fun `a source that stayed silent is not called empty`() {
        val report = LyricsSourceReport(listOf(nothing, silent), chosen = null)
        assertEquals("No lyrics so far", report.headline())
        assertEquals("Didn't answer", silent.outcome(inUse = false))
        assertEquals("No lyrics found", LyricsSourceReport(listOf(nothing), chosen = null).headline())
    }

    @Test
    fun `lyrics saved earlier get a row of their own`() {
        val rows = LyricsSourceReport(listOf(nothing), chosen = "Saved earlier").sourceRows()
        assertEquals(listOf("Saved earlier", "LRCLIB"), rows.map { it.source })
    }
}
