package com.tanos.inami.remote.cache

import androidx.paging.PagingSource
import androidx.room.*
import kotlinx.coroutines.flow.Flow

@Dao
abstract class RemoteCacheDao {
    @Upsert abstract suspend fun putDevice(value: RemoteDeviceCacheEntity)
    @Query("SELECT * FROM remote_devices ORDER BY name") abstract fun devices(): Flow<List<RemoteDeviceCacheEntity>>
    @Upsert abstract suspend fun putSync(value: RemoteSyncStateEntity)
    @Query("SELECT * FROM remote_sync_state WHERE remoteDeviceId = :deviceId AND collection = :collection")
    abstract suspend fun syncState(deviceId: String, collection: String): RemoteSyncStateEntity?
    @Query("SELECT * FROM remote_sync_state WHERE remoteDeviceId = :deviceId")
    abstract fun syncStates(deviceId: String): Flow<List<RemoteSyncStateEntity>>

    @Query("SELECT * FROM remote_songs WHERE remoteDeviceId = :deviceId AND remoteId = :remoteId")
    abstract suspend fun song(deviceId: String, remoteId: String): RemoteSongCacheEntity?
    @Query("SELECT * FROM remote_songs WHERE remoteDeviceId = :deviceId AND cacheId IN (:ids)")
    abstract suspend fun songsByCacheIds(deviceId: String, ids: List<Long>): List<RemoteSongCacheEntity>
    @Query("SELECT * FROM remote_songs WHERE remoteDeviceId = :deviceId AND remoteId IN (:ids)")
    abstract suspend fun songsByRemoteIds(deviceId: String, ids: List<String>): List<RemoteSongCacheEntity>
    @Query("SELECT COUNT(*) FROM remote_songs WHERE remoteDeviceId = :deviceId")
    abstract suspend fun songCount(deviceId: String): Int
    @Query("SELECT COUNT(*) FROM remote_songs WHERE remoteDeviceId = :deviceId")
    abstract fun observeSongCount(deviceId: String): kotlinx.coroutines.flow.Flow<Int>
    @Query("SELECT COALESCE(year, 0) AS year, COUNT(*) AS songs FROM remote_songs WHERE remoteDeviceId = :deviceId GROUP BY COALESCE(year, 0)")
    abstract fun observeSongYears(deviceId: String): kotlinx.coroutines.flow.Flow<List<RemoteSongYearRow>>
    @Upsert protected abstract suspend fun putSong(value: RemoteSongCacheEntity)
    @Query("DELETE FROM remote_song_relations WHERE remoteDeviceId = :deviceId AND songId = :songId")
    protected abstract suspend fun clearSongRelations(deviceId: String, songId: String)
    @Upsert protected abstract suspend fun putRelations(value: List<RemoteSongRelation>)

    @RawQuery(observedEntities = [RemoteSongCacheEntity::class, RemoteSongRelation::class, RemoteFavoriteCacheEntity::class])
    abstract fun pagedSongs(query: RoomRawQuery): PagingSource<Int, RemoteSongCacheEntity>
    @RawQuery(observedEntities = [RemoteSongCacheEntity::class, RemoteSongRelation::class, RemoteFavoriteCacheEntity::class])
    abstract fun observeSongs(query: RoomRawQuery): Flow<List<RemoteSongCacheEntity>>
    @RawQuery abstract suspend fun querySongs(query: RoomRawQuery): List<RemoteSongCacheEntity>
    @RawQuery(observedEntities = [RemoteAlbumCacheEntity::class, RemoteArtistCacheEntity::class, RemoteGenreCacheEntity::class, RemoteFolderCacheEntity::class, RemotePlaylistCacheEntity::class])
    abstract fun observeRows(query: RoomRawQuery): Flow<List<RemoteCachedRow>>
    @RawQuery abstract suspend fun queryRows(query: RoomRawQuery): List<RemoteCachedRow>

