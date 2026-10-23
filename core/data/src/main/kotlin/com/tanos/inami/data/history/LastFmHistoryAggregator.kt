package com.tanos.inami.data.history

import androidx.room.withTransaction
import com.tanos.inami.database.InamiDatabase
import com.tanos.inami.database.LastFmHistoryChunkEntity
import com.tanos.inami.database.LastFmHistoryDao
import com.tanos.inami.database.LastFmTrackAggregateEntity
import com.tanos.inami.database.LastFmTrackBucketEntity
import com.tanos.inami.database.ListeningHabitsSql
import java.time.LocalDate
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

@Singleton
class LastFmHistoryAggregator @Inject constructor(
    private val database: InamiDatabase,
    private val dao: LastFmHistoryDao,
    private val archive: LastFmHistoryArchive,
) {
    private val mutex = Mutex()

    suspend fun applyPending(username: String, nowEpochSec: Long = System.currentTimeMillis() / 1_000L) =
        mutex.withLock {
            val stored = storedUsername(username)
            if (dao.hasOutdatedAggregates(stored, AGGREGATE_VERSION)) {
                rebuildLocked(stored, nowEpochSec)
            } else {
                applyPendingLocked(stored, nowEpochSec)
            }
        }

    /**
     * Counts a chunk's plays as it lands during a download. The derived stats (active days, peaks, gaps) need
     * every chunk, so they are left stale here and computed once by [applyPending] at the end.
     */
    suspend fun applyChunk(
        username: String,
        chunk: LastFmHistoryChunkEntity,
    ) = mutex.withLock { applyChunkLocked(storedUsername(username), chunk) }

    suspend fun rebuild(username: String, nowEpochSec: Long = System.currentTimeMillis() / 1_000L) =
        mutex.withLock { rebuildLocked(storedUsername(username), nowEpochSec) }

    // Rows are written with the account name exactly as stored, so exact matches can use the indexes;
    // a case-insensitive match would scan the whole table on every lookup.
    private suspend fun storedUsername(username: String): String = dao.importFor(username)?.username ?: username

    private suspend fun applyPendingLocked(username: String, nowEpochSec: Long) {
        dao.chunksNeedingAggregation(username, AGGREGATE_VERSION).forEach { chunk ->
            applyChunkLocked(username, chunk)
        }
        refreshDerived(username, dao.trackKeysNeedingDerived(username, AGGREGATE_VERSION), nowEpochSec)
    }

    private suspend fun rebuildLocked(username: String, nowEpochSec: Long) {
        database.withTransaction {
            dao.deleteMercyState(username)
            dao.deleteBuckets(username)
            dao.deleteAggregates(username)
            dao.resetChunkAggregateVersions(username)
        }
        applyPendingLocked(username, nowEpochSec)
    }

    private suspend fun applyChunkLocked(
        username: String,
        chunk: LastFmHistoryChunkEntity,
    ) {
        if (chunk.aggregateVersion >= AGGREGATE_VERSION) return
        val contributions = linkedMapOf<String, TrackContribution>()
        val buckets = linkedMapOf<BucketKey, Int>()
        archive.forEachRecord(username, chunk) { record ->
            val trackKey = LastFmTrackIdentity.trackKey(record.trackMbid, record.artist, record.title)
            val artistKey = LastFmTrackIdentity.artistKey(record.artistMbid, record.artist)
            contributions.getOrPut(trackKey) {
                TrackContribution(
                    trackKey = trackKey,
                    artistKey = artistKey,
                    title = record.title,
                    artist = record.artist,
                    album = record.album,
                    trackMbid = record.trackMbid,
                    artistMbid = record.artistMbid,
                    newestDisplayTimestamp = record.timestampEpochSec,
                )
            }.accept(record)
            val day = Math.floorDiv(record.timestampEpochSec, SECONDS_PER_DAY)
            buckets.merge(BucketKey(trackKey, PERIOD_DAY, day), 1, Int::plus)
            buckets.merge(BucketKey(trackKey, PERIOD_WEEK, Math.floorDiv(day, 7L)), 1, Int::plus)
            val date = LocalDate.ofEpochDay(day)
            val month = date.year.toLong() * 12L + date.monthValue - 1L
            buckets.merge(BucketKey(trackKey, PERIOD_MONTH, month), 1, Int::plus)
            val utcHour = Math.floorMod(record.timestampEpochSec, SECONDS_PER_DAY) / SECONDS_PER_HOUR
            buckets.merge(BucketKey(trackKey, PERIOD_HOUR, utcHour), 1, Int::plus)
        }
        if (contributions.isEmpty()) {
            dao.markChunkAggregated(username, chunk.generation, chunk.chunkIndex, AGGREGATE_VERSION)
            return
        }
        val existing = contributions.keys.chunked(SQL_BIND_BATCH_SIZE)
            .flatMap { dao.aggregatesByKeysExact(username, it) }
            .associateBy(LastFmTrackAggregateEntity::trackKey)
        val merged = contributions.values.map { contribution ->
            contribution.merge(username, existing[contribution.trackKey])
        }
        val bucketEntities = buckets.map { (key, count) ->
            LastFmTrackBucketEntity(username, key.trackKey, key.period, key.start, count)
        }
        database.withTransaction {
            dao.upsertAggregates(merged)
            dao.mergeBuckets(bucketEntities)
            dao.markChunkAggregated(username, chunk.generation, chunk.chunkIndex, AGGREGATE_VERSION)
        }
    }

    private suspend fun refreshDerived(username: String, trackKeys: List<String>, nowEpochSec: Long) {
        val today = Math.floorDiv(nowEpochSec, SECONDS_PER_DAY)
        trackKeys.chunked(DERIVED_BATCH_SIZE).forEach { batch ->
            val grouped = dao.dayBuckets(username, batch).groupBy(LastFmTrackBucketEntity::trackKey)
            database.withTransaction {
                batch.forEach { trackKey ->
                    val days = grouped[trackKey].orEmpty().sortedBy(LastFmTrackBucketEntity::bucketStart)
                    if (days.isEmpty()) return@forEach
                    val starts = days.map(LastFmTrackBucketEntity::bucketStart)
                    val gaps = starts.zipWithNext { first, second -> (second - first).toDouble() }.sorted()
                    dao.updateDerivedAggregate(
                        username = username,
                        trackKey = trackKey,
                        activeDayCount = starts.size,
                        activeWeekCount = starts.map { Math.floorDiv(it, 7L) }.distinct().size,
                        activeMonthCount = starts.map { day ->
                            LocalDate.ofEpochDay(day).let { it.year.toLong() * 12L + it.monthValue - 1L }
                        }.distinct().size,
                        peak30DayPlays = peakWindow(days, 30),
                        peak90DayPlays = peakWindow(days, 90),
                        medianActiveGapDays = median(gaps),
                        recent90DayPlays = days.filter { it.bucketStart >= today - 89L }.sumOf { it.playCount },
                        recent180DayPlays = days.filter { it.bucketStart >= today - 179L }.sumOf { it.playCount },
                        aggregateVersion = AGGREGATE_VERSION,
                    )
                }
            }
        }
    }

    private fun peakWindow(days: List<LastFmTrackBucketEntity>, windowDays: Long): Int {
        var start = 0
        var total = 0
        var peak = 0
        days.forEachIndexed { end, bucket ->
            total += bucket.playCount
            while (bucket.bucketStart - days[start].bucketStart >= windowDays) {
                total -= days[start].playCount
                start++
            }
            if (end >= start) peak = maxOf(peak, total)
        }
        return peak
    }

    private fun median(values: List<Double>): Double = when {
        values.isEmpty() -> 0.0
        values.size % 2 == 1 -> values[values.size / 2]
        else -> (values[values.size / 2 - 1] + values[values.size / 2]) / 2.0
    }

    private data class BucketKey(val trackKey: String, val period: String, val start: Long)

    private data class TrackContribution(
        val trackKey: String,
        val artistKey: String,
        var title: String,
        var artist: String,
        var album: String?,
        var trackMbid: String?,
        var artistMbid: String?,
        var newestDisplayTimestamp: Long,
        var total: Long = 0,
        var firstTimestamp: Long = Long.MAX_VALUE,
        var lastTimestamp: Long = Long.MIN_VALUE,
        var loved: Boolean = false,
    ) {
        fun accept(record: CompactLastFmScrobble) {
            total++
            firstTimestamp = minOf(firstTimestamp, record.timestampEpochSec)
            lastTimestamp = maxOf(lastTimestamp, record.timestampEpochSec)
            loved = loved || record.loved
            if (record.timestampEpochSec > newestDisplayTimestamp) {
                title = record.title
                artist = record.artist
                album = record.album
                trackMbid = record.trackMbid
                artistMbid = record.artistMbid
                newestDisplayTimestamp = record.timestampEpochSec
            }
        }

        fun merge(username: String, existing: LastFmTrackAggregateEntity?): LastFmTrackAggregateEntity {
            val contributionIsNewer = existing == null || newestDisplayTimestamp > existing.lastScrobbleEpochSec
            return LastFmTrackAggregateEntity(
                username = username,
                trackKey = trackKey,
                artistKey = artistKey,
                displayTitle = if (contributionIsNewer) title else existing.displayTitle,
                displayArtist = if (contributionIsNewer) artist else existing.displayArtist,
                displayAlbum = if (contributionIsNewer) album else existing.displayAlbum,
                trackMbid = if (contributionIsNewer) trackMbid else existing.trackMbid,
                artistMbid = if (contributionIsNewer) artistMbid else existing.artistMbid,
                totalScrobbles = (existing?.totalScrobbles ?: 0L) + total,
                firstScrobbleEpochSec = minOf(existing?.firstScrobbleEpochSec ?: Long.MAX_VALUE, firstTimestamp),
                lastScrobbleEpochSec = maxOf(existing?.lastScrobbleEpochSec ?: Long.MIN_VALUE, lastTimestamp),
                lovedEver = existing?.lovedEver == true || loved,
                activeDayCount = existing?.activeDayCount ?: 0,
                activeWeekCount = existing?.activeWeekCount ?: 0,
                activeMonthCount = existing?.activeMonthCount ?: 0,
                peak30DayPlays = existing?.peak30DayPlays ?: 0,
                peak90DayPlays = existing?.peak90DayPlays ?: 0,
                medianActiveGapDays = existing?.medianActiveGapDays ?: 0.0,
                recent90DayPlays = existing?.recent90DayPlays ?: 0,
                recent180DayPlays = existing?.recent180DayPlays ?: 0,
                aggregateVersion = 0,
            )
        }
    }

    companion object {
        /** 2 added UTC hour-of-day buckets; older aggregates are rebuilt once from the archive. */
        const val AGGREGATE_VERSION = 2
        const val PERIOD_DAY = "DAY"
        const val PERIOD_WEEK = "WEEK"
        const val PERIOD_MONTH = "MONTH"
        const val PERIOD_HOUR = ListeningHabitsSql.PERIOD_HOUR
        private const val SECONDS_PER_DAY = 86_400L
        private const val SECONDS_PER_HOUR = 3_600L
        private const val SQL_BIND_BATCH_SIZE = 500
        private const val DERIVED_BATCH_SIZE = 100
    }
}
