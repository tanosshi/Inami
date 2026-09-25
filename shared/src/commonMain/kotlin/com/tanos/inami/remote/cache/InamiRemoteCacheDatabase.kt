package com.tanos.inami.remote.cache

import androidx.room.ConstructedBy
import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.RoomDatabaseConstructor

@ConstructedBy(InamiRemoteCacheDatabaseConstructor::class)
@Database(entities = [RemoteDeviceCacheEntity::class, RemoteSyncStateEntity::class, RemoteSongCacheEntity::class,
    RemoteSongRelation::class, RemoteSnapshotSeenEntity::class, RemoteAlbumCacheEntity::class, RemoteArtistCacheEntity::class, RemoteGenreCacheEntity::class, RemoteFolderCacheEntity::class, RemotePlaylistCacheEntity::class,
    RemotePlaylistItemCacheEntity::class, RemoteFavoriteCacheEntity::class, RemoteHistoryCacheEntity::class,
    RemoteStatsCacheEntity::class, RemoteLyricsCacheEntity::class, RemoteArtworkCacheEntity::class, RemoteAudioCacheEntity::class,
    RemotePlayReportEntity::class],
    version = 6, exportSchema = false)
abstract class InamiRemoteCacheDatabase : RoomDatabase() {
    abstract fun remoteDao(): RemoteCacheDao
    companion object { const val NAME = "inami_remote_cache.db" }
}

@Suppress("NO_ACTUAL_FOR_EXPECT")
expect object InamiRemoteCacheDatabaseConstructor : RoomDatabaseConstructor<InamiRemoteCacheDatabase> {
    override fun initialize(): InamiRemoteCacheDatabase
}