    @Transaction open suspend fun putSongs(values: List<RemoteSongCacheEntity>, relations: List<RemoteSongRelation>) {
        for (value in values) {
            val old = song(value.remoteDeviceId, value.remoteId)
            putSong(value.copy(cacheId = old?.cacheId ?: 0))
            clearSongRelations(value.remoteDeviceId, value.remoteId)
        }
        putRelations(relations)
    }

    @Query("SELECT * FROM remote_albums WHERE remoteDeviceId = :deviceId AND remoteId = :remoteId")
    abstract suspend fun album(deviceId: String, remoteId: String): RemoteAlbumCacheEntity?
    @Upsert protected abstract suspend fun putAlbum(value: RemoteAlbumCacheEntity)
    @Transaction open suspend fun putAlbums(values: List<RemoteAlbumCacheEntity>) {
        for (value in values) putAlbum(value.copy(cacheId = album(value.remoteDeviceId, value.remoteId)?.cacheId ?: 0))
    }

    @Query("SELECT * FROM remote_artists WHERE remoteDeviceId = :deviceId AND remoteId = :remoteId")
    abstract suspend fun artist(deviceId: String, remoteId: String): RemoteArtistCacheEntity?
    @Upsert protected abstract suspend fun putArtist(value: RemoteArtistCacheEntity)
    @Transaction open suspend fun putArtists(values: List<RemoteArtistCacheEntity>) {
        for (value in values) putArtist(value.copy(cacheId = artist(value.remoteDeviceId, value.remoteId)?.cacheId ?: 0))
    }

    @Query("SELECT * FROM remote_genres WHERE remoteDeviceId = :deviceId AND remoteId = :remoteId")
    abstract suspend fun genre(deviceId: String, remoteId: String): RemoteGenreCacheEntity?
    @Upsert protected abstract suspend fun putGenre(value: RemoteGenreCacheEntity)
    @Transaction open suspend fun putGenres(values: List<RemoteGenreCacheEntity>) {
        for (value in values) putGenre(value.copy(cacheId = genre(value.remoteDeviceId, value.remoteId)?.cacheId ?: 0))
    }

    @Query("SELECT * FROM remote_folders WHERE remoteDeviceId = :deviceId AND remoteId = :remoteId")
    abstract suspend fun folder(deviceId: String, remoteId: String): RemoteFolderCacheEntity?
    @Query("""SELECT f.*, p.cacheId AS parentCacheId,
        (SELECT COUNT(*) FROM remote_folders c WHERE c.remoteDeviceId=f.remoteDeviceId AND c.parentId=f.remoteId AND c.remoteId<>f.remoteId) AS childCount
        FROM remote_folders f LEFT JOIN remote_folders p ON p.remoteDeviceId=f.remoteDeviceId AND p.remoteId=f.parentId AND p.remoteId<>f.remoteId
        WHERE f.remoteDeviceId=:deviceId AND
        ((:parentId IS NULL AND p.cacheId IS NULL) OR (:parentId IS NOT NULL AND f.parentId=:parentId AND f.remoteId<>:parentId))
        ORDER BY f.name, f.cacheId""")
    abstract fun pagedFolders(deviceId: String, parentId: String?): PagingSource<Int, RemoteFolderCacheRow>

    @Query("""SELECT f.*, p.cacheId AS parentCacheId,
        (SELECT COUNT(*) FROM remote_folders c WHERE c.remoteDeviceId=f.remoteDeviceId AND c.parentId=f.remoteId AND c.remoteId<>f.remoteId) AS childCount
        FROM remote_folders f LEFT JOIN remote_folders p ON p.remoteDeviceId=f.remoteDeviceId AND p.remoteId=f.parentId AND p.remoteId<>f.remoteId
        WHERE f.remoteDeviceId=:deviceId AND f.cacheId=:cacheId""")
    abstract fun observeFolder(deviceId: String, cacheId: Long): Flow<RemoteFolderCacheRow?>

