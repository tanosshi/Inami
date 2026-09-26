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
import com.tanos.inami.remote.diagnostics.RemoteLog
import com.tanos.inami.model.AppSettings
import com.tanos.inami.remote.backend.playhere.OnlineTrackSearch
import com.tanos.inami.platform.DesktopPlatformPaths
import com.tanos.inami.platform.JvmArtworkColorExtractor
import okhttp3.OkHttpClient
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.cancel
import kotlinx.serialization.json.Json
import okhttp3.ConnectionPool
import java.util.prefs.Preferences
import java.nio.file.Path
import java.util.UUID
import java.util.concurrent.atomic.AtomicBoolean
import com.tanos.inami.remote.desktop.DesktopRemoteClient
import com.tanos.inami.remote.desktop.DesktopRemoteSettingsController
import com.tanos.inami.remote.host.RoomRemoteDownloads
import com.tanos.inami.remote.host.desktop.DesktopPairedClientStore
import com.tanos.inami.remote.host.desktop.DesktopRemoteAdvertiser
import com.tanos.inami.remote.host.desktop.DesktopRemoteHostBackend
import com.tanos.inami.remote.host.desktop.DesktopRemoteHostController
import com.tanos.inami.remote.host.desktop.DesktopRemoteHostKeyStore
import com.tanos.inami.remote.host.desktop.DesktopRemoteHostSettingsStore
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import com.tanos.inami.remote.discovery.DesktopRemoteDiscovery
import com.tanos.inami.remote.session.BackendKey
import com.tanos.inami.remote.session.LocalBackendServices
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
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
    private val remotePreferences: Preferences,
    private val remoteCredentials: WindowsCredentialStore,
    private val appDataDirectory: Path,
) : AutoCloseable {
    private val remoteLock = Any()
    private val closed = AtomicBoolean(false)
    private val remoteStarted = AtomicBoolean(false)
    private var remoteClient: DesktopRemoteClient? = null
    private var discovery: DesktopRemoteDiscovery? = null
    private val remoteController = MutableStateFlow<DesktopRemoteSettingsController?>(null)
    val remoteSettings = remoteController.asStateFlow()
    private val hostController = MutableStateFlow<DesktopRemoteHostController?>(null)
    /** "Share this device": this PC as a Remote host, available while Inami is open (D9). */
    val remoteHostSettings = hostController.asStateFlow()
    private val remoteFailure = MutableStateFlow<String?>(null)
    val remoteInitializationError = remoteFailure.asStateFlow()

    private suspend fun currentSettings(): AppSettings =
        dependencies.appearanceSettingsStore?.observeSettings()?.first() ?: AppSettings()

    /** Called by Main only after the first local frame. No Remote cache or discovery exists before it. */
    fun startRemoteAfterFirstFrame() {
        if (closed.get() || !remoteStarted.compareAndSet(false, true)) return
        applicationScope.launch {
            // Ownership and cleanup happen inside this block, even if exit cancels the parent.
            withContext(NonCancellable) {
                var createdDiscovery: DesktopRemoteDiscovery? = null
                var createdClient: DesktopRemoteClient? = null
                try {
                    if (closed.get()) return@withContext
                    val id = installationId(remotePreferences)
                    val name = remotePreferences.get("device-name", null)
                        ?: (System.getenv("COMPUTERNAME")?.takeIf { it.isNotBlank() } ?: "Windows PC")
                            .also { remotePreferences.put("device-name", it) }
                    createdDiscovery = DesktopRemoteDiscovery()
                    createdClient = DesktopRemoteClient.create(
                        appDataDirectory = appDataDirectory,
                        local = dependencies.backendServices as LocalBackendServices,
                        credentials = remoteCredentials,
                        installationId = id,
                        deviceName = name,
                        discovery = createdDiscovery,
                        // Play here's online source uses this PC's own search and provider settings (D6).
                        online = OnlineTrackSearch { query, limit ->
                            streamingService.artistTracks(query, limit, currentSettings())
                        } to { track -> streamingService.resolve(track, currentSettings()).getOrThrow() },
                        preferences = remotePreferences,
                    )
                    val controller = DesktopRemoteSettingsController(createdClient.sessions, name, remotePreferences,
                        createdClient.sessions::setDiscoveryActive, createdClient.playHere)
                    val host = createHost(id, name)
                    var started = false
                    synchronized(remoteLock) {
                        if (!closed.get()) {
                            remoteClient = createdClient
                            discovery = createdDiscovery
                            remoteController.value = controller
                            hostController.value = host
                            // The controller applied the retry preference before startup restore.
                            createdClient.sessions.start(controller.restoreLastDevice.value)
                            createdClient = null
                            createdDiscovery = null
                            started = true
                        }
                    }
                    if (started) host.startIfConfigured()
                } catch (failure: Exception) {
                    log.write("Remote initialization failed: ${failure.javaClass.simpleName}")
                    if (!closed.get()) remoteFailure.value = "Remote could not start. Restart Inami to try again."
                } finally {
                    createdClient?.close()
                    createdDiscovery?.close()
                }
            }
        }
    }

    /** Nothing listens, advertises or journals until sharing is turned on. */
    private fun createHost(installationId: String, name: String): DesktopRemoteHostController {
        val local = dependencies.backendServices as LocalBackendServices
        val settings = DesktopRemoteHostSettingsStore(appDataDirectory.resolve(HOST_SETTINGS_FILE), name)
        val backend = lazy {
            DesktopRemoteHostBackend(
                database = database, settings = settings, deviceId = installationId,
                appVersion = DesktopRuntime::class.java.`package`?.implementationVersion ?: "Inami",
                playback = local.playback, playlists = local.playlists, favorites = local.favorites, lyrics = local.lyrics,
                music = local.music, folderKeyFile = appDataDirectory.resolve(HOST_FOLDER_KEY_FILE), http = sharedHttpClient,
                appSettings = ::currentSettings,
                downloads = RoomRemoteDownloads(database.songDao(), ::currentSettings,
                    start = { track, settings -> streamingService.download(track, settings.defaultDownloadFormat, settings) },
                    current = { streamingService.downloads.value.map { RoomRemoteDownloads.HostDownload(it.id, it.track.title, it.state) } },
                ),
            )
        }
        val keys = DesktopRemoteHostKeyStore(remoteCredentials)
        return DesktopRemoteHostController(
            settingsStore = settings, deviceId = installationId, backend = { backend.value },
            clientStore = DesktopPairedClientStore(appDataDirectory.resolve(HOST_CLIENTS_FILE)), hostKey = keys::key,
            advertiser = DesktopRemoteAdvertiser(), scope = applicationScope,
        )
    }

    override fun close() {
        if (!closed.compareAndSet(false, true)) return
        // Sharing stops first: no client request may reach the player or the database while they close.
        hostController.value?.let { host ->
            runBlocking { withTimeoutOrNull(HOST_STOP_TIMEOUT_MS) { host.shutdown() } }
        }
        synchronized(remoteLock) {
            hostController.value = null
            remoteController.value = null
            remoteClient?.close()
            discovery?.close()
            remoteClient = null
            discovery = null
        }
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
        RemoteLog.install(null)
        log.close()
        sharedHttpClient.dispatcher.executorService.shutdown()
        sharedHttpClient.connectionPool.evictAll()
    }

    companion object {
        private const val HOST_SETTINGS_FILE = "remote_host.json"
        private const val HOST_CLIENTS_FILE = "remote_clients.json"
        private const val HOST_FOLDER_KEY_FILE = "remote_folder.key"
        private const val HOST_STOP_TIMEOUT_MS = 3_000L

        private fun installationId(remote: Preferences): String =
            remote.get("installation-id", null) ?: UUID.randomUUID().toString().also {
                remote.put("installation-id", it)
                remote.flush()
            }

        fun create(): DesktopRuntime {
            println("Creating DesktopRuntime...")
            val paths = DesktopPlatformPaths()
            val log = DesktopLog(paths)
            RemoteLog.install(log::write)
            log.write("Runtime initializing...")
            val database = createDesktopInamiDatabase(paths.databasePath.value)
            val preferences = Preferences.userRoot().node(System.getProperty("inami.preferences.node", "com/tanos/inami"))
            val secureCredentials = WindowsCredentialStore(preferences.node("secure-accounts"))
            // One identity for this installation: the local backend key, the Remote client ID and,
            // later, this device's host ID, so discovery can recognise and hide this device itself.
            val installationId = installationId(preferences.node("remote"))
            val favoritesRepository = DesktopFavoritesRepository(
                file = Path.of(paths.appDataDirectory.value).resolve("favorites.json"),
                legacy = preferences.node("favorites"),
            )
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
                    backendServices = LocalBackendServices(
                        key = BackendKey.Local(installationId),
                        playback = playerController,
                        music = musicRepository,
                        playlists = playlistRepository,
                        favorites = favoritesRepository,
                        lyrics = lyricsRepository,
                        homeStats = homeStatsRepository,
                    ),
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
                remotePreferences = preferences.node("remote"),
                remoteCredentials = secureCredentials,
                appDataDirectory = Path.of(paths.appDataDirectory.value),
            )
        }
    }
}
