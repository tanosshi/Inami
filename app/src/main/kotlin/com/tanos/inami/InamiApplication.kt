package com.tanos.inami

import android.app.Application
import android.os.Process
import android.os.SystemClock
import android.util.Log
import androidx.hilt.work.HiltWorkerFactory
import androidx.work.Configuration
import coil3.ImageLoader
import coil3.SingletonImageLoader
import com.tanos.inami.common.ApplicationScope
import com.tanos.inami.common.diagnostics.CrashReports
import com.tanos.inami.common.diagnostics.PerfDiagnostics
import com.tanos.inami.data.metadata.diagnostics.PerfImageEvents
import com.tanos.inami.data.DuplicateMaintainer
import com.tanos.inami.data.LastFmWarmup
import com.tanos.inami.data.LyricsIndexController
import com.tanos.inami.data.PlaybackTelemetry
import com.tanos.inami.data.RecyclingBinRepository
import com.tanos.inami.feature.lyrics.overlay.FloatingLyricsController
import com.tanos.inami.feature.widget.sync.WidgetSyncEngine
import com.tanos.inami.remote.android.RemoteHostController
import com.tanos.inami.remote.android.client.ActiveBackend
import com.tanos.inami.remote.backend.RemoteArtworkInterceptor
import com.tanos.inami.remote.diagnostics.RemoteLog
import dagger.Lazy
import dagger.hilt.android.HiltAndroidApp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.supervisorScope
import kotlinx.coroutines.withContext
import java.util.concurrent.atomic.AtomicBoolean
import javax.inject.Inject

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
    lateinit var floatingLyricsController: Lazy<FloatingLyricsController>

    @Inject
    lateinit var recyclingBin: Lazy<RecyclingBinRepository>

    @Inject
    lateinit var lyricsIndexController: Lazy<LyricsIndexController>

    @Inject
    lateinit var lastFmWarmup: Lazy<LastFmWarmup>

    @Inject
    lateinit var lastFmLibraryImporter: Lazy<com.tanos.inami.data.LastFmLibraryImporter>

    @Inject
    lateinit var duplicateMaintainer: Lazy<DuplicateMaintainer>

    @Inject
    lateinit var genreCurator: Lazy<com.tanos.inami.data.GenreCurator>

    @Inject
    lateinit var sponsorBlock: Lazy<com.tanos.inami.data.impl.SponsorBlockRepositoryImpl>

    @Inject
    lateinit var widgetSync: Lazy<WidgetSyncEngine>

    override val workManagerConfiguration: Configuration
        get() = Configuration.Builder()
            .setWorkerFactory(workerFactory)
            .build()

    @Inject
    lateinit var remoteHostController: Lazy<RemoteHostController>

    @Inject
    lateinit var activeBackend: Lazy<ActiveBackend>

    private val postFrameMaintenanceStarted = AtomicBoolean(false)

    override fun onCreate() {
        CrashReports.install(this)
        if (BuildConfig.PERF_DIAGNOSTICS) PerfDiagnostics.install(this)
        if (BuildConfig.DEBUG) PerfDiagnostics.installStrictMode()
        super.onCreate()
        if (com.tanos.inami.remote.RemoteFeatures.ENABLED) {
            RemoteLog.install { Log.i("InamiRemote", it) }
        }
        SingletonImageLoader.setSafe { context ->
            ImageLoader.Builder(context)
                .apply {
                    if (com.tanos.inami.remote.RemoteFeatures.ENABLED) {
                        components { add(RemoteArtworkInterceptor { activeBackend.get().services.value }) }
                    }
                    if (PerfDiagnostics.enabled) eventListenerFactory(PerfImageEvents("app"))
                }
                .build()
        }

        applicationScope.launch {
            supervisorScope {
                launch {
                    runStartupTask("Playback telemetry") {
                        playbackTelemetry.get().attach(applicationScope)
                    }
                }
                launch {
                    runStartupTask("SponsorBlock") { sponsorBlock.get().attach(applicationScope) }
                }
                launch {
                    runStartupTask("Home screen widgets") { widgetSync.get().start() }
                }
                launch {
                    runStartupTask("Floating lyrics") {
                        floatingLyricsController.get().attach(applicationScope)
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

    fun onFirstFrameRendered() {
        if (!postFrameMaintenanceStarted.compareAndSet(false, true)) return
        PerfDiagnostics.event("first_frame") {
            "sinceProcessStartMs=${SystemClock.elapsedRealtime() - Process.getStartElapsedRealtime()}"
        }
        applicationScope.launch {
            supervisorScope {
                launch {
                    if (com.tanos.inami.remote.RemoteFeatures.ENABLED) {
                        runStartupTask("Remote access") { remoteHostController.get().startIfConfigured() }
                        runStartupTask("Other devices") { activeBackend.get().start() }
                    }
                    runStartupTask("Recycling bin cleanup") {
                        recyclingBin.get().scheduleCleanup()
                    }
                }
                launch {
                    runStartupTask("Last.fm warm-up") { lastFmWarmup.get().attach(applicationScope) }
                    runStartupTask("Last.fm library import") { lastFmLibraryImporter.get().attach(applicationScope) }
                    runStartupTask("Duplicate upkeep") { duplicateMaintainer.get().attach(applicationScope) }
                    runStartupTask("Genre cleanup") { genreCurator.get().attach(applicationScope) }
                }
                launch {
                    runStartupTask("Crash reports") {
                        withContext(Dispatchers.IO) { CrashReports.collectSinceLastLaunch(this@InamiApplication) }
                    }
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
    }
}
