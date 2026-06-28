package com.tanos.inami.data

import com.tanos.inami.model.Playlist
import com.tanos.inami.model.PlaylistImportLog
import com.tanos.inami.model.Song
import kotlinx.coroutines.flow.Flow

interface PlaylistRepository {
    fun observePlaylists(): Flow<List<Playlist>>

    fun observePlaylist(playlistId: Long): Flow<Playlist?>

    fun observePlaylistTracks(playlistId: Long): Flow<List<Song>>

    suspend fun createPlaylist(name: String): Long

    suspend fun importPlaylist(name: String, sourceName: String, m3uContent: String): Pair<Long, PlaylistImportLog>

    suspend fun renamePlaylist(playlistId: Long, name: String)

    suspend fun deletePlaylist(playlistId: Long)

    suspend fun addToPlaylist(playlistId: Long, songIds: List<Long>)

    suspend fun removeFromPlaylist(playlistId: Long, songId: Long)

    suspend fun reorder(playlistId: Long, orderedSongIds: List<Long>)
}
