package com.tanos.inami.playback.di

import com.tanos.inami.common.LocalBackend
import androidx.media3.common.util.UnstableApi
import com.tanos.inami.common.InamiConstants
import com.tanos.inami.data.PlayerController
import com.tanos.inami.data.ProcessingBypass
import com.tanos.inami.data.StorageCleaner
import com.tanos.inami.playback.external.BitPerfectBypass
import com.tanos.inami.playback.storage.StreamCacheCleaner
import com.tanos.inami.playback.storage.WaveformCacheCleaner
import com.tanos.inami.network.http.OfflineModeInterceptor
import com.tanos.inami.playback.PlaybackSessionListener
import com.tanos.inami.playback.PlayerControllerImpl
import com.tanos.inami.playback.analysis.WaveformRepository
import com.tanos.inami.playback.analysis.WaveformRepositoryImpl
import com.tanos.inami.playback.SleepTimerController
import com.tanos.inami.playback.SleepTimerControllerImpl
import com.tanos.inami.playback.headgesture.BudsHeadTracker
import com.tanos.inami.playback.headgesture.BudsHeadTrackerImpl
import com.tanos.inami.playback.headgesture.HeadGestureEngine
import dagger.multibindings.IntoSet
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import dagger.multibindings.Multibinds
import okhttp3.Interceptor
import com.tanos.inami.network.http.ProviderDns
import java.util.Optional
import kotlin.jvm.optionals.getOrNull
import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit
import javax.inject.Singleton

@UnstableApi
@Module
@InstallIn(SingletonComponent::class)
abstract class PlaybackModule {

    @Binds
    @Singleton
    @LocalBackend
    abstract fun bindPlayerController(impl: PlayerControllerImpl): PlayerController

    @Binds
    @Singleton
    abstract fun bindSleepTimerController(impl: SleepTimerControllerImpl): SleepTimerController

    @Binds
    @Singleton
    abstract fun bindBudsHeadTracker(impl: BudsHeadTrackerImpl): BudsHeadTracker

    @Binds
    abstract fun bindProcessingBypass(impl: BitPerfectBypass): ProcessingBypass

    @Binds
    @Singleton
    abstract fun bindWaveformRepository(impl: WaveformRepositoryImpl): WaveformRepository

    @Multibinds
    abstract fun playbackSessionListeners(): Set<PlaybackSessionListener>

    @Binds
    @IntoSet
    abstract fun bindHeadGestureEngine(engine: HeadGestureEngine): PlaybackSessionListener

    @Binds
    @IntoSet
    abstract fun bindStreamCacheCleaner(cleaner: StreamCacheCleaner): StorageCleaner

    @Binds
    internal abstract fun bindStreamCacheWarmer(
        warmer: com.tanos.inami.playback.queue.StreamCacheWarmerImpl,
    ): com.tanos.inami.data.StreamCacheWarmer

    @Binds
    @IntoSet
    abstract fun bindWaveformCacheCleaner(cleaner: WaveformCacheCleaner): StorageCleaner
}

@Module
@InstallIn(SingletonComponent::class)
object PlaybackNetworkModule {
    private const val MEDIA_TIMEOUT_SECONDS = 10L

    // Shares the pool and dispatcher; media needs a browser User-Agent, no retries and no 45 s call timeout.
    @Provides
    @Singleton
    @PlaybackHttpClient
    fun providePlaybackOkHttpClient(
        sharedClient: OkHttpClient,
        offlineModeInterceptor: OfflineModeInterceptor,
        dns: Optional<ProviderDns>,
    ): OkHttpClient {
        val browserHeaderInterceptor = Interceptor { chain ->
            val original = chain.request()
            val builder = original.newBuilder()
            if (original.header("User-Agent") == null) {
                builder.header("User-Agent", InamiConstants.BROWSER_USER_AGENT)
            }
            chain.proceed(builder.build())
        }
        return sharedClient.newBuilder()
            .apply { interceptors().clear(); networkInterceptors().clear() }
            .callTimeout(0, TimeUnit.SECONDS)
            .connectTimeout(MEDIA_TIMEOUT_SECONDS, TimeUnit.SECONDS)
            .readTimeout(MEDIA_TIMEOUT_SECONDS, TimeUnit.SECONDS)
            .writeTimeout(MEDIA_TIMEOUT_SECONDS, TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
            .retryOnConnectionFailure(true)
            .apply { dns.getOrNull()?.let(::dns) }
            .addInterceptor(offlineModeInterceptor)
            .addInterceptor(browserHeaderInterceptor)
            .build()
    }
}