    @Upsert protected abstract suspend fun putFolder(value: RemoteFolderCacheEntity)
    @Transaction open suspend fun putFolders(values: List<RemoteFolderCacheEntity>) {
        for (value in values) putFolder(value.copy(cacheId = folder(value.remoteDeviceId, value.remoteId)?.cacheId ?: 0))
    }

    @Query("SELECT * FROM remote_playlists WHERE remoteDeviceId = :deviceId AND remoteId = :remoteId")
    abstract suspend fun playlist(deviceId: String, remoteId: String): RemotePlaylistCacheEntity?
    @Upsert protected abstract suspend fun putPlaylist(value: RemotePlaylistCacheEntity)
    @Transaction open suspend fun putPlaylists(values: List<RemotePlaylistCacheEntity>) {
        for (value in values) putPlaylist(value.copy(cacheId = playlist(value.remoteDeviceId, value.remoteId)?.cacheId ?: 0))
    }

    @Upsert abstract suspend fun putPlaylistItems(values: List<RemotePlaylistItemCacheEntity>)
    @Query("SELECT * FROM remote_playlist_items WHERE remoteDeviceId = :deviceId AND playlistId = :playlistId ORDER BY position, itemId")
    abstract fun playlistItems(deviceId: String, playlistId: String): Flow<List<RemotePlaylistItemCacheEntity>>
    @Query("DELETE FROM remote_playlist_items WHERE remoteDeviceId = :deviceId AND playlistId = :playlistId")
    abstract suspend fun clearPlaylistItems(deviceId: String, playlistId: String)
    @Upsert abstract suspend fun putFavorites(values: List<RemoteFavoriteCacheEntity>)
    @Query("SELECT * FROM remote_favorites WHERE remoteDeviceId = :deviceId AND favorite = 1")
    abstract fun favorites(deviceId: String): Flow<List<RemoteFavoriteCacheEntity>>
    @Upsert abstract suspend fun putHistory(values: List<RemoteHistoryCacheEntity>)
    @Query("SELECT * FROM remote_history WHERE remoteDeviceId = :deviceId ORDER BY playedAtMs DESC LIMIT :limit")
    abstract fun history(deviceId: String, limit: Int): Flow<List<RemoteHistoryCacheEntity>>
    @Upsert abstract suspend fun putStats(value: RemoteStatsCacheEntity)
    @Query("SELECT * FROM remote_stats WHERE remoteDeviceId = :deviceId")
    abstract fun stats(deviceId: String): Flow<RemoteStatsCacheEntity?>
    @Upsert abstract suspend fun putLyrics(value: RemoteLyricsCacheEntity)
    @Query("SELECT * FROM remote_lyrics WHERE remoteDeviceId = :deviceId AND songId = :songId")
    abstract fun lyrics(deviceId: String, songId: String): Flow<RemoteLyricsCacheEntity?>
    @Upsert abstract suspend fun putArtwork(value: RemoteArtworkCacheEntity)
    @Query("SELECT * FROM remote_artwork_index WHERE remoteDeviceId = :deviceId")
    abstract suspend fun artwork(deviceId: String): List<RemoteArtworkCacheEntity>
    @Query("SELECT * FROM remote_artwork_index WHERE remoteDeviceId = :deviceId AND entity = :entity AND remoteId = :remoteId AND size = :size")
    abstract suspend fun artworkEntry(deviceId: String, entity: String, remoteId: String, size: Int): RemoteArtworkCacheEntity?
    @Query("DELETE FROM remote_artwork_index WHERE remoteDeviceId = :deviceId AND entity = :entity AND remoteId = :remoteId AND size = :size")
    abstract suspend fun deleteArtworkEntry(deviceId: String, entity: String, remoteId: String, size: Int)
    @Query("DELETE FROM remote_lyrics WHERE remoteDeviceId = :deviceId AND songId = :songId")
    abstract suspend fun deleteLyrics(deviceId: String, songId: String)
    @Upsert abstract suspend fun putAudioCacheEntry(value: RemoteAudioCacheEntity)
    @Query("SELECT * FROM remote_audio_cache WHERE remoteDeviceId = :deviceId AND songId = :songId")
    abstract suspend fun audioCacheEntry(deviceId: String, songId: String): RemoteAudioCacheEntity?
    @Query("SELECT * FROM remote_audio_cache")
    abstract suspend fun audioCacheEntries(): List<RemoteAudioCacheEntity>
    @Query("DELETE FROM remote_audio_cache WHERE remoteDeviceId = :deviceId AND songId = :songId")
    abstract suspend fun deleteAudioCacheEntry(deviceId: String, songId: String)
    @Upsert protected abstract suspend fun putPlayReport(value: RemotePlayReportEntity)
    @Query("""DELETE FROM remote_play_reports WHERE remoteDeviceId = :deviceId AND eventId NOT IN (
        SELECT eventId FROM remote_play_reports WHERE remoteDeviceId = :deviceId ORDER BY startedAtMs DESC, eventId DESC LIMIT :keep)""")
    protected abstract suspend fun trimPlayReports(deviceId: String, keep: Int)
    @Query("SELECT * FROM remote_play_reports WHERE remoteDeviceId = :deviceId ORDER BY startedAtMs, eventId LIMIT :limit")
    abstract suspend fun playReports(deviceId: String, limit: Int): List<RemotePlayReportEntity>
    @Query("DELETE FROM remote_play_reports WHERE remoteDeviceId = :deviceId AND eventId = :eventId")
    abstract suspend fun deletePlayReport(deviceId: String, eventId: String)
    @Query("DELETE FROM remote_play_reports WHERE remoteDeviceId = :deviceId")
    abstract suspend fun clearPlayReports(deviceId: String)

