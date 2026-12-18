package com.tanos.inami.database

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

@Dao
interface LastFmHistoryDao {

    @Query("SELECT * FROM lastfm_history_imports WHERE username = :username COLLATE NOCASE")
    fun observeImport(username: String): Flow<LastFmHistoryImportEntity?>

    @Query("SELECT * FROM lastfm_history_imports WHERE username = :username COLLATE NOCASE")
    suspend fun importFor(username: String): LastFmHistoryImportEntity?

    @Upsert
    suspend fun upsertImport(entity: LastFmHistoryImportEntity)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertStaging(records: List<LastFmHistoryStagingEntity>): List<Long>

    @Transaction
    suspend fun checkpointPage(
        checkpoint: LastFmHistoryImportEntity,
        records: List<LastFmHistoryStagingEntity>,
    ): Int {
        val inserted = insertStaging(records).count { it != -1L }
        upsertImport(
            checkpoint.copy(
                downloadedCount = checkpoint.downloadedCount + inserted,
                currentStagingCount = checkpoint.currentStagingCount + inserted,
            ),
        )
        return inserted
    }

    @Query(
        """
        SELECT * FROM lastfm_history_staging
        WHERE username = :username COLLATE NOCASE AND generation = :generation
        ORDER BY requestSequence, recordSequence
        LIMIT :limit
        """,
    )
    suspend fun stagedRecords(
        username: String,
        generation: Long,
        limit: Int,
    ): List<LastFmHistoryStagingEntity>

    @Query(
        """
        SELECT COUNT(*) FROM lastfm_history_staging
        WHERE username = :username COLLATE NOCASE AND generation = :generation
        """,
    )
    suspend fun stagingCount(username: String, generation: Long): Int

    @Query(
        """
        SELECT eventKey FROM lastfm_history_staging
        WHERE username = :username COLLATE NOCASE AND timestampEpochSec >= :minimumTimestampEpochSec
        """,
    )
    suspend fun stagedEventKeysSince(username: String, minimumTimestampEpochSec: Long): List<String>

    @Query(
        """
        SELECT eventKey, timestampEpochSec FROM lastfm_history_staging
        WHERE username = :username COLLATE NOCASE AND timestampEpochSec BETWEEN :fromSec AND :toSec
        """,
    )
    suspend fun stagedScrobblesBetween(username: String, fromSec: Long, toSec: Long): List<LastFmScrobbleTimeRow>

    @Query(
        """
        DELETE FROM lastfm_history_staging
        WHERE rowid IN (
            SELECT rowid FROM lastfm_history_staging
            WHERE username = :username COLLATE NOCASE AND generation = :generation
            ORDER BY requestSequence, recordSequence
            LIMIT :count
        )
        """,
    )
    suspend fun deleteFirstStaged(username: String, generation: Long, count: Int)

    @Upsert
    suspend fun upsertChunk(chunk: LastFmHistoryChunkEntity)

    @Query(
        """
        SELECT * FROM lastfm_history_chunks
        WHERE username = :username COLLATE NOCASE
        ORDER BY generation, chunkIndex
        """,
    )
    suspend fun chunks(username: String): List<LastFmHistoryChunkEntity>

    @Query(
        """
        SELECT * FROM lastfm_history_chunks
        WHERE username = :username COLLATE NOCASE AND generation = :generation AND chunkIndex = :chunkIndex
        """,
    )
    suspend fun chunk(username: String, generation: Long, chunkIndex: Int): LastFmHistoryChunkEntity?

    @Query(
        """
        DELETE FROM lastfm_history_chunks
        WHERE username = :username COLLATE NOCASE AND generation = :generation AND chunkIndex = :chunkIndex
        """,
    )
    suspend fun deleteChunk(username: String, generation: Long, chunkIndex: Int)

    @Query("SELECT COUNT(*) FROM lastfm_history_chunks WHERE username = :username COLLATE NOCASE")
    suspend fun chunkCount(username: String): Int

    @Query("SELECT COALESCE(SUM(recordCount), 0) FROM lastfm_history_chunks WHERE username = :username COLLATE NOCASE")
    suspend fun finalizedRecordCount(username: String): Long

    @Query("SELECT COALESCE(SUM(compressedBytes), 0) FROM lastfm_history_chunks WHERE username = :username COLLATE NOCASE")
    suspend fun finalizedBytes(username: String): Long

    @Upsert
    suspend fun upsertAggregates(aggregates: List<LastFmTrackAggregateEntity>)

