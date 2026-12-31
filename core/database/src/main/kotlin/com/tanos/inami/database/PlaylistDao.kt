package com.tanos.inami.database

import com.tanos.inami.data.PlaylistRowId
import com.tanos.inami.common.reorderedLike
import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

/** The playable copy [DuplicateResolver] kept for song `s`, when `s` itself can't be opened. */
private const val STAND_IN_URI =
    "SELECT k.mediaUri FROM songs k WHERE k.id = s.duplicateOfId AND k.isDeleted = 0 AND k.isUnavailable = 0"

/** Song `s` can't play: its file is gone, or its source is closed and no other copy stands in. */
private const val OUT_OF_REACH =
    "((s.isDeleted = 1 AND s.duplicateOfId IS NULL) OR (s.isUnavailable = 1 AND NOT EXISTS ($STAND_IN_URI)))"

@Dao
interface PlaylistDao {
    @Query("SELECT * FROM smart_playlists WHERE id > :afterId ORDER BY id LIMIT :limit")
    suspend fun remoteSmartPage(afterId: Long, limit: Int): List<SmartPlaylistEntity>

    @Query("SELECT * FROM smart_playlists WHERE id IN (:ids) ORDER BY id")
    suspend fun remoteSmartByIds(ids: List<Long>): List<SmartPlaylistEntity>

    @Query("SELECT id FROM smart_playlists ORDER BY id LIMIT :limit")
    suspend fun remoteSmartIds(limit: Int): List<Long>

    @androidx.room.RawQuery
    suspend fun remoteSmartSongs(query: androidx.room.RoomRawQuery): List<SongEntity>

    @androidx.room.RawQuery
    suspend fun remoteSmartSummary(query: androidx.room.RoomRawQuery): RemoteHostPlaylistSummary

    @androidx.room.RawQuery
    suspend fun remoteSmartExists(query: androidx.room.RoomRawQuery): Boolean

    @Query("""SELECT p.*,COUNT(ps.songId) AS trackCount,COALESCE(SUM(s.durationMs),0) AS durationMs,
        CASE WHEN EXISTS(SELECT 1 FROM cross_sync_playlist_links c WHERE c.localPlaylistId=p.id AND c.provider='YOUTUBE_MUSIC') THEN 'YOUTUBE_MUSIC'
             WHEN EXISTS(SELECT 1 FROM cross_sync_playlist_links c WHERE c.localPlaylistId=p.id) THEN 'LINKED'
             WHEN EXISTS(SELECT 1 FROM playlist_import_logs i WHERE i.playlistId=p.id) THEN 'IMPORTED' ELSE 'LOCAL' END AS source,
        (SELECT CASE WHEN c.lastSyncedAtSec IS NULL THEN 'PENDING' ELSE 'SYNCED' END
         FROM cross_sync_playlist_links c WHERE c.localPlaylistId=p.id ORDER BY c.provider LIMIT 1) AS syncState
        FROM playlists p LEFT JOIN playlist_songs ps ON ps.playlistId=p.id LEFT JOIN songs s ON s.id=ps.songId
        WHERE p.id > :afterId GROUP BY p.id ORDER BY p.id LIMIT :limit""")
    suspend fun remotePage(afterId: Long, limit: Int): List<RemoteHostPlaylistRow>

    @Query("""SELECT p.*,COUNT(ps.songId) AS trackCount,COALESCE(SUM(s.durationMs),0) AS durationMs,
        CASE WHEN EXISTS(SELECT 1 FROM cross_sync_playlist_links c WHERE c.localPlaylistId=p.id AND c.provider='YOUTUBE_MUSIC') THEN 'YOUTUBE_MUSIC'
             WHEN EXISTS(SELECT 1 FROM cross_sync_playlist_links c WHERE c.localPlaylistId=p.id) THEN 'LINKED'
             WHEN EXISTS(SELECT 1 FROM playlist_import_logs i WHERE i.playlistId=p.id) THEN 'IMPORTED' ELSE 'LOCAL' END AS source,
        (SELECT CASE WHEN c.lastSyncedAtSec IS NULL THEN 'PENDING' ELSE 'SYNCED' END
         FROM cross_sync_playlist_links c WHERE c.localPlaylistId=p.id ORDER BY c.provider LIMIT 1) AS syncState
        FROM playlists p LEFT JOIN playlist_songs ps ON ps.playlistId=p.id LEFT JOIN songs s ON s.id=ps.songId
        WHERE p.id IN (:ids) GROUP BY p.id ORDER BY p.id""")
    suspend fun remoteByIds(ids: List<Long>): List<RemoteHostPlaylistRow>

    @Query("""SELECT * FROM playlist_songs WHERE playlistId=:playlistId
        AND (position > :afterPosition OR (position=:afterPosition AND songId > :afterSongId))
        ORDER BY position,songId LIMIT :limit""")
    suspend fun remoteItems(playlistId: Long, afterPosition: Int, afterSongId: Long, limit: Int): List<PlaylistSongEntity>

    @Query("""SELECT EXISTS(SELECT 1 FROM playlists p WHERE p.id=:id AND
        (p.isSmart=1 OR EXISTS(SELECT 1 FROM cross_sync_playlist_links c WHERE c.localPlaylistId=p.id)
        OR EXISTS(SELECT 1 FROM playlist_import_logs i WHERE i.playlistId=p.id)))""")
    suspend fun remoteReadOnly(id: Long): Boolean

    @Query("""SELECT EXISTS(SELECT 1 FROM playlist_songs ps JOIN songs s ON s.id=ps.songId
        WHERE s.isDeleted=0 AND ((:entity='song' AND s.id=:id) OR (:entity='album' AND s.albumId=:id)
        OR (:entity='artist' AND s.artistId=:id)))""")
    suspend fun remoteContains(entity: String, id: Long): Boolean

    @Query("SELECT * FROM playlists WHERE isSmart = 0 ORDER BY name COLLATE NOCASE ASC")
    fun observePlaylists(): Flow<List<PlaylistEntity>>

    @Query("SELECT * FROM playlist_opens")
    fun observePlaylistOpens(): Flow<List<PlaylistOpenEntity>>

    @Query("INSERT OR IGNORE INTO playlist_opens(playlistId, openCount, lastOpenedAtSec) SELECT id, 0, 0 FROM playlists WHERE id = :playlistId")
    suspend fun ensurePlaylistOpenRow(playlistId: Long)

    @Query("UPDATE playlist_opens SET openCount = openCount + 1, lastOpenedAtSec = :nowSec WHERE playlistId = :playlistId")
    suspend fun incrementPlaylistOpen(playlistId: Long, nowSec: Long)

