package com.tanos.inami

import android.app.Application
import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.os.Process
import android.os.SystemClock
import android.util.Log
import androidx.hilt.work.HiltWorkerFactory
import androidx.work.Configuration
import coil3.ImageLoader
import coil3.SingletonImageLoader
import coil3.memory.MemoryCache
import coil3.network.okhttp.OkHttpNetworkFetcherFactory
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.allowHardware
import coil3.toBitmap
import com.tanos.inami.ambience.AmbienceShortcuts
import com.tanos.inami.common.ApplicationScope
import com.tanos.inami.common.MusicServerUris
import com.tanos.inami.common.PlaybackHaptics
import com.tanos.inami.common.applyAppLanguage
import com.tanos.inami.common.diagnostics.CrashReports
import com.tanos.inami.common.diagnostics.PerfDiagnostics
import com.tanos.inami.common.diagnostics.TestersBuild
import com.tanos.inami.common.withAppLanguage
import com.tanos.inami.data.DuplicateMaintainer
import com.tanos.inami.data.LastFmWarmup
import com.tanos.inami.data.LyricsIndexController
import com.tanos.inami.data.PlaybackTelemetry
import com.tanos.inami.data.PlayerController
import com.tanos.inami.data.RecyclingBinRepository
import com.tanos.inami.data.SettingsRepository
import com.tanos.inami.data.YouTubeMusicAutoDownloader
import com.tanos.inami.data.internal.ChosenHostsTracker
import com.tanos.inami.data.metadata.ArtworkDiskCache
import com.tanos.inami.data.metadata.DataSaverImageInterceptor
import com.tanos.inami.data.metadata.ServerCoverCalls
import com.tanos.inami.data.metadata.ServerCoverInterceptor
import com.tanos.inami.data.metadata.diagnostics.PerfImageEvents
import com.tanos.inami.data.storage.CacheLimitKeeper
import com.tanos.inami.data.storage.StorageWarmup
import com.tanos.inami.diagnostics.DiagnosticOptions
import com.tanos.inami.diagnostics.ProfiledDiagnostics
import com.tanos.inami.feature.shell.LauncherShortcuts
import com.tanos.inami.feature.widget.sync.WidgetSyncEngine
import com.tanos.inami.network.http.ChosenHosts
import com.tanos.inami.network.http.ChosenHostsInterceptor
import com.tanos.inami.network.http.ConnectivityMonitor
import com.tanos.inami.network.http.HostGuardPolicy
import com.tanos.inami.network.http.HttpClientProvider
import com.tanos.inami.network.http.NetworkAccessPolicy
import com.tanos.inami.network.http.OfflineModeInterceptor
import com.tanos.inami.network.http.ProviderDns
import com.tanos.inami.network.servers.MusicServerHttp
import com.tanos.inami.playback.session.SessionArtworkSchemes
import com.tanos.inami.remote.android.RemoteHostController
import com.tanos.inami.remote.android.client.ActiveBackend
import com.tanos.inami.remote.backend.RemoteArtworkInterceptor
import com.tanos.inami.remote.backend.RemoteUris
import com.tanos.inami.remote.diagnostics.RemoteLog
import dagger.Lazy
import dagger.hilt.android.HiltAndroidApp
import java.util.Optional
import java.util.concurrent.atomic.AtomicBoolean
import javax.inject.Inject
import kotlin.jvm.optionals.getOrNull
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.supervisorScope
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.OkHttpClient

@HiltAndroidApp
class InamiApplication : Application(), Configuration.Provider {

    @Inject
    lateinit var workerFactory: HiltWorkerFactory

    @Inject
    @ApplicationScope
    lateinit var applicationScope: CoroutineScope

    @Inject
    lateinit var playbackTelemetry: Lazy<PlaybackTelemetry>

    @Inject
    lateinit var musicServerHttp: Lazy<MusicServerHttp>

    @Inject
    lateinit var discordPresence: Lazy<com.tanos.inami.data.DiscordPresenceRepository>

    @Inject
    lateinit var recyclingBin: Lazy<RecyclingBinRepository>

    @Inject
    lateinit var settingsRepository: Lazy<SettingsRepository>

