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

data class SongYearRow(val year: Int, val songs: Int)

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

    @Query("SELECT * FROM songs WHERE isDeleted=0 AND id > :afterId ORDER BY id LIMIT :limit")
    suspend fun remoteFolderSongs(afterId: Long, limit: Int): List<SongEntity>



    @Query("SELECT * FROM songs WHERE isDeleted = 0 AND isUnavailable = 0 ORDER BY sortTitle ASC, id ASC")
    fun observeAll(): Flow<List<SongEntity>>

    @Query("SELECT * FROM songs WHERE isDeleted = 0 AND isUnavailable = 0 ORDER BY dateAddedSec DESC, id DESC LIMIT :limit")
    fun observeRecentlyAdded(limit: Int): Flow<List<SongEntity>>

    @Query(
        "SELECT artworkUri FROM songs WHERE isDeleted = 0 AND isUnavailable = 0 " +
            "AND artworkUri IS NOT NULL AND trim(artworkUri) != '' ORDER BY RANDOM() LIMIT 1",
    )
    suspend fun randomArtworkUri(): String?

    @Query("SELECT * FROM songs WHERE id IN (:songIds) AND isDeleted = 0 AND isUnavailable = 0")
    fun observeByIds(songIds: List<Long>): Flow<List<SongEntity>>

    @RawQuery(
        observedEntities = [
            SongEntity::class,
            PlayEventEntity::class,
            LastFmSongLinkEntity::class,
            LastFmTrackBucketEntity::class,
        ],
    )
    fun pagingSource(query: RoomRawQuery): PagingSource<Int, SongListRow>

    @RawQuery(observedEntities = [SongEntity::class, PlayEventEntity::class])
    suspend fun rows(query: RoomRawQuery): List<SongListRow>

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

    @Query("SELECT year, COUNT(*) AS songs FROM songs WHERE isDeleted = 0 AND isUnavailable = 0 GROUP BY year")
    fun observeYears(): Flow<List<SongYearRow>>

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
        SELECT DISTINCT s.* FROM songs s
        JOIN song_genres sg ON sg.songId = s.id
        JOIN genres g ON g.id = sg.genreId
        WHERE g.name = (SELECT name FROM genres WHERE id = :genreId) COLLATE NOCASE
          AND s.isDeleted = 0 AND s.isUnavailable = 0
        ORDER BY s.title COLLATE NOCASE ASC
        """,
    )
    fun observeByGenre(genreId: Long): Flow<List<SongEntity>>

    @Query(
        """
        SELECT id, mediaUri FROM songs s
        WHERE s.isDeleted = 0 AND s.mediaUri LIKE 'content://media/%'
          AND NOT EXISTS (SELECT 1 FROM song_genres sg WHERE sg.songId = s.id)
        """,
    )
    suspend fun untaggedMediaStoreSongs(): List<SongMediaUri>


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

    /** The file is gone. A hidden duplicate stops standing for its other copy, which would keep it playable. */
    @Query("UPDATE songs SET isDeleted = 1, duplicateOfId = NULL WHERE id IN (:songIds)")
    suspend fun softDelete(songIds: List<Long>)

    /** The file is back; songs in the recycling bin stay there. */
    @Query("UPDATE songs SET isDeleted = 0, duplicateOfId = NULL WHERE id IN (:songIds) AND dateDeletedSec IS NULL")
    suspend fun revive(songIds: List<Long>)

    @Query("UPDATE songs SET isDeleted = 1, dateDeletedSec = NULL, duplicateOfId = :keeperId WHERE id IN (:songIds)")
    suspend fun markDuplicates(songIds: List<Long>, keeperId: Long)

    @Query("UPDATE songs SET isDeleted = 0, duplicateOfId = NULL WHERE duplicateOfId IS NOT NULL AND dateDeletedSec IS NULL")
    suspend fun clearAllDuplicates()

    @Query("SELECT * FROM songs WHERE isDeleted = 0 OR (duplicateOfId IS NOT NULL AND dateDeletedSec IS NULL)")
    suspend fun getDuplicateCandidates(): List<SongEntity>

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

    @Query("UPDATE songs SET isDeleted = 1, dateDeletedSec = :deletedAtSec WHERE id IN (:songIds)")
    suspend fun recycle(songIds: List<Long>, deletedAtSec: Long)

    @Query("UPDATE songs SET isDeleted = 0, dateDeletedSec = NULL, duplicateOfId = NULL WHERE id IN (:songIds)")
    suspend fun restore(songIds: List<Long>)

    @Query("SELECT id, mediaUri FROM songs WHERE mediaUri IN (:uris)")
    suspend fun addresses(uris: List<String>): List<SongAddress>

    /** Every row, also the songs whose file is away or in the recycling bin. */
    @Query("SELECT * FROM songs")
    suspend fun allRows(): List<SongEntity>

    /** Whether a copy is hidden behind one of [songIds] and has to show once that one is gone. */
    @Query("SELECT EXISTS(SELECT 1 FROM songs WHERE duplicateOfId IN (:songIds) AND dateDeletedSec IS NULL)")
    suspend fun hasHiddenCopies(songIds: List<Long>): Boolean

    @Query("UPDATE songs SET dateAddedSec = :dateAddedSec WHERE id = :songId AND dateAddedSec <= 0")
    suspend fun fillDateAdded(songId: Long, dateAddedSec: Long)

    /** Songs from versions that didn't keep the date. */
    @Transaction
    suspend fun fillDatesAdded(dates: Map<Long, Long>) {
        dates.forEach { (songId, dateAddedSec) -> fillDateAdded(songId, dateAddedSec) }
    }

    @Query("SELECT id FROM songs WHERE isDeleted = 0 AND id IN (:songIds)")
    suspend fun liveIds(songIds: List<Long>): List<Long>

    @Query("SELECT id FROM songs WHERE isDeleted = 1 AND dateDeletedSec IS NOT NULL AND id IN (:songIds)")
    suspend fun recycledIds(songIds: List<Long>): List<Long>

    @Query("SELECT * FROM songs WHERE isDeleted = 1 AND dateDeletedSec IS NOT NULL ORDER BY dateDeletedSec DESC")
    fun observeRecycled(): Flow<List<SongEntity>>

    @Query("DELETE FROM songs WHERE id IN (:songIds)")
    suspend fun purgeRecycled(songIds: List<Long>)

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

    /** Every MediaStore row, hidden duplicates and recycled songs included: each can come back into the lists later. */
    @Query(
        "SELECT id FROM songs WHERE mediaUri >= 'content://media/' AND mediaUri < 'content://media0' " +
            "AND isUnavailable = :unavailable",
    )
    suspend fun mediaStoreIds(unavailable: Boolean): List<Long>

    @Query("UPDATE songs SET isUnavailable = :unavailable WHERE id IN (:songIds)")
    suspend fun setUnavailable(songIds: List<Long>, unavailable: Boolean)

    /** Without audio access only the files in [readableIds] can be opened. Returns how many songs changed. */
    @Transaction
    suspend fun limitMediaStoreSongs(readableIds: Set<Long>): Int {
        val lost = mediaStoreIds(unavailable = false).filterNot(readableIds::contains)
        val regained = mediaStoreIds(unavailable = true).filter(readableIds::contains)
        lost.chunked(DUPLICATE_BIND_CHUNK).forEach { setUnavailable(it, unavailable = true) }
        regained.chunked(DUPLICATE_BIND_CHUNK).forEach { setUnavailable(it, unavailable = false) }
        return lost.size + regained.size
    }

    /** Undoes [limitMediaStoreSongs]. A song whose server was removed doesn't come back with the phone's files. */
    @Query("UPDATE songs SET isUnavailable = 0 WHERE mediaUri NOT LIKE 'inami-stream:%'")
    suspend fun markAllAvailable(): Int

    @Query(
        "UPDATE songs SET isUnavailable = :unavailable " +
            "WHERE mediaUri >= :uriLow AND mediaUri < :uriHigh AND isUnavailable <> :unavailable",
    )
    suspend fun setUnavailable(uriLow: String, uriHigh: String, unavailable: Boolean)

    @Query("SELECT * FROM songs WHERE mediaUri >= :uriLow AND mediaUri < :uriHigh")
    suspend fun getByUriRange(uriLow: String, uriHigh: String): List<SongEntity>

    /** The highest number in a range, null when no song has one. */
    @Query("SELECT MAX(id) FROM songs WHERE id >= :from AND id < :until")
    suspend fun highestId(from: Long, until: Long): Long?

    @Query("SELECT DISTINCT songId FROM playlist_songs WHERE songId IN (:songIds)")
    suspend fun playlistedIds(songIds: List<Long>): List<Long>

    @Query("DELETE FROM songs WHERE id IN (:songIds)")
    suspend fun deleteByIds(songIds: List<Long>)

}

data class SongAddress(val id: Long, val mediaUri: String)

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

data class SongMediaUri(val id: Long, val mediaUri: String)