    // Two statements instead of an upsert: SQLite before Android 11 has no ON CONFLICT DO UPDATE.
    @Transaction
    suspend fun recordPlaylistOpened(playlistId: Long, nowSec: Long) {
        ensurePlaylistOpenRow(playlistId)
        incrementPlaylistOpen(playlistId, nowSec)
    }

    @Query("SELECT * FROM playlists WHERE id = :playlistId")
    fun observePlaylist(playlistId: Long): Flow<PlaylistEntity?>

    @Query(
        """
        SELECT s.id, s.title, s.artist, s.album, s.durationMs, s.artworkUri,
               CASE WHEN s.isUnavailable = 1 THEN COALESCE(($STAND_IN_URI), s.mediaUri) ELSE s.mediaUri END AS mediaUri,
               s.year, s.trackNumber, s.sizeBytes, s.dateAddedSec,
               COALESCE((SELECT COUNT(*) FROM play_events WHERE songId = s.id AND completed = 1), 0) AS playCount,
               (SELECT MAX(playedAtSec) FROM play_events WHERE songId = s.id AND completed = 1) AS lastPlayedSec
        FROM songs s
        JOIN playlist_songs ps ON ps.songId = s.id
        WHERE ps.playlistId = :playlistId
        ORDER BY ps.position ASC
        """,
    )
    fun observePlaylistTracks(playlistId: Long): Flow<List<SongListRow>>

    /** Every playlist's members in order, three narrow columns: enough for list counts, cover collages and lead artists. */
    @Query(
        """
        SELECT ps.playlistId AS playlistId, s.artworkUri AS artworkUri, s.artist AS artist
        FROM playlist_songs ps
        JOIN songs s ON s.id = ps.songId
        WHERE NOT (
            $OUT_OF_REACH
            AND EXISTS (
                SELECT 1 FROM cross_sync_remote_items i
                LEFT JOIN cross_sync_playlist_links l
                  ON l.provider = i.provider AND l.remotePlaylistId = i.remotePlaylistId
                WHERE i.localSongId = s.id
                  AND (l.localPlaylistId = ps.playlistId OR i.remotePlaylistId = 'local:' || ps.playlistId)
            )
        )
        ORDER BY ps.playlistId, ps.position
        """,
    )
    fun observePlaylistMemberArtwork(): Flow<List<PlaylistMemberArtworkRow>>

    // Duplicate-merged rows are hidden but still playable, so only scanner removals and revoked sources count.
    @Query(
        """
        SELECT s.id FROM songs s
        JOIN playlist_songs ps ON ps.songId = s.id
        WHERE ps.playlistId = :playlistId
          AND $OUT_OF_REACH
        """,
    )
    fun observeUnavailablePlaylistSongIds(playlistId: Long): Flow<List<Long>>

    @Query(
        """
        SELECT CAST(SUBSTR(r.remotePlaylistId, 7) AS INTEGER) AS playlistId, COUNT(*) AS count
        FROM cross_sync_remote_items r
        WHERE r.provider = 'RESOLVED' AND r.remotePlaylistId LIKE 'local:%'
          AND NOT EXISTS (
              SELECT 1 FROM cross_sync_remote_items y
              JOIN cross_sync_playlist_links l
                ON l.provider = y.provider AND l.remotePlaylistId = y.remotePlaylistId
              WHERE y.provider = 'YOUTUBE_MUSIC'
                AND l.localPlaylistId = CAST(SUBSTR(r.remotePlaylistId, 7) AS INTEGER)
                AND y.remoteTrackId = r.remoteTrackId
          )
          AND NOT EXISTS (
              SELECT 1 FROM playlist_songs ps
              JOIN songs s ON s.id = ps.songId
              WHERE ps.playlistId = CAST(SUBSTR(r.remotePlaylistId, 7) AS INTEGER)
                AND ps.songId = r.localSongId
                AND NOT $OUT_OF_REACH
          )
        GROUP BY r.remotePlaylistId
        """,
    )
    fun observeResolvedItemCounts(): Flow<List<PlaylistItemCountRow>>

    /** Artwork of matched online rows in playlist order, so imported playlists get covers that follow their songs. */
    @Query(
        """
        SELECT CAST(SUBSTR(remotePlaylistId, 7) AS INTEGER) AS playlistId, thumbnailUrl AS artworkUri, NULL AS artist
        FROM cross_sync_remote_items
        WHERE provider = 'RESOLVED' AND remotePlaylistId LIKE 'local:%'
          AND thumbnailUrl IS NOT NULL AND thumbnailUrl != ''
        ORDER BY remotePlaylistId, position
        """,
    )
    fun observeResolvedItemArtwork(): Flow<List<PlaylistMemberArtworkRow>>

    @Query("SELECT playlistId FROM playlist_songs WHERE songId = :songId")
    suspend fun playlistIdsContaining(songId: Long): List<Long>

    @Query("SELECT playlistId FROM playlist_songs WHERE songId = :songId")
    fun observePlaylistIdsContaining(songId: Long): Flow<List<Long>>

    @Query("SELECT EXISTS(SELECT 1 FROM playlist_songs WHERE playlistId = :playlistId AND songId = :songId)")
    suspend fun isMember(playlistId: Long, songId: Long): Boolean

    @Query("UPDATE playlist_songs SET songId = :newSongId WHERE playlistId = :playlistId AND songId = :oldSongId")
    suspend fun updateMemberSong(playlistId: Long, oldSongId: Long, newSongId: Long)

    @Query("UPDATE cross_sync_remote_items SET localSongId = :newSongId WHERE localSongId = :oldSongId")
    suspend fun repointOnlineRows(oldSongId: Long, newSongId: Long)

    @Query("UPDATE play_events SET songId = :newSongId WHERE songId = :oldSongId")
    suspend fun movePlays(oldSongId: Long, newSongId: Long)

    @Query("UPDATE recap_song_stats SET songId = :newSongId WHERE songId = :oldSongId")
    suspend fun moveRecapPlays(oldSongId: Long, newSongId: Long)

    /** Playlists and plays of a song whose place another file takes. Returns the number of playlists. */
    @Transaction
    suspend fun moveSongLinks(oldSongId: Long, newSongId: Long): Int {
        movePlays(oldSongId, newSongId)
        moveRecapPlays(oldSongId, newSongId)
        return replaceSongInPlaylists(oldSongId, newSongId)
    }

    @Transaction
    suspend fun replaceSongInPlaylists(oldSongId: Long, newSongId: Long): Int {
        if (oldSongId == newSongId) return 0
        repointOnlineRows(oldSongId, newSongId)
        val playlistIds = playlistIdsContaining(oldSongId)
        playlistIds.forEach { playlistId ->
            if (isMember(playlistId, newSongId)) {
                removeMember(playlistId, oldSongId)
            } else {
                updateMemberSong(playlistId, oldSongId, newSongId)
            }
        }
        return playlistIds.size
    }

