package com.tanos.inami.database.di

import com.tanos.inami.database.SongTrimDao
import com.tanos.inami.database.HomeHighlightsDao
import com.tanos.inami.database.SpotifySongMatchDao
import android.content.Context
import androidx.room.Room
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import com.tanos.inami.common.diagnostics.PerfDiagnostics
import com.tanos.inami.database.diagnostics.TimedOpenHelperFactory
import com.tanos.inami.database.PerfLabDao
import com.tanos.inami.database.ALL_MIGRATIONS
import com.tanos.inami.database.INAMI_DATABASE_CALLBACK
import com.tanos.inami.database.AlbumDao
import com.tanos.inami.database.ArtistDao
import com.tanos.inami.database.CommentDao
import com.tanos.inami.database.EqualizerDao
import com.tanos.inami.database.GenreDao
import com.tanos.inami.database.InamiDatabase
import com.tanos.inami.database.LastFmHistoryDao
import com.tanos.inami.database.ListeningHabitsDao
import com.tanos.inami.database.MetadataCacheDao
import com.tanos.inami.database.PlayStatsDao
import com.tanos.inami.database.ProviderCommentsDao
import com.tanos.inami.database.RecapDao
import com.tanos.inami.database.RecapInsightsDao
import com.tanos.inami.database.MusicInsightDao
import com.tanos.inami.database.PlaylistDao
import com.tanos.inami.database.SmartPlaylistDao
import com.tanos.inami.database.SmartShuffleDao
import com.tanos.inami.database.SongDao
import com.tanos.inami.database.SongInfoDao
import com.tanos.inami.database.StorageSenseDao
import com.tanos.inami.database.LibraryCleanupDao
import com.tanos.inami.database.StreamUrlCacheDao
import com.tanos.inami.database.TelemetryDao
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object DatabaseModule {

    @Provides
    @Singleton
    fun provideInamiDatabase(@ApplicationContext context: Context): InamiDatabase =
        Room.databaseBuilder(context, InamiDatabase::class.java, InamiDatabase.NAME)
            .addMigrations(*ALL_MIGRATIONS)
            .addCallback(INAMI_DATABASE_CALLBACK)
            .apply { if (PerfDiagnostics.enabled) openHelperFactory(TimedOpenHelperFactory(FrameworkSQLiteOpenHelperFactory())) }
            .build()

    @Provides fun provideSongDao(db: InamiDatabase): SongDao = db.songDao()

    @Provides fun provideArtistDao(db: InamiDatabase): ArtistDao = db.artistDao()

    @Provides fun provideAlbumDao(db: InamiDatabase): AlbumDao = db.albumDao()

    @Provides fun provideGenreDao(db: InamiDatabase): GenreDao = db.genreDao()

    @Provides fun providePlaylistDao(db: InamiDatabase): PlaylistDao = db.playlistDao()

    @Provides fun provideSmartPlaylistDao(db: InamiDatabase): SmartPlaylistDao = db.smartPlaylistDao()

    @Provides fun providePlayStatsDao(db: InamiDatabase): PlayStatsDao = db.playStatsDao()

    @Provides fun provideRecapDao(db: InamiDatabase): RecapDao = db.recapDao()

    @Provides fun provideRecapInsightsDao(db: InamiDatabase): RecapInsightsDao = db.recapInsightsDao()

    @Provides fun provideMusicInsightDao(db: InamiDatabase): MusicInsightDao = db.musicInsightDao()
    @Provides fun provideHomeHighlightsDao(db: InamiDatabase): HomeHighlightsDao = db.homeHighlightsDao()

    @Provides fun provideSmartShuffleDao(db: InamiDatabase): SmartShuffleDao = db.smartShuffleDao()
    @Provides fun provideListeningHabitsDao(db: InamiDatabase): ListeningHabitsDao = db.listeningHabitsDao()

    @Provides fun provideLastFmHistoryDao(db: InamiDatabase): LastFmHistoryDao = db.lastFmHistoryDao()
    @Provides fun provideTelemetryDao(db: InamiDatabase): TelemetryDao = db.telemetryDao()

    @Provides fun provideCommentDao(db: InamiDatabase): CommentDao = db.commentDao()

    @Provides fun provideMetadataCacheDao(db: InamiDatabase): MetadataCacheDao = db.metadataCacheDao()

    @Provides fun provideSongInfoDao(db: InamiDatabase): SongInfoDao = db.songInfoDao()

    @Provides fun provideProviderCommentsDao(db: InamiDatabase): ProviderCommentsDao = db.providerCommentsDao()

    @Provides fun provideEqualizerDao(db: InamiDatabase): EqualizerDao = db.equalizerDao()

    @Provides fun provideStreamUrlCacheDao(db: InamiDatabase): StreamUrlCacheDao = db.streamUrlCacheDao()

    @Provides fun provideSongTrimDao(db: InamiDatabase): SongTrimDao = db.songTrimDao()
    @Provides fun provideSpotifySongMatchDao(db: InamiDatabase): SpotifySongMatchDao = db.spotifySongMatchDao()

    @Provides fun providePerfLabDao(db: InamiDatabase): PerfLabDao = db.perfLabDao()

    @Provides fun provideStorageSenseDao(db: InamiDatabase): StorageSenseDao = db.storageSenseDao()

    @Provides fun provideLibraryCleanupDao(db: InamiDatabase): LibraryCleanupDao = db.libraryCleanupDao()
}
