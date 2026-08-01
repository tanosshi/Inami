package com.tanos.inami.database

import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.TypeConverters

@Database(
    entities = [
        SongEntity::class,
        SongFtsEntity::class,
        ArtistEntity::class,
        AlbumEntity::class,
        GenreEntity::class,
        SongGenreCrossRef::class,
        PlaylistEntity::class,
        PlaylistSongEntity::class,
        CrossSyncPlaylistLinkEntity::class,
        CrossSyncRemoteItemEntity::class,
        CrossSyncPendingDownloadEntity::class,
        PlaylistImportLogEntity::class,
        PlaylistImportItemEntity::class,
        SmartPlaylistEntity::class,
        PlayEventEntity::class,
        CommentEntity::class,
        MetadataCacheEntity::class,
        ProviderCommentsEntity::class,
        TelemetryCounterEntity::class,
        LyricsSearchIndexEntity::class,
        LyricsIndexStateEntity::class,
        LastFmHistoryImportEntity::class,
        LastFmHistoryChunkEntity::class,
        LastFmHistoryStagingEntity::class,
        LastFmTrackAggregateEntity::class,
        MusicMercyStateEntity::class,
    ],
    version = 21,
    exportSchema = true,
)
@TypeConverters(InamiTypeConverters::class)
abstract class InamiDatabase : RoomDatabase() {
    abstract fun songDao(): SongDao
    abstract fun artistDao(): ArtistDao
    abstract fun albumDao(): AlbumDao
    abstract fun genreDao(): GenreDao
    abstract fun playlistDao(): PlaylistDao
    abstract fun smartPlaylistDao(): SmartPlaylistDao
    abstract fun playStatsDao(): PlayStatsDao
    abstract fun commentDao(): CommentDao
    abstract fun metadataCacheDao(): MetadataCacheDao
    abstract fun providerCommentsDao(): ProviderCommentsDao
    abstract fun telemetryDao(): TelemetryDao
    abstract fun lastFmHistoryDao(): LastFmHistoryDao

    companion object {
        const val NAME = "inami.db"
    }
}