    @Query("SELECT songId FROM playlist_songs WHERE playlistId = :playlistId ORDER BY position ASC")
    suspend fun playlistSongIds(playlistId: Long): List<Long>

    @Query("SELECT * FROM playlist_songs WHERE playlistId = :playlistId ORDER BY position ASC")
    suspend fun playlistMembers(playlistId: Long): List<PlaylistSongEntity>

    @Query("SELECT * FROM cross_sync_playlist_links WHERE provider = 'YOUTUBE_MUSIC' ORDER BY createdAtSec ASC")
    fun observeYouTubeMusicLinks(): Flow<List<CrossSyncPlaylistLinkEntity>>

    @Query("SELECT * FROM cross_sync_playlist_links WHERE provider = 'YOUTUBE_MUSIC' ORDER BY createdAtSec ASC")
    suspend fun youtubeMusicLinks(): List<CrossSyncPlaylistLinkEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertCrossSyncLink(link: CrossSyncPlaylistLinkEntity)

    @Query("SELECT * FROM online_playlist_copies")
    fun observeOnlineCopies(): Flow<List<OnlinePlaylistCopyEntity>>

    @Query("SELECT * FROM online_playlist_copies")
    suspend fun onlineCopies(): List<OnlinePlaylistCopyEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertOnlineCopy(copy: OnlinePlaylistCopyEntity)

    @Query("DELETE FROM online_playlist_copies WHERE localPlaylistId = :localPlaylistId")
    suspend fun deleteOnlineCopy(localPlaylistId: Long)

    @Query(
        "UPDATE cross_sync_playlist_links SET orderChangedAtMs = :atMs " +
            "WHERE localPlaylistId = :localPlaylistId AND provider = 'YOUTUBE_MUSIC'",
    )
    suspend fun markOrderChanged(localPlaylistId: Long, atMs: Long)

    /** Leaves a change alone that the user made after the one of [sentAtMs] was sent. */
    @Query(
        "UPDATE cross_sync_playlist_links SET orderChangedAtMs = 0 " +
            "WHERE localPlaylistId = :localPlaylistId AND provider = 'YOUTUBE_MUSIC' AND orderChangedAtMs = :sentAtMs",
    )
    suspend fun clearOrderChange(localPlaylistId: Long, sentAtMs: Long)

    @Query(
        "UPDATE cross_sync_playlist_links SET nameChangedAtMs = :atMs " +
            "WHERE localPlaylistId = :localPlaylistId AND provider = 'YOUTUBE_MUSIC'",
    )
    suspend fun markNameChanged(localPlaylistId: Long, atMs: Long)

    @Query(
        "UPDATE cross_sync_playlist_links SET nameChangedAtMs = 0 " +
            "WHERE localPlaylistId = :localPlaylistId AND provider = 'YOUTUBE_MUSIC' AND nameChangedAtMs = :sentAtMs",
    )
    suspend fun clearNameChange(localPlaylistId: Long, sentAtMs: Long)

    /** A playlist that came from YouTube Music has one name, so a new one goes online too. */
    @Transaction
    suspend fun renameByUser(playlistId: Long, name: String, nowMs: Long) {
        renamePlaylist(playlistId, name)
        val link = youtubeMusicLink(playlistId) ?: return
        if (link.onlineOrigin && !link.autoLinked && !link.followOnly) markNameChanged(playlistId, nowMs)
    }

    @Query("DELETE FROM cross_sync_playlist_links WHERE localPlaylistId = :localPlaylistId AND provider = 'YOUTUBE_MUSIC'")
    suspend fun deleteYouTubeMusicLink(localPlaylistId: Long)

    @Query("SELECT * FROM cross_sync_playlist_links WHERE provider = 'YOUTUBE_MUSIC' AND autoDownloadOwner = :owner")
    suspend fun autoDownloadClaims(owner: String): List<CrossSyncPlaylistLinkEntity>

    @Query("SELECT * FROM cross_sync_pending_downloads WHERE playlistId = :playlistId")
    suspend fun pendingCrossSyncDownloadsFor(playlistId: Long): List<CrossSyncPendingDownloadEntity>

    @Transaction
    suspend fun insertAutoDownloadCopy(playlist: PlaylistEntity, link: CrossSyncPlaylistLinkEntity): Long {
        val playlistId = insertPlaylist(playlist)
        upsertCrossSyncLink(link.copy(localPlaylistId = playlistId))
        return playlistId
    }

    @Query(
        "UPDATE cross_sync_playlist_links SET lastSyncedAtSec = :syncedAtSec " +
            "WHERE localPlaylistId = :localPlaylistId AND provider = 'YOUTUBE_MUSIC'",
    )
    suspend fun markYouTubeMusicLinkSynced(localPlaylistId: Long, syncedAtSec: Long)

    @Query("SELECT * FROM cross_sync_playlist_links WHERE provider = 'YOUTUBE_MUSIC' AND localPlaylistId = :localPlaylistId")
    suspend fun youtubeMusicLink(localPlaylistId: Long): CrossSyncPlaylistLinkEntity?

    @Query(
        "UPDATE cross_sync_playlist_links SET followOnly = :followOnly " +
            "WHERE localPlaylistId = :localPlaylistId AND provider = 'YOUTUBE_MUSIC'",
    )
    suspend fun setLinkFollowOnly(localPlaylistId: Long, followOnly: Boolean)

    @Query(
        "SELECT * FROM cross_sync_remote_items WHERE provider = 'YOUTUBE_MUSIC' " +
            "AND remotePlaylistId = :remotePlaylistId ORDER BY position ASC",
    )
    suspend fun youtubeMusicRemoteItems(remotePlaylistId: String): List<CrossSyncRemoteItemEntity>

    @Query(
        "SELECT items.* FROM cross_sync_remote_items items " +
            "JOIN cross_sync_playlist_links links ON links.provider = items.provider " +
            "AND links.remotePlaylistId = items.remotePlaylistId " +
            "WHERE links.localPlaylistId = :localPlaylistId AND links.provider = 'YOUTUBE_MUSIC' " +
            "ORDER BY items.position ASC",
    )
    fun observeYouTubeMusicRemoteItems(localPlaylistId: Long): Flow<List<CrossSyncRemoteItemEntity>>

