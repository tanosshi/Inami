package com.tanos.inami.database

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

private const val STREAM_SONG = "(s.mediaUri >= 'inami-stream:' AND s.mediaUri < 'inami-stream;')"

private const val LIVE_SONG =
    "s.isDeleted = 0 AND s.isUnavailable = 0 AND NOT (s.mediaUri >= 'inami-fake:' AND s.mediaUri < 'inami-fake;')"

// An online song's own artwork is only the thumbnail of its upload.
private const val HAS_COVER = "(COALESCE(s.artworkUri, '') != '' AND NOT $STREAM_SONG)"

private const val HAS_GENRE = "EXISTS (SELECT 1 FROM song_genres g WHERE g.songId = s.id)"

private const val HAS_ARTIST_PHOTO = "COALESCE(a.imageUri, '') != ''"

private const val STATES_JOIN = """
    FROM songs s
    LEFT JOIN artists a ON a.id = s.artistId
    LEFT JOIN song_info_state sc ON sc.songId = s.id AND sc.kind = 'COVERS'
    LEFT JOIN song_info_state sl ON sl.songId = s.id AND sl.kind = 'LYRICS'
    LEFT JOIN song_info_state st ON st.songId = s.id AND st.kind = 'TAGS'
    LEFT JOIN song_info_state sa ON sa.songId = s.id AND sa.kind = 'ARTIST_COVERS'
    LEFT JOIN song_info_state sm ON sm.songId = s.id AND sm.kind = 'COMMENTS'
"""

private const val COVERS_CODE =
    "CASE WHEN $HAS_COVER OR sc.state = 'FOUND' THEN 1 WHEN sc.state = 'NOT_FOUND' THEN 2 WHEN sc.state = 'FAILED' THEN 3 ELSE 0 END"
private const val LYRICS_CODE =
    "CASE WHEN sl.state = 'FOUND' THEN 1 WHEN sl.state = 'NOT_FOUND' THEN 2 WHEN sl.state = 'FAILED' THEN 3 ELSE 0 END"
private const val TAGS_CODE =
    "CASE WHEN st.state = 'FOUND' OR $HAS_GENRE THEN 1 WHEN st.state = 'NOT_FOUND' THEN 2 WHEN st.state = 'FAILED' THEN 3 ELSE 0 END"
private const val ARTIST_PHOTOS_CODE =
    "CASE WHEN $HAS_ARTIST_PHOTO OR sa.state = 'FOUND' THEN 1 WHEN sa.state = 'NOT_FOUND' THEN 2 WHEN sa.state = 'FAILED' THEN 3 ELSE 0 END"
private const val COMMENTS_CODE =
    "CASE WHEN sm.state = 'FOUND' THEN 1 WHEN sm.state = 'NOT_FOUND' THEN 2 WHEN sm.state = 'FAILED' THEN 3 ELSE 0 END"

private const val CODES =
    "$COVERS_CODE AS covers, $LYRICS_CODE AS lyrics, $TAGS_CODE AS tags, " +
        "$ARTIST_PHOTOS_CODE AS artistPhotos, $COMMENTS_CODE AS comments"

/** One FOUND row for every kind whose data is already stored. */
internal const val FOUND_FROM_CACHE_SQL = """
    INSERT OR REPLACE INTO song_info_state (songId, kind, state, lastTriedAtEpochMs, error)
    SELECT songId, 'COVERS', 'FOUND', fetchedAtEpochMs, NULL FROM metadata_cache WHERE COALESCE(artworkUrl, '') != ''
    UNION ALL
    SELECT songId, 'LYRICS', 'FOUND', fetchedAtEpochMs, NULL FROM metadata_cache WHERE COALESCE(lyrics, '') != ''
    UNION ALL
    SELECT songId, 'TAGS', 'FOUND', fetchedAtEpochMs, NULL FROM metadata_cache WHERE genres != ''
    UNION ALL
    SELECT songId, 'ARTIST_COVERS', 'FOUND', fetchedAtEpochMs, NULL FROM metadata_cache
        WHERE COALESCE(artistImageUrl, '') != ''
    UNION ALL
    SELECT songId, 'COMMENTS', 'FOUND', MAX(fetchedAtEpochMs), NULL FROM provider_comments
        WHERE commentsJson != '[]' GROUP BY songId
"""

@Dao
interface SongInfoDao {
    @Upsert
    suspend fun upsert(rows: List<SongInfoStateEntity>)

    @Query(FOUND_FROM_CACHE_SQL)
    suspend fun markFoundFromCache()

