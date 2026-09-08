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
import com.tanos.inami.data.DesktopLastFmRepository
import com.tanos.inami.data.PlaybackTelemetry
import com.tanos.inami.data.TelemetryRepository
import com.tanos.inami.data.LastFmRepository
import com.tanos.inami.data.SettingsRepository
import com.tanos.inami.data.impl.PlayStatsRepositoryImpl
import com.tanos.inami.data.impl.TelemetryRepositoryImpl
import com.tanos.inami.data.WindowsCredentialStore
import com.tanos.inami.data.mergeSetCookies
import com.tanos.inami.data.authCookieValue
import com.tanos.inami.database.InamiDatabase
import com.tanos.inami.database.createDesktopInamiDatabase
import com.tanos.inami.platform.DesktopPlatformPaths
import com.tanos.inami.platform.JvmArtworkColorExtractor
import okhttp3.OkHttpClient
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.serialization.json.Json
import okhttp3.ConnectionPool
import java.util.prefs.Preferences
import java.util.concurrent.TimeUnit
import javax.inject.Provider

class DesktopRuntime private constructor(
    val dependencies: AppDependencies,
    private val database: InamiDatabase,
    private val playerController: DesktopPlaybackController,
    private val settingsRuntime: DesktopSettingsRuntime,
    private val lyricsExportService: DesktopLyricsExportService,
    private val streamingService: DesktopStreamingService,
    private val telemetryRepository: TelemetryRepository,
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
            val preferences = Preferences.userRoot().node(System.getProperty("inami.preferences.node", "com/tanos/inami"))
            val secureCredentials = WindowsCredentialStore(preferences.node("secure-accounts"))
            val favoritesRepository = DesktopFavoritesRepository(preferences.node("favorites"))
            val applicationScope = CoroutineScope(SupervisorJob() + Dispatchers.IO.limitedParallelism(4))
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

            val ytmCookieProvider: () -> String? = { secureCredentials["youtube-music-cookie"] }
            val ytmSetCookieConsumer: (requestCookies: String, setCookieHeaders: List<String>) -> Unit = { request, headers ->
                runCatching {
                    val merged = mergeSetCookies(request, headers)
                    if (merged != request && authCookieValue(merged) != null) {
                        secureCredentials["youtube-music-cookie"] = merged
                        log.write("YTM cookies rotated (${merged.split(';').size} entries)")
                    }
                }
            }
            val playbackLogger: (String) -> Unit = { line -> log.write(line) }
            
            // To avoid unused warnings, pass them if needed or just use them
            playbackLogger("Initializing services...")

            val appearanceSettings = DesktopAppearanceSettingsStore(preferences.node("appearance"))
            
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
            val artistSearchService = com.tanos.inami.network.deezer.SharedDeezerArtistSearchService(sharedHttpClient)
            val metadataService = DesktopMetadataService(
                songDao = database.songDao(),
                libraryMetadataApplier = com.tanos.inami.data.metadata.LibraryMetadataApplier(
                    database.songDao(), database.artistDao(), database.albumDao(), database.genreDao(),
                ),
                metadataCacheDao = database.metadataCacheDao(),
                settings = appearanceSettings.observeSettings(),
                libraryState = libraryManager.state,
                backupDirectory = java.nio.file.Path.of(paths.appDataDirectory.value).resolve("metadata-backups"),
                client = sharedHttpClient,
                scope = applicationScope,
                json = applicationJson,
                artistSearchService = artistSearchService,
            )
            val lyricsRepository = DesktopLyricsRepository(
                metadataCacheDao = database.metadataCacheDao(),
                settings = appearanceSettings.observeSettings(),
                metadataService = metadataService,
                client = sharedHttpClient,
            )
            val streamingService = DesktopStreamingService(
                artistSearchService = artistSearchService,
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
            val musicRepository = DesktopMusicRepository(
                songDao = database.songDao(),
                albumDao = database.albumDao(),
                artistDao = database.artistDao(),
                genreDao = database.genreDao(),
                metadataCacheDao = database.metadataCacheDao(),
                onSongsRemoved = playerController::removeRecycledSongs,
            )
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
            val settingsRepo = DesktopSettingsRepository(appearanceSettings)
            
            val ioDispatcher = kotlinx.coroutines.Dispatchers.IO
            val playStatsRepo = PlayStatsRepositoryImpl(
                dao = database.playStatsDao(),
                ioDispatcher = ioDispatcher
            )
            val telemetryRepo = TelemetryRepositoryImpl(
                dao = database.telemetryDao(),
                playStatsDao = database.playStatsDao(),
                songDao = database.songDao(),
                settingsRepository = { settingsRepo },
                scope = applicationScope,
                ioDispatcher = ioDispatcher
            )
            val playbackTelemetry = PlaybackTelemetry(
                playerController = playerController,
                playStatsRepository = { playStatsRepo },
                lastFmRepository = { DesktopLastFmRepository() },
                settingsRepository = settingsRepo,
                telemetryRepository = { telemetryRepo },
                ioDispatcher = ioDispatcher
            )
            playbackTelemetry.attach(applicationScope)

            return DesktopRuntime(
                dependencies = AppDependencies(
                    settingsRepository = settingsRepo,
                    appearanceSettingsStore = appearanceSettings,
                    musicRepository = musicRepository,
                    playlistRepository = playlistRepository,
                    favoritesRepository = favoritesRepository,
                    lyricsRepository = lyricsRepository,
                    telemetryRepository = telemetryRepo,
                    playerController = playerController,
                    libraryManager = libraryManager,
                    shareService = DesktopShareService,
                    artworkColorExtractor = JvmArtworkColorExtractor(),
                    settingsRuntime = settingsRuntime,
                    lyricsExportService = lyricsExportService,
                    streamingService = streamingService,
                    artistStreamingRepository = com.tanos.inami.data.DesktopArtistStreamingRepository(streamingService, settingsRepo),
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
                telemetryRepository = telemetryRepo,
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
