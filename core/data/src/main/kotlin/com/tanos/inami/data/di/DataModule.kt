package com.tanos.inami.data.di



import com.tanos.inami.common.LocalBackend

import com.tanos.inami.data.CommentsRepository
import com.tanos.inami.data.AiMusicBlocklist
import com.tanos.inami.data.HomeHighlightsRepository
import com.tanos.inami.data.aimusic.AiMusicBlocklistImpl
import com.tanos.inami.data.autoeq.AutoEqRepository
import com.tanos.inami.data.autoeq.AutoEqRepositoryImpl

import com.tanos.inami.data.CrossSyncRepository

import com.tanos.inami.data.CrossSyncTrackDownloader

import com.tanos.inami.data.YouTubeMusicAutoDownloader

import com.tanos.inami.data.MissingSongRecovery

import com.tanos.inami.data.DownloadRepository

import com.tanos.inami.data.EqualizerRepository

import com.tanos.inami.data.FavoritesRepository

import com.tanos.inami.data.LastFmRepository

import com.tanos.inami.data.LastFmHistoryRepository

import com.tanos.inami.data.LibraryRepository


import com.tanos.inami.data.FontLibraryRepository

import com.tanos.inami.data.PluginRepository

import com.tanos.inami.data.ImageCreditsRepository

import com.tanos.inami.data.LoginTransferRepository

import com.tanos.inami.data.LyricsRepository

import com.tanos.inami.data.MetadataRepository

import com.tanos.inami.data.MusicRepository

import com.tanos.inami.data.MusicMercyRepository

import com.tanos.inami.data.ListeningMemoriesRepository

import com.tanos.inami.data.ListeningHabitsRepository

import com.tanos.inami.data.AutoPlaylistRepository
import com.tanos.inami.data.SoundPlaylistRepository
import com.tanos.inami.data.impl.HomeHighlightsRepositoryImpl
import com.tanos.inami.data.impl.SoundPlaylistRepositoryImpl

import com.tanos.inami.data.OnlineMixRepository

import com.tanos.inami.data.PlayStatsRepository

import com.tanos.inami.data.SearchHistoryRepository

import com.tanos.inami.data.StreamedPlaysRepository

import com.tanos.inami.data.NewReleaseRepository

import com.tanos.inami.data.TelemetryRepository

import com.tanos.inami.data.PlaylistRepository

import com.tanos.inami.data.RecommendationRepository

import com.tanos.inami.data.RecyclingBinRepository

import com.tanos.inami.data.SettingsRepository

import com.tanos.inami.data.SmartPlaylistRepository


import com.tanos.inami.data.SmartShuffleRepository

import com.tanos.inami.data.SongRepository

import com.tanos.inami.data.OnlineCopyRepository
import com.tanos.inami.data.SyncRepository
import com.tanos.inami.data.onlinecopy.OnlineCopyRepositoryImpl

import com.tanos.inami.data.TagEditRepository

import com.tanos.inami.data.MusicServerRepository
import com.tanos.inami.data.ServerLibraryRepository
import com.tanos.inami.data.TaildriveRepository
import com.tanos.inami.data.impl.MusicServerRepositoryImpl
import com.tanos.inami.data.impl.ServerLibraryRepositoryImpl
import com.tanos.inami.data.servers.MusicServerStore
import com.tanos.inami.network.servers.MusicServerConnections

import com.tanos.inami.data.impl.CommentsRepositoryImpl

import com.tanos.inami.data.impl.CrossSyncRepositoryImpl

import com.tanos.inami.data.impl.CrossSyncTrackDownloaderImpl

import com.tanos.inami.data.impl.YouTubeMusicAutoDownloaderImpl

import com.tanos.inami.data.impl.MissingSongRecoveryImpl

import com.tanos.inami.data.impl.DownloadRepositoryImpl

import com.tanos.inami.data.impl.EqualizerRepositoryImpl


import com.tanos.inami.data.impl.FontLibraryRepositoryImpl

import com.tanos.inami.data.impl.PluginRepositoryImpl

import com.tanos.inami.data.impl.ImageCreditsRepositoryImpl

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
import com.tanos.inami.data.recap.RecapRepositoryImpl
import com.tanos.inami.data.HistoryExporter
import com.tanos.inami.data.insight.HistoryExporterImpl
import com.tanos.inami.data.insight.MusicInsightRepositoryImpl
import com.tanos.inami.data.MusicInsightRepository
import com.tanos.inami.data.RecapRepository

import com.tanos.inami.data.impl.SearchHistoryRepositoryImpl

import com.tanos.inami.data.impl.StreamedPlaysRepositoryImpl

import com.tanos.inami.data.impl.NewReleaseRepositoryImpl

import com.tanos.inami.data.impl.TelemetryRepositoryImpl

import com.tanos.inami.data.impl.PlaylistRepositoryImpl

import com.tanos.inami.data.impl.RecommendationRepositoryImpl

import com.tanos.inami.data.impl.RecyclingBinRepositoryImpl