    /** Queues a play report, keeping only the newest [keep] for that device. */
    @Transaction open suspend fun queuePlayReport(value: RemotePlayReportEntity, keep: Int) {
        putPlayReport(value)
        trimPlayReports(value.remoteDeviceId, keep)
    }

    // Read queries for the Remote repositories (domain IDs are cache IDs).

    @Query("SELECT * FROM remote_songs WHERE remoteDeviceId = :deviceId AND cacheId IN (:ids)")
    abstract fun observeSongsByCacheIds(deviceId: String, ids: List<Long>): Flow<List<RemoteSongCacheEntity>>
    @Query("SELECT * FROM remote_songs WHERE remoteDeviceId = :deviceId AND remoteId IN (:ids)")
    abstract fun observeSongsByRemoteIds(deviceId: String, ids: List<String>): Flow<List<RemoteSongCacheEntity>>
    @Query("SELECT remoteId, cacheId FROM remote_songs WHERE remoteDeviceId = :deviceId AND remoteId IN (:ids)")
    abstract suspend fun songIds(deviceId: String, ids: List<String>): List<RemoteIdPair>
    @Query("SELECT remoteId, cacheId FROM remote_albums WHERE remoteDeviceId = :deviceId AND remoteId IN (:ids)")
    abstract suspend fun albumIds(deviceId: String, ids: List<String>): List<RemoteIdPair>
    @Query("SELECT remoteId, cacheId FROM remote_artists WHERE remoteDeviceId = :deviceId AND remoteId IN (:ids)")
    abstract suspend fun artistIds(deviceId: String, ids: List<String>): List<RemoteIdPair>
    @Query("SELECT remoteId, cacheId FROM remote_playlists WHERE remoteDeviceId = :deviceId AND remoteId IN (:ids)")
    abstract suspend fun playlistIds(deviceId: String, ids: List<String>): List<RemoteIdPair>
    @Query("SELECT * FROM remote_lyrics WHERE remoteDeviceId = :deviceId AND payload LIKE :pattern ESCAPE '\\' LIMIT :limit")
    abstract suspend fun searchLyrics(deviceId: String, pattern: String, limit: Int): List<RemoteLyricsCacheEntity>
    @Query("SELECT COUNT(*) FROM remote_song_relations WHERE remoteDeviceId = :deviceId")
    abstract suspend fun relationCount(deviceId: String): Int

