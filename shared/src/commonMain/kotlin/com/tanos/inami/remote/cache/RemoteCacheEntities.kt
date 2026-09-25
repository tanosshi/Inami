package com.tanos.inami.remote.cache

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/** These tables belong only to inami_remote_cache.db. No local-library foreign keys. */
@Entity(tableName = "remote_devices")
data class RemoteDeviceCacheEntity(@PrimaryKey val remoteDeviceId: String, val name: String, val platform: String,
    val lastBootstrapMs: Long? = null)

@Entity(tableName = "remote_sync_state", primaryKeys = ["remoteDeviceId", "collection"])
data class RemoteSyncStateEntity(val remoteDeviceId: String, val collection: String,
    val revision: Long = 0, val snapshotRevision: Long? = null, val nextCursor: String? = null,
    val complete: Boolean = false, val lastSyncMs: Long? = null)

@Entity(tableName = "remote_songs", indices = [
    Index(value = ["remoteDeviceId", "remoteId"], unique = true),
    Index(value = ["remoteDeviceId", "title", "cacheId"]),
    Index(value = ["remoteDeviceId", "artist", "cacheId"]),
    Index(value = ["remoteDeviceId", "album", "cacheId"]),
    Index(value = ["remoteDeviceId", "albumId", "trackNumber"]),
    Index(value = ["remoteDeviceId", "folderId"]),
    Index(value = ["remoteDeviceId", "dateAddedMs"]),
    Index(value = ["remoteDeviceId", "year"]),
    Index(value = ["remoteDeviceId", "durationMs"]),
    Index(value = ["remoteDeviceId", "playCount"]),
    Index(value = ["remoteDeviceId", "lastPlayedMs"]),
    Index(value = ["remoteDeviceId", "matchKey"]),
])
data class RemoteSongCacheEntity(
    @PrimaryKey(autoGenerate = true) val cacheId: Long = 0,
    val remoteDeviceId: String, val remoteId: String, val revision: Long, val payload: String,
    val title: String?, val artist: String?, val album: String?, val albumId: String?, val folderId: String?,
    val year: Int?, val durationMs: Long, val trackNumber: Int?, val discNumber: Int?,
    val dateAddedMs: Long?, val playCount: Long?, val lastPlayedMs: Long?,
    val favourite: Boolean?, val downloaded: Boolean?, val available: Boolean,
    /**
     * Normalised "title|artist" from the host's lookup identity (or shared metadata), for matching this
     * song against other libraries and online sources. Null when the host shares neither.
     */
    val matchKey: String? = null,
    val lookupDurationMs: Long? = null,
)

@Entity(tableName = "remote_song_relations", primaryKeys = ["remoteDeviceId", "songId", "kind", "targetId"],
    indices = [Index(value = ["remoteDeviceId", "kind", "targetId"])])
data class RemoteSongRelation(val remoteDeviceId: String, val songId: String, val kind: String, val targetId: String)

@Entity(tableName = "remote_albums", indices = [
    Index(value = ["remoteDeviceId", "remoteId"], unique = true),
    Index(value = ["remoteDeviceId", "name"]),
    Index(value = ["remoteDeviceId", "artistName", "name"]),
    Index(value = ["remoteDeviceId", "year"]),
    Index(value = ["remoteDeviceId", "dateAddedMs"]),
])
data class RemoteAlbumCacheEntity(@PrimaryKey(autoGenerate = true) val cacheId: Long = 0,
    val remoteDeviceId: String, val remoteId: String, val name: String?, val revision: Long, val payload: String,
    /** Sort columns, so lists are ordered in SQL without decoding every payload. */
    val artistName: String? = null, val year: Int? = null, val dateAddedMs: Long? = null)

@Entity(tableName = "remote_artists", indices = [
    Index(value = ["remoteDeviceId", "remoteId"], unique = true),
    Index(value = ["remoteDeviceId", "name"]),
    Index(value = ["remoteDeviceId", "songCount"]),
])
data class RemoteArtistCacheEntity(@PrimaryKey(autoGenerate = true) val cacheId: Long = 0,
    val remoteDeviceId: String, val remoteId: String, val name: String?, val revision: Long, val payload: String,
    val songCount: Int = 0)

@Entity(tableName = "remote_genres", indices = [
    Index(value = ["remoteDeviceId", "remoteId"], unique = true),
    Index(value = ["remoteDeviceId", "name"]),
])
data class RemoteGenreCacheEntity(@PrimaryKey(autoGenerate = true) val cacheId: Long = 0,
    val remoteDeviceId: String, val remoteId: String, val name: String?, val revision: Long, val payload: String)

