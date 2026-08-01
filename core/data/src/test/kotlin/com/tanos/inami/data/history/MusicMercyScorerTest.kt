package com.tanos.inami.data.history

import com.tanos.inami.database.LastFmTrackAggregateEntity
import com.tanos.inami.database.LocalTrackActivityRow
import com.tanos.inami.database.MusicMercyFeedbackEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MusicMercyScorerTest {

    @Test
    fun scoreUsesDocumentedBoundedWeightedFormula() {
        val evaluation = MusicMercyScorer.evaluate(
            aggregate = aggregate(),
            local = null,
            feedback = null,
            nowEpochSec = NOW,
        ) as MercyEvaluation.Eligible
        val result = evaluation.result
        val expected = (
            result.historicalStrength * 0.30 +
                result.regularity * 0.25 +
                result.dormancy * 0.20 +
                result.listeningDrop * 0.15 +
                result.lovedSignal * 0.10 -
                result.penalties
            ).coerceIn(0.0, 1.0) * 100.0

        assertEquals(expected, result.confidence, 0.0001)
        assertTrue(result.confidence in 0.0..100.0)
        assertEquals(1.0, result.listeningDrop, 0.0)
        assertEquals(1.0, result.lovedSignal, 0.0)
    }

    @Test
    fun recentLocalPlayRejectsFalseDormantCandidate() {
        val evaluation = MusicMercyScorer.evaluate(
            aggregate = aggregate(),
            local = local(lastPlayed = NOW - 10L * DAY),
            feedback = null,
            nowEpochSec = NOW,
        )

        assertEquals("played locally after Last.fm history", (evaluation as MercyEvaluation.Rejected).reason)
    }

    @Test
    fun minimumEligibilityRejectsAccidentalAndRecentPlays() {
        assertEquals(
            "too few scrobbles",
            (MusicMercyScorer.evaluate(aggregate(total = 1), null, null, NOW) as MercyEvaluation.Rejected).reason,
        )
        assertEquals(
            "not dormant",
            (
                MusicMercyScorer.evaluate(
                    aggregate(lastPlayed = NOW - 89L * DAY),
                    null,
                    null,
                    NOW,
                ) as MercyEvaluation.Rejected
                ).reason,
        )
    }

    @Test
    fun blockAndFutureDismissalRejectCandidate() {
        assertEquals(
            "blocked",
            (
                MusicMercyScorer.evaluate(
                    aggregate(),
                    null,
                    feedback(blocked = true),
                    NOW,
                ) as MercyEvaluation.Rejected
                ).reason,
        )
        assertEquals(
            "dismissed",
            (
                MusicMercyScorer.evaluate(
                    aggregate(),
                    null,
                    feedback(dismissedUntil = NOW + DAY),
                    NOW,
                ) as MercyEvaluation.Rejected
                ).reason,
        )
    }

    @Test
    fun skipsRecentDisplayAndUnavailableLocalMatchApplyPenalties() {
        val result = MusicMercyScorer.evaluate(
            aggregate = aggregate(),
            local = local(lastPlayed = NOW - 500L * DAY, skipped = 5, unavailable = true),
            feedback = feedback(lastShown = NOW - DAY),
            nowEpochSec = NOW,
        ) as MercyEvaluation.Eligible

        assertEquals(0.45, result.result.penalties, 0.0001)
    }

    private fun aggregate(
        total: Long = 20,
        lastPlayed: Long = NOW - 120L * DAY,
    ) = LastFmTrackAggregateEntity(
        username = "listener",
        trackKey = "track",
        artistKey = "artist",
        displayTitle = "Song",
        displayArtist = "Artist",
        displayAlbum = "Album",
        trackMbid = null,
        artistMbid = null,
        totalScrobbles = total,
        firstScrobbleEpochSec = NOW - 500L * DAY,
        lastScrobbleEpochSec = lastPlayed,
        lovedEver = true,
        activeDayCount = 12,
        activeWeekCount = 10,
        activeMonthCount = 6,
        peak30DayPlays = 12,
        peak90DayPlays = 20,
        medianActiveGapDays = 7.0,
        recent90DayPlays = 0,
        recent180DayPlays = 0,
        aggregateVersion = 1,
    )

    private fun local(lastPlayed: Long, skipped: Int = 0, unavailable: Boolean = false) = LocalTrackActivityRow(
        songId = 1,
        title = "Song",
        artist = "Artist",
        album = "Album",
        lastPlayedEpochSec = lastPlayed,
        completedPlays = 1,
        skippedPlays = skipped,
        unavailable = unavailable,
    )

    private fun feedback(
        blocked: Boolean = false,
        dismissedUntil: Long? = null,
        lastShown: Long? = null,
    ) = MusicMercyFeedbackEntity(
        username = "listener",
        trackKey = "track",
        blocked = blocked,
        dismissedUntilEpochSec = dismissedUntil,
        lastShownEpochSec = lastShown,
        dismissalCount = 0,
    )

    private companion object {
        const val DAY = 86_400L
        const val NOW = 2_000_000_000L
    }
}
