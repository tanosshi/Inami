package com.tanos.inami.data.recap

import com.tanos.inami.database.RecapPlaySpanRow
import org.junit.Assert.assertEquals
import org.junit.Test

class RecapScrobbleTimeTest {

    private val from = 1_000_000L
    private val to = 2_000_000L

    @Test
    fun gapsBetweenScrobblesBecomeListeningTime() {
        val result = estimateElsewhere(longArrayOf(from, from + 200, from + 400), emptyList(), from, to)
        assertEquals((200 + 200 + SCROBBLE_UNSURE_SEC) * 1000L, result.ms)
        assertEquals(3, result.scrobbles)
        assertEquals(1, result.unsure)
    }

    @Test
    fun pausesAndDuplicatesGetTheFlatLength() {
        val result = estimateElsewhere(longArrayOf(from, from + 5, from + 5_000, from + 5_180), emptyList(), from, to)
        val expected = SCROBBLE_UNSURE_SEC + SCROBBLE_UNSURE_SEC + 180 + SCROBBLE_UNSURE_SEC
        assertEquals(expected * 1000L, result.ms)
        assertEquals(3, result.unsure)
    }

    @Test
    fun scrobblesMadeByThisPhoneAreSkipped() {
        val plays = listOf(RecapPlaySpanRow(startSec = from + 200, msPlayed = 180_000L))
        val result = estimateElsewhere(longArrayOf(from, from + 200, from + 380), plays, from, to)
        assertEquals(2, result.scrobbles)
        assertEquals((200 + SCROBBLE_UNSURE_SEC) * 1000L, result.ms)
    }

    @Test
    fun phonePlayWithoutScrobbleEndsTheGap() {
        val plays = listOf(RecapPlaySpanRow(startSec = from + 150, msPlayed = 600_000L))
        val result = estimateElsewhere(longArrayOf(from, from + 900), plays, from, to)
        assertEquals((150 + SCROBBLE_UNSURE_SEC) * 1000L, result.ms)
    }

    @Test
    fun onlyTheYearCountsButTheNextYearClosesTheLastGap() {
        val result = estimateElsewhere(longArrayOf(from - 100, to - 240, to + 60), emptyList(), from, to)
        assertEquals(1, result.scrobbles)
        assertEquals(300 * 1000L, result.ms)
        assertEquals(0, result.unsure)
    }
}