    @Inject
    lateinit var playerController: Lazy<PlayerController>

    @Inject
    lateinit var connectivity: Lazy<ConnectivityMonitor>

    @Inject
    lateinit var lyricsIndexController: Lazy<LyricsIndexController>

    @Inject
    lateinit var lastFmWarmup: Lazy<LastFmWarmup>

    @Inject
    lateinit var lastFmLibraryImporter: Lazy<com.tanos.inami.data.LastFmLibraryImporter>

    @Inject
    lateinit var serverLibrary: Lazy<com.tanos.inami.data.ServerLibraryRepository>

    @Inject
    lateinit var duplicateMaintainer: Lazy<DuplicateMaintainer>

    @Inject
    lateinit var audioIndex: Lazy<com.tanos.inami.data.audio.AudioIndexController>

    @Inject
    lateinit var youtubeMusicAutoDownloader: Lazy<YouTubeMusicAutoDownloader>

    @Inject
    lateinit var genreCurator: Lazy<com.tanos.inami.data.GenreCurator>

    @Inject
    lateinit var providerStartups: Lazy<Set<@JvmSuppressWildcards com.tanos.inami.provider.ProviderStartup>>

    @Inject
    lateinit var widgetSync: Lazy<WidgetSyncEngine>

    @Inject
    lateinit var ambienceShortcuts: dagger.Lazy<AmbienceShortcuts>

    @Inject
    lateinit var chosenHostsTracker: Lazy<ChosenHostsTracker>

    @Inject
    lateinit var chosenHosts: Lazy<ChosenHosts>

    @Inject
    lateinit var hostGuard: Optional<HostGuardPolicy>

    @Inject
    lateinit var providerDns: Optional<ProviderDns>

    @Inject
    lateinit var networkAccessPolicy: NetworkAccessPolicy

    @Inject
    lateinit var artworkDiskCache: Lazy<ArtworkDiskCache>

    @Inject
    lateinit var cacheLimitKeeper: Lazy<CacheLimitKeeper>

    @Inject
    lateinit var storageWarmup: Lazy<StorageWarmup>

    override val workManagerConfiguration: Configuration
        get() = Configuration.Builder()
            .setWorkerFactory(workerFactory)
            .build()

    @Inject
    lateinit var remoteHostController: Lazy<RemoteHostController>

    @Inject
    lateinit var activeBackend: Lazy<ActiveBackend>

    private val postFrameMaintenanceStarted = AtomicBoolean(false)
    private var appCreatedElapsedRealtime = 0L
    private var activityCreatedElapsedRealtime = 0L

    override fun attachBaseContext(base: Context) = super.attachBaseContext(base.withAppLanguage())

    override fun onConfigurationChanged(newConfig: android.content.res.Configuration) {
        super.onConfigurationChanged(newConfig)
        applyAppLanguage()
    }