    /** Rows of the linked online playlist that no playable library song stands in for. */
    @Query(
        """
        SELECT items.* FROM cross_sync_remote_items items
        JOIN cross_sync_playlist_links links
          ON links.provider = items.provider AND links.remotePlaylistId = items.remotePlaylistId
        WHERE links.localPlaylistId = :localPlaylistId AND links.provider = 'YOUTUBE_MUSIC'
          AND NOT EXISTS (
              SELECT 1 FROM playlist_songs ps
              JOIN songs s ON s.id = ps.songId
              WHERE ps.playlistId = links.localPlaylistId
                AND ps.songId = items.localSongId
                AND NOT $OUT_OF_REACH
          )
        ORDER BY items.position ASC
        """,
    )
    fun observeUnbackedYouTubeMusicItems(localPlaylistId: Long): Flow<List<CrossSyncRemoteItemEntity>>

    /** Every online row of a playlist: its linked online playlist's first, then the ones only this phone lists. */
    @Query(
        """
        SELECT * FROM cross_sync_remote_items
        WHERE (provider = 'RESOLVED' AND remotePlaylistId = 'local:' || :playlistId)
           OR (provider = 'YOUTUBE_MUSIC' AND remotePlaylistId = (
               SELECT remotePlaylistId FROM cross_sync_playlist_links
               WHERE localPlaylistId = :playlistId AND provider = 'YOUTUBE_MUSIC'
           ))
        ORDER BY CASE WHEN provider = 'YOUTUBE_MUSIC' THEN 0 ELSE 1 END, position
        """,
    )
    fun observeOnlineItems(playlistId: Long): Flow<List<CrossSyncRemoteItemEntity>>

    @Query(
        """
        SELECT * FROM cross_sync_remote_items
        WHERE (provider = 'RESOLVED' AND remotePlaylistId = 'local:' || :playlistId)
           OR (provider = 'YOUTUBE_MUSIC' AND remotePlaylistId = (
               SELECT remotePlaylistId FROM cross_sync_playlist_links
               WHERE localPlaylistId = :playlistId AND provider = 'YOUTUBE_MUSIC'
           ))
        ORDER BY CASE WHEN provider = 'YOUTUBE_MUSIC' THEN 0 ELSE 1 END, position
        """,
    )
    suspend fun onlineItems(playlistId: Long): List<CrossSyncRemoteItemEntity>

    @Query(
        "UPDATE cross_sync_remote_items SET localSongId = :songId " +
            "WHERE provider = :provider AND remotePlaylistId = :remotePlaylistId AND remoteTrackId = :remoteTrackId",
    )
    suspend fun setOnlineItemSong(provider: String, remotePlaylistId: String, remoteTrackId: String, songId: Long?)

    @Query("SELECT * FROM cross_sync_outgoing WHERE playlistId = :playlistId ORDER BY createdAtSec, rowid")
    fun observeOutgoing(playlistId: Long): Flow<List<CrossSyncOutgoingEntity>>

    @Query("SELECT * FROM cross_sync_outgoing ORDER BY createdAtSec, rowid")
    fun observeAllOutgoing(): Flow<List<CrossSyncOutgoingEntity>>

    @Query("SELECT * FROM cross_sync_outgoing WHERE playlistId = :playlistId ORDER BY createdAtSec, rowid")
    suspend fun outgoing(playlistId: Long): List<CrossSyncOutgoingEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertOutgoing(items: List<CrossSyncOutgoingEntity>)

    @Transaction
    suspend fun deleteOutgoing(playlistId: Long, itemKeys: List<String>) {
        itemKeys.chunked(BIND_CHUNK).forEach { deleteOutgoingChunk(playlistId, it) }
    }

    @Query("DELETE FROM cross_sync_outgoing WHERE playlistId = :playlistId AND itemKey IN (:itemKeys)")
    suspend fun deleteOutgoingChunk(playlistId: Long, itemKeys: List<String>)

    @Query("DELETE FROM cross_sync_outgoing WHERE playlistId = :playlistId")
    suspend fun clearOutgoing(playlistId: Long)

    @Query(
        """
        UPDATE cross_sync_outgoing
        SET kind = CASE WHEN kind = 'REMOVE' THEN 'REMOVE' ELSE 'ADD' END, errorReason = NULL
        WHERE (:playlistId IS NULL OR playlistId = :playlistId)
          AND (kind = 'ADD_FAILED' OR (kind = 'REMOVE' AND errorReason IS NOT NULL) OR (:includeNoMatch AND kind = 'NO_MATCH'))
        """,
    )
    suspend fun requeueOutgoing(playlistId: Long?, includeNoMatch: Boolean)

    @Query(
        "SELECT * FROM cross_sync_pending_downloads WHERE playlistId = :playlistId ORDER BY position ASC",
    )
    fun observePendingCrossSyncDownloads(playlistId: Long): Flow<List<CrossSyncPendingDownloadEntity>>

    @Query("SELECT * FROM cross_sync_pending_downloads ORDER BY createdAtSec ASC")
    fun observeAllPendingCrossSyncDownloads(): Flow<List<CrossSyncPendingDownloadEntity>>

    @Query("SELECT * FROM cross_sync_pending_downloads ORDER BY createdAtSec ASC")
    suspend fun pendingCrossSyncDownloads(): List<CrossSyncPendingDownloadEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertPendingCrossSyncDownload(pending: CrossSyncPendingDownloadEntity)

    @Query(
        "UPDATE cross_sync_pending_downloads SET terminalState = :terminalState, errorReason = :errorReason " +
            "WHERE downloadId = :downloadId",
    )
    suspend fun markPendingCrossSyncDownloadTerminal(
        downloadId: String,
        terminalState: String?,
        errorReason: String?,
    )

    @Query("DELETE FROM cross_sync_pending_downloads WHERE downloadId = :downloadId")
    suspend fun deletePendingCrossSyncDownload(downloadId: String)

    @Query(
        """
        DELETE FROM cross_sync_pending_downloads
        WHERE NOT EXISTS (
            SELECT 1 FROM cross_sync_remote_items AS items
            LEFT JOIN cross_sync_playlist_links AS links
              ON items.provider = links.provider AND items.remotePlaylistId = links.remotePlaylistId
            WHERE items.remoteTrackId = cross_sync_pending_downloads.remoteTrackId
              AND (
                  links.localPlaylistId = cross_sync_pending_downloads.playlistId
                  OR items.remotePlaylistId = 'local:' || cross_sync_pending_downloads.playlistId
              )
        )
        """,
    )
    suspend fun deleteOrphanedPendingCrossSyncDownloads()

    @Query(
        "DELETE FROM cross_sync_remote_items WHERE provider = 'YOUTUBE_MUSIC' " +
            "AND remotePlaylistId = :remotePlaylistId",
    )
    suspend fun deleteYouTubeMusicRemoteItems(remotePlaylistId: String)