    /** Replaces one playlist's cached items with an authoritative host list in one transaction. */
    @Transaction open suspend fun replacePlaylistItems(deviceId: String, playlistId: String, values: List<RemotePlaylistItemCacheEntity>) {
        clearPlaylistItems(deviceId, playlistId)
        putPlaylistItems(values)
    }

    /** Playlist row and its complete item list in one transaction. */
    @Transaction open suspend fun replacePlaylist(playlist: RemotePlaylistCacheEntity, values: List<RemotePlaylistItemCacheEntity>) {
        putPlaylists(listOf(playlist))
        replacePlaylistItems(playlist.remoteDeviceId, playlist.remoteId, values)
    }

    @Query("DELETE FROM remote_devices WHERE remoteDeviceId = :deviceId")
    abstract suspend fun clearDevices(deviceId: String)
    @Query("DELETE FROM remote_sync_state WHERE remoteDeviceId = :deviceId")
    abstract suspend fun clearSyncStates(deviceId: String)
    @Query("DELETE FROM remote_songs WHERE remoteDeviceId = :deviceId")
    abstract suspend fun clearSongs(deviceId: String)
    @Query("DELETE FROM remote_song_relations WHERE remoteDeviceId = :deviceId")
    abstract suspend fun clearRelations(deviceId: String)
    @Query("DELETE FROM remote_albums WHERE remoteDeviceId = :deviceId")
    abstract suspend fun clearAlbums(deviceId: String)
    @Query("DELETE FROM remote_artists WHERE remoteDeviceId = :deviceId")
    abstract suspend fun clearArtists(deviceId: String)
    @Query("DELETE FROM remote_genres WHERE remoteDeviceId = :deviceId")
    abstract suspend fun clearGenres(deviceId: String)
    @Query("DELETE FROM remote_folders WHERE remoteDeviceId = :deviceId")
    abstract suspend fun clearFolders(deviceId: String)
    @Query("DELETE FROM remote_playlists WHERE remoteDeviceId = :deviceId")
    abstract suspend fun clearPlaylists(deviceId: String)
    @Query("DELETE FROM remote_playlist_items WHERE remoteDeviceId = :deviceId")
    abstract suspend fun clearPlaylistItems(deviceId: String)
    @Query("DELETE FROM remote_favorites WHERE remoteDeviceId = :deviceId")
    abstract suspend fun clearFavorites(deviceId: String)
    @Query("DELETE FROM remote_history WHERE remoteDeviceId = :deviceId")
    abstract suspend fun clearHistory(deviceId: String)
    @Query("DELETE FROM remote_stats WHERE remoteDeviceId = :deviceId")
    abstract suspend fun clearStats(deviceId: String)
    @Query("DELETE FROM remote_lyrics WHERE remoteDeviceId = :deviceId")
    abstract suspend fun clearLyrics(deviceId: String)
    @Query("DELETE FROM remote_artwork_index WHERE remoteDeviceId = :deviceId")
    abstract suspend fun clearArtwork(deviceId: String)