    @Query(
        """
        SELECT * FROM lastfm_track_aggregates
        WHERE username = :username COLLATE NOCASE
        ORDER BY totalScrobbles DESC
        """,
    )
    suspend fun aggregates(username: String): List<LastFmTrackAggregateEntity>

    @Query("SELECT COALESCE(SUM(totalScrobbles), 0) FROM lastfm_track_aggregates WHERE username = :username COLLATE NOCASE")
    suspend fun aggregatedScrobbleCount(username: String): Long

    @Query(
        """
        SELECT * FROM lastfm_track_aggregates
        WHERE username = :username COLLATE NOCASE AND trackKey IN (:trackKeys)
        """,
    )
    suspend fun aggregatesByKeys(username: String, trackKeys: List<String>): List<LastFmTrackAggregateEntity>

    /** Exact-username twin of [aggregatesByKeys] for the aggregator, so the primary key index is used. */
    @Query("SELECT * FROM lastfm_track_aggregates WHERE username = :username AND trackKey IN (:trackKeys)")
    suspend fun aggregatesByKeysExact(username: String, trackKeys: List<String>): List<LastFmTrackAggregateEntity>

    @Query("SELECT trackKey FROM lastfm_track_aggregates WHERE username = :username AND aggregateVersion < :aggregateVersion")
    suspend fun trackKeysNeedingDerived(username: String, aggregateVersion: Int): List<String>

    @Query(
        """
        SELECT * FROM lastfm_track_aggregates
        WHERE username = :username COLLATE NOCASE AND displayArtist COLLATE NOCASE IN (:artists)
        """,
    )
    suspend fun aggregatesByArtists(username: String, artists: List<String>): List<LastFmTrackAggregateEntity>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertBucket(bucket: LastFmTrackBucketEntity): Long

    @Query(
        """
        UPDATE lastfm_track_buckets SET playCount = playCount + :additionalPlays
        WHERE username = :username AND trackKey = :trackKey
            AND period = :period AND bucketStart = :bucketStart
        """,
    )
    suspend fun incrementBucket(
        username: String,
        trackKey: String,
        period: String,
        bucketStart: Long,
        additionalPlays: Int,
    )

    @Transaction
    suspend fun mergeBuckets(buckets: List<LastFmTrackBucketEntity>) {
        buckets.forEach { bucket ->
            if (insertBucket(bucket) == -1L) {
                incrementBucket(
                    bucket.username,
                    bucket.trackKey,
                    bucket.period,
                    bucket.bucketStart,
                    bucket.playCount,
                )
            }
        }
    }

    @Query(
        """
        SELECT * FROM lastfm_track_buckets
        WHERE username = :username AND trackKey IN (:trackKeys) AND period = 'DAY'
        ORDER BY trackKey, bucketStart
        """,
    )
    suspend fun dayBuckets(username: String, trackKeys: List<String>): List<LastFmTrackBucketEntity>

    @Query(
        """
        SELECT * FROM lastfm_track_buckets
        WHERE username = :username COLLATE NOCASE AND period = 'DAY' AND bucketStart >= :sinceEpochDay
        """,
    )
    suspend fun dayBucketsSince(username: String, sinceEpochDay: Long): List<LastFmTrackBucketEntity>

    @Query(
        """
        SELECT * FROM lastfm_track_buckets
        WHERE username = :username COLLATE NOCASE AND period = 'DAY' AND bucketStart IN (:epochDays)
        """,
    )
    suspend fun dayBucketsOn(username: String, epochDays: List<Long>): List<LastFmTrackBucketEntity>

    @Query(
        """
        UPDATE lastfm_track_aggregates SET
            activeDayCount = :activeDayCount,
            activeWeekCount = :activeWeekCount,
            activeMonthCount = :activeMonthCount,
            peak30DayPlays = :peak30DayPlays,
            peak90DayPlays = :peak90DayPlays,
            medianActiveGapDays = :medianActiveGapDays,
            recent90DayPlays = :recent90DayPlays,
            recent180DayPlays = :recent180DayPlays,
            aggregateVersion = :aggregateVersion
        WHERE username = :username AND trackKey = :trackKey
        """,
    )
    suspend fun updateDerivedAggregate(
        username: String,
        trackKey: String,
        activeDayCount: Int,
        activeWeekCount: Int,
        activeMonthCount: Int,
        peak30DayPlays: Int,
        peak90DayPlays: Int,
        medianActiveGapDays: Double,
        recent90DayPlays: Int,
        recent180DayPlays: Int,
        aggregateVersion: Int,
    )

