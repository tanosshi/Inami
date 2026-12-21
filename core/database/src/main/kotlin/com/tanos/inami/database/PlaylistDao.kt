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
               s.mediaUri, s.year, s.trackNumber, s.sizeBytes, s.dateAddedSec,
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
          AND ((s.isDeleted = 1 AND s.duplicateOfId IS NULL) OR s.isUnavailable = 1)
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
                AND l.missingTrackPolicy = 'SHOW_ONLINE'
                AND l.localPlaylistId = CAST(SUBSTR(r.remotePlaylistId, 7) AS INTEGER)
                AND y.remoteTrackId = r.remoteTrackId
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

    @Query(
        """
        SELECT p.playlistId AS playlistId, COUNT(*) AS count
        FROM cross_sync_pending_downloads p
        WHERE EXISTS (
            SELECT 1 FROM cross_sync_remote_items y
            JOIN cross_sync_playlist_links l
              ON l.provider = y.provider AND l.remotePlaylistId = y.remotePlaylistId
            WHERE y.provider = 'YOUTUBE_MUSIC'
              AND l.localPlaylistId = p.playlistId
              AND y.remoteTrackId = p.remoteTrackId
        )
        GROUP BY p.playlistId
        """,
    )
    fun observePendingItemCounts(): Flow<List<PlaylistItemCountRow>>

    @Query("SELECT playlistId FROM playlist_songs WHERE songId = :songId")
    suspend fun playlistIdsContaining(songId: Long): List<Long>

    @Query("SELECT EXISTS(SELECT 1 FROM playlist_songs WHERE playlistId = :playlistId AND songId = :songId)")
    suspend fun isMember(playlistId: Long, songId: Long): Boolean

    @Query("UPDATE playlist_songs SET songId = :newSongId WHERE playlistId = :playlistId AND songId = :oldSongId")
    suspend fun updateMemberSong(playlistId: Long, oldSongId: Long, newSongId: Long)

    @Transaction
    suspend fun replaceSongInPlaylists(oldSongId: Long, newSongId: Long): Int {
        if (oldSongId == newSongId) return 0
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

    @Query(
        "UPDATE cross_sync_playlist_links SET primarySource = :primarySource " +
            "WHERE localPlaylistId = :localPlaylistId AND provider = 'YOUTUBE_MUSIC'",
    )
    suspend fun updateYouTubeMusicLinkPrimary(localPlaylistId: Long, primarySource: String)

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

    @Query(
        "SELECT * FROM cross_sync_pending_downloads WHERE playlistId = :playlistId ORDER BY position ASC",
    )
    fun observePendingCrossSyncDownloads(playlistId: Long): Flow<List<CrossSyncPendingDownloadEntity>>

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
        terminalState: String,
        errorReason: String?,
    )

    @Query("DELETE FROM cross_sync_pending_downloads WHERE downloadId = :downloadId")
    suspend fun deletePendingCrossSyncDownload(downloadId: String)

    @Query(
        """
        SELECT items.* FROM cross_sync_remote_items AS items
        JOIN cross_sync_playlist_links AS links
          ON links.provider = items.provider AND links.remotePlaylistId = items.remotePlaylistId
        WHERE links.localPlaylistId = :playlistId
          AND links.provider = 'YOUTUBE_MUSIC'
          AND items.remoteTrackId = :remoteTrackId
        LIMIT 1
        """,
    )
    suspend fun crossSyncRemoteItem(
        playlistId: Long,
        remoteTrackId: String,
    ): CrossSyncRemoteItemEntity?

    @Query(
        """
        DELETE FROM cross_sync_pending_downloads
        WHERE NOT EXISTS (
            SELECT 1 FROM cross_sync_playlist_links AS links
            JOIN cross_sync_remote_items AS items
              ON items.provider = links.provider AND items.remotePlaylistId = links.remotePlaylistId
            WHERE links.localPlaylistId = cross_sync_pending_downloads.playlistId
              AND items.remoteTrackId = cross_sync_pending_downloads.remoteTrackId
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

    @Query(
        """
        SELECT items.* FROM cross_sync_remote_items AS items
        WHERE items.remoteTrackId = :remoteTrackId
          AND (
              (items.provider = 'RESOLVED' AND items.remotePlaylistId = :resolvedKey)
              OR (
                  items.provider = 'YOUTUBE_MUSIC'
                  AND EXISTS (
                      SELECT 1 FROM cross_sync_playlist_links AS links
                      WHERE links.localPlaylistId = :playlistId
                        AND links.provider = items.provider
                        AND links.remotePlaylistId = items.remotePlaylistId
                  )
              )
          )
        ORDER BY CASE WHEN items.provider = 'RESOLVED' THEN 0 ELSE 1 END
        LIMIT 1
        """,
    )
    suspend fun onlineItemForPlaylist(
        playlistId: Long,
        resolvedKey: String,
        remoteTrackId: String,
    ): CrossSyncRemoteItemEntity?

    @Delete
    suspend fun deleteRemoteItem(item: CrossSyncRemoteItemEntity)

    @Transaction
    suspend fun replaceOnlineTrackWithLocal(
        playlistId: Long,
        resolvedKey: String,
        remoteTrackId: String,
        localSongId: Long,
        pendingDownloadId: String? = null,
    ): Boolean {
        val remoteItem = onlineItemForPlaylist(playlistId, resolvedKey, remoteTrackId) ?: return false
        val existing = playlistMembers(playlistId)
        val targetPosition = if (remoteItem.provider == "YOUTUBE_MUSIC") {
            remoteItem.position
        } else {
            existing.size
        }
        deleteRemoteItem(remoteItem)
        pendingDownloadId?.let { deletePendingCrossSyncDownload(it) }
        clearMembers(playlistId)
        insertMembers(
            planOnlineTrackReplacement(
                playlistId = playlistId,
                existing = existing,
                localSongId = localSongId,
                targetPosition = targetPosition,
                addedAtSec = remoteItem.addedAtSec,
            ),
        )
        return true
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
    ) {
        val existing = youtubeMusicRemoteItems(remotePlaylistId)
        deleteYouTubeMusicRemoteItems(remotePlaylistId)
        insertRemoteItems(planRemotePlaylistItems(
            remotePlaylistId = remotePlaylistId,
            existing = existing,
            incoming = incoming,
            firstLoad = firstLoad,
            loadedAtSec = loadedAtSec,
        ))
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

    @Transaction
    suspend fun replaceImportedPlaylist(
        playlistId: Long,
        name: String,
        songIds: List<Long>,
        log: PlaylistImportLogEntity,
        items: List<PlaylistImportItemEntity>,
    ) {
        renamePlaylist(playlistId, name)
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
            orderedSongIds.mapIndexed { index, songId ->
                PlaylistSongEntity(
                    playlistId = playlistId,
                    songId = songId,
                    position = index,
                    addedAtSec = existing[songId]?.addedAtSec?.takeIf { it > 0 } ?: now,
                )
            },
        )
    }
}

internal fun planOnlineTrackReplacement(
    playlistId: Long,
    existing: List<PlaylistSongEntity>,
    localSongId: Long,
    targetPosition: Int,
    addedAtSec: Long,
): List<PlaylistSongEntity> {
    val existingBySong = existing.associateBy { it.songId }
    val orderedSongIds = existing.map { it.songId }
        .filterNot { it == localSongId }
        .toMutableList()
        .apply { add(targetPosition.coerceIn(0, size), localSongId) }
    return orderedSongIds.mapIndexed { position, songId ->
        PlaylistSongEntity(
            playlistId = playlistId,
            songId = songId,
            position = position,
            addedAtSec = if (songId == localSongId) {
                addedAtSec
            } else {
                existingBySong[songId]?.addedAtSec?.takeIf { it > 0 } ?: addedAtSec
            },
        )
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
): List<CrossSyncRemoteItemEntity> {
    val existingByTrack = existing.associateBy { it.remoteTrackId }
    return incoming.distinctBy { it.remoteTrackId }.mapIndexed { index, item ->
        item.copy(
            provider = "YOUTUBE_MUSIC",
            remotePlaylistId = remotePlaylistId,
            position = index,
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
