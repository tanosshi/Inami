package com.tanos.inami.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SpeedTagTest {

    @Test
    fun `recognises bracketed and dashed speed tags`() {
        listOf(
            "Song (sped up)",
            "Song (Sped Up)",
            "Song (speed up)",
            "Song (slowed)",
            "Song (slowed + reverb)",
            "Song (nightcore)",
            "Song [Nightcore]",
            "Song (but slower)",
            "Song (even slower)",
            "Song - Slowed",
            "Song - Sped Up",
            "Song – slowed + reverb",
        ).forEach { assertTrue(it, it.hasSpeedTag()) }
    }

    @Test
    fun `leaves ordinary titles alone`() {
        listOf(
            "Slow Dancing in the Dark",
            "Faster Than Light",
            "Song (with Artist)",
            "Song (Music Video)",
            "Nightcrawler - Live",
        ).forEach { assertFalse(it, it.hasSpeedTag()) }
    }

    @Test
    fun `catalog title regains the original speed tag`() {
        assertEquals("Song (sped up)", "Song".withSpeedTagsFrom("Song (sped up) (Music Video)"))
        assertEquals("Song - Slowed", "Song".withSpeedTagsFrom("Song - Slowed"))
        assertEquals("Song (even slower)", "Song".withSpeedTagsFrom("Song (even slower)"))
        assertEquals("Song (Nightcore)", "Song (Nightcore)".withSpeedTagsFrom("Song (nightcore)"))
        assertEquals("Song", "Song".withSpeedTagsFrom("Song (Official Video)"))
    }

    @Test
    fun `quick filter keeps speed tags and drops upload labels`() {
        assertEquals("Song (sped up)", "Song (sped up) (Official Music Video)".withoutUploadLabels())
        assertEquals("Song - Slowed", "Song - Slowed".withoutUploadLabels())
    }
}
