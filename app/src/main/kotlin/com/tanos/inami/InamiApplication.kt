package com.tanos.inami

import android.app.Application
import android.util.Log
import androidx.hilt.work.HiltWorkerFactory
import androidx.work.Configuration
import com.tanos.inami.common.ApplicationScope
import com.tanos.inami.data.LyricsIndexController
import com.tanos.inami.data.PlaybackTelemetry
import com.tanos.inami.data.RecyclingBinRepository
import com.tanos.inami.feature.lyrics.overlay.FloatingLyricsController
import dagger.Lazy
import dagger.hilt.android.HiltAndroidApp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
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

    override val workManagerConfiguration: Configuration
        get() = Configuration.Builder()
            .setWorkerFactory(workerFactory)
            .build()

    override fun onCreate() {
        super.onCreate()

        applicationScope.launch {
            runCatching { playbackTelemetry.get().attach(applicationScope) }
                .onFailure { Log.w(TAG, "Playback telemetry startup failed", it) }
            runCatching { floatingLyricsController.get().attach(applicationScope) }
                .onFailure { Log.w(TAG, "Floating lyrics startup failed", it) }
            runCatching { recyclingBin.get().scheduleCleanup() }
                .onFailure { Log.w(TAG, "Recycling bin cleanup startup failed", it) }
            runCatching { lyricsIndexController.get().scheduleIfEnabled(this@InamiApplication) }
                .onFailure { Log.w(TAG, "Lyrics index startup failed", it) }
        }
    }

    private companion object {
        const val TAG = "InamiApplication"
    }
}
