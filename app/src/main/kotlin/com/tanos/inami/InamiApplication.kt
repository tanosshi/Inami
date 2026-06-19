package com.tanos.inami

import android.app.Application
import androidx.hilt.work.HiltWorkerFactory
import androidx.work.Configuration
import com.tanos.inami.common.ApplicationScope
import com.tanos.inami.data.PlaybackTelemetry
import com.tanos.inami.feature.lyrics.overlay.FloatingLyricsController
import dagger.hilt.android.HiltAndroidApp
import kotlinx.coroutines.CoroutineScope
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

    override val workManagerConfiguration: Configuration
        get() = Configuration.Builder()
            .setWorkerFactory(workerFactory)
            .build()

    override fun onCreate() {
        super.onCreate()

        playbackTelemetry.attach(applicationScope)
        floatingLyricsController.attach(applicationScope)
    }
}
