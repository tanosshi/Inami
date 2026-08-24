package com.tanos.inami.database

import androidx.room.AutoMigration
import androidx.room.ConstructedBy
import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.RoomDatabaseConstructor
import androidx.room.TypeConverters

@ConstructedBy(InamiDatabaseConstructor::class)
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
        SmartShuffleTransitionEntity::class,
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
        LastFmTrackBucketEntity::class,
        MusicMercyFeedbackEntity::class,
        MusicMercyStateEntity::class,
        EqualizerPresetEntity::class,
        EqualizerAssignmentEntity::class,
    ],
    version = 27,
    autoMigrations = [
        AutoMigration(from = 25, to = 26),
        AutoMigration(from = 26, to = 27),
    ],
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
    abstract fun smartShuffleDao(): SmartShuffleDao
    abstract fun commentDao(): CommentDao
    abstract fun metadataCacheDao(): MetadataCacheDao
    abstract fun providerCommentsDao(): ProviderCommentsDao
    abstract fun telemetryDao(): TelemetryDao
    abstract fun lastFmHistoryDao(): LastFmHistoryDao
    abstract fun equalizerDao(): EqualizerDao

    companion object {
        const val NAME = "inami.db"
    }
}

@Suppress("NO_ACTUAL_FOR_EXPECT")
expect object InamiDatabaseConstructor : RoomDatabaseConstructor<InamiDatabase> {
    override fun initialize(): InamiDatabase
}