    @Insert
    suspend fun insertRemoteItems(items: List<CrossSyncRemoteItemEntity>)

    // "RESOLVED" rows are import-resolve results attached to a plain local playlist
    // (remotePlaylistId = "local:<playlistId>"); they never take part in cross-sync.
    @Query(
        "SELECT * FROM cross_sync_remote_items WHERE provider = 'RESOLVED' " +
            "AND remotePlaylistId = :key ORDER BY position ASC",
    )
    fun observeResolvedItems(key: String): Flow<List<CrossSyncRemoteItemEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertResolvedItems(items: List<CrossSyncRemoteItemEntity>)

    @Query("DELETE FROM cross_sync_remote_items WHERE provider = 'RESOLVED' AND remotePlaylistId = :key")
    suspend fun deleteResolvedItems(key: String)

    @Query("SELECT * FROM spotify_playlist_links WHERE spotifyPlaylistId = :spotifyPlaylistId")
    suspend fun spotifyPlaylistLink(spotifyPlaylistId: String): SpotifyPlaylistLinkEntity?

    @Query("SELECT * FROM spotify_playlist_links WHERE localPlaylistId = :localPlaylistId")
    fun observeSpotifyPlaylistLink(localPlaylistId: Long): Flow<SpotifyPlaylistLinkEntity?>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertSpotifyPlaylistLink(link: SpotifyPlaylistLinkEntity)

    @Query(
        "SELECT COALESCE(MAX(position), -1) FROM cross_sync_remote_items " +
            "WHERE provider = 'RESOLVED' AND remotePlaylistId = :key",
    )
    suspend fun maxResolvedPosition(key: String): Int

    @Delete
    suspend fun deleteOnlineItems(items: List<CrossSyncRemoteItemEntity>)

    /**
     * Points online rows at library songs and puts those songs in the playlist where the rows stand. The rows stay, so
     * a song whose file goes missing plays online again.
     */
    @Transaction
    suspend fun backOnlineItems(playlistId: Long, songByTrackId: Map<String, Long>, addedAtSec: Long): Int {
        if (songByTrackId.isEmpty()) return 0
        onlineItems(playlistId).forEach { item ->
            val songId = songByTrackId[item.remoteTrackId] ?: return@forEach
            if (item.localSongId != songId) {
                // The song that stood here before lost its file; two members for one row would show it twice.
                item.localSongId?.let { removeMember(playlistId, it) }
                setOnlineItemSong(item.provider, item.remotePlaylistId, item.remoteTrackId, songId)
            }
        }
        deleteOutgoing(playlistId, songByTrackId.values.map(::outgoingSongKey))
        val members = playlistMembers(playlistId)
        val planned = placeBackedSongs(
            playlistId = playlistId,
            members = members,
            onlineItems = onlineItems(playlistId),
            songsToPlace = songByTrackId.values.toSet(),
            addedAtSec = addedAtSec,
        )
        if (planned != members) {
            clearMembers(playlistId)
            insertMembers(planned)
        }
        return planned.size - members.size
    }

    @Transaction
    suspend fun backPendingDownload(
        playlistId: Long,
        remoteTrackId: String,
        localSongId: Long,
        downloadId: String,
        addedAtSec: Long,
    ): Boolean {
        if (onlineItems(playlistId).none { it.remoteTrackId == remoteTrackId }) return false
        backOnlineItems(playlistId, mapOf(remoteTrackId to localSongId), addedAtSec)
        deletePendingCrossSyncDownload(downloadId)
        return true
    }

    /** Adds library songs at the end; in a playlist that syncs both ways they also wait to go online. */
    @Transaction
    suspend fun addMembers(playlistId: Long, songs: List<SongEntity>, nowSec: Long) {
        val start = maxPosition(playlistId) + 1
        insertMembers(
            songs.mapIndexed { offset, song ->
                PlaylistSongEntity(playlistId = playlistId, songId = song.id, position = start + offset, addedAtSec = nowSec)
            },
        )
        val link = youtubeMusicLink(playlistId)?.takeUnless { it.followOnly } ?: return
        val online = youtubeMusicRemoteItems(link.remotePlaylistId).mapNotNullTo(HashSet()) { it.localSongId }
        upsertOutgoing(songs.filterNot { it.id in online }.map { it.toOutgoingAdd(playlistId, nowSec) })
    }

    @Transaction
    suspend fun addOwnOnlineItems(playlistId: Long, items: List<CrossSyncRemoteItemEntity>, uploadable: Set<String>, nowSec: Long) {
        val known = onlineItems(playlistId).associateBy { it.remoteTrackId }
        val key = "local:$playlistId"
        val base = maxResolvedPosition(key) + 1
        val fresh = items.filter { known[it.remoteTrackId]?.provider != "YOUTUBE_MUSIC" }
        upsertResolvedItems(
            fresh.mapIndexed { index, item ->
                item.copy(
                    provider = "RESOLVED",
                    remotePlaylistId = key,
                    position = base + index,
                    localSongId = known[item.remoteTrackId]?.localSongId,
                )
            },
        )
        val link = youtubeMusicLink(playlistId) ?: return
        val wanted = fresh.map { it.remoteTrackId }
        deleteOutgoing(playlistId, wanted.map(::outgoingVideoKey))
        if (link.followOnly) return
        upsertOutgoing(fresh.filter { it.remoteTrackId in uploadable }.map { it.toOutgoingAdd(playlistId, nowSec) })
    }

    /** Puts [item] where the playlist's own online row [remoteTrackId] stands. */
    @Transaction
    suspend fun replaceOwnOnlineItem(
        playlistId: Long,
        remoteTrackId: String,
        item: CrossSyncRemoteItemEntity,
        uploadable: Boolean,
        nowSec: Long,
    ) {
        val items = onlineItems(playlistId)
        val old = items.firstOrNull { it.provider == "RESOLVED" && it.remoteTrackId == remoteTrackId } ?: return
        deleteOnlineItems(listOf(old))
        if (items.any { it.remoteTrackId == item.remoteTrackId }) return
        val placed = item.copy(
            provider = old.provider,
            remotePlaylistId = old.remotePlaylistId,
            position = old.position,
            addedAtSec = old.addedAtSec,
            localSongId = old.localSongId,
        )
        upsertResolvedItems(listOf(placed))
        val link = youtubeMusicLink(playlistId) ?: return
        if (uploadable && !link.followOnly) upsertOutgoing(listOf(placed.toOutgoingAdd(playlistId, nowSec)))
    }

