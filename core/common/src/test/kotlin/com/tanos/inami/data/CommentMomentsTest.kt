package com.tanos.inami.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class CommentMomentsTest {

    @Test
    fun `minute and hour forms become milliseconds`() {
        assertEquals(83_000L, commentMomentMs("the hook lands at 1:23"))
        assertEquals(0L, commentMomentMs("0:00 intro"))
        assertEquals(3_723_000L, commentMomentMs("full run 1:02:03"))
        assertEquals(754_000L, commentMomentMs("12:34 chorus"))
    }

    @Test
    fun `text without a valid clock time has no moment`() {
        assertNull(commentMomentMs("no time in here"))
        assertNull(commentMomentMs("59:60 is not a clock"))
        assertNull(commentMomentMs("1:75:00 is not a clock"))
        assertNull(commentMomentMs("track 12:3456"))
    }

    @Test
    fun `only youtube comments take their moment from the text`() {
        val youtube = EnrichedComment("YouTube", "Ana", "solo at 1:23", "")
        assertEquals(83_000L, youtube.withMomentFromText().streamPositionMs)

        val soundCloud = EnrichedComment("SoundCloud", "Ana", "solo at 1:23", "")
        assertNull(soundCloud.withMomentFromText().streamPositionMs)

        val known = EnrichedComment("YouTube", "Ana", "solo at 1:23", "", streamPositionMs = 5_000L)
        assertEquals(5_000L, known.withMomentFromText().streamPositionMs)
    }
}
