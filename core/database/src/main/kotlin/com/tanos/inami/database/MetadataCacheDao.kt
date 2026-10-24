package com.tanos.inami.database

import androidx.paging.PagingSource
import androidx.room.Dao
import androidx.room.Embedded
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Upsert
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow

@Dao
interface MetadataCacheDao {
    @Query(
        """
        SELECT s.id AS songId, s.title AS title, s.artist AS artist, s.album AS album,
               (m.songId IS NOT NULL) AS hasMetadata,
               COALESCE(m.enriched, 0) AS enriched,
               m.fetchedAtEpochMs AS refreshedAtEpochMs,
               (m.artworkUrl IS NOT NULL AND trim(m.artworkUrl) != '') AS hasArtwork,
               (m.lyrics IS NOT NULL AND trim(m.lyrics) != '') AS hasLyrics
        FROM songs s
        LEFT JOIN metadata_cache m ON m.songId = s.id
        WHERE s.isDeleted = 0 AND s.isUnavailable = 0
        ORDER BY s.sortTitle ASC, s.id ASC
        """,
    )
    fun inspectorPagingSource(): PagingSource<Int, MetadataInspectorSummaryEntity>

    @Query("SELECT * FROM metadata_cache WHERE songId = :songId")
    fun observe(songId: Long): Flow<MetadataCacheEntity?>

    @Query("SELECT * FROM metadata_cache WHERE songId = :songId")
    suspend fun get(songId: Long): MetadataCacheEntity?

    /** Remote host change detection: rows written at or after [since], oldest first. */
    @Query(
        """
        SELECT m.songId AS songId, s.artistId AS artistId, m.fetchedAtEpochMs AS fetchedAtEpochMs,
               COALESCE(length(m.lyrics), -1) AS lyricsLength, m.lyricsOrigin AS lyricsOrigin,
               m.artistImageUrl AS artistImageUrl
        FROM metadata_cache m
        INNER JOIN songs s ON s.id = m.songId
        WHERE m.fetchedAtEpochMs >= :since
        ORDER BY m.fetchedAtEpochMs, m.songId
        LIMIT :limit
        """,
    )
    suspend fun remoteChangesSince(since: Long, limit: Int): List<RemoteHostMetadataRow>

    /** One row per Wikimedia Commons artist photo in use, for the image credits list. */
    @Query(
        "SELECT MIN(artist) AS artist, artistImageUrl AS imageUrl FROM metadata_cache " +
            "WHERE artistImageUrl LIKE '%commons.wikimedia.org/wiki/Special:FilePath/%' " +
            "OR artistImageUrl LIKE '%upload.wikimedia.org/%' " +
            "GROUP BY artistImageUrl ORDER BY artist COLLATE NOCASE",
    )
    suspend fun wikimediaArtistImages(): List<WikimediaImageRow>

    @Query("SELECT MAX(fetchedAtEpochMs) FROM metadata_cache")
    suspend fun remoteWatermark(): Long?

    @Query(
        """
        SELECT m.songId AS songId, m.genres AS genres
        FROM metadata_cache m
        INNER JOIN songs s ON s.id = m.songId
        WHERE s.isDeleted = 0 AND trim(m.genres) != ''
        """,
    )
    suspend fun allGenres(): List<CachedGenresRow>

    @Upsert
    suspend fun upsert(entity: MetadataCacheEntity)

    @Transaction
    @Query(
        """
        SELECT m.*, s.id AS s_id, s.mediaUri AS s_mediaUri, s.isSafSourced AS s_isSafSourced,
               s.displayName AS s_displayName, s.title AS s_title, s.sortTitle AS s_sortTitle,
               s.artist AS s_artist, s.album AS s_album, s.durationMs AS s_durationMs,
               s.mimeType AS s_mimeType, s.sizeBytes AS s_sizeBytes, s.dateAddedSec AS s_dateAddedSec,
               s.dateModifiedSec AS s_dateModifiedSec, s.isDeleted AS s_isDeleted,
               s.isUnavailable AS s_isUnavailable, s.trackNumber AS s_trackNumber,
               s.year AS s_year, s.discNumber AS s_discNumber, s.trackGainDb AS s_trackGainDb,
               s.albumGainDb AS s_albumGainDb, s.sampleRate AS s_sampleRate, s.bitrate AS s_bitrate,
               s.artworkUri AS s_artworkUri, s.artistId AS s_artistId, s.albumId AS s_albumId,
               s.duplicateOfId AS s_duplicateOfId, s.dateDeletedSec AS s_dateDeletedSec
        FROM metadata_cache m
        JOIN songs s ON s.id = m.songId
        WHERE m.lyrics IS NOT NULL AND trim(m.lyrics) != '' AND s.isDeleted = 0
        """,
    )
    suspend fun getAllWithLyrics(): List<MetadataWithSong>

    @Query("DELETE FROM metadata_cache")
    suspend fun clear()

    @Query("SELECT songId FROM metadata_cache WHERE lyricsOrigin = 'ONLINE' AND lyrics IS NOT NULL")
    suspend fun songIdsWithOnlineLyrics(): List<Long>

