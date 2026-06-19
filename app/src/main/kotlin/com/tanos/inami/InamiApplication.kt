package com.tanos.inami

import android.app.Application
import androidx.hilt.work.HiltWorkerFactory
import androidx.work.Configuration
import com.tanos.inami.common.ApplicationScope
import com.tanos.inami.data.PlaybackTelemetry
import com.tanos.inami.feature.lyrics.overlay.FloatingLyricsController
import com.tanos.inami.network.YtDlpEngine
import com.tanos.inami.network.newpipe.NewPipeInitializer
import dagger.hilt.android.HiltAndroidApp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import javax.inject.Inject

@HiltAndroidApp
class InamiApplication : Application(), Configuration.Provider {

    @Inject
    lateinit var workerFactory: HiltWorkerFactory

    @Inject
    @ApplicationScope
    lateinit var applicationScope: CoroutineScope

    @Inject
    lateinit var playbackTelemetry: PlaybackTelemetry

    @Inject
    lateinit var floatingLyricsController: FloatingLyricsController

    @Inject
    lateinit var ytDlpEngine: YtDlpEngine

    @Inject
    lateinit var okHttpClient: OkHttpClient

    override val workManagerConfiguration: Configuration
        get() = Configuration.Builder()
            .setWorkerFactory(workerFactory)
            .build()

    override fun onCreate() {
        super.onCreate()

        playbackTelemetry.attach(applicationScope)
        floatingLyricsController.attach(applicationScope)

        // Initialize the on-device yt-dlp/FFmpeg native runtime off the main thread. init() is a
        // (never throws); the extra runCatching guards against any unexpected linkage error so a
        applicationScope.launch {
            runCatching { ytDlpEngine.init() }
        }

        applicationScope.launch(Dispatchers.IO) {
            runCatching { NewPipeInitializer.ensureInitialized(okHttpClient) }
        }
    }
}
