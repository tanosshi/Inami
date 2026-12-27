package com.tanos.inami.database

import androidx.room.AutoMigration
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
        PlaylistOpenEntity::class,
        PlaylistSongEntity::class,
        CrossSyncPlaylistLinkEntity::class,
        CrossSyncRemoteItemEntity::class,
        CrossSyncPendingDownloadEntity::class,
        CrossSyncOutgoingEntity::class,
        PlaylistImportLogEntity::class,
        PlaylistImportItemEntity::class,
        SmartPlaylistEntity::class,
        PlayEventEntity::class,
        RecapSongStatEntity::class,
        SmartShuffleTransitionEntity::class,
        SongLoudnessEntity::class,
        SongTempoEntity::class,
        CommentEntity::class,
        MetadataCacheEntity::class,
        ProviderCommentsEntity::class,
        TelemetryCounterEntity::class,
        TelemetryEventEntity::class,
        TelemetryHabitEntity::class,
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
        LastFmSongLinkEntity::class,
        StreamUrlCacheEntity::class,
        SpotifyPlaylistLinkEntity::class,
        OnlinePlaylistCopyEntity::class,
        SpotifySongMatchEntity::class,
        SongTrimEntity::class,
        SongInfoStateEntity::class,
    ],
    version = 65,
    autoMigrations = [
        AutoMigration(from = 25, to = 26),
        AutoMigration(from = 26, to = 27),
        AutoMigration(from = 27, to = 28),
        AutoMigration(from = 29, to = 30),
        AutoMigration(from = 30, to = 31),
        AutoMigration(from = 31, to = 32, spec = PlayHistoryDetailsMigration::class),
        AutoMigration(from = 33, to = 34),
        AutoMigration(from = 34, to = 35),
        AutoMigration(from = 35, to = 36),
        AutoMigration(from = 36, to = 37),
        AutoMigration(from = 37, to = 38),
        AutoMigration(from = 38, to = 39),
        AutoMigration(from = 39, to = 40),
        AutoMigration(from = 40, to = 41),
        AutoMigration(from = 41, to = 42),
        AutoMigration(from = 42, to = 43, spec = ImpactRecalibrationMigration::class),
        AutoMigration(from = 43, to = 44, spec = ImpactRecalibrationMigration::class),
        AutoMigration(from = 44, to = 45),
        AutoMigration(from = 45, to = 46, spec = BrightnessRecalibrationMigration::class),
        AutoMigration(from = 46, to = 47, spec = BrightnessRecalibrationMigration::class),
        AutoMigration(from = 47, to = 48, spec = BrightnessRecalibrationMigration::class),
        AutoMigration(from = 48, to = 49),
        AutoMigration(from = 49, to = 50, spec = DensityRecalibrationMigration::class),
        AutoMigration(from = 50, to = 51, spec = DensityRecalibrationMigration::class),
        AutoMigration(from = 51, to = 52),
        AutoMigration(from = 52, to = 53, spec = DensityRecalibrationMigration::class),
        AutoMigration(from = 55, to = 56),
        AutoMigration(from = 56, to = 57),
        AutoMigration(from = 58, to = 59),
        AutoMigration(from = 59, to = 60),
        AutoMigration(from = 60, to = 61),
        AutoMigration(from = 61, to = 62),
        AutoMigration(from = 63, to = 64, spec = SongInfoStateMigration::class),
        AutoMigration(from = 64, to = 65),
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
    abstract fun recapDao(): RecapDao
    abstract fun recapInsightsDao(): RecapInsightsDao
    abstract fun musicInsightDao(): MusicInsightDao
    abstract fun homeHighlightsDao(): HomeHighlightsDao
    abstract fun smartShuffleDao(): SmartShuffleDao
    abstract fun listeningHabitsDao(): ListeningHabitsDao
    abstract fun commentDao(): CommentDao
    abstract fun metadataCacheDao(): MetadataCacheDao
    abstract fun songInfoDao(): SongInfoDao
    abstract fun providerCommentsDao(): ProviderCommentsDao
    abstract fun telemetryDao(): TelemetryDao
    abstract fun lastFmHistoryDao(): LastFmHistoryDao
    abstract fun equalizerDao(): EqualizerDao
    abstract fun streamUrlCacheDao(): StreamUrlCacheDao
    abstract fun spotifySongMatchDao(): SpotifySongMatchDao
    abstract fun songTrimDao(): SongTrimDao
    abstract fun perfLabDao(): PerfLabDao
    abstract fun storageSenseDao(): StorageSenseDao
    abstract fun libraryCleanupDao(): LibraryCleanupDao

    companion object {
        const val NAME = "inami.db"
    }
}