    @Query(
        "UPDATE metadata_cache SET lyrics = NULL, lyricsOrigin = NULL, translatedLyrics = NULL, " +
            "translatedLang = NULL, translationProvider = NULL WHERE lyricsOrigin = 'ONLINE'",
    )
    suspend fun clearOnlineLyrics()

    @Query("SELECT * FROM metadata_cache ORDER BY songId")
    suspend fun all(): List<MetadataCacheEntity>

    @Upsert
    suspend fun upsertAll(entities: List<MetadataCacheEntity>)

    @Query(
        "UPDATE metadata_cache SET translatedCommentsJson = :commentsJson, " +
            "translatedCommentsLang = :language WHERE songId = :songId",
    )
    suspend fun updateCommentTranslation(songId: Long, commentsJson: String?, language: String?)

    @Query(
        "UPDATE metadata_cache SET translatedLyrics = :lyrics, translatedLang = :language, " +
            "translationProvider = :provider WHERE songId = :songId",
    )
    suspend fun updateLyricsTranslation(songId: Long, lyrics: String, language: String, provider: String)

    @Query("SELECT EXISTS(SELECT 1 FROM metadata_cache WHERE songId = :songId AND enriched = 1)")
    suspend fun isEnriched(songId: Long): Boolean

    @Query("UPDATE metadata_cache SET enriched = 0 WHERE songId IN (:songIds)")
    suspend fun markNeedsEnrichment(songIds: List<Long>)

    @Query("UPDATE metadata_cache SET enriched = 0")
    suspend fun markAllNeedsEnrichment()

    @Query(
        """
        SELECT s.id FROM songs s
        LEFT JOIN metadata_cache m ON m.songId = s.id
        WHERE m.songId IS NULL OR m.enriched = 0
        ORDER BY s.id
        LIMIT :limit OFFSET :offset
        """,
    )
    suspend fun songIdsNeedingEnrichment(limit: Int, offset: Int = 0): List<Long>

    @Query(
        """
        SELECT s.id AS songId, s.mediaUri AS mediaUri, s.title AS title, s.artist AS artist,
               s.album AS album, s.durationMs AS durationMs
        FROM songs s
        LEFT JOIN metadata_cache m ON m.songId = s.id
        WHERE s.isDeleted = 0 AND s.isUnavailable = 0 AND s.id > :afterSongId
          AND (m.songId IS NULL OR m.enriched = 0)
        ORDER BY s.id ASC
        LIMIT :limit
        """,
    )
    suspend fun enrichmentCandidatesAfter(afterSongId: Long, limit: Int): List<EnrichmentCandidateRow>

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
        SELECT COUNT(s.id) FROM songs s
        INNER JOIN metadata_cache m ON m.songId = s.id
        WHERE m.enriched = 1
        """,
    )
    fun observeCountEnrichedSongs(): Flow<Int>

    @Query(
        """
        SELECT s.* FROM songs s
        LEFT JOIN metadata_cache m ON m.songId = s.id
        WHERE m.songId IS NULL OR m.enriched = 0
        LIMIT :limit
        """,
    )
    fun observeSongsNeedingEnrichment(limit: Int): Flow<List<SongEntity>>

    @Query(
        """
        SELECT s.* FROM songs s
        INNER JOIN metadata_cache m ON m.songId = s.id
        WHERE m.enriched = 1
        ORDER BY m.fetchedAtEpochMs DESC
        LIMIT :limit
        """,
    )
    fun observeEnrichedSongs(limit: Int): Flow<List<SongEntity>>

    @Query("SELECT * FROM songs WHERE id IN (:ids)")
    fun observeSongsById(ids: Set<Long>): Flow<List<SongEntity>>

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
        SELECT s.id AS songId, s.mediaUri AS mediaUri,
               s.displayName AS displayName, m.lyrics AS lyrics
        FROM songs s
        INNER JOIN metadata_cache m ON m.songId = s.id
        WHERE s.isDeleted = 0 AND m.lyrics IS NOT NULL AND trim(m.lyrics) != ''
        """,
    )
    suspend fun cachedLyricsForExport(): List<CachedLyricsExportRow>

    @Query(
        """
        SELECT s.id AS songId, s.title AS title, s.artist AS artist,
               m.translatedLang AS translatedLang,
               (m.translatedLyrics IS NOT NULL AND trim(m.translatedLyrics) != '') AS hasTranslation
        FROM songs s
        INNER JOIN metadata_cache m ON m.songId = s.id
        WHERE s.isDeleted = 0 AND m.lyrics IS NOT NULL AND trim(m.lyrics) != ''
        """,
    )
    suspend fun songsNeedingTranslation(): List<TranslationCandidateRow>

    @Query(
        """
        SELECT s.*, m.lyrics AS lyrics
        FROM songs s
        INNER JOIN metadata_cache m ON m.songId = s.id
        WHERE s.isDeleted = 0 AND m.lyrics IS NOT NULL AND trim(m.lyrics) != ''
          AND s.id NOT IN (SELECT songId FROM lyrics_index_state)
        ORDER BY s.id ASC
        LIMIT :limit
        """,
    )
    suspend fun getNextPendingWithLyrics(limit: Int): List<SongWithLyricsRow>

    @Query(
        """
        SELECT COUNT(s.id)
        FROM songs s
        INNER JOIN metadata_cache m ON m.songId = s.id
        WHERE s.isDeleted = 0 AND m.lyrics IS NOT NULL AND trim(m.lyrics) != ''
          AND s.id NOT IN (SELECT songId FROM lyrics_index_state)
        """,
    )
    suspend fun countPendingLyrics(): Int

    @Insert
    suspend fun insertIndexEntries(entries: List<LyricsSearchIndexEntity>)

    @Query("DELETE FROM lyrics_search_index")
    suspend fun clearLyricsIndex()

    @Query("SELECT COUNT(*) FROM lyrics_search_index")
    fun observeLyricsIndexSize(): Flow<Int>

    @Query("SELECT COUNT(DISTINCT songId) FROM lyrics_search_index")
    suspend fun getIndexedSongCount(): Int

    @Query("SELECT * FROM lyrics_search_index WHERE word IN (:words)")
    suspend fun searchByWords(words: List<String>): List<LyricsSearchIndexEntity>

    @Query("SELECT DISTINCT songId FROM lyrics_search_index ORDER BY songId ASC")
    fun observeIndexedSongIds(): Flow<List<Long>>

    @Query("SELECT DISTINCT songId FROM lyrics_search_index")
    suspend fun getIndexedSongIds(): List<Long>

    @Query("DELETE FROM lyrics_search_index WHERE songId = :songId")
    suspend fun clearLyricsIndexForSong(songId: Long)

    @Upsert
    suspend fun upsertIndexState(state: LyricsIndexStateEntity)

    @Query("SELECT songId FROM lyrics_index_state")
    suspend fun getProcessedSongIds(): List<Long>

    @Query("SELECT COUNT(*) FROM lyrics_index_state")
    suspend fun getProcessedCount(): Int

    @Query("DELETE FROM lyrics_index_state WHERE songId = :songId")
    suspend fun clearIndexStateForSong(songId: Long)

    @Query("DELETE FROM lyrics_index_state")
    suspend fun clearAllIndexState()

    @Query(
        """
        SELECT songId FROM lyrics_index_state
        WHERE primaryLanguage = :language OR secondaryLanguage = :language
        """,
    )
    suspend fun getSongIdsByLyricLanguage(language: String): List<Long>

    @Query(
        """
        SELECT s.mediaUri AS mediaUri, m.*
        FROM metadata_cache m
        INNER JOIN songs s ON s.id = m.songId
        WHERE s.isDeleted = 0
        """,
    )
    suspend fun allForBackup(): List<MetadataBackupRow>
}

