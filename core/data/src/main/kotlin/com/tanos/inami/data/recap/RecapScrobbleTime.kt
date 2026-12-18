package com.tanos.inami.data.recap

import com.tanos.inami.data.history.LastFmHistoryArchive
import com.tanos.inami.data.history.LastFmSongLinker
import com.tanos.inami.database.LastFmHistoryDao
import com.tanos.inami.database.RecapInsightsDao
import com.tanos.inami.database.RecapPlaySpanRow
import com.tanos.inami.model.RecapElsewhere
import java.time.LocalDate
import java.time.ZoneId
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException

/**
 * Reads the year's scrobbles from the on-device Last.fm archive and estimates time spent listening in other
 * players. Without a downloaded history there is nothing to read, and the recap shows phone time only.
 */
@Singleton
internal class RecapScrobbleTime @Inject constructor(
    private val linker: LastFmSongLinker,
    private val historyDao: LastFmHistoryDao,
    private val archive: LastFmHistoryArchive,
    private val insights: RecapInsightsDao,
) {
    suspend fun elsewhere(year: Int, zone: ZoneId): RecapElsewhere? = try {
        read(year, zone)
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (_: Exception) {
        null
    }

    private suspend fun read(year: Int, zone: ZoneId): RecapElsewhere? {
        val username = linker.activeAccount() ?: return null
        val fromSec = LocalDate.of(year, 1, 1).atStartOfDay(zone).toEpochSecond()
        val toSec = LocalDate.of(year + 1, 1, 1).atStartOfDay(zone).toEpochSecond()
        // The year's last scrobble is measured against the first one after midnight, so read a little past it.
        val readToSec = toSec + SCROBBLE_MAX_GAP_SEC
        val byKey = HashMap<String, Long>()
        historyDao.chunks(username)
            .filter { it.maximumTimestampEpochSec >= fromSec && it.minimumTimestampEpochSec <= readToSec }
            .forEach { chunk ->
                archive.forEachRecord(username, chunk) { record ->
                    if (record.timestampEpochSec in fromSec..readToSec) byKey[record.eventKey] = record.timestampEpochSec
                }
            }
        historyDao.stagedScrobblesBetween(username, fromSec, readToSec)
            .forEach { byKey[it.eventKey] = it.timestampEpochSec }
        if (byKey.isEmpty()) return null
        val scrobbles = byKey.values.toLongArray().apply { sort() }
        val plays = insights.playSpans(fromSec - PLAY_LOOKBACK_SEC, readToSec)
        return estimateElsewhere(scrobbles, plays, fromSec, toSec).takeIf { it.scrobbles > 0 }
    }

    private companion object {
        const val PLAY_LOOKBACK_SEC = 3_600L
    }
}

internal const val SCROBBLE_MIN_GAP_SEC = 30L
internal const val SCROBBLE_MAX_GAP_SEC = 10 * 60L
internal const val SCROBBLE_UNSURE_SEC = 2 * 60L

/** A phone play's own scrobble can land a little before its logged start when clocks drift between devices. */
internal const val SCROBBLE_PLAY_SLACK_SEC = 30L

/**
 * Last.fm stores when a track started, not how long it ran, so each scrobble lasts until the next listen starts.
 * Crossfade and seeking skew single gaps, but measured start to start the errors cancel over a session. Gaps under
 * [SCROBBLE_MIN_GAP_SEC] (duplicates) or over [SCROBBLE_MAX_GAP_SEC] (pauses, sleep) and the final scrobble get a
 * flat [SCROBBLE_UNSURE_SEC]. A scrobble inside a play on this phone is that play, already measured, so it is
 * skipped; the next phone play also ends the gap, for when this phone listens without scrobbling.
 *
 * [scrobbles] and [plays] must be sorted by start. Only scrobbles in `[fromSec, toSec)` count; later ones only
 * close the last gap.
 */
internal fun estimateElsewhere(
    scrobbles: LongArray,
    plays: List<RecapPlaySpanRow>,
    fromSec: Long,
    toSec: Long,
): RecapElsewhere {
    val coveredFrom = LongArray(plays.size)
    val coveredTo = LongArray(plays.size)
    var spans = 0
    plays.forEach { play ->
        val start = play.startSec - SCROBBLE_PLAY_SLACK_SEC
        val end = play.startSec + (play.msPlayed.coerceAtLeast(0L) + 999L) / 1000L
        if (spans > 0 && start <= coveredTo[spans - 1]) {
            coveredTo[spans - 1] = maxOf(coveredTo[spans - 1], end)
        } else {
            coveredFrom[spans] = start
            coveredTo[spans] = end
            spans++
        }
    }

    var totalSec = 0L
    var counted = 0
    var unsure = 0
    var span = 0
    var nextPlay = 0
    for (index in scrobbles.indices) {
        val at = scrobbles[index]
        if (at < fromSec) continue
        if (at >= toSec) break
        while (span < spans && coveredTo[span] <= at) span++
        if (span < spans && coveredFrom[span] <= at) continue
        while (nextPlay < plays.size && plays[nextPlay].startSec <= at) nextPlay++
        val nextScrobble = if (index + 1 < scrobbles.size) scrobbles[index + 1] else Long.MAX_VALUE
        val nextPhonePlay = if (nextPlay < plays.size) plays[nextPlay].startSec else Long.MAX_VALUE
        val boundary = minOf(nextScrobble, nextPhonePlay)
        counted++
        val gap = if (boundary == Long.MAX_VALUE) -1L else boundary - at
        if (gap in SCROBBLE_MIN_GAP_SEC..SCROBBLE_MAX_GAP_SEC) {
            totalSec += gap
        } else {
            totalSec += SCROBBLE_UNSURE_SEC
            unsure++
        }
    }
    return RecapElsewhere(ms = totalSec * 1000L, scrobbles = counted, unsure = unsure)
}
