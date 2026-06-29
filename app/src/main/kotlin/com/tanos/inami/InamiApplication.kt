package com.tanos.inami

import android.app.Application
import androidx.hilt.work.HiltWorkerFactory
import androidx.work.Configuration
import com.tanos.inami.common.ApplicationScope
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

    override val workManagerConfiguration: Configuration
        get() = Configuration.Builder()
            .setWorkerFactory(workerFactory)
            .build()

    override fun onCreate() {
        super.onCreate()

        applicationScope.launch {
            playbackTelemetry.get().attach(applicationScope)
            floatingLyricsController.get().attach(applicationScope)
            recyclingBin.get().scheduleCleanup()
        }
    }
}
