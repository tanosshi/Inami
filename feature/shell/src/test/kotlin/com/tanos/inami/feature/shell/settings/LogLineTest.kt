package com.tanos.inami.feature.shell.settings

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LogLineTest {
    @Test
    fun `a logcat line splits into its parts`() {
        val line = parseLogLine("12-30 14:02:11.482 W/Audio Track( 812): buffer: underrun")
        assertEquals("14:02:11", line.time)
        assertEquals("Audio Track", line.tag)
        assertEquals("buffer: underrun", line.message)
        assertTrue(line.isProblem)
        assertTrue(line.epochMs!! <= System.currentTimeMillis() + 86_400_000L)
    }

    @Test
    fun `a line in another shape stays whole`() {
        val line = parseLogLine("--------- beginning of main")
        assertEquals("--------- beginning of main", line.message)
        assertNull(line.level)
    }

    @Test
    fun `words match the tag too and old lines drop out`() {
        val lines = listOf(
            LogLine("", "Player", 'E', "stopped", epochMs = 100),
            LogLine("", "Player", 'I', "started", epochMs = 300),
            LogLine("", "Scan", 'E', "done", epochMs = 300),
        )
        val found = lines.matching(" player ", sinceEpochMs = 200)
        assertEquals(listOf(lines[1]), found.all)
        assertTrue(found.problems.isEmpty())
        assertEquals(2, lines.matching("", null).problems.size)
    }
}