import com.tanos.inami.data.impl.DeviceDeleteRequestsImpl

import com.tanos.inami.data.DeviceDeleteRequests

import com.tanos.inami.data.impl.SettingsRepositoryImpl

import com.tanos.inami.data.impl.SmartPlaylistRepositoryImpl


import com.tanos.inami.data.impl.SmartShuffleRepositoryImpl

import com.tanos.inami.data.impl.SongRepositoryImpl

import com.tanos.inami.data.impl.SyncRepositoryImpl

import com.tanos.inami.data.impl.TagEditRepositoryImpl

import com.tanos.inami.data.impl.TaildriveRepositoryImpl

import com.tanos.inami.data.internal.JAudioTaggerTagWriter

import com.tanos.inami.data.internal.TagWriter

import com.tanos.inami.data.StorageCleaner

import com.tanos.inami.data.StorageSenseRepository

import com.tanos.inami.data.AdaptiveRepository

import com.tanos.inami.data.SourceHealthGate

import com.tanos.inami.data.impl.AdaptiveRepositoryImpl

import com.tanos.inami.data.storage.ArtworkCacheCleaner

import com.tanos.inami.data.storage.CrashReportsCleaner

import com.tanos.inami.data.storage.StorageSenseRepositoryImpl

import com.tanos.inami.data.storage.TemporaryFilesCleaner

import dagger.Binds

import dagger.Module

import dagger.multibindings.IntoSet

import dagger.multibindings.Multibinds

import dagger.hilt.InstallIn

import dagger.hilt.components.SingletonComponent

import javax.inject.Singleton
import com.tanos.inami.data.SongLinks
import com.tanos.inami.data.impl.SongLinksImpl



@Module

@InstallIn(SingletonComponent::class)

internal interface DataModule {



    @Binds @Singleton

    fun bindLibraryRepository(impl: LibraryRepositoryImpl): LibraryRepository



    @Binds @Singleton

    fun bindPerfLab(impl: com.tanos.inami.data.perflab.PerfLabImpl): com.tanos.inami.data.PerfLab

    @Binds @Singleton
    fun bindSongLevels(
        impl: com.tanos.inami.data.analysis.SongLevelsRepositoryImpl,
    ): com.tanos.inami.data.analysis.SongLevelsRepository



    @Binds @Singleton

    fun bindImageCreditsRepository(impl: ImageCreditsRepositoryImpl): ImageCreditsRepository



    @Binds @Singleton

    fun bindAiMusicBlocklist(impl: AiMusicBlocklistImpl): AiMusicBlocklist



    @Binds @Singleton

    fun bindFontLibraryRepository(impl: FontLibraryRepositoryImpl): FontLibraryRepository



    @Binds @Singleton

    fun bindPluginRepository(impl: PluginRepositoryImpl): PluginRepository



    @Binds @Singleton

    fun bindLoginTransferRepository(impl: LoginTransferRepositoryImpl): LoginTransferRepository



    @Binds @Singleton

    fun bindRecyclingBinRepository(impl: RecyclingBinRepositoryImpl): RecyclingBinRepository



    @Binds @Singleton

    fun bindDeviceDeleteRequests(impl: DeviceDeleteRequestsImpl): DeviceDeleteRequests



    @Binds @Singleton

    fun bindStorageSenseRepository(impl: StorageSenseRepositoryImpl): StorageSenseRepository



    @Binds @Singleton

    fun bindAdaptiveRepository(impl: AdaptiveRepositoryImpl): AdaptiveRepository



    @Binds

    fun bindSourceHealthGate(impl: AdaptiveRepositoryImpl): SourceHealthGate



    @Multibinds

    fun storageCleaners(): Set<StorageCleaner>



    @Binds @IntoSet

    fun bindArtworkCacheCleaner(cleaner: ArtworkCacheCleaner): StorageCleaner



    @Binds @IntoSet

    fun bindTemporaryFilesCleaner(cleaner: TemporaryFilesCleaner): StorageCleaner



    @Binds @IntoSet

    fun bindCrashReportsCleaner(cleaner: CrashReportsCleaner): StorageCleaner



    @Binds @Singleton

    @LocalBackend

    fun bindMusicRepository(impl: MusicRepositoryImpl): MusicRepository



    @Binds @Singleton

    fun bindMusicMercyRepository(impl: MusicMercyRepositoryImpl): MusicMercyRepository



    @Binds @Singleton

    fun bindListeningMemoriesRepository(impl: ListeningMemoriesRepositoryImpl): ListeningMemoriesRepository

    @Binds @Singleton
    fun bindHomeHighlightsRepository(impl: HomeHighlightsRepositoryImpl): HomeHighlightsRepository



    @Binds @Singleton

    fun bindListeningHabitsRepository(impl: ListeningHabitsRepositoryImpl): ListeningHabitsRepository



    @Binds @Singleton

    fun bindAutoPlaylistRepository(impl: AutoPlaylistRepositoryImpl): AutoPlaylistRepository

