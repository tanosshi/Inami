package com.tanos.inami.data.di

import com.tanos.inami.common.LocalBackend
import com.tanos.inami.data.CommentsRepository
import com.tanos.inami.data.CrossSyncRepository
import com.tanos.inami.data.CrossSyncTrackDownloader
import com.tanos.inami.data.MissingSongRecovery
import com.tanos.inami.data.DownloadRepository
import com.tanos.inami.data.EqualizerRepository
import com.tanos.inami.data.FavoritesRepository
import com.tanos.inami.data.LastFmRepository
import com.tanos.inami.data.LastFmHistoryRepository
import com.tanos.inami.data.LibraryRepository
import com.tanos.inami.data.LoginTransferRepository
import com.tanos.inami.data.LyricsRepository
import com.tanos.inami.data.MetadataRepository
import com.tanos.inami.data.MusicRepository
import com.tanos.inami.data.MusicMercyRepository
import com.tanos.inami.data.ListeningMemoriesRepository
import com.tanos.inami.data.ListeningHabitsRepository
import com.tanos.inami.data.AutoPlaylistRepository
import com.tanos.inami.data.OnlineMixRepository
import com.tanos.inami.data.PlayStatsRepository
import com.tanos.inami.data.SearchHistoryRepository
import com.tanos.inami.data.StreamedPlaysRepository
import com.tanos.inami.data.NewReleaseRepository
import com.tanos.inami.data.SponsorBlockRepository
import com.tanos.inami.data.TelemetryRepository
import com.tanos.inami.data.PlaylistRepository
import com.tanos.inami.data.RecommendationRepository
import com.tanos.inami.data.RecyclingBinRepository
import com.tanos.inami.data.SettingsRepository
import com.tanos.inami.data.SmartPlaylistRepository
import com.tanos.inami.data.SmartShuffleRepository
import com.tanos.inami.data.SoulseekRepository
import com.tanos.inami.data.SongRepository
import com.tanos.inami.data.StreamingRepository
import com.tanos.inami.data.SyncRepository
import com.tanos.inami.data.TagEditRepository
import com.tanos.inami.data.TaildriveRepository
import com.tanos.inami.data.YouTubeMusicRepository
import com.tanos.inami.data.impl.CommentsRepositoryImpl
import com.tanos.inami.data.impl.CrossSyncRepositoryImpl
import com.tanos.inami.data.impl.CrossSyncTrackDownloaderImpl
import com.tanos.inami.data.impl.MissingSongRecoveryImpl
import com.tanos.inami.data.impl.DownloadRepositoryImpl
import com.tanos.inami.data.impl.EqualizerRepositoryImpl
import com.tanos.inami.data.impl.LoginTransferRepositoryImpl
import com.tanos.inami.data.impl.FavoritesRepositoryImpl
import com.tanos.inami.data.impl.LastFmRepositoryImpl
import com.tanos.inami.data.impl.LastFmHistoryRepositoryImpl
import com.tanos.inami.data.impl.LibraryRepositoryImpl
import com.tanos.inami.data.impl.LyricsRepositoryImpl
import com.tanos.inami.data.impl.MetadataRepositoryImpl
import com.tanos.inami.data.impl.MusicRepositoryImpl
import com.tanos.inami.data.impl.MusicMercyRepositoryImpl
import com.tanos.inami.data.impl.ListeningMemoriesRepositoryImpl
import com.tanos.inami.data.impl.ListeningHabitsRepositoryImpl
import com.tanos.inami.data.impl.AutoPlaylistRepositoryImpl
import com.tanos.inami.data.impl.OnlineMixRepositoryImpl
import com.tanos.inami.data.impl.PlayStatsRepositoryImpl
import com.tanos.inami.data.impl.SearchHistoryRepositoryImpl
import com.tanos.inami.data.impl.StreamedPlaysRepositoryImpl
import com.tanos.inami.data.impl.NewReleaseRepositoryImpl
import com.tanos.inami.data.impl.SponsorBlockRepositoryImpl
import com.tanos.inami.data.impl.TelemetryRepositoryImpl
import com.tanos.inami.data.impl.PlaylistRepositoryImpl
import com.tanos.inami.data.impl.RecommendationRepositoryImpl
import com.tanos.inami.data.impl.RecyclingBinRepositoryImpl
import com.tanos.inami.data.impl.DeviceDeleteRequestsImpl
import com.tanos.inami.data.DeviceDeleteRequests
import com.tanos.inami.data.impl.SettingsRepositoryImpl
import com.tanos.inami.data.impl.SmartPlaylistRepositoryImpl
import com.tanos.inami.data.impl.SmartShuffleRepositoryImpl
import com.tanos.inami.data.impl.SoulseekRepositoryImpl
import com.tanos.inami.data.impl.SongRepositoryImpl
import com.tanos.inami.data.impl.StreamingRepositoryImpl
import com.tanos.inami.data.impl.SyncRepositoryImpl
import com.tanos.inami.data.impl.TagEditRepositoryImpl
import com.tanos.inami.data.impl.TaildriveRepositoryImpl
import com.tanos.inami.data.impl.YouTubeMusicRepositoryImpl
import com.tanos.inami.data.impl.YtDlpRequestOptionsProviderImpl
import com.tanos.inami.network.ytdlp.YtDlpRequestOptionsProvider
import com.tanos.inami.data.impl.StreamingFallbackSettingsProviderImpl
import com.tanos.inami.network.StreamingFallbackSettingsProvider
import com.tanos.inami.data.internal.JAudioTaggerTagWriter
import com.tanos.inami.data.internal.TagWriter
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
internal interface DataModule {

