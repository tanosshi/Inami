package com.tanos.inami.database

import androidx.paging.PagingSource
import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.RawQuery
import androidx.room.RoomRawQuery
import androidx.room.Transaction
import androidx.room.Update
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

private const val DUPLICATE_BIND_CHUNK = 900

@Dao
interface SongDao {
    /** Bounded keyset pages for Remote; never materializes the entire local library. */
    @Query("""SELECT s.*,
        (SELECT COUNT(*) FROM play_events e WHERE e.songId=s.id AND e.completed=1) AS playCount,
        (SELECT MAX(playedAtSec) FROM play_events e WHERE e.songId=s.id AND e.completed=1) AS lastPlayedSec
        FROM songs s WHERE s.isDeleted=0 AND s.id > :afterId ORDER BY s.id LIMIT :limit""")
    suspend fun remotePage(afterId: Long, limit: Int): List<RemoteHostSongRow>

    @Query("""SELECT s.*,
        (SELECT COUNT(*) FROM play_events e WHERE e.songId=s.id AND e.completed=1) AS playCount,
        (SELECT MAX(playedAtSec) FROM play_events e WHERE e.songId=s.id AND e.completed=1) AS lastPlayedSec
        FROM songs s WHERE s.isDeleted=0 AND s.id IN (:ids) ORDER BY s.id""")
    suspend fun remoteByIds(ids: List<Long>): List<RemoteHostSongRow>

    @Query("""SELECT sg.songId, g.id AS genreId, g.name FROM song_genres sg
        JOIN genres g ON g.id=sg.genreId WHERE sg.songId IN (:ids) ORDER BY sg.songId,g.id""")
    suspend fun remoteGenres(ids: List<Long>): List<RemoteHostGenreLink>

    /** Bounded host folder-resolution input; no URI-to-path arithmetic and no history joins. */
    @Query("SELECT * FROM songs WHERE isDeleted=0 AND id > :afterId ORDER BY id LIMIT :limit")
    suspend fun remoteFolderSongs(afterId: Long, limit: Int): List<SongEntity>



    @Query("SELECT * FROM songs WHERE isDeleted = 0 AND isUnavailable = 0 ORDER BY sortTitle ASC, id ASC")
    fun observeAll(): Flow<List<SongEntity>>

    @Query("SELECT * FROM songs WHERE isDeleted = 0 AND isUnavailable = 0 ORDER BY dateAddedSec DESC, id DESC LIMIT :limit")
    fun observeRecentlyAdded(limit: Int): Flow<List<SongEntity>>

    @Query("SELECT * FROM songs WHERE id IN (:songIds) AND isDeleted = 0 AND isUnavailable = 0")
    fun observeByIds(songIds: List<Long>): Flow<List<SongEntity>>

    @Query(
        """
        SELECT s.id, s.title, s.artist, s.album, s.durationMs, s.artworkUri,
               s.mediaUri, s.year, s.trackNumber, s.sizeBytes, s.dateAddedSec,
               0 AS playCount, NULL AS lastPlayedSec
        FROM songs s
        WHERE isDeleted = 0 AND isUnavailable = 0
        LIMIT :limit
        """,
    )
    fun observeRecommendationsCandidates(limit: Int): Flow<List<SongListRow>>

    @RawQuery(
        observedEntities = [
            SongEntity::class,
            PlayEventEntity::class,
            LastFmSongLinkEntity::class,
            LastFmTrackBucketEntity::class,
        ],
    )
    fun pagingSource(query: RoomRawQuery): PagingSource<Int, SongListRow>

    /** The rows of a bounded [pagingSource] query, e.g. to play what a screen shows. */
    @RawQuery(observedEntities = [SongEntity::class, PlayEventEntity::class])
    suspend fun rows(query: RoomRawQuery): List<SongListRow>