    /** Takes a song out, together with its online row, which must not bring the song back. */
    @Transaction
    suspend fun removeSongAndItsOnlineItem(playlistId: Long, songId: Long, nowSec: Long) {
        removeMember(playlistId, songId)
        deleteOutgoing(playlistId, listOf(outgoingSongKey(songId)))
        val backed = onlineItems(playlistId).filter { it.localSongId == songId }
        if (backed.isNotEmpty()) dropOnlineItems(playlistId, backed, nowSec)
    }

    @Transaction
    suspend fun removeOnlineItems(playlistId: Long, remoteTrackIds: Set<String>, nowSec: Long) {
        val items = onlineItems(playlistId).filter { it.remoteTrackId in remoteTrackIds }
        items.forEach { item -> item.localSongId?.let { removeMember(playlistId, it) } }
        dropOnlineItems(playlistId, items, nowSec)
    }

    private suspend fun dropOnlineItems(playlistId: Long, items: List<CrossSyncRemoteItemEntity>, nowSec: Long) {
        val link = youtubeMusicLink(playlistId)
        deleteOnlineItems(items)
        deleteOutgoing(playlistId, items.map { outgoingVideoKey(it.remoteTrackId) })
        if (link == null) return
        upsertOutgoing(
            items.filter { it.provider == "YOUTUBE_MUSIC" }.map { item ->
                item.toOutgoingAdd(playlistId, nowSec).copy(
                    kind = if (link.followOnly) OutgoingKind.HIDDEN.name else OutgoingKind.REMOVE.name,
                )
            },
        )
    }

    /** Queues what only this phone lists. Songs with an answer already, such as "keep on this phone", stay as they are. */
    @Transaction
    suspend fun queueUnlistedForUpload(playlistId: Long, songs: List<SongEntity>, uploadable: Set<String>, nowSec: Long) {
        val items = onlineItems(playlistId)
        val backed = items.mapNotNullTo(HashSet()) { it.localSongId }
        val answered = outgoing(playlistId).mapTo(HashSet()) { it.itemKey }
        upsertOutgoing(
            songs.filter { it.id !in backed && outgoingSongKey(it.id) !in answered }
                .map { it.toOutgoingAdd(playlistId, nowSec) } +
                items.filter { it.provider == "RESOLVED" && it.remoteTrackId in uploadable }
                    .filter { outgoingVideoKey(it.remoteTrackId) !in answered }
                    .map { it.toOutgoingAdd(playlistId, nowSec) },
        )
    }

    /** Stops following the online playlist but keeps its rows as this playlist's own. */
    @Transaction
    suspend fun unlinkKeepingOnlineItems(playlistId: Long) {
        val link = youtubeMusicLink(playlistId) ?: return
        val key = "local:$playlistId"
        val linked = youtubeMusicRemoteItems(link.remotePlaylistId)
        val own = onlineItems(playlistId).filter { it.provider == "RESOLVED" }
        val linkedIds = linked.mapTo(HashSet()) { it.remoteTrackId }
        deleteYouTubeMusicRemoteItems(link.remotePlaylistId)
        deleteResolvedItems(key)
        upsertResolvedItems(
            (linked + own.filterNot { it.remoteTrackId in linkedIds }).mapIndexed { index, item ->
                item.copy(provider = "RESOLVED", remotePlaylistId = key, position = index)
            },
        )
        deleteYouTubeMusicLink(playlistId)
        clearOutgoing(playlistId)
        if (link.cameFromOnline) upsertOnlineCopy(OnlinePlaylistCopyEntity(playlistId, link.remotePlaylistId))
    }

    /** A song that reached the online playlist: it gets the row the next load would bring, already backed. */
    @Transaction
    suspend fun completeOutgoingAdd(item: CrossSyncOutgoingEntity, row: CrossSyncRemoteItemEntity) {
        val existing = youtubeMusicRemoteItems(row.remotePlaylistId)
        if (existing.none { it.remoteTrackId == row.remoteTrackId }) {
            insertRemoteItems(listOf(row.copy(position = (existing.maxOfOrNull { it.position } ?: -1) + 1)))
        } else if (row.localSongId != null) {
            setOnlineItemSong(row.provider, row.remotePlaylistId, row.remoteTrackId, row.localSongId)
        }
        deleteOnlineItems(
            onlineItems(item.playlistId).filter {
                it.provider == "RESOLVED" && (it.remoteTrackId == row.remoteTrackId || it.remoteTrackId == item.remoteTrackId)
            },
        )
        deleteOutgoing(item.playlistId, listOf(item.itemKey))
    }

    /** Fills a discovered artist into online rows that have none; preserves position/addedAtSec. */
    @Query(
        "UPDATE cross_sync_remote_items SET artist = :artist " +
            "WHERE remoteTrackId = :remoteTrackId AND (artist IS NULL OR artist = '')",
    )
    suspend fun backfillRemoteItemArtist(remoteTrackId: String, artist: String)

    @Query(
        "UPDATE cross_sync_remote_items SET thumbnailUrl = :thumbnailUrl " +
            "WHERE remoteTrackId = :remoteTrackId AND (thumbnailUrl IS NULL OR thumbnailUrl = '')",
    )
    suspend fun backfillRemoteItemArtwork(remoteTrackId: String, thumbnailUrl: String)

    @Transaction
    suspend fun recordYouTubeMusicRemoteItems(
        remotePlaylistId: String,
        incoming: List<CrossSyncRemoteItemEntity>,
        firstLoad: Boolean,
        loadedAtSec: Long,
        justAddedIds: Set<String> = emptySet(),
        justRemovedIds: Set<String> = emptySet(),
        orderJustSent: Boolean = false,
    ) {
        val existing = youtubeMusicRemoteItems(remotePlaylistId)
        val link = youtubeMusicLinks().firstOrNull { it.remotePlaylistId == remotePlaylistId }
        val outgoing = link?.let { outgoing(it.localPlaylistId) }.orEmpty()
        val keepOrder = orderJustSent || (link != null && link.orderChangedAtMs > 0)
        val planned = planRemotePlaylistItems(
            remotePlaylistId = remotePlaylistId,
            existing = existing,
            incoming = incoming,
            firstLoad = firstLoad,
            loadedAtSec = loadedAtSec,
            removingIds = outgoing.filter { it.kind == OutgoingKind.REMOVE.name || it.kind == OutgoingKind.HIDDEN.name }
                .mapNotNullTo(justRemovedIds.toHashSet()) { it.remoteTrackId },
            justAddedIds = justAddedIds,
            keepOrder = keepOrder,
        )
        deleteYouTubeMusicRemoteItems(remotePlaylistId)
        insertRemoteItems(planned)
        if (link == null || link.autoLinked) return
        settleRemovedOnline(link, existing, planned, outgoing, loadedAtSec)
        if (link.cameFromOnline && !keepOrder) followOnlineOrder(link.localPlaylistId, planned)
    }