    @Binds @Singleton
    fun bindLibraryRepository(impl: LibraryRepositoryImpl): LibraryRepository

    @Binds @Singleton
    fun bindLoginTransferRepository(impl: LoginTransferRepositoryImpl): LoginTransferRepository

    @Binds @Singleton
    fun bindRecyclingBinRepository(impl: RecyclingBinRepositoryImpl): RecyclingBinRepository

    @Binds @Singleton
    fun bindDeviceDeleteRequests(impl: DeviceDeleteRequestsImpl): DeviceDeleteRequests

    @Binds @Singleton
    @LocalBackend
    fun bindMusicRepository(impl: MusicRepositoryImpl): MusicRepository

    @Binds @Singleton
    fun bindMusicMercyRepository(impl: MusicMercyRepositoryImpl): MusicMercyRepository

    @Binds @Singleton
    fun bindListeningMemoriesRepository(impl: ListeningMemoriesRepositoryImpl): ListeningMemoriesRepository

    @Binds @Singleton
    fun bindListeningHabitsRepository(impl: ListeningHabitsRepositoryImpl): ListeningHabitsRepository

    @Binds @Singleton
    fun bindAutoPlaylistRepository(impl: AutoPlaylistRepositoryImpl): AutoPlaylistRepository

    @Binds @Singleton
    fun bindOnlineMixRepository(impl: OnlineMixRepositoryImpl): OnlineMixRepository

    @Binds @Singleton
    fun bindSongRepository(impl: SongRepositoryImpl): SongRepository

    @Binds @Singleton
    @LocalBackend
    fun bindPlaylistRepository(impl: PlaylistRepositoryImpl): PlaylistRepository

    @Binds @Singleton
    fun bindSmartPlaylistRepository(impl: SmartPlaylistRepositoryImpl): SmartPlaylistRepository

    @Binds @Singleton
    fun bindSmartShuffleRepository(impl: SmartShuffleRepositoryImpl): SmartShuffleRepository

    @Binds @Singleton
    fun bindPlayStatsRepository(impl: PlayStatsRepositoryImpl): PlayStatsRepository

    @Binds @Singleton
    fun bindSearchHistoryRepository(impl: SearchHistoryRepositoryImpl): SearchHistoryRepository