    /** Songs per folder URI (everything up to the last "/"), for the local folder browser. */
    @Query(
        "SELECT rtrim(mediaUri, replace(mediaUri, '/', '')) AS folderUri, COUNT(*) AS songCount FROM songs " +
            "WHERE isDeleted = 0 AND isUnavailable = 0 AND mediaUri <> '' AND mediaUri NOT LIKE 'inami-stream:%' GROUP BY folderUri",
    )
    fun observeFolderCounts(): Flow<List<SongFolderCountRow>>

    @Query(
        "SELECT id, mediaUri, isSafSourced FROM songs " +
            "WHERE isDeleted = 0 AND isUnavailable = 0 AND mediaUri <> '' AND mediaUri NOT LIKE 'inami-stream:%'",
    )
    fun observeFolderSources(): Flow<List<SongFolderSourceRow>>

    @Query(
        "SELECT COUNT(*) FROM songs WHERE isDeleted = 0 AND isUnavailable = 0 " +
            "AND UPPER(SUBSTR(sortTitle, 1, 1)) < UPPER(:letter)",
    )
    suspend fun titlePosition(letter: String): Int

    @Query("SELECT * FROM songs WHERE isDeleted = 0")
    suspend fun getAllActive(): List<SongEntity>

    @Query("SELECT COUNT(*) FROM songs WHERE isDeleted = 0")
    suspend fun activeCount(): Int

    @Query("SELECT COUNT(*) FROM songs WHERE isDeleted = 0 AND isUnavailable = 0 AND duplicateOfId IS NULL")
    fun observeVisibleCount(): kotlinx.coroutines.flow.Flow<Int>

    @Query("SELECT * FROM songs WHERE id = :songId")
    fun observeById(songId: Long): Flow<SongEntity?>

    @Query("SELECT * FROM songs WHERE id = :songId")
    suspend fun getById(songId: Long): SongEntity?

    @Query("SELECT * FROM songs WHERE id IN (:songIds)")
    suspend fun getByIds(songIds: List<Long>): List<SongEntity>

    @Query("SELECT * FROM songs WHERE id IN (:songIds) AND isDeleted = 0 AND isUnavailable = 0")
    suspend fun getPlayableByIds(songIds: List<Long>): List<SongEntity>

    @Query("SELECT * FROM songs WHERE mediaUri = :mediaUri")
    suspend fun getByUri(mediaUri: String): SongEntity?

    @Query("SELECT * FROM songs WHERE albumId = :albumId AND isDeleted = 0 AND isUnavailable = 0 ORDER BY discNumber, trackNumber")
    fun observeByAlbum(albumId: Long): Flow<List<SongEntity>>

    @Query("SELECT * FROM songs WHERE albumId IN (:albumIds) AND isDeleted = 0 AND isUnavailable = 0 ORDER BY discNumber, trackNumber, title COLLATE NOCASE")
    fun observeByAlbums(albumIds: List<Long>): Flow<List<SongEntity>>

    @Query("SELECT * FROM songs WHERE artistId = :artistId AND isDeleted = 0 AND isUnavailable = 0 ORDER BY title COLLATE NOCASE ASC")
    fun observeByArtist(artistId: Long): Flow<List<SongEntity>>

    @Query("SELECT * FROM songs WHERE artistId IN (:artistIds) AND isDeleted = 0 AND isUnavailable = 0 ORDER BY title COLLATE NOCASE ASC")
    fun observeByArtists(artistIds: List<Long>): Flow<List<SongEntity>>

    @Query(
        """
        SELECT s.* FROM songs s
        JOIN song_genres sg ON sg.songId = s.id
        JOIN genres g ON g.id = sg.genreId
        WHERE g.name = (SELECT name FROM genres WHERE id = :genreId) COLLATE NOCASE
          AND s.isDeleted = 0 AND s.isUnavailable = 0
        ORDER BY s.title COLLATE NOCASE ASC
        """,
    )
    fun observeByGenre(genreId: Long): Flow<List<SongEntity>>


    @RawQuery(
        observedEntities = [
            SongEntity::class,
            SongGenreCrossRef::class,
            GenreEntity::class,
            LyricsIndexStateEntity::class,
        ],
    )
    fun observeSearch(query: RoomRawQuery): Flow<List<SongEntity>>


