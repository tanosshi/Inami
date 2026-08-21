package com.tanos.inami.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DesktopProviderRulesTest {
    @Test
    fun `yt dlp arguments retain quoted values`() {
        assertEquals(
            listOf("--extractor-retries", "3", "--user-agent", "Inami Desktop"),
            parseYtDlpArguments("--extractor-retries 3 --user-agent \"Inami Desktop\""),
        )
    }

    @Test(expected = IllegalArgumentException::class)
    fun `yt dlp arguments reject output path ownership`() {
        parseYtDlpArguments("--output stolen.mp3")
    }

    @Test
    fun `true songs duration matching uses android tolerance`() {
        assertTrue(durationsMatch(180_000, 181_500))
        assertFalse(durationsMatch(180_000, 194_000))
    }
}
