package com.tanos.inami.database

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

@Dao
interface MetadataCacheDao {
    @Query("SELECT * FROM metadata_cache WHERE songId = :songId")
    fun observe(songId: Long): Flow<MetadataCacheEntity?>

    @Query("SELECT * FROM metadata_cache WHERE songId = :songId")
    suspend fun get(songId: Long): MetadataCacheEntity?

    @Upsert
    suspend fun upsert(entity: MetadataCacheEntity)

    @Query("SELECT EXISTS(SELECT 1 FROM metadata_cache WHERE songId = :songId AND enriched = 1)")
    suspend fun isEnriched(songId: Long): Boolean

    @Query(
        """
        SELECT s.id FROM songs s
        LEFT JOIN metadata_cache m ON m.songId = s.id
        WHERE m.songId IS NULL OR m.enriched = 0
        LIMIT :limit
        """,
    )
    suspend fun songIdsNeedingEnrichment(limit: Int): List<Long>

    @Query(
        """
        SELECT COUNT(s.id) FROM songs s
        LEFT JOIN metadata_cache m ON m.songId = s.id
        WHERE m.songId IS NULL OR m.enriched = 0
        """,
    )
    fun observeCountNeedingEnrichment(): Flow<Int>

    @Query(
        """
        SELECT s.* FROM songs s
        LEFT JOIN metadata_cache m ON m.songId = s.id
        WHERE m.songId IS NULL OR m.enriched = 0
        """,
    )
    fun observeSongsNeedingEnrichment(): Flow<List<SongEntity>>

    @Query(
        """
        SELECT s.* FROM songs s
        INNER JOIN metadata_cache m ON m.songId = s.id
        WHERE m.enriched = 1
        """,
    )
    fun observeEnrichedSongs(): Flow<List<SongEntity>>
}
