package com.tanos.inami.database

object ListeningHabitsSql {
    const val WINDOW_MINUTES = 120
    const val DECAY_DAYS = 90
    const val EARLY_SKIP_MS = 30_000
    const val LAST_FM_WEIGHT = 0.6
    const val SKIP_WEIGHT = 0.6

    class Moment(val nowSec: String, val offsetSec: String, val nowMinute: String) {
        companion object {
            /** Fixed values, so paged queries keep one stable order between page loads. */
            fun fixed(nowEpochSec: Long, utcOffsetSec: Int): Moment = Moment(
                nowSec = nowEpochSec.toString(),
                offsetSec = utcOffsetSec.toString(),
                nowMinute = (Math.floorMod(nowEpochSec + utcOffsetSec, SECONDS_PER_DAY) / 60).toString(),
            )

            val live: Moment = run {
                val now = "CAST(strftime('%s', 'now') AS INTEGER)"
                val offset = "(CAST(strftime('%s', 'now', 'localtime') AS INTEGER) - $now)"
                Moment(now, offset, minuteOfDay(now, offset))
            }
        }
    }

    fun timeAffinity(songId: String, moment: Moment, skipAware: Boolean): String {
        val local = """
            (SELECT COALESCE(SUM(${kernel(minuteOfDay("h.playedAtSec", moment.offsetSec), moment)} * ${decay("h.playedAtSec", moment)}), 0)
             FROM play_events h
             WHERE h.songId = $songId AND (h.completed = 1 OR h.msPlayed >= $EARLY_SKIP_MS))
        """.trimIndent()
        val lastFmMinute = "((b.bucketStart * 60 + 30 + (${moment.offsetSec}) / 60) % 1440 + 1440) % 1440"
        // Hour buckets hold lifetime counts, so tracks scrobbled lately weigh more than habits from years ago.
        val lastFmRecency = "(0.25 + 0.75 * a.recent180DayPlays / MAX(a.totalScrobbles, 1.0))"
        val lastFm = """
            (SELECT COALESCE(SUM(b.playCount * ${kernel(lastFmMinute, moment)} * $lastFmRecency), 0)
             FROM lastfm_song_links l
             JOIN lastfm_track_buckets b
               ON b.username = l.username AND b.trackKey = l.trackKey AND b.period = '$PERIOD_HOUR'
             JOIN lastfm_track_aggregates a
               ON a.username = l.username AND a.trackKey = l.trackKey
             WHERE l.songId = $songId)
        """.trimIndent()
        val positive = "MAX($local, $lastFm * $LAST_FM_WEIGHT)"
        if (!skipAware) return "($positive)"
        val skips = """
            (SELECT COALESCE(SUM(${kernel(minuteOfDay("s.playedAtSec", moment.offsetSec), moment)} * ${decay("s.playedAtSec", moment)}), 0)
             FROM play_events s
             WHERE s.songId = $songId AND s.completed = 0 AND s.msPlayed < $EARLY_SKIP_MS)
        """.trimIndent()
        return "($positive - $SKIP_WEIGHT * $skips)"
    }

    fun skipRate(songId: String): String = """
        (SELECT CAST(SUM(CASE WHEN r.completed = 0 AND r.msPlayed < $EARLY_SKIP_MS THEN 1 ELSE 0 END) AS REAL) / COUNT(*)
         FROM play_events r WHERE r.songId = $songId)
    """.trimIndent()

    fun skipAwarePlayCount(songId: String): String = """
        (SELECT COALESCE(SUM(CASE WHEN e.completed = 1 THEN 1.0 WHEN e.msPlayed < $EARLY_SKIP_MS THEN -0.5 ELSE 0.0 END), 0)
         FROM play_events e WHERE e.songId = $songId)
    """.trimIndent()

    fun orderBySkipRate(songId: String, ascending: Boolean): String {
        val rate = skipRate(songId)
        return "$rate IS NULL, $rate ${if (ascending) "ASC" else "DESC"}"
    }

    private fun minuteOfDay(epochSec: String, offsetSec: String): String =
        "(((($epochSec) + ($offsetSec)) % $SECONDS_PER_DAY + $SECONDS_PER_DAY) % $SECONDS_PER_DAY) / 60"

    private fun kernel(minute: String, moment: Moment): String {
        val distance = "ABS(($minute) - (${moment.nowMinute}))"
        return "MAX(0.0, 1.0 - MIN($distance, 1440 - $distance) / ${WINDOW_MINUTES}.0)"
    }

    private fun decay(epochSec: String, moment: Moment): String =
        "(1.0 / (1.0 + MAX(0, (${moment.nowSec}) - ($epochSec)) / ${SECONDS_PER_DAY * DECAY_DAYS}.0))"

    const val PERIOD_HOUR = "HOUR"
    private const val SECONDS_PER_DAY = 86_400L
}