    @Transaction open suspend fun clearDevice(deviceId: String) {
        clearAllSeen(deviceId)
        clearDevices(deviceId)
        clearSyncStates(deviceId)
        clearSongs(deviceId)
        clearRelations(deviceId)
        clearAlbums(deviceId)
        clearArtists(deviceId)
        clearGenres(deviceId)
        clearFolders(deviceId)
        clearPlaylists(deviceId)
        clearPlaylistItems(deviceId)
        clearFavorites(deviceId)
        clearHistory(deviceId)
        clearStats(deviceId)
        clearLyrics(deviceId)
        clearArtwork(deviceId)
    }
    @Query("DELETE FROM remote_songs WHERE remoteDeviceId = :deviceId AND remoteId IN (:ids)")
    protected abstract suspend fun deleteSongRows(deviceId: String, ids: List<String>)
    @Query("DELETE FROM remote_song_relations WHERE remoteDeviceId = :deviceId AND songId IN (:ids)")
    protected abstract suspend fun deleteSongRelations(deviceId: String, ids: List<String>)
    /** Removes songs together with their artist/genre relations. */
    @Transaction open suspend fun deleteSongs(deviceId: String, ids: List<String>) {
        deleteSongRows(deviceId, ids)
        deleteSongRelations(deviceId, ids)
    }
    @Query("DELETE FROM remote_albums WHERE remoteDeviceId = :deviceId AND remoteId IN (:ids)")
    abstract suspend fun deleteAlbums(deviceId: String, ids: List<String>)
    @Query("DELETE FROM remote_artists WHERE remoteDeviceId = :deviceId AND remoteId IN (:ids)")
    abstract suspend fun deleteArtists(deviceId: String, ids: List<String>)
    @Query("DELETE FROM remote_genres WHERE remoteDeviceId = :deviceId AND remoteId IN (:ids)")
    abstract suspend fun deleteGenres(deviceId: String, ids: List<String>)
    @Query("DELETE FROM remote_folders WHERE remoteDeviceId = :deviceId AND remoteId IN (:ids)")
    abstract suspend fun deleteFolders(deviceId: String, ids: List<String>)
    @Query("DELETE FROM remote_playlists WHERE remoteDeviceId = :deviceId AND remoteId IN (:ids)")
    abstract suspend fun deletePlaylists(deviceId: String, ids: List<String>)
    @Query("DELETE FROM remote_history WHERE remoteDeviceId = :deviceId AND remoteId IN (:ids)")
    abstract suspend fun deleteHistorys(deviceId: String, ids: List<String>)

    @Upsert protected abstract suspend fun putSeen(rows: List<RemoteSnapshotSeenEntity>)
    @Query("DELETE FROM remote_snapshot_seen WHERE remoteDeviceId = :deviceId AND collection = :collection")
    protected abstract suspend fun clearSeen(deviceId: String, collection: String)
    @Query("DELETE FROM remote_snapshot_seen WHERE remoteDeviceId = :deviceId")
    protected abstract suspend fun clearAllSeen(deviceId: String)

    @Query("DELETE FROM remote_songs WHERE remoteDeviceId = :deviceId AND remoteId NOT IN (SELECT remoteId FROM remote_snapshot_seen WHERE remoteDeviceId = :deviceId AND collection = :collection)")
    protected abstract suspend fun pruneSongs(deviceId: String, collection: String)

    @Query("DELETE FROM remote_albums WHERE remoteDeviceId = :deviceId AND remoteId NOT IN (SELECT remoteId FROM remote_snapshot_seen WHERE remoteDeviceId = :deviceId AND collection = :collection)")
    protected abstract suspend fun pruneAlbums(deviceId: String, collection: String)

    @Query("DELETE FROM remote_artists WHERE remoteDeviceId = :deviceId AND remoteId NOT IN (SELECT remoteId FROM remote_snapshot_seen WHERE remoteDeviceId = :deviceId AND collection = :collection)")
    protected abstract suspend fun pruneArtists(deviceId: String, collection: String)

    @Query("DELETE FROM remote_genres WHERE remoteDeviceId = :deviceId AND remoteId NOT IN (SELECT remoteId FROM remote_snapshot_seen WHERE remoteDeviceId = :deviceId AND collection = :collection)")
    protected abstract suspend fun pruneGenres(deviceId: String, collection: String)

    @Query("DELETE FROM remote_folders WHERE remoteDeviceId = :deviceId AND remoteId NOT IN (SELECT remoteId FROM remote_snapshot_seen WHERE remoteDeviceId = :deviceId AND collection = :collection)")
    protected abstract suspend fun pruneFolders(deviceId: String, collection: String)