    @Binds @Singleton
    fun bindStreamedPlaysRepository(impl: StreamedPlaysRepositoryImpl): StreamedPlaysRepository

    @Binds @Singleton
    fun bindNewReleaseRepository(impl: NewReleaseRepositoryImpl): NewReleaseRepository

    @Binds @Singleton
    fun bindTaildriveRepository(impl: TaildriveRepositoryImpl): TaildriveRepository

    @Binds @Singleton
    fun bindSponsorBlockRepository(impl: SponsorBlockRepositoryImpl): SponsorBlockRepository

    @Binds @Singleton
    fun bindTelemetryRepository(impl: TelemetryRepositoryImpl): TelemetryRepository

    @Binds @Singleton
    fun bindRecommendationRepository(impl: RecommendationRepositoryImpl): RecommendationRepository

    @Binds @Singleton
    fun bindLastFmRepository(impl: LastFmRepositoryImpl): LastFmRepository

    @Binds @Singleton
    fun bindLastFmHistoryRepository(impl: LastFmHistoryRepositoryImpl): LastFmHistoryRepository

    @Binds @Singleton
    fun bindCommentsRepository(impl: CommentsRepositoryImpl): CommentsRepository

    @Binds @Singleton
    fun bindDownloadRepository(impl: DownloadRepositoryImpl): DownloadRepository

    @Binds @Singleton
    fun bindStreamingRepository(impl: StreamingRepositoryImpl): StreamingRepository

    @Binds @Singleton
    fun bindMetadataRepository(impl: MetadataRepositoryImpl): MetadataRepository

    @Binds @Singleton
    @LocalBackend
    fun bindLyricsRepository(impl: LyricsRepositoryImpl): LyricsRepository

    @Binds @Singleton
    fun bindEqualizerRepository(impl: EqualizerRepositoryImpl): EqualizerRepository

    @Binds @Singleton
    fun bindSettingsRepository(impl: SettingsRepositoryImpl): SettingsRepository

    @Binds @Singleton
    @LocalBackend
    fun bindFavoritesRepository(impl: FavoritesRepositoryImpl): FavoritesRepository

    @Binds @Singleton
    fun bindTagWriter(impl: JAudioTaggerTagWriter): TagWriter

    @Binds @Singleton
    fun bindTagEditRepository(impl: TagEditRepositoryImpl): TagEditRepository

    @Binds @Singleton
    fun bindSyncRepository(impl: SyncRepositoryImpl): SyncRepository

    @Binds @Singleton
    fun bindAppMigrationRepository(
        impl: com.tanos.inami.data.migration.AppMigrationRepositoryImpl,
    ): com.tanos.inami.data.migration.AppMigrationRepository

    @Binds @dagger.multibindings.IntoSet
    fun bindEqualizerBackup(impl: com.tanos.inami.data.equalizer.io.EqualizerBackupContributor): com.tanos.inami.data.BackupContributor

    @Binds @Singleton
    fun bindCrossSyncRepository(impl: CrossSyncRepositoryImpl): CrossSyncRepository

    @Binds @Singleton
    fun bindCrossSyncTrackDownloader(impl: CrossSyncTrackDownloaderImpl): CrossSyncTrackDownloader

    @Binds @Singleton
    fun bindMissingSongRecovery(impl: MissingSongRecoveryImpl): MissingSongRecovery

    @Binds @Singleton
    fun bindSoulseekRepository(impl: SoulseekRepositoryImpl): SoulseekRepository

    @Binds @Singleton
    fun bindYouTubeMusicRepository(impl: YouTubeMusicRepositoryImpl): YouTubeMusicRepository

    @Binds @Singleton
    fun bindYtDlpRequestOptionsProvider(
        impl: YtDlpRequestOptionsProviderImpl,
    ): YtDlpRequestOptionsProvider

    @Binds @Singleton
    fun bindStreamingFallbackSettingsProvider(
        impl: StreamingFallbackSettingsProviderImpl,
    ): StreamingFallbackSettingsProvider
}