    private suspend fun followOnlineOrder(playlistId: Long, rows: List<CrossSyncRemoteItemEntity>) {
        val current = playlistSongIds(playlistId)
        val wanted = current.reorderedLike(rows.mapNotNull { it.localSongId })
        if (wanted != current) reorder(playlistId, wanted)
    }

    private suspend fun settleRemovedOnline(
        link: CrossSyncPlaylistLinkEntity,
        before: List<CrossSyncRemoteItemEntity>,
        after: List<CrossSyncRemoteItemEntity>,
        outgoing: List<CrossSyncOutgoingEntity>,
        nowSec: Long,
    ) {
        val playlistId = link.localPlaylistId
        val backed = after.mapNotNullTo(HashSet()) { it.localSongId }
        val present = after.mapTo(HashSet()) { it.remoteTrackId }
        val members = playlistSongIds(playlistId).toHashSet()
        val returned = outgoing.filter {
            it.kind == OutgoingKind.REMOVED_ONLINE.name && (it.remoteTrackId in present || it.songId !in members)
        }
        if (returned.isNotEmpty()) deleteOutgoing(playlistId, returned.map { it.itemKey })
        returned.filter { it.remoteTrackId in present && it.songId in members }.forEach { item ->
            setOnlineItemSong("YOUTUBE_MUSIC", link.remotePlaylistId, item.remoteTrackId!!, item.songId)
        }
        val gone = before.filter { it.remoteTrackId !in present && it.localSongId in members && it.localSongId !in backed }
        if (gone.isEmpty()) return
        // A playlist that came from YouTube Music follows it; in the user's own playlists nothing goes unasked.
        if (link.cameFromOnline) {
            gone.forEach { removeMember(playlistId, it.localSongId!!) }
        } else {
            upsertOutgoing(
                gone.map { item ->
                    CrossSyncOutgoingEntity(
                        playlistId = playlistId,
                        itemKey = outgoingSongKey(item.localSongId!!),
                        songId = item.localSongId,
                        remoteTrackId = item.remoteTrackId,
                        kind = OutgoingKind.REMOVED_ONLINE.name,
                        title = item.title,
                        artist = item.artist,
                        createdAtSec = nowSec,
                    )
                },
            )
        }
    }

    @Transaction
    @Query("SELECT * FROM playlist_import_logs WHERE playlistId = :playlistId LIMIT 1")
    fun observeImportLog(playlistId: Long): Flow<PlaylistImportLogWithItems?>

    @Transaction
    @Query("SELECT * FROM playlist_import_logs WHERE sourceName = :sourceName LIMIT 1")
    suspend fun importLogBySource(sourceName: String): PlaylistImportLogWithItems?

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

    @Update
    suspend fun updateImportLog(log: PlaylistImportLogEntity)

    @Query("DELETE FROM playlist_import_items WHERE importLogId = :importLogId")
    suspend fun deleteImportItems(importLogId: Long)

    @Query("UPDATE playlists SET name = :name WHERE id = :playlistId")
    suspend fun renamePlaylist(playlistId: Long, name: String)

    @Query("UPDATE playlists SET customArtworkUri = :uri WHERE id = :playlistId")
    suspend fun setCustomArtwork(playlistId: Long, uri: String?)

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
            PlaylistSongEntity(playlistId, songId, index, importedAtSec)
        })
        val logId = insertImportLog(PlaylistImportLogEntity(
            playlistId = playlistId,
            sourceName = sourceName,
            importedAtSec = importedAtSec,
        ))
        insertImportItems(items.map { it.copy(importLogId = logId) })
        return playlistId
    }

    /** Keeps the name: the person may have given the playlist another one since the first import. */
    @Transaction
    suspend fun replaceImportedPlaylist(
        playlistId: Long,
        songIds: List<Long>,
        log: PlaylistImportLogEntity,
        items: List<PlaylistImportItemEntity>,
    ) {
        clearMembers(playlistId)
        insertMembers(songIds.distinct().mapIndexed { index, songId ->
            PlaylistSongEntity(playlistId, songId, index, log.importedAtSec)
        })
        updateImportLog(log)
        deleteImportItems(log.id)
        insertImportItems(items.map { it.copy(importLogId = log.id) })
    }

    @Transaction
    suspend fun syncLinkedPlaylistMembers(
        playlistId: Long,
        matchedSongIds: List<Long>,
        replaceExisting: Boolean,
        firstSync: Boolean,
        syncedAtSec: Long,
    ) {
        val existing = playlistMembers(playlistId)
        clearMembers(playlistId)
        insertMembers(planLinkedPlaylistMembers(
            playlistId = playlistId,
            existing = existing,
            matchedSongIds = matchedSongIds,
            replaceExisting = replaceExisting,
            firstSync = firstSync,
            syncedAtSec = syncedAtSec,
        ))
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
        val existing = playlistMembers(playlistId).associateBy { it.songId }
        val now = kotlin.time.Clock.System.now().epochSeconds
        clearMembers(playlistId)
        insertMembers(
            // A song added while the user was dragging is not in their order yet; it keeps its place at the end.
            (orderedSongIds + existing.keys.minus(orderedSongIds.toSet())).mapIndexed { index, songId ->
                PlaylistSongEntity(
                    playlistId = playlistId,
                    songId = songId,
                    position = index,
                    addedAtSec = existing[songId]?.addedAtSec?.takeIf { it > 0 } ?: now,
                )
            },
        )
    }

    @Query("SELECT id FROM songs WHERE id IN (:songIds) AND isDeleted = 0 AND isUnavailable = 0")
    suspend fun songIdsInLibrary(songIds: List<Long>): List<Long>

    /** Makes [songIds] the whole playlist. Does nothing and returns false when it no longer holds [expected]. */
    @Transaction
    suspend fun replaceMembersIfUnchanged(playlistId: Long, expected: List<Long>, songIds: List<Long>): Boolean {
        if (playlistSongIds(playlistId) != expected) return false
        if (songIds == expected) return true
        val addedAt = playlistMembers(playlistId).associate { it.songId to it.addedAtSec }
        val now = kotlin.time.Clock.System.now().epochSeconds
        clearMembers(playlistId)
        insertMembers(
            songIds.mapIndexed { index, songId ->
                PlaylistSongEntity(
                    playlistId = playlistId,
                    songId = songId,
                    position = index,
                    addedAtSec = addedAt[songId]?.takeIf { it > 0 } ?: now,
                )
            },
        )
        return true
    }

    @Transaction
    suspend fun deletePlaylistIfUnchanged(playlist: PlaylistEntity, expected: List<Long>): Boolean {
        if (playlistSongIds(playlist.id) != expected) return false
        deleteResolvedItems("local:${playlist.id}")
        deletePlaylist(playlist)
        return true
    }

    /** Saves the order in which a synced playlist is [shown], files and online songs mixed, and queues it to go online. */
    @Transaction
    suspend fun reorderRows(playlistId: Long, shown: List<PlaylistRowId>, nowMs: Long) {
        val link = youtubeMusicLink(playlistId) ?: return
        val rows = youtubeMusicRemoteItems(link.remotePlaylistId)
        val rowById = rows.associateBy { it.remoteTrackId }
        val rowBySong = rows.filter { it.localSongId != null }.associateBy { it.localSongId }
        val songs = playlistSongIds(playlistId)
        reorder(playlistId, songs.reorderedLike(shown.mapNotNull { it.songId ?: rowById[it.trackId]?.localSongId }))
        val current = rows.map { it.remoteTrackId }
        val wanted = current.reorderedLike(shown.mapNotNull { it.trackId ?: rowBySong[it.songId]?.remoteTrackId })
        if (wanted == current) return
        deleteYouTubeMusicRemoteItems(link.remotePlaylistId)
        insertRemoteItems(wanted.mapIndexed { index, id -> rowById.getValue(id).copy(position = index) })
        if (!link.followOnly) markOrderChanged(playlistId, nowMs)
    }
}

