package com.tanos.inami.common

import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Test

class CommentDatesTest {

    @Test
    fun everyProviderShapeReadsDayMonthYear() {
        listOf(
            "2026 8 august",
            "2026-08-08T10:15:00Z",
            "2026-08-08",
            "Aug 8, 2026",
            "8 August 2026",
            "2026 August 8",
        ).forEach { raw -> assertEquals(raw, "8 August 2026", CommentDates.display(raw, Locale.ENGLISH)) }
    }

    @Test
    fun relativeAndUnknownTextIsKept() {
        assertEquals("3 days ago", CommentDates.display("3 days ago", Locale.ENGLISH))
        assertEquals("", CommentDates.display("  ", Locale.ENGLISH))
    }
}