    /** The whole live library a page at a time, with what is known about every kind. */
    @Query(
        """
        SELECT s.id AS songId, s.mediaUri AS mediaUri,
               s.id NOT IN (SELECT songId FROM metadata_cache WHERE enriched = 1) AS isNew,
               $CODES,
               COALESCE(sc.lastTriedAtEpochMs, 0) AS coversAt, COALESCE(sl.lastTriedAtEpochMs, 0) AS lyricsAt,
               COALESCE(st.lastTriedAtEpochMs, 0) AS tagsAt, COALESCE(sa.lastTriedAtEpochMs, 0) AS artistPhotosAt,
               COALESCE(sm.lastTriedAtEpochMs, 0) AS commentsAt
        $STATES_JOIN
        WHERE $LIVE_SONG AND s.id > :afterSongId
        ORDER BY s.id
        LIMIT :limit
        """,
    )
    suspend fun page(afterSongId: Long, limit: Int): List<SongInfoRow>

    @Query(
        "SELECT EXISTS (SELECT 1 FROM songs s WHERE $LIVE_SONG AND " +
            "s.id NOT IN (SELECT songId FROM metadata_cache WHERE enriched = 1))",
    )
    suspend fun hasNewSongs(): Boolean

    @Query("SELECT $CODES $STATES_JOIN WHERE s.id = :songId")
    suspend fun codes(songId: Long): SongInfoCodes?

    @Query(
        """
        SELECT COUNT(*) AS songs, covers, lyrics, tags, artistPhotos, comments
        FROM (SELECT $CODES $STATES_JOIN WHERE $LIVE_SONG)
        GROUP BY covers, lyrics, tags, artistPhotos, comments
        """,
    )
    fun observeGroups(): Flow<List<SongInfoGroupRow>>

    /** Songs a run would look up for the kinds switched on. */
    @Query(
        """
        SELECT s.* $STATES_JOIN
        WHERE $LIVE_SONG AND (
            (:covers AND $COVERS_CODE IN (0, 3)) OR (:lyrics AND $LYRICS_CODE IN (0, 3)) OR
            (:tags AND $TAGS_CODE IN (0, 3)) OR (:artistPhotos AND $ARTIST_PHOTOS_CODE IN (0, 3)) OR
            (:comments AND $COMMENTS_CODE IN (0, 3))
        )
        ORDER BY s.id
        LIMIT :limit
        """,
    )
    fun observeMissing(
        covers: Boolean,
        lyrics: Boolean,
        tags: Boolean,
        artistPhotos: Boolean,
        comments: Boolean,
        limit: Int,
    ): Flow<List<SongEntity>>

    /** Songs with a kind that was looked up without a result, the latest try first. */
    @Query(
        """
        SELECT s.*, $COVERS_CODE AS info_covers, $LYRICS_CODE AS info_lyrics, $TAGS_CODE AS info_tags,
               $ARTIST_PHOTOS_CODE AS info_artistPhotos, $COMMENTS_CODE AS info_comments
        $STATES_JOIN
        WHERE $LIVE_SONG AND (
            (:covers AND $COVERS_CODE >= :from) OR (:lyrics AND $LYRICS_CODE >= :from) OR
            (:tags AND $TAGS_CODE >= :from) OR (:artistPhotos AND $ARTIST_PHOTOS_CODE >= :from) OR
            (:comments AND $COMMENTS_CODE >= :from)
        )
        ORDER BY MAX(
            COALESCE(sc.lastTriedAtEpochMs, 0), COALESCE(sl.lastTriedAtEpochMs, 0), COALESCE(st.lastTriedAtEpochMs, 0),
            COALESCE(sa.lastTriedAtEpochMs, 0), COALESCE(sm.lastTriedAtEpochMs, 0)
        ) DESC, s.id
        LIMIT :limit
        """,
    )
    fun observeMisses(
        covers: Boolean,
        lyrics: Boolean,
        tags: Boolean,
        artistPhotos: Boolean,
        comments: Boolean,
        from: Int,
        limit: Int,
    ): Flow<List<SongInfoMissRow>>

    /** A new source may know what the old ones didn't. */
    @Query("DELETE FROM song_info_state WHERE kind = :kind AND state = 'NOT_FOUND'")
    suspend fun forgetNotFound(kind: String)

    /** Goes with [MetadataCacheDao.clearOnlineLyrics], and before it. */
    @Query(
        """
        DELETE FROM song_info_state WHERE kind = 'LYRICS' AND songId IN (
            SELECT songId FROM metadata_cache WHERE lyricsOrigin = 'ONLINE' AND lyrics IS NOT NULL
        )
        """,
    )
    suspend fun forgetOnlineLyrics()

    @Query("DELETE FROM song_info_state WHERE songId NOT IN (SELECT id FROM songs)")
    suspend fun pruneOrphans()
}