private fun SongEntity.toOutgoingAdd(playlistId: Long, nowSec: Long) = CrossSyncOutgoingEntity(
    playlistId = playlistId,
    itemKey = outgoingSongKey(id),
    songId = id,
    kind = OutgoingKind.ADD.name,
    title = title,
    artist = artist,
    createdAtSec = nowSec,
)

private fun CrossSyncRemoteItemEntity.toOutgoingAdd(playlistId: Long, nowSec: Long) = CrossSyncOutgoingEntity(
    playlistId = playlistId,
    itemKey = outgoingVideoKey(remoteTrackId),
    remoteTrackId = remoteTrackId,
    kind = OutgoingKind.ADD.name,
    title = title,
    artist = artist,
    createdAtSec = nowSec,
)

fun outgoingSongKey(songId: Long): String = "song:$songId"

fun outgoingVideoKey(remoteTrackId: String): String = "video:$remoteTrackId"

/**
 * Inserts [songsToPlace] next to the songs their online rows stand between, and leaves every other song where the user
 * put it. Rows of a linked playlist lead the phone-only songs; rows only this phone lists follow them.
 */
internal fun placeBackedSongs(
    playlistId: Long,
    members: List<PlaylistSongEntity>,
    onlineItems: List<CrossSyncRemoteItemEntity>,
    songsToPlace: Set<Long>,
    addedAtSec: Long,
): List<PlaylistSongEntity> {
    val order = members.mapTo(ArrayList(members.size + songsToPlace.size)) { it.songId }
    val present = order.toHashSet()
    onlineItems.groupBy { it.provider }.forEach { (provider, items) ->
        var previous: Long? = null
        items.sortedBy { it.position }.forEachIndexed { index, item ->
            val songId = item.localSongId ?: return@forEachIndexed
            if (songId !in present) {
                if (songId !in songsToPlace) return@forEachIndexed
                val anchor = previous
                val at = if (anchor != null) {
                    order.indexOf(anchor) + 1
                } else {
                    items.subList(index + 1, items.size)
                        .firstNotNullOfOrNull { later -> later.localSongId?.takeIf { it in present } }
                        ?.let(order::indexOf)
                        ?: if (provider == "YOUTUBE_MUSIC") 0 else order.size
                }
                order.add(at, songId)
                present += songId
            }
            previous = songId
        }
    }
    val known = members.associateBy { it.songId }
    return order.mapIndexed { position, songId ->
        known[songId]?.copy(position = position)
            ?: PlaylistSongEntity(playlistId = playlistId, songId = songId, position = position, addedAtSec = addedAtSec)
    }
}

internal fun planLinkedPlaylistMembers(
    playlistId: Long,
    existing: List<PlaylistSongEntity>,
    matchedSongIds: List<Long>,
    replaceExisting: Boolean,
    firstSync: Boolean,
    syncedAtSec: Long,
): List<PlaylistSongEntity> {
    val existingBySong = existing.associateBy { it.songId }
    val orderedIds = if (replaceExisting) {
        matchedSongIds.distinct()
    } else {
        (existing.map { it.songId } + matchedSongIds).distinct()
    }
    return orderedIds.mapIndexed { index, songId ->
        PlaylistSongEntity(
            playlistId = playlistId,
            songId = songId,
            position = index,
            addedAtSec = if (firstSync) {
                syncedAtSec
            } else {
                existingBySong[songId]?.addedAtSec?.takeIf { it > 0 } ?: syncedAtSec
            },
        )
    }
}

internal fun planRemotePlaylistItems(
    remotePlaylistId: String,
    existing: List<CrossSyncRemoteItemEntity>,
    incoming: List<CrossSyncRemoteItemEntity>,
    firstLoad: Boolean,
    loadedAtSec: Long,
    removingIds: Set<String> = emptySet(),
    justAddedIds: Set<String> = emptySet(),
    keepOrder: Boolean = false,
): List<CrossSyncRemoteItemEntity> {
    val existingByTrack = existing.associateBy { it.remoteTrackId }
    val listed = incoming.distinctBy { it.remoteTrackId }.filterNot { it.remoteTrackId in removingIds }
    val listedIds = listed.mapTo(HashSet()) { it.remoteTrackId }
    // The service can list a playlist without the song it accepted a moment ago.
    val justAdded = existing.filter {
        it.remoteTrackId in justAddedIds && it.remoteTrackId !in listedIds && it.remoteTrackId !in removingIds
    }
    val items = if (keepOrder) {
        (listed + justAdded).sortedBy { existingByTrack[it.remoteTrackId]?.position ?: Int.MAX_VALUE }
    } else {
        listed + justAdded
    }
    return items.mapIndexed { index, item ->
        item.copy(
            provider = "YOUTUBE_MUSIC",
            remotePlaylistId = remotePlaylistId,
            position = index,
            localSongId = existingByTrack[item.remoteTrackId]?.localSongId ?: item.localSongId,
            addedAtSec = if (firstLoad) {
                loadedAtSec
            } else {
                existingByTrack[item.remoteTrackId]?.addedAtSec ?: loadedAtSec
            },
        )
    }
}

data class RemoteHostPlaylistRow(
    @androidx.room.Embedded val playlist: PlaylistEntity,
    val trackCount: Int,
    val durationMs: Long,
    val source: String,
    val syncState: String?,
)
data class RemoteHostPlaylistSummary(val trackCount: Int, val durationMs: Long)