    override fun onCreate() {
        CrashReports.install(this)
        if (BuildConfig.PERF_DIAGNOSTICS) PerfDiagnostics.install(this, sampleStallStacks = BuildConfig.PROFILE_DIAGNOSTICS)
        if (BuildConfig.PROFILE_DIAGNOSTICS) {
            ProfiledDiagnostics.install(this, DiagnosticOptions(BuildConfig.TESTERS_BUILD, BuildConfig.BUILD_TYPE, BuildConfig.GIT_COMMIT))
        }
        if (BuildConfig.TESTERS_BUILD) TestersBuild.enable()
        if (BuildConfig.DEBUG) PerfDiagnostics.installStrictMode()
        super.onCreate()
        networkAccessPolicy.waitForSettings()
        if (BuildConfig.TESTERS_BUILD) TestersWatch(settingsRepository, playerController, connectivity, applicationScope).start()
        appCreatedElapsedRealtime = SystemClock.elapsedRealtime()
        RemoteLog.install { Log.i("InamiRemote", it) }
        SingletonImageLoader.setSafe { context ->
            ImageLoader.Builder(context)
                .apply {
                    // Images obey the same host guard as metadata requests: only servers of sources the user installed.
                    val clientBuilder = HttpClientProvider.instrument(OkHttpClient.Builder())
                        .addInterceptor(OfflineModeInterceptor(networkAccessPolicy))
                        .apply { providerDns.getOrNull()?.let(::dns) }
                    hostGuard.getOrNull()?.let { guard ->
                        clientBuilder.addNetworkInterceptor(ChosenHostsInterceptor(chosenHosts.get(), guard.mode))
                    }
                    val client = clientBuilder.build()
                    // One block only: each components {} call replaces the whole registry, not adds to it.
                    components {
                        add(DataSaverImageInterceptor(networkAccessPolicy))
                        add(RemoteArtworkInterceptor { activeBackend.get().services.value })
                        add(ServerCoverInterceptor())
                        add(SizedThumbnailInterceptor())
                        add(com.tanos.inami.designsystem.artwork.PlaylistCollageFetcher.Factory())
                        add(
                            OkHttpNetworkFetcherFactory(
                                callFactory = ServerCoverCalls(
                                    servers = { musicServerHttp.get().client },
                                    others = HttpClientProvider.originTaggedCallFactory(client, "image:app"),
                                ),
                            ),
                        )
                    }
                    if (PerfDiagnostics.enabled) eventListenerFactory(PerfImageEvents("app"))
                }
                .diskCache { artworkDiskCache.get() }
                .memoryCache {
                    MemoryCache.Builder()
                        .maxSizeBytes(APP_IMAGE_MEMORY_CACHE_BYTES)
                        .build()
                }
                .build()
        }
        // The media notification gets another device's covers through the same loader as the app's screens.
        SessionArtworkSchemes.register(RemoteUris.SCHEME, loader = ::sessionCover)
        SessionArtworkSchemes.register(MusicServerUris.SCHEME, loader = ::sessionCover)
        // Online covers obey the data saver there too: one that is on the phone shows, a new one isn't fetched.
        listOf("https", "http").forEach { scheme ->
            SessionArtworkSchemes.register(scheme, applies = networkAccessPolicy::coversWait, loader = ::sessionCover)
        }

        applicationScope.launch {
            supervisorScope {
                // The shell cannot compose until settings arrive: read and decode them while the activity inflates.
                launch {
                    runStartupTask("Settings warm-up") {
                        settingsRepository.get().observeSettings().first()
                    }
                }
                launch {
                    runStartupTask("Haptics switch") {
                        settingsRepository.get().observeSettings().map { it.expressiveVibrationsEnabled }.distinctUntilChanged()
                            .collect { PlaybackHaptics.enabled = it }
                    }
                }
                launch {
                    runStartupTask("Launcher entry") { settingsRepository.get().repairLauncherEntry() }
                }
                launch {
                    runStartupTask("Playback telemetry") {
                        playbackTelemetry.get().attach(applicationScope)
                    }
                }
                launch {
                    runStartupTask("Discord status") { discordPresence.get().attach(applicationScope) }
                }
                // Graph construction (network client, Room, plugin store) stays off the main thread.
                launch {
                    runStartupTask("Allowed hosts") { chosenHostsTracker.get().start() }
                }
                launch {
                    runStartupTask("Audio index") { audioIndex.get().ensureScheduled() }
                }
                launch {
                    providerStartups.get().forEach { startup ->
                        launch { runStartupTask(startup.name) { startup.start(applicationScope) } }
                    }
                }
                launch {
                    runStartupTask("Home screen widgets") { widgetSync.get().start() }
                }
                launch {
                    runStartupTask("Launcher shortcuts") {
                        LauncherShortcuts.publish(this@InamiApplication, MainActivity::class.java)
                        ambienceShortcuts.get().offerFirst()
                    }
                }
                launch {
                    runStartupTask("Image disk cache") {
                        withContext(Dispatchers.IO) { SingletonImageLoader.get(this@InamiApplication).diskCache?.size }
                    }
                }
            }
        }
    }

    /** Called on the session's artwork thread, never on the main one; a stuck device must not block later covers. */
    private fun sessionCover(uri: Uri): Bitmap? = runBlocking {
        withTimeoutOrNull(SESSION_ARTWORK_TIMEOUT_MS) {
            val request = ImageRequest.Builder(this@InamiApplication)
                .data(uri.toString())
                .size(SESSION_ARTWORK_PX)
                .allowHardware(false)
                .build()
            (SingletonImageLoader.get(this@InamiApplication).execute(request) as? SuccessResult)?.image?.toBitmap()
        }
    }