    @Query(
        """
        SELECT
            CASE WHEN instr(mediaUri, '/') = 0 THEN ''
                 ELSE substr(mediaUri, 1, length(mediaUri) - length(displayName) - 1)
            END AS path,
            COUNT(*) AS trackCount
        FROM songs
        WHERE isDeleted = 0 AND isUnavailable = 0 AND mediaUri NOT LIKE 'inami-stream:%'
        GROUP BY path
        ORDER BY path COLLATE NOCASE ASC
        """,
    )
    fun observeFolders(): Flow<List<FolderRow>>

    @Query(
        """
        SELECT * FROM songs
        WHERE isDeleted = 0 AND isUnavailable = 0
          AND substr(mediaUri, 1, length(mediaUri) - length(displayName) - 1) = :folderPath
        ORDER BY displayName COLLATE NOCASE ASC
        """,
    )
    fun observeByFolder(folderPath: String): Flow<List<SongEntity>>


    @Query(
        """
        SELECT s.id AS songId, s.title AS title, COUNT(p.id) AS playCount,
               MAX(p.playedAtSec) AS lastPlayedSec
        FROM songs s
        JOIN play_events p ON p.songId = s.id
        WHERE p.completed = 1 AND s.isDeleted = 0 AND s.isUnavailable = 0
        GROUP BY s.id
        ORDER BY playCount DESC, lastPlayedSec DESC
        LIMIT :limit
        """,
    )
    fun observeMostPlayed(limit: Int): Flow<List<SongPlayCountRow>>