data class MetadataInspectorSummaryEntity(
    val songId: Long,
    val title: String,
    val artist: String,
    val album: String,
    val hasMetadata: Boolean,
    val enriched: Boolean,
    val refreshedAtEpochMs: Long?,
    val hasArtwork: Boolean,
    val hasLyrics: Boolean,
)

data class WikimediaImageRow(
    val artist: String?,
    val imageUrl: String,
)

data class EnrichmentCandidateRow(
    val songId: Long,
    val mediaUri: String,
    val title: String,
    val artist: String,
    val album: String,
    val durationMs: Long,
)

data class MetadataBackupRow(
    val mediaUri: String,
    val songId: Long,
    val title: String?,
    val artist: String?,
    val album: String?,
    val artworkUrl: String?,
    val lyrics: String?,
    val releaseDate: String?,
    val genres: String,
    val artistMbid: String?,
    val artistCountry: String?,
    val sources: String,
    val fetchedAtEpochMs: Long,
    val enriched: Boolean,
    val listeners: Long?,
    val popularity: Double?,
    val trackSmallInfo: String?,
    val trackBigInfo: String?,
    val artistImageUrl: String?,
    val artistImageSource: String?,
    val wikidataId: String?,
    val tumblrUrl: String?,
    val bandcampUrl: String?,
    val notes: String,
    val commentsJson: String?,
    val translatedCommentsJson: String?,
    val translatedCommentsLang: String?,
    val normalTrackDurationMs: Long?,
    val lyricsOrigin: String?,
    val translatedLyrics: String?,
    val translatedLang: String?,
    val translationProvider: String?,
)

data class CachedLyricsExportRow(
    val songId: Long,
    val mediaUri: String,
    val displayName: String,
    val lyrics: String,
)

data class TranslationCandidateRow(
    val songId: Long,
    val title: String,
    val artist: String,
    val translatedLang: String?,
    val hasTranslation: Boolean,
)

data class CachedGenresRow(
    val songId: Long,
    val genres: String,
)

data class ArtistImageRow(
    val artist: String,
    val imageUrl: String,
)

data class SongWithLyricsRow(
    @Embedded val song: SongEntity,
    val lyrics: String,
)

data class RemoteHostMetadataRow(
    val songId: Long,
    val artistId: Long?,
    val fetchedAtEpochMs: Long,
    val lyricsLength: Int,
    val lyricsOrigin: String?,
    val artistImageUrl: String?,
)
