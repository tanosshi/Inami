package com.tanos.inami.network

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class YtDlpVersionsTest {

    @Test
    fun laterDatesAreNewer() {
        assertTrue(YtDlpVersions.isNewer("2026.10.26", "2026.07.15"))
        assertTrue(YtDlpVersions.isNewer("2026.10.26", "2025.12.31"))
        assertFalse(YtDlpVersions.isNewer("2026.07.15", "2026.10.26"))
        assertFalse(YtDlpVersions.isNewer("2026.10.26", "2026.10.26"))
    }

    @Test
    fun buildNumberBeatsPlainDate() {
        assertTrue(YtDlpVersions.isNewer("2026.10.26.1", "2026.10.26"))
        assertFalse(YtDlpVersions.isNewer("2026.10.26", "2026.10.26.1"))
    }

    @Test
    fun unknownInstalledVersionCountsAsOlder() {
        assertTrue(YtDlpVersions.isNewer("2026.10.26", null))
        assertFalse(YtDlpVersions.isNewer(null, "2026.10.26"))
        assertFalse(YtDlpVersions.isNewer("nightly", "2026.10.26"))
    }

    @Test
    fun parseRejectsNonVersions() {
        assertEquals(listOf(2026, 10, 26), YtDlpVersions.parse("2026.10.26"))
        assertNull(YtDlpVersions.parse("2026.10"))
        assertNull(YtDlpVersions.parse("v2026.10.26"))
        assertNull(YtDlpVersions.parse(""))
    }
}
