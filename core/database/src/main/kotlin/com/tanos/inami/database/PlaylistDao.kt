package com.tanos.inami.database

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface PlaylistDao {
    @Query("SELECT * FROM playlists WHERE isSmart = 0 ORDER BY name COLLATE NOCASE ASC")
    fun observePlaylists(): Flow<List<PlaylistEntity>>

    @Query("SELECT * FROM playlists WHERE id = :playlistId")
    fun observePlaylist(playlistId: Long): Flow<PlaylistEntity?>

    @Query(
        """
        SELECT s.* FROM songs s
        JOIN playlist_songs ps ON ps.songId = s.id
        WHERE ps.playlistId = :playlistId
        ORDER BY ps.position ASC
        """,
    )
    fun observePlaylistTracks(playlistId: Long): Flow<List<SongEntity>>

    @Transaction
    @Query("SELECT * FROM playlist_import_logs WHERE playlistId = :playlistId LIMIT 1")
    fun observeImportLog(playlistId: Long): Flow<PlaylistImportLogWithItems?>

    @Insert
    suspend fun insertPlaylist(playlist: PlaylistEntity): Long

    @Update
    suspend fun updatePlaylist(playlist: PlaylistEntity)

    @Delete
    suspend fun deletePlaylist(playlist: PlaylistEntity)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertMembers(members: List<PlaylistSongEntity>)

    @Insert
    suspend fun insertImportLog(log: PlaylistImportLogEntity): Long

    @Insert
    suspend fun insertImportItems(items: List<PlaylistImportItemEntity>)

    @Transaction
    suspend fun insertImportedPlaylist(
        playlist: PlaylistEntity,
        songIds: List<Long>,
        sourceName: String,
        importedAtSec: Long,
        items: List<PlaylistImportItemEntity>,
    ): Long {
        val playlistId = insertPlaylist(playlist)
        insertMembers(songIds.distinct().mapIndexed { index, songId ->
            PlaylistSongEntity(playlistId, songId, index)
        })
        val logId = insertImportLog(PlaylistImportLogEntity(
            playlistId = playlistId,
            sourceName = sourceName,
            importedAtSec = importedAtSec,
        ))
        insertImportItems(items.map { it.copy(importLogId = logId) })
        return playlistId
    }

    @Query("DELETE FROM playlist_songs WHERE playlistId = :playlistId AND songId = :songId")
    suspend fun removeMember(playlistId: Long, songId: Long)

    @Query("SELECT COALESCE(MAX(position), -1) FROM playlist_songs WHERE playlistId = :playlistId")
    suspend fun maxPosition(playlistId: Long): Int

    @Query("DELETE FROM playlist_songs WHERE playlistId = :playlistId")
    suspend fun clearMembers(playlistId: Long)

    @Transaction
    suspend fun reorder(playlistId: Long, orderedSongIds: List<Long>) {
        // never observed mid-rewrite.
        clearMembers(playlistId)
        insertMembers(
            orderedSongIds.mapIndexed { index, songId ->
                PlaylistSongEntity(playlistId = playlistId, songId = songId, position = index)
            },
        )
    }
}
