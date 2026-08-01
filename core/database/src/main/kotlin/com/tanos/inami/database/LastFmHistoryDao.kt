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
        deleteAggregates(username)
        deleteStaging(username)
        deleteChunks(username)
        deleteImport(username)
    }

    @Query("DELETE FROM music_mercy_state WHERE username = :username COLLATE NOCASE")
    suspend fun deleteMercyState(username: String)

    @Query("DELETE FROM lastfm_history_staging WHERE username = :username COLLATE NOCASE")
    suspend fun deleteStaging(username: String)

    @Query("DELETE FROM lastfm_history_chunks WHERE username = :username COLLATE NOCASE")
    suspend fun deleteChunks(username: String)

    @Query("DELETE FROM lastfm_history_imports WHERE username = :username COLLATE NOCASE")
    suspend fun deleteImport(username: String)
}