@Entity(tableName = "remote_folders", indices = [
    Index(value = ["remoteDeviceId", "remoteId"], unique = true),
    Index(value = ["remoteDeviceId", "name"]),
    Index(value = ["remoteDeviceId", "parentId"]),
])
data class RemoteFolderCacheEntity(@PrimaryKey(autoGenerate = true) val cacheId: Long = 0,
    val remoteDeviceId: String, val remoteId: String, val name: String?, val revision: Long, val payload: String,
    val parentId: String? = null, val songCount: Int = 0)

data class RemoteFolderCacheRow(
    @androidx.room.Embedded val folder: RemoteFolderCacheEntity,
    val parentCacheId: Long?,
    val childCount: Int,
)

@Entity(tableName = "remote_playlists", indices = [
    Index(value = ["remoteDeviceId", "remoteId"], unique = true),
    Index(value = ["remoteDeviceId", "name"]),
])
data class RemotePlaylistCacheEntity(@PrimaryKey(autoGenerate = true) val cacheId: Long = 0,
    val remoteDeviceId: String, val remoteId: String, val name: String?, val revision: Long, val payload: String)


@Entity(tableName = "remote_playlist_items", primaryKeys = ["remoteDeviceId", "playlistId", "itemId"],
    indices = [Index(value = ["remoteDeviceId", "playlistId", "position"])])
data class RemotePlaylistItemCacheEntity(val remoteDeviceId: String, val playlistId: String,
    val itemId: String, val songId: String, val position: Int)

@Entity(tableName = "remote_favorites", primaryKeys = ["remoteDeviceId", "entity", "remoteId"])
data class RemoteFavoriteCacheEntity(val remoteDeviceId: String, val entity: String,
    val remoteId: String, val favorite: Boolean, val revision: Long)

@Entity(tableName = "remote_history", primaryKeys = ["remoteDeviceId", "remoteId"],
    indices = [Index(value = ["remoteDeviceId", "playedAtMs"])])
data class RemoteHistoryCacheEntity(val remoteDeviceId: String, val remoteId: String,
    val songId: String, val playedAtMs: Long, val revision: Long, val payload: String)

@Entity(tableName = "remote_stats")
data class RemoteStatsCacheEntity(@PrimaryKey val remoteDeviceId: String, val revision: Long, val payload: String)

@Entity(tableName = "remote_lyrics", primaryKeys = ["remoteDeviceId", "songId"])
data class RemoteLyricsCacheEntity(val remoteDeviceId: String, val songId: String, val revision: Long, val payload: String)

@Entity(tableName = "remote_artwork_index", primaryKeys = ["remoteDeviceId", "entity", "remoteId", "size"])
data class RemoteArtworkCacheEntity(val remoteDeviceId: String, val entity: String, val remoteId: String,
    val size: Int, val revision: String, val etag: String?, val file: String)

/** A song saved from a device into this app's audio folder (D5); [complete] is false while it downloads. */
@Entity(tableName = "remote_audio_cache", primaryKeys = ["remoteDeviceId", "songId"])
data class RemoteAudioCacheEntity(val remoteDeviceId: String, val songId: String, val audioRevision: String,
    val fileName: String, val sizeBytes: Long, val mimeType: String, val lastUsedMs: Long, val complete: Boolean)

/** A play of a device's song waiting to be sent back to it (D8); [eventId] makes a resend harmless. */
@Entity(tableName = "remote_play_reports", primaryKeys = ["remoteDeviceId", "eventId"])
data class RemotePlayReportEntity(val remoteDeviceId: String, val eventId: String, val songId: String,
    val startedAtMs: Long, val playedMs: Long, val completed: Boolean)

/** Generic small collection row for repository adapters. IDs are scoped to a device and entity. */
data class RemoteCachedRow(val cacheId: Long, val remoteId: String, val payload: String)

/** Host ID and cache ID of one cached row. */
data class RemoteIdPair(val remoteId: String, val cacheId: Long)

/** IDs observed during one collection snapshot; bounded by that device's actual catalog size. */
@Entity(tableName = "remote_snapshot_seen", primaryKeys = ["remoteDeviceId", "collection", "remoteId"])
data class RemoteSnapshotSeenEntity(val remoteDeviceId: String, val collection: String, val remoteId: String)