    @Query(
        """
        SELECT * FROM lastfm_history_chunks
        WHERE username = :username COLLATE NOCASE AND aggregateVersion < :aggregateVersion
        ORDER BY generation, chunkIndex
        """,
    )
    suspend fun chunksNeedingAggregation(
        username: String,
        aggregateVersion: Int,
    ): List<LastFmHistoryChunkEntity>

    @Query(
        """
        UPDATE lastfm_history_chunks SET aggregateVersion = :aggregateVersion
        WHERE username = :username COLLATE NOCASE AND generation = :generation AND chunkIndex = :chunkIndex
        """,
    )
    suspend fun markChunkAggregated(
        username: String,
        generation: Long,
        chunkIndex: Int,
        aggregateVersion: Int,
    )

    /** Chunks aggregated by an older aggregate format; re-applying them on top would count their plays twice. */
    @Query(
        """
        SELECT EXISTS(
            SELECT 1 FROM lastfm_history_chunks
            WHERE username = :username COLLATE NOCASE
              AND aggregateVersion > 0 AND aggregateVersion < :aggregateVersion
        )
        """,
    )
    suspend fun hasOutdatedAggregates(username: String, aggregateVersion: Int): Boolean

    @Query("UPDATE lastfm_history_chunks SET aggregateVersion = 0 WHERE username = :username COLLATE NOCASE")
    suspend fun resetChunkAggregateVersions(username: String)

    @Query("SELECT * FROM music_mercy_feedback WHERE username = :username COLLATE NOCASE")
    suspend fun mercyFeedback(username: String): List<MusicMercyFeedbackEntity>

    @Upsert
    suspend fun upsertMercyFeedback(feedback: MusicMercyFeedbackEntity)

    @Query(
        """
        SELECT s.id AS songId, s.title AS title, s.artist AS artist, s.album AS album,
            MAX(p.playedAtSec) AS lastPlayedEpochSec,
            SUM(CASE WHEN p.completed = 1 THEN 1 ELSE 0 END) AS completedPlays,
            SUM(CASE WHEN p.completed = 0 THEN 1 ELSE 0 END) AS skippedPlays,
            s.isUnavailable AS unavailable
        FROM play_events p
        JOIN songs s ON s.id = p.songId
        WHERE s.isDeleted = 0
        GROUP BY s.id
        """,

    )
    suspend fun localTrackActivity(): List<LocalTrackActivityRow>

    @Query("DELETE FROM lastfm_track_aggregates WHERE username = :username COLLATE NOCASE")
    suspend fun deleteAggregates(username: String)

    @Upsert
    suspend fun upsertMercyState(state: MusicMercyStateEntity)

    @Query(
        """
        SELECT * FROM music_mercy_state
        WHERE username = :username COLLATE NOCASE AND selectionDayEpochDay = :epochDay
        """,
    )
    suspend fun mercyState(username: String, epochDay: Long): MusicMercyStateEntity?

    @Transaction
    suspend fun publishChunk(chunk: LastFmHistoryChunkEntity, stagedRecordCount: Int) {
        upsertChunk(chunk)
        deleteFirstStaged(chunk.username, chunk.generation, stagedRecordCount)
    }

    @Transaction
    suspend fun deleteAccount(username: String) {
        deleteMercyState(username)
        deleteMercyFeedback(username)
        deleteBuckets(username)
        deleteAggregates(username)
        deleteStaging(username)
        deleteChunks(username)
        deleteImport(username)
    }

    @Query("DELETE FROM music_mercy_state WHERE username = :username COLLATE NOCASE")
    suspend fun deleteMercyState(username: String)

    @Query("DELETE FROM music_mercy_feedback WHERE username = :username COLLATE NOCASE")
    suspend fun deleteMercyFeedback(username: String)

    @Query("DELETE FROM lastfm_track_buckets WHERE username = :username COLLATE NOCASE")
    suspend fun deleteBuckets(username: String)

    @Query("DELETE FROM lastfm_history_staging WHERE username = :username COLLATE NOCASE")
    suspend fun deleteStaging(username: String)

    @Query("DELETE FROM lastfm_history_chunks WHERE username = :username COLLATE NOCASE")
    suspend fun deleteChunks(username: String)

    @Query("DELETE FROM lastfm_history_imports WHERE username = :username COLLATE NOCASE")
    suspend fun deleteImport(username: String)
}

data class LocalTrackActivityRow(
    val songId: Long,
    val title: String,
    val artist: String,
    val album: String,
    val lastPlayedEpochSec: Long,
    val completedPlays: Int,
    val skippedPlays: Int,
    val unavailable: Boolean,
)
