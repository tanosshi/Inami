package com.tanos.inami.data

import com.tanos.inami.model.Playlist
import com.tanos.inami.model.PlaylistImportLog
import com.tanos.inami.model.PlaylistShelf
import com.tanos.inami.model.Song
import com.tanos.inami.model.RemoteTrack
import com.tanos.inami.model.SpotifyPlaylistLink
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf

interface PlaylistRepository {
    fun observePlaylists(): Flow<List<Playlist>>

    /** Open count and last-opened time (epoch seconds) per playlist id; playlists never opened are absent. */
    fun observePlaylistOpens(): Flow<Map<Long, Pair<Int, Long>>> = flowOf(emptyMap())

    suspend fun recordPlaylistOpened(playlistId: Long) = Unit

    fun observePlaylistShelf(): Flow<PlaylistShelf> = flowOf(PlaylistShelf())

    /** [playlistId] is the playlist's id on this phone or its online id. */
    suspend fun recordPlaylistPlayed(playlistId: String) = Unit

    /** [keys] are the names the playlist has in [PlaylistShelf]. */
    suspend fun setPlaylistPinned(keys: List<String>, pinned: Boolean) = Unit

    fun observePlaylist(playlistId: Long): Flow<Playlist?>

    fun observePlaylistTracks(playlistId: Long): Flow<List<Song>>

    /** The playlists that already hold this library song. */
    fun observePlaylistsWith(songId: Long): Flow<Set<Long>> = flowOf(emptySet())

    fun observeUnavailableSongIds(playlistId: Long): Flow<Set<Long>> = flowOf(emptySet())

    suspend fun replaceMissingSong(missingSongId: Long, replacementSongId: Long): Int = 0

    fun observeCrossSyncLinks(): Flow<List<CrossSyncPlaylistLink>>

    fun observeCrossSyncOnlineTracks(localPlaylistId: Long): Flow<List<RemoteTrack>>

    /** Every online row of the playlist in order: its linked online playlist's, then the ones only this phone lists. */
    fun observeOnlineRows(playlistId: Long): Flow<List<PlaylistOnlineRow>> = flowOf(emptyList())

    fun observePlaylistChanges(): Flow<List<PlaylistChange>> = flowOf(emptyList())

    /** Takes rows out of the playlist, and out of the linked online playlist when this account can edit it. */
    suspend fun removeOnlineTracks(playlistId: Long, remoteTrackIds: Set<String>) = Unit

    fun observePendingCrossSyncDownloads(playlistId: Long): Flow<List<PendingPlaylistTrack>>

    suspend fun pendingCrossSyncDownloads(): List<PendingPlaylistTrack>

    fun observeAllPendingCrossSyncDownloads(): Flow<List<PendingPlaylistTrack>> = flowOf(emptyList())

    suspend fun recordPendingCrossSyncDownload(
        playlistId: Long,
        request: CrossSyncDownloadRequest,
        downloadId: String,
    )

    suspend fun markPendingCrossSyncDownloadTerminal(
        downloadId: String,
        state: PendingCrossSyncState,
        errorReason: String? = null,
    )

    /** The download runs again, for example after a retry from the downloads list. */
    suspend fun markPendingCrossSyncDownloadActive(downloadId: String) = Unit

    suspend fun removePendingCrossSyncDownload(downloadId: String)

    suspend fun reconcilePendingCrossSyncDownloads()

    /** Online rows produced by "Resolve not found" for a plain local playlist (no cross-sync link). */
    fun observeResolvedOnlineTracks(playlistId: Long): Flow<List<RemoteTrack>>

    suspend fun addResolvedOnlineTracks(playlistId: Long, tracks: List<RemoteTrack>)

    /** Puts [replacement] in the place of an online row whose source is gone. */
    suspend fun replaceOnlineTrack(playlistId: Long, remoteTrackId: String, replacement: RemoteTrack) = Unit

    suspend fun clearResolvedOnlineTracks(playlistId: Long)

    suspend fun spotifyPlaylistLink(spotifyPlaylistId: String): SpotifyPlaylistLink?

    fun observeSpotifyPlaylistLink(localPlaylistId: Long): Flow<SpotifyPlaylistLink?>

    suspend fun saveSpotifyPlaylistLink(link: SpotifyPlaylistLink)

    /** Lets a library song play in place of an online row. The row stays and takes over when the file goes missing. */
    suspend fun replaceOnlineTrackWithLocal(
        playlistId: Long,
        remoteTrackId: String,
        localSongId: Long,
    ): Boolean

    suspend fun replacePendingCrossSyncDownload(
        playlistId: Long,
        remoteTrackId: String,
        localSongId: Long,
        downloadId: String,
    ): Boolean

    /** Fills a discovered artist into stored online rows that have none. */
    suspend fun backfillOnlineTrackArtist(remoteTrackId: String, artist: String)

    suspend fun backfillOnlineTrackArtwork(remoteTrackId: String, thumbnailUrl: String) = Unit

    suspend fun crossSyncLinks(): List<CrossSyncPlaylistLink>

    suspend fun linkYouTubeMusicPlaylist(
        localPlaylistId: Long,
        remotePlaylistId: String,
        missingTrackPolicy: CrossSyncMissingTrackPolicy,
        autoLinked: Boolean = false,
        followOnly: Boolean = false,
        fromYouTubeMusic: Boolean = false,
    )

    /** Online playlists kept as a local copy, by the copy's id. */
    fun observeOnlineCopies(): Flow<Map<Long, String>> = flowOf(emptyMap())

    suspend fun reorderRows(playlistId: Long, shown: List<PlaylistRowId>) = Unit

    /** Stops syncing. Every song stays: online ones become this playlist's own rows. */
    suspend fun unlinkYouTubeMusicPlaylist(localPlaylistId: Long)

    suspend fun markYouTubeMusicPlaylistSynced(localPlaylistId: Long, syncedAtSec: Long)

    suspend fun recordYouTubeMusicRemoteItems(
        remotePlaylistId: String,
        tracks: List<RemoteTrack>,
        firstLoad: Boolean,
        loadedAtSec: Long,
    )

    suspend fun createPlaylist(name: String): Long

    suspend fun importPlaylist(name: String, sourceName: String, m3uContent: String): Pair<Long, PlaylistImportLog>

    /** Creates or replaces the playlist previously imported from [sourceName]. */
    suspend fun syncImportedPlaylist(
        name: String,
        sourceName: String,
        m3uContent: String,
        replaceExisting: Boolean = true,
    ): Pair<Long, PlaylistImportLog>

    suspend fun matchLinkedPlaylistEntry(m3uContent: String): PlaylistImportLog =
        error("Playlist entry matching is unavailable")

    suspend fun syncLinkedPlaylist(
        playlistId: Long,
        m3uContent: String,
        replaceExisting: Boolean,
        firstSync: Boolean,
        syncedAtSec: Long,
    ): PlaylistImportLog

    suspend fun renamePlaylist(playlistId: Long, name: String)

    suspend fun setPlaylistCover(playlistId: Long, uri: String?)

    suspend fun deletePlaylist(playlistId: Long)

    suspend fun addToPlaylist(playlistId: Long, songIds: List<Long>)

    suspend fun removeFromPlaylist(playlistId: Long, songId: Long)

    suspend fun reorder(playlistId: Long, orderedSongIds: List<Long>)
}