    @Upsert
    suspend fun upsert(songs: List<SongEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(song: SongEntity): Long

    @Update
    suspend fun update(song: SongEntity)

    @Transaction
    suspend fun upsertReturningId(song: SongEntity): Long {
        val existing = getByUri(song.mediaUri)
        return if (existing == null) {
            insert(song)
        } else {
            update(song.copy(id = existing.id))
            existing.id
        }
    }

    @Query("UPDATE songs SET isDeleted = 1 WHERE id IN (:songIds)")
    suspend fun softDelete(songIds: List<Long>)

    /** Hides duplicate rows without recycling them (dateDeletedSec stays NULL → not in the bin). */
    @Query("UPDATE songs SET isDeleted = 1, dateDeletedSec = NULL, duplicateOfId = :keeperId WHERE id IN (:songIds)")
    suspend fun markDuplicates(songIds: List<Long>, keeperId: Long)

    /** Un-hides every duplicate-hidden row (recycled rows are untouched). */
    @Query("UPDATE songs SET isDeleted = 0, duplicateOfId = NULL WHERE duplicateOfId IS NOT NULL AND dateDeletedSec IS NULL")
    suspend fun clearAllDuplicates()

    @Query("SELECT * FROM songs WHERE isDeleted = 0 OR (duplicateOfId IS NOT NULL AND dateDeletedSec IS NULL)")
    suspend fun getDuplicateCandidates(): List<SongEntity>

    @Query("SELECT COUNT(*) FROM songs WHERE duplicateOfId IS NOT NULL AND dateDeletedSec IS NULL")
    fun observeHiddenDuplicateCount(): kotlinx.coroutines.flow.Flow<Int>

    /** Swaps the hidden set in one step, so lists never flash every copy while duplicates are re-checked. */
    @Transaction
    suspend fun replaceDuplicates(groups: Map<Long, List<Long>>) {
        clearAllDuplicates()
        groups.forEach { (keeperId, duplicateIds) ->
            duplicateIds.chunked(DUPLICATE_BIND_CHUNK).forEach { markDuplicates(it, keeperId) }
        }
    }

    @Query("UPDATE songs SET isDeleted = 0 WHERE mediaUri = :mediaUri")
    suspend fun undelete(mediaUri: String)

    @Query("DELETE FROM songs WHERE isDeleted = 1")
    suspend fun purgeDeleted()

    @Query("UPDATE songs SET isDeleted = 1, dateDeletedSec = :deletedAtSec WHERE id IN (:songIds)")
    suspend fun recycle(songIds: List<Long>, deletedAtSec: Long)

    @Query("UPDATE songs SET isDeleted = 0, dateDeletedSec = NULL WHERE id IN (:songIds)")
    suspend fun restore(songIds: List<Long>)

    @Query("SELECT id FROM songs WHERE isDeleted = 0 AND id IN (:songIds)")
    suspend fun liveIds(songIds: List<Long>): List<Long>

    /** Songs in the recycle bin; songs merged away as duplicates are deleted too but have no bin date. */
    @Query("SELECT id FROM songs WHERE isDeleted = 1 AND dateDeletedSec IS NOT NULL AND id IN (:songIds)")
    suspend fun recycledIds(songIds: List<Long>): List<Long>

    @Query("SELECT * FROM songs WHERE isDeleted = 1 AND dateDeletedSec IS NOT NULL ORDER BY dateDeletedSec DESC")
    fun observeRecycled(): Flow<List<SongEntity>>

    @Query("DELETE FROM songs WHERE id IN (:songIds)")
    suspend fun purgeRecycled(songIds: List<Long>)

    @Query("DELETE FROM songs WHERE isDeleted = 1 AND dateDeletedSec IS NOT NULL AND dateDeletedSec < :cutoffSec")
    suspend fun purgeExpired(cutoffSec: Long): Int

    @Query("SELECT * FROM songs WHERE isDeleted = 1 AND dateDeletedSec IS NOT NULL AND dateDeletedSec < :cutoffSec")
    suspend fun getExpired(cutoffSec: Long): List<SongEntity>

    @Query("DELETE FROM songs")
    suspend fun clear()

    @Query(
        """
        SELECT * FROM songs WHERE isDeleted = 0 AND mediaUri NOT LIKE 'inami-stream:%' AND (
            bitrate IS NULL OR sampleRate IS NULL OR mimeType = ''
            OR id NOT IN (SELECT songId FROM song_genres)
        )
        """,
    )
    suspend fun getActiveMissingTechMetadata(): List<SongEntity>

    @Query("UPDATE songs SET isUnavailable = 1 WHERE isDeleted = 0 AND mediaUri LIKE 'content://media/%'")
    suspend fun markMediaStoreSongsUnavailable(): Int

    @Query("UPDATE songs SET isUnavailable = 0")
    suspend fun markAllAvailable(): Int

    /** Online library rows (`inami-stream:` URIs), recycled and duplicate-hidden ones included. */
    @Query("SELECT * FROM songs WHERE mediaUri >= :uriLow AND mediaUri < :uriHigh")
    suspend fun getByUriRange(uriLow: String, uriHigh: String): List<SongEntity>

    @Query("SELECT DISTINCT songId FROM playlist_songs WHERE songId IN (:songIds)")
    suspend fun playlistedIds(songIds: List<Long>): List<Long>

    /** Points playlist entries at another song; entries whose playlist already holds it stay and cascade away later. */
    @Query("UPDATE OR IGNORE playlist_songs SET songId = :toId WHERE songId = :fromId")
    suspend fun movePlaylistEntries(fromId: Long, toId: Long)

    @Query("DELETE FROM songs WHERE id IN (:songIds)")
    suspend fun deleteByIds(songIds: List<Long>)

    @Query("SELECT COUNT(*) FROM songs WHERE isDeleted = 0 AND mediaUri LIKE 'content://media/%'")
    suspend fun mediaStoreActiveCount(): Int
}

data class FolderRow(
    val path: String,
    val trackCount: Int,
)

data class RemoteHostSongRow(
    @androidx.room.Embedded val song: SongEntity,
    val playCount: Long,
    val lastPlayedSec: Long?,
)
data class RemoteHostGenreLink(val songId: Long, val genreId: Long, val name: String)
