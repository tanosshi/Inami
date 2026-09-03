package com.tanos.inami.desktop

import com.tanos.inami.app.AppDependencies
import com.tanos.inami.data.DesktopFavoritesRepository
import com.tanos.inami.data.DesktopSettingsRepository
import com.tanos.inami.data.DesktopAppearanceSettingsStore
import com.tanos.inami.data.DesktopLibraryManager
import com.tanos.inami.data.DesktopLibraryScanner
import com.tanos.inami.data.DesktopLyricsRepository
import com.tanos.inami.data.DesktopMusicRepository
import com.tanos.inami.data.DesktopPlaybackController
import com.tanos.inami.data.DesktopSettingsRuntime
import com.tanos.inami.data.DesktopLyricsExportService
import com.tanos.inami.data.DesktopPlaylistRepository
import com.tanos.inami.data.DesktopStreamingService
import com.tanos.inami.data.DesktopLyricsIndexService
import com.tanos.inami.data.DesktopMetadataService
import com.tanos.inami.data.DesktopTranslationBatchService
import com.tanos.inami.data.DesktopSettingsActionsImpl
import com.tanos.inami.data.DesktopHomeStatsRepository
import com.tanos.inami.database.InamiDatabase
import com.tanos.inami.database.createDesktopInamiDatabase
import com.tanos.inami.platform.DesktopPlatformPaths
import com.tanos.inami.platform.JvmArtworkColorExtractor
import okhttp3.OkHttpClient
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.cancel
import kotlinx.serialization.json.Json
import okhttp3.ConnectionPool
import java.util.prefs.Preferences
import java.util.concurrent.TimeUnit
import java.util.concurrent.Executors