    @Binds
    @Singleton
    fun bindSoundPlaylistRepository(impl: SoundPlaylistRepositoryImpl): SoundPlaylistRepository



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
    fun bindRecapRepository(impl: RecapRepositoryImpl): RecapRepository

    @Binds @Singleton
    fun bindMusicInsightRepository(impl: MusicInsightRepositoryImpl): MusicInsightRepository

    @Binds
    fun bindHistoryExporter(impl: HistoryExporterImpl): HistoryExporter



    @Binds @Singleton

    fun bindSearchHistoryRepository(impl: SearchHistoryRepositoryImpl): SearchHistoryRepository



    @Binds @Singleton

    fun bindStreamedPlaysRepository(impl: StreamedPlaysRepositoryImpl): StreamedPlaysRepository



    @Binds @Singleton

    fun bindNewReleaseRepository(impl: NewReleaseRepositoryImpl): NewReleaseRepository



    @Binds @Singleton

    fun bindTaildriveRepository(impl: TaildriveRepositoryImpl): TaildriveRepository

    @Binds @Singleton
    fun bindMusicServerRepository(impl: MusicServerRepositoryImpl): MusicServerRepository

    @Binds @Singleton
    fun bindServerLibraryRepository(impl: ServerLibraryRepositoryImpl): ServerLibraryRepository

    @Binds @Singleton
    fun bindMusicServerConnections(impl: MusicServerStore): MusicServerConnections



    @Binds @Singleton

    fun bindTelemetryRepository(impl: TelemetryRepositoryImpl): TelemetryRepository



    @Binds @Singleton

    fun bindRecommendationRepository(impl: RecommendationRepositoryImpl): RecommendationRepository



    @Binds @Singleton

    fun bindLastFmRepository(impl: LastFmRepositoryImpl): LastFmRepository

    @Binds @Singleton
    fun bindLastFmAccessRepository(impl: com.tanos.inami.data.impl.LastFmAccessRepositoryImpl): com.tanos.inami.data.LastFmAccessRepository



    @Binds @Singleton

    fun bindLastFmHistoryRepository(impl: LastFmHistoryRepositoryImpl): LastFmHistoryRepository



    @Binds @Singleton

    fun bindCommentsRepository(impl: CommentsRepositoryImpl): CommentsRepository



    @Binds @Singleton

    fun bindDownloadRepository(impl: DownloadRepositoryImpl): DownloadRepository

    @Binds
    fun bindDownloadFolderAccess(impl: com.tanos.inami.data.impl.DownloadFolderAccessImpl): com.tanos.inami.data.DownloadFolderAccess

    @Binds
    @Singleton
    fun bindFeatureHealth(impl: com.tanos.inami.data.health.FeatureHealthImpl): com.tanos.inami.data.FeatureHealth

    @Multibinds
    fun folderGrantHolders(): Set<com.tanos.inami.data.FolderGrantHolder>



    @Binds @Singleton

    fun bindMetadataRepository(impl: MetadataRepositoryImpl): MetadataRepository



    @Binds @Singleton

    @LocalBackend

    fun bindLyricsRepository(impl: LyricsRepositoryImpl): LyricsRepository

    @Binds @Singleton
    fun bindLyricsEditRepository(impl: com.tanos.inami.data.impl.LyricsEditRepositoryImpl): com.tanos.inami.data.LyricsEditRepository



    @Binds @Singleton

    fun bindLyricsRomanizer(impl: com.tanos.inami.data.impl.LyricsRomanizerImpl): com.tanos.inami.data.LyricsRomanizer



    @Binds @Singleton

    fun bindEqualizerRepository(impl: EqualizerRepositoryImpl): EqualizerRepository

    @Binds @Singleton
    fun bindAutoEqRepository(impl: AutoEqRepositoryImpl): AutoEqRepository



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
    fun bindOnlineCopyRepository(impl: OnlineCopyRepositoryImpl): OnlineCopyRepository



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
    fun bindPlaylistOfflineController(impl: com.tanos.inami.data.impl.PlaylistOfflineControllerImpl): com.tanos.inami.data.PlaylistOfflineController



    @Binds @Singleton

    fun bindYouTubeMusicAutoDownloader(impl: YouTubeMusicAutoDownloaderImpl): YouTubeMusicAutoDownloader



    @Binds @Singleton

    fun bindSongLinks(impl: SongLinksImpl): SongLinks

    @Binds @Singleton
    fun bindMissingSongRecovery(impl: MissingSongRecoveryImpl): MissingSongRecovery

    @Binds @Singleton
    fun bindSongTrims(impl: com.tanos.inami.data.trim.SongTrimRepositoryImpl): com.tanos.inami.data.SongTrimRepository

    @Binds @dagger.multibindings.IntoSet
    fun bindSongTrimBackup(impl: com.tanos.inami.data.trim.SongTrimBackupContributor): com.tanos.inami.data.BackupContributor



}

