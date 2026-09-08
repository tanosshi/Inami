package com.tanos.inami.app

import com.tanos.inami.data.AppearanceSettingsStore
import com.tanos.inami.data.FavoritesRepository
import com.tanos.inami.data.LyricsRepository
import com.tanos.inami.data.LibraryManager
import com.tanos.inami.data.MusicRepository
import com.tanos.inami.data.PlayerController
import com.tanos.inami.data.PlaylistRepository
import com.tanos.inami.data.SettingsRepository
import com.tanos.inami.data.SettingsRuntime
import com.tanos.inami.data.LyricsExportService
import com.tanos.inami.data.StreamingService
import com.tanos.inami.data.LyricsIndexService
import com.tanos.inami.data.MetadataService
import com.tanos.inami.data.TranslationBatchService
import com.tanos.inami.data.DesktopSettingsActions
import com.tanos.inami.data.HomeStatsRepository
import com.tanos.inami.data.PlayerCommentsRepository
import com.tanos.inami.data.TelemetryRepository
import com.tanos.inami.platform.ShareService
import com.tanos.inami.platform.ArtworkColorExtractor

class AppDependencies(
    val settingsRepository: SettingsRepository? = null,
    val appearanceSettingsStore: AppearanceSettingsStore? = null,
    val musicRepository: MusicRepository? = null,
    val playlistRepository: PlaylistRepository? = null,
    val favoritesRepository: FavoritesRepository? = null,
    val lyricsRepository: LyricsRepository? = null,
    val telemetryRepository: TelemetryRepository? = null,
    val playerController: PlayerController? = null,
    val libraryManager: LibraryManager? = null,
    val shareService: ShareService? = null,
    val artworkColorExtractor: ArtworkColorExtractor? = null,
    val settingsRuntime: SettingsRuntime? = null,
    val lyricsExportService: LyricsExportService? = null,
    val streamingService: StreamingService? = null,
    val artistStreamingRepository: com.tanos.inami.data.StreamingRepository? = null,
    val lyricsIndexService: LyricsIndexService? = null,
    val metadataService: MetadataService? = null,
    val translationBatchService: TranslationBatchService? = null,
    val desktopSettingsActions: DesktopSettingsActions? = null,
    val homeStatsRepository: HomeStatsRepository? = null,
    val commentsRepository: PlayerCommentsRepository? = null,
)