class DesktopRuntime private constructor(
    val dependencies: AppDependencies,
    private val database: InamiDatabase,
    private val playerController: DesktopPlaybackController,
    private val settingsRuntime: DesktopSettingsRuntime,
    private val lyricsExportService: DesktopLyricsExportService,
    private val streamingService: DesktopStreamingService,
    private val lyricsIndexService: DesktopLyricsIndexService,
    private val metadataService: DesktopMetadataService,
    private val translationBatchService: DesktopTranslationBatchService,
    private val desktopSettingsActions: DesktopSettingsActionsImpl,
    private val homeStatsRepository: DesktopHomeStatsRepository,
    private val log: DesktopLog,
    private val sharedHttpClient: OkHttpClient,
    private val applicationScope: CoroutineScope,
) : AutoCloseable {
    override fun close() {
        applicationScope.cancel()
        settingsRuntime.close()
        lyricsExportService.close()
        desktopSettingsActions.close()
        homeStatsRepository.close()
        streamingService.close()
        lyricsIndexService.close()
        metadataService.close()
        translationBatchService.close()
        playerController.release()
        database.close()
        log.close()
        sharedHttpClient.dispatcher.executorService.shutdown()
        sharedHttpClient.connectionPool.evictAll()
    }

    companion object {
        fun create(): DesktopRuntime {
            println("Creating DesktopRuntime...")
            val paths = DesktopPlatformPaths()
            val log = DesktopLog(paths)
            log.write("Runtime initializing...")
            val database = createDesktopInamiDatabase(paths.databasePath.value)
            val preferences = Preferences.userRoot().node("com/tanos/inami")
            val favoritesRepository = DesktopFavoritesRepository(preferences.node("favorites"))
            val applicationScope = CoroutineScope(SupervisorJob() + Executors.newFixedThreadPool(4).asCoroutineDispatcher())
            val applicationJson = Json {
                ignoreUnknownKeys = true
                isLenient = true
                encodeDefaults = true
            }

            val sharedHttpClient = OkHttpClient.Builder()
                .connectTimeout(15, TimeUnit.SECONDS)
                .readTimeout(30, TimeUnit.SECONDS)
                .connectionPool(ConnectionPool(3, 5, TimeUnit.MINUTES))
                .build()

            val appearanceSettings = DesktopAppearanceSettingsStore(preferences.node("appearance"))
            
            val musicRepository = DesktopMusicRepository(
                songDao = database.songDao(),
                albumDao = database.albumDao(),
                artistDao = database.artistDao(),
                genreDao = database.genreDao(),
                metadataCacheDao = database.metadataCacheDao(),
            )
            val libraryManager = DesktopLibraryManager(
                scanner = DesktopLibraryScanner(),
                filePicker = DesktopFilePicker,
                paths = paths,
                preferences = preferences.node("library"),
                songDao = database.songDao(),
                artistDao = database.artistDao(),
                albumDao = database.albumDao(),
                genreDao = database.genreDao(),
                metadataCacheDao = database.metadataCacheDao(),
            )
            val lyricsExportService = DesktopLyricsExportService(database.metadataCacheDao(), DesktopFilePicker)
            val metadataService = DesktopMetadataService(
                songDao = database.songDao(),
                metadataCacheDao = database.metadataCacheDao(),
                settings = appearanceSettings.observeSettings(),
                libraryState = libraryManager.state,
                backupDirectory = java.nio.file.Path.of(paths.appDataDirectory.value).resolve("metadata-backups"),
                client = sharedHttpClient,
                scope = applicationScope,
                json = applicationJson,
                artistSearchService = null,
            )
            val lyricsRepository = DesktopLyricsRepository(
                metadataCacheDao = database.metadataCacheDao(),
                settings = appearanceSettings.observeSettings(),
                metadataService = metadataService,
                client = sharedHttpClient,
            )
            val streamingService = DesktopStreamingService(
                dataDirectory = java.nio.file.Path.of(paths.appDataDirectory.value).resolve("engines"),
                preferences = preferences.node("providers"),
                client = sharedHttpClient,
                scope = applicationScope,
                json = applicationJson,
                lyricsRepository = lyricsRepository,
                settingsFlow = appearanceSettings.observeSettings(),
            )
            val playerController = DesktopPlaybackController(
                favoritesRepository = favoritesRepository,
                streamingService = streamingService,
                commentsRepository = metadataService,
                scope = applicationScope
            )

            val settingsRuntime = DesktopSettingsRuntime(playerController, appearanceSettings.observeSettings())
            log.write("VLC engine available=${playerController.engineAvailable}")

            val lyricsIndexService = DesktopLyricsIndexService(database.metadataCacheDao())
            val translationBatchService = DesktopTranslationBatchService(
                dao = database.metadataCacheDao(),
                repository = lyricsRepository,
                settings = appearanceSettings.observeSettings(),
                client = sharedHttpClient,
            )
            val playlistRepository = DesktopPlaylistRepository(database.playlistDao(), database.songDao())
            val homeStatsRepository = DesktopHomeStatsRepository(
                database = database,
                player = playerController,
                http = sharedHttpClient,
                settings = appearanceSettings.observeSettings(),
                preferences = preferences,
                scope = applicationScope,
                json = applicationJson,
            )
            val desktopSettingsActions = DesktopSettingsActionsImpl(
                database = database,
                settingsStore = appearanceSettings,
                settingsFlow = appearanceSettings.observeSettings(),
                playlistRepository = playlistRepository,
                streaming = streamingService,
                libraryManager = libraryManager,
                filePicker = DesktopFilePicker,
                http = sharedHttpClient,
                preferences = preferences,
                logPath = log.path,
                scope = applicationScope,
                json = applicationJson,
            )
            val settingsRepository = DesktopSettingsRepository(appearanceSettings)
            return DesktopRuntime(
                dependencies = AppDependencies(
                    settingsRepository = settingsRepository,
                    appearanceSettingsStore = appearanceSettings,
                    musicRepository = musicRepository,
                    playlistRepository = playlistRepository,
                    favoritesRepository = favoritesRepository,
                    lyricsRepository = lyricsRepository,
                    playerController = playerController,
                    libraryManager = libraryManager,
                    shareService = DesktopShareService,
                    artworkColorExtractor = JvmArtworkColorExtractor(),
                    settingsRuntime = settingsRuntime,
                    lyricsExportService = lyricsExportService,
                    streamingService = streamingService,
                    lyricsIndexService = lyricsIndexService,
                    metadataService = metadataService,
                    translationBatchService = translationBatchService,
                    desktopSettingsActions = desktopSettingsActions,
                    homeStatsRepository = homeStatsRepository,
                    commentsRepository = metadataService,
                ),
                database = database,
                playerController = playerController,
                settingsRuntime = settingsRuntime,
                lyricsExportService = lyricsExportService,
                streamingService = streamingService,
                lyricsIndexService = lyricsIndexService,
                metadataService = metadataService,
                translationBatchService = translationBatchService,
                desktopSettingsActions = desktopSettingsActions,
                homeStatsRepository = homeStatsRepository,
                log = log,
                sharedHttpClient = sharedHttpClient,
                applicationScope = applicationScope,
            )
        }
    }
}