    fun onActivityCreated() {
        activityCreatedElapsedRealtime = SystemClock.elapsedRealtime()
        val processStart = Process.getStartElapsedRealtime()
        PerfDiagnostics.event("activity_create") {
            "sinceProcessStartMs=${activityCreatedElapsedRealtime - processStart} " +
                "sinceAppCreateMs=${if (appCreatedElapsedRealtime > 0) activityCreatedElapsedRealtime - appCreatedElapsedRealtime else -1}"
        }
    }

    fun onFirstFrameRendered() {
        if (!postFrameMaintenanceStarted.compareAndSet(false, true)) return
        if (BuildConfig.PROFILE_DIAGNOSTICS) ProfiledDiagnostics.markRunning()
        val now = SystemClock.elapsedRealtime()
        val processStart = Process.getStartElapsedRealtime()
        PerfDiagnostics.event("first_frame") {
            "sinceProcessStartMs=${now - processStart} " +
                "sinceActivityCreateMs=${if (activityCreatedElapsedRealtime > 0) now - activityCreatedElapsedRealtime else -1} " +
                "sinceAppCreateMs=${if (appCreatedElapsedRealtime > 0) now - appCreatedElapsedRealtime else -1}"
        }
        applicationScope.launch {
            supervisorScope {
                launch {
                    runStartupTask("Remote access") { remoteHostController.get().startIfConfigured() }
                    runStartupTask("Other devices") { activeBackend.get().start() }
                    runStartupTask("Recycling bin cleanup") {
                        recyclingBin.get().scheduleCleanup()
                    }
                }
                launch {
                    runStartupTask("Last.fm warm-up") { lastFmWarmup.get().attach(applicationScope) }
                    runStartupTask("Last.fm library import") { lastFmLibraryImporter.get().attach(applicationScope) }
                    runStartupTask("Music from your servers") { serverLibrary.get().start() }
                    runStartupTask("Duplicate upkeep") { duplicateMaintainer.get().attach(applicationScope) }
                    runStartupTask("YouTube Music downloads") { youtubeMusicAutoDownloader.get().start() }
                    runStartupTask("Genre cleanup") { genreCurator.get().attach(applicationScope) }
                }
                launch {
                    runStartupTask("Cache limits") { cacheLimitKeeper.get().run() }
                }
                launch {
                    runStartupTask("Storage size") { storageWarmup.get().run() }
                }
                launch {
                    runStartupTask("Crash reports") {
                        withContext(Dispatchers.IO) { CrashReports.collectSinceLastLaunch(this@InamiApplication) }
                    }
                }
                if (PerfDiagnostics.enabled) launch {
                    runStartupTask("Work monitor") { PerfWorkMonitor.attach(this@InamiApplication, applicationScope) }
                }
                launch {
                    runStartupTask("Lyrics index") {
                        lyricsIndexController.get().scheduleIfEnabled(this@InamiApplication)
                    }
                }
            }
        }
    }

    private suspend fun runStartupTask(name: String, block: suspend () -> Unit) {
        val startNs = System.nanoTime()
        var outcome = "ok"
        try {
            PerfDiagnostics.traceAsync("startup: $name") { block() }
        } catch (error: CancellationException) {
            outcome = "cancelled"
            throw error
        } catch (error: Exception) {
            outcome = "failed"
            Log.w(TAG, "$name startup failed", error)
        } finally {
            PerfDiagnostics.event("startup_task") {
                "name=${PerfDiagnostics.quote(name)} ms=${PerfDiagnostics.ms(System.nanoTime() - startNs)} outcome=$outcome"
            }
        }
    }

    private companion object {
        const val TAG = "InamiApplication"
        const val SESSION_ARTWORK_PX = 1024
        const val SESSION_ARTWORK_TIMEOUT_MS = 15_000L
        const val APP_IMAGE_MEMORY_CACHE_BYTES = 48L * 1024L * 1024L
    }
}
