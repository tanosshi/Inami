package com.tanos.inami.feature.shell.settings.help

import com.tanos.inami.common.diagnostics.CrashKind
import com.tanos.inami.common.diagnostics.CrashReport
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AppLogTest {
    private val crash = CrashReport("1.txt", CrashKind.CRASH, 0L, "IllegalStateException", "stack trace")
    private val parts = ReportParts("Inami 1.0.0 · Android 16", listOf(crash), List(500) { "line $it" })

    @Test
    fun `a report never carries sign-ins or addresses`() {
        val line = "refresh for someone@example.com with access_token=abc123secret".withoutPrivateBits()
        assertFalse(line, "someone@example.com" in line)
        assertFalse(line, "abc123secret" in line)
    }

    @Test
    fun `the whole report has every part in reading order`() {
        val text = reportText("It stopped", parts, withCrashes = true, withLog = true)
        val places = listOf("Inami 1.0.0", "It stopped", "stack trace", "line 0\n", "line 499").map(text::indexOf)
        assertTrue("$places", places.all { it >= 0 })
        assertEquals(places.sorted(), places)
    }

    @Test
    fun `parts that were unticked stay out`() {
        val text = reportText("It stopped", parts, withCrashes = false, withLog = false)
        assertEquals("Inami 1.0.0 · Android 16\n\nIt stopped", text)
    }

    @Test
    fun `a short report keeps the crash and the end of the log`() {
        val text = reportText("It stopped", parts, withCrashes = true, withLog = true, limit = 600)
        assertTrue("${text.length}", text.length <= 600)
        assertTrue("stack trace" in text)
        assertTrue(text.endsWith("line 499"))
        assertFalse("line 0\n" in text)
    }

    @Test
    fun `the link to GitHub stays short enough to open`() {
        val long = issueUrl("Songs stop & skip\n" + "ä".repeat(2_000), "Inami 1.0.0")
        assertTrue("${long.length}", long.length <= 6_000)
        assertTrue(long, "title=Songs%20stop%20%26%20skip&" in long)
        assertTrue(issueUrl("", "Inami 1.0.0").endsWith("%0A%0A"))
    }
}
