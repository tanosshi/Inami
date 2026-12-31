package com.tanos.inami.database

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Embedded
import androidx.room.Query
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow

/**
 * A playlist row whose file is gone, unless an online row stands in for it. A song in the recycling bin still has its
 * file. The rows with a stand-in are listed once instead of being looked up for every missing song.
 */
private const val MISSING_MEMBER = """
    s.isDeleted = 1 AND s.duplicateOfId IS NULL AND s.dateDeletedSec IS NULL
    AND (ps.playlistId || ':' || ps.songId) NOT IN (
        SELECT (CASE
                WHEN l.localPlaylistId IS NOT NULL THEN l.localPlaylistId
                WHEN i.remotePlaylistId LIKE 'local:%' THEN CAST(SUBSTR(i.remotePlaylistId, 7) AS INTEGER)
                ELSE 0 END) || ':' || i.localSongId
        FROM cross_sync_remote_items i
        LEFT JOIN cross_sync_playlist_links l
          ON l.provider = i.provider AND l.remotePlaylistId = i.remotePlaylistId
        WHERE i.localSongId IS NOT NULL
    )
"""

/** What Settings can tidy in the library: hidden copies, playlist songs without a file and the recycling bin. */
@Dao
interface LibraryCleanupDao {

    @Query(
        """
        SELECT COUNT(CASE WHEN duplicateOfId IS NOT NULL AND dateDeletedSec IS NULL THEN 1 END) AS duplicates,
            COALESCE(SUM(CASE WHEN duplicateOfId IS NOT NULL AND dateDeletedSec IS NULL THEN sizeBytes END), 0) AS duplicateBytes,
            COUNT(dateDeletedSec) AS recycled,
            COALESCE(SUM(CASE WHEN dateDeletedSec IS NOT NULL THEN sizeBytes END), 0) AS recycledBytes,
            (SELECT COUNT(DISTINCT s.id) FROM songs s JOIN playlist_songs ps ON ps.songId = s.id
                WHERE $MISSING_MEMBER) AS missing
        FROM songs WHERE isDeleted = 1
        """,
    )
    fun observeCleanup(): Flow<LibraryCleanupRow>

    @Query(
        """
        SELECT s.id, s.title, s.artist, s.album, s.durationMs, s.artworkUri, s.mediaUri, s.year, s.trackNumber,
            s.sizeBytes, s.dateAddedSec, 0 AS playCount, NULL AS lastPlayedSec,
            GROUP_CONCAT(p.name, ', ') AS playlists
        FROM songs s
        JOIN playlist_songs ps ON ps.songId = s.id
        JOIN playlists p ON p.id = ps.playlistId
        WHERE $MISSING_MEMBER
        GROUP BY s.id
        ORDER BY s.sortTitle
        LIMIT :limit
        """,
    )
    fun observeMissingSongs(limit: Int): Flow<List<MissingSongRow>>

    @Query("SELECT ps.* FROM songs s JOIN playlist_songs ps ON ps.songId = s.id WHERE $MISSING_MEMBER")
    suspend fun missingMembers(): List<PlaylistSongEntity>

    @Delete
    suspend fun deleteMembers(members: List<PlaylistSongEntity>)

    @Query("DELETE FROM cross_sync_outgoing WHERE playlistId = :playlistId AND itemKey IN (:itemKeys)")
    suspend fun deleteOutgoing(playlistId: Long, itemKeys: List<String>)

    /** Takes every song without a file out of its playlists, and out of what still waits to go online. */
    @Transaction
    suspend fun removeMissingMembers(): Int {
        val members = missingMembers()
        deleteMembers(members)
        members.groupBy { it.playlistId }.forEach { (playlistId, rows) ->
            rows.map { outgoingSongKey(it.songId) }.chunked(BIND_CHUNK).forEach { deleteOutgoing(playlistId, it) }
        }
        return members.distinctBy { it.songId }.size
    }
}

internal const val BIND_CHUNK = 500

data class LibraryCleanupRow(
    val duplicates: Int,
    val duplicateBytes: Long,
    val recycled: Int,
    val recycledBytes: Long,
    val missing: Int,
)

data class MissingSongRow(@Embedded val song: SongListRow, val playlists: String)