    @Query("DELETE FROM remote_playlists WHERE remoteDeviceId = :deviceId AND remoteId NOT IN (SELECT remoteId FROM remote_snapshot_seen WHERE remoteDeviceId = :deviceId AND collection = :collection)")
    protected abstract suspend fun prunePlaylists(deviceId: String, collection: String)

    @Query("DELETE FROM remote_history WHERE remoteDeviceId = :deviceId AND remoteId NOT IN (SELECT remoteId FROM remote_snapshot_seen WHERE remoteDeviceId = :deviceId AND collection = :collection)")
    protected abstract suspend fun pruneHistorys(deviceId: String, collection: String)

    @Query("DELETE FROM remote_favorites WHERE remoteDeviceId = :deviceId AND entity || ':' || remoteId NOT IN (SELECT remoteId FROM remote_snapshot_seen WHERE remoteDeviceId = :deviceId AND collection = :collection)")
    protected abstract suspend fun pruneFavorites(deviceId: String, collection: String)
    @Query("DELETE FROM remote_playlist_items WHERE remoteDeviceId = :deviceId AND playlistId = :playlistId AND itemId NOT IN (SELECT remoteId FROM remote_snapshot_seen WHERE remoteDeviceId = :deviceId AND collection = :collection)")
    protected abstract suspend fun prunePlaylistItems(deviceId: String, playlistId: String, collection: String)
    @Query("DELETE FROM remote_song_relations WHERE remoteDeviceId = :deviceId AND songId NOT IN (SELECT remoteId FROM remote_songs WHERE remoteDeviceId = :deviceId)")
    protected abstract suspend fun pruneRelations(deviceId: String)

    /** Caller serializes sync for this device. Existing mirror remains usable until pages replace it. */
    @Transaction open suspend fun beginSnapshot(deviceId: String, collection: String, revision: Long) {
        require(revision >= 0)
        clearSeen(deviceId, collection)
        val previous = syncState(deviceId, collection)
        // Keep the last completed sync time so freshness stays visible while a re-snapshot runs (FOCUS §134).
        putSync(RemoteSyncStateEntity(deviceId, collection, revision = previous?.revision ?: 0,
            snapshotRevision = revision, lastSyncMs = previous?.lastSyncMs))
    }

    /** Call after an idempotent page write, before fetching the next cursor. */
    @Transaction open suspend fun recordSnapshotPage(deviceId: String, collection: String, ids: List<String>, nextCursor: String?) {
        val state = requireNotNull(syncState(deviceId, collection))
        require(!state.complete && state.snapshotRevision != null)
        putSeen(ids.map { RemoteSnapshotSeenEntity(deviceId, collection, it) })
        putSync(state.copy(nextCursor = nextCursor))
    }

    @Transaction open suspend fun finishSnapshot(deviceId: String, collection: String, completedAtMs: Long) {
        val state = requireNotNull(syncState(deviceId, collection))
        val revision = requireNotNull(state.snapshotRevision)
        require(state.nextCursor == null)
        when (collection) {
            "songs" -> { pruneSongs(deviceId, collection); pruneRelations(deviceId) }
            "albums" -> pruneAlbums(deviceId, collection)
            "artists" -> pruneArtists(deviceId, collection)
            "genres" -> pruneGenres(deviceId, collection)
            "folders" -> pruneFolders(deviceId, collection)
            "playlists" -> prunePlaylists(deviceId, collection)
            "favorites" -> pruneFavorites(deviceId, collection)
            "history" -> pruneHistorys(deviceId, collection)
            else -> if (collection.startsWith("playlistItems:"))
                prunePlaylistItems(deviceId, collection.removePrefix("playlistItems:"), collection)
            else error("Unknown snapshot collection")
        }
        clearSeen(deviceId, collection)
        putSync(state.copy(revision = revision, snapshotRevision = null, complete = true, lastSyncMs = completedAtMs))
    }
}
