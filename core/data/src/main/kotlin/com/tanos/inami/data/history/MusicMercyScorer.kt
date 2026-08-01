package com.tanos.inami.data.history

import com.tanos.inami.data.MusicMercyResult
import com.tanos.inami.database.LastFmTrackAggregateEntity
import com.tanos.inami.database.LocalTrackActivityRow
import com.tanos.inami.database.MusicMercyFeedbackEntity
import kotlin.math.ln1p

object MusicMercyScorer {
    const val DORMANCY_DAYS = 90L
    private const val SECONDS_PER_DAY = 86_400L
    private const val RECENT_DISPLAY_DAYS = 30L

    fun evaluate(
        aggregate: LastFmTrackAggregateEntity,
        local: LocalTrackActivityRow?,
        feedback: MusicMercyFeedbackEntity?,
        nowEpochSec: Long,
    ): MercyEvaluation {
        if (aggregate.displayTitle.isBlank() || aggregate.displayArtist.isBlank()) return MercyEvaluation.Rejected("missing identity")
        if (feedback?.blocked == true) return MercyEvaluation.Rejected("blocked")
        if ((feedback?.dismissedUntilEpochSec ?: 0L) > nowEpochSec) return MercyEvaluation.Rejected("dismissed")
        val minimumPlays = if (aggregate.lovedEver) 2L else 3L
        if (aggregate.totalScrobbles < minimumPlays) return MercyEvaluation.Rejected("too few scrobbles")
        if (aggregate.activeDayCount < 2) return MercyEvaluation.Rejected("too few active days")
        if (local != null && local.lastPlayedEpochSec > aggregate.lastScrobbleEpochSec) {
            return MercyEvaluation.Rejected("played locally after Last.fm history")
        }
        val effectiveLastPlayed = maxOf(aggregate.lastScrobbleEpochSec, local?.lastPlayedEpochSec ?: 0L)
        val dormantDays = (nowEpochSec - effectiveLastPlayed).coerceAtLeast(0L) / SECONDS_PER_DAY
        if (dormantDays < DORMANCY_DAYS) return MercyEvaluation.Rejected("not dormant")

        val historicalStrength = normalized(ln1p(aggregate.totalScrobbles.toDouble()) / ln1p(50.0))
        val gapRegularity = if (aggregate.medianActiveGapDays <= 0.0) 0.5 else normalized(1.0 - aggregate.medianActiveGapDays / 30.0)
        val regularity = normalized(
            normalized(aggregate.activeDayCount / 12.0) * 0.5 +
                normalized(aggregate.activeMonthCount / 6.0) * 0.3 +
                gapRegularity * 0.2,
        )
        val dormancy = normalized(0.3 + (dormantDays - DORMANCY_DAYS) / 270.0 * 0.7)
        val listeningDrop = if (aggregate.peak90DayPlays <= 0) {
            0.0
        } else {
            normalized(1.0 - aggregate.recent90DayPlays / aggregate.peak90DayPlays.toDouble())
        }
        val lovedSignal = if (aggregate.lovedEver) 1.0 else normalized(aggregate.totalScrobbles / 20.0)
        val skipPenalty = normalized((local?.skippedPlays ?: 0) / 5.0) * 0.15
        val recentDisplayPenalty = feedback?.lastShownEpochSec?.let { shown ->
            if (nowEpochSec - shown < RECENT_DISPLAY_DAYS * SECONDS_PER_DAY) 0.20 else 0.0
        } ?: 0.0
        val unavailablePenalty = if (local?.unavailable == true) 0.10 else 0.0
        val penalties = skipPenalty + recentDisplayPenalty + unavailablePenalty
        val raw = historicalStrength * 0.30 +
            regularity * 0.25 +
            dormancy * 0.20 +
            listeningDrop * 0.15 +
            lovedSignal * 0.10
        return MercyEvaluation.Eligible(
            MusicMercyResult(
                trackKey = aggregate.trackKey,
                title = aggregate.displayTitle,
                artist = aggregate.displayArtist,
                album = aggregate.displayAlbum,
                confidence = normalized(raw - penalties) * 100.0,
                lastPlayedEpochSec = effectiveLastPlayed,
                totalScrobbles = aggregate.totalScrobbles,
                historicalStrength = historicalStrength,
                regularity = regularity,
                dormancy = dormancy,
                listeningDrop = listeningDrop,
                lovedSignal = lovedSignal,
                penalties = penalties,
                localSongId = local?.songId,
                localUnavailable = local?.unavailable ?: true,
            ),
        )
    }

    private fun normalized(value: Double): Double = value.coerceIn(0.0, 1.0)
}

sealed interface MercyEvaluation {
    data class Eligible(val result: MusicMercyResult) : MercyEvaluation
    data class Rejected(val reason: String) : MercyEvaluation
}
