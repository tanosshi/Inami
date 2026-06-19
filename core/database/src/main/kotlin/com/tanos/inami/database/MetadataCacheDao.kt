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

    @Query("UPDATE metadata_cache SET enriched = 0 WHERE songId IN (:songIds)")
    suspend fun markNeedsEnrichment(songIds: List<Long>)

    @Query(
        """
        SELECT s.id FROM songs s
        LEFT JOIN metadata_cache m ON m.songId = s.id
        WHERE m.songId IS NULL OR m.enriched = 0 OR m.commentsJson IS NULL
        LIMIT :limit
        """,
    )
    suspend fun songIdsNeedingEnrichment(limit: Int): List<Long>

    @Query(
        """
        SELECT COUNT(s.id) FROM songs s
        LEFT JOIN metadata_cache m ON m.songId = s.id
        WHERE m.songId IS NULL OR m.enriched = 0 OR m.commentsJson IS NULL
        """,
    )
    fun observeCountNeedingEnrichment(): Flow<Int>

    @Query(
        """
        SELECT s.* FROM songs s
        LEFT JOIN metadata_cache m ON m.songId = s.id
        WHERE m.songId IS NULL OR m.enriched = 0 OR m.commentsJson IS NULL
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

    @Query(
        """
        SELECT artist, imageUrl
        FROM (
            SELECT s.artist AS artist, m.artistImageUrl AS imageUrl, MAX(m.fetchedAtEpochMs) AS newest
            FROM songs s
            INNER JOIN metadata_cache m ON m.songId = s.id
            WHERE s.isDeleted = 0
              AND m.artistImageUrl IS NOT NULL
              AND trim(m.artistImageUrl) != ''
            GROUP BY lower(trim(s.artist))
        )
        ORDER BY artist COLLATE NOCASE ASC
        """,
    )
    fun observeArtistImages(): Flow<List<ArtistImageRow>>

    @Query(
        """
        SELECT s.id AS songId, s.mediaUri AS mediaUri, s.displayName AS displayName,
               s.isSafSourced AS isSafSourced, m.lyrics AS lyrics
        FROM songs s
        INNER JOIN metadata_cache m ON m.songId = s.id
        WHERE s.isDeleted = 0 AND m.lyrics IS NOT NULL AND trim(m.lyrics) != ''
        """,
    )
    suspend fun cachedLyricsForExport(): List<CachedLyricsExportRow>
}

data class CachedLyricsExportRow(
    val songId: Long,
    val mediaUri: String,
    val displayName: String,
    val isSafSourced: Boolean,
    val lyrics: String,
)

data class ArtistImageRow(
    val artist: String,
    val imageUrl: String,
)
