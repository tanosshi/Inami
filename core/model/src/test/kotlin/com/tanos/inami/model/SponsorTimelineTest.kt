package com.tanos.inami.model

import org.junit.Assert.assertEquals
import org.junit.Test

class SponsorTimelineTest {
    private val timeline = SponsorTimeline(
        videoId = "abc",
        segments = listOf(
            SponsorSegment(0, 20_000, SponsorCategory.MUSIC_OFFTOPIC),
            SponsorSegment(100_000, 110_000, SponsorCategory.SPONSOR),
        ),
    )

    @Test
    fun `a non-music intro moves song time back by its length`() {
        assertEquals(10_000L, timeline.songTimeAt(30_000))
    }

    @Test
    fun `every skipped part before the position is removed`() {
        assertEquals(100_000L, timeline.songTimeAt(130_000))
    }

    @Test
    fun `positions inside a skipped part map to where the music resumes`() {
        assertEquals(0L, timeline.songTimeAt(5_000))
    }
}
