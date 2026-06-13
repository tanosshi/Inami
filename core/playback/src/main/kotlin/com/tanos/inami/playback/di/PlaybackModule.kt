package com.tanos.inami.playback.di

import androidx.media3.common.util.UnstableApi
import com.tanos.inami.common.InamiConstants
import com.tanos.inami.data.PlayerController
import com.tanos.inami.playback.PlayerControllerImpl
import com.tanos.inami.playback.SleepTimerController
import com.tanos.inami.playback.SleepTimerControllerImpl
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import javax.inject.Singleton

@UnstableApi
@Module
@InstallIn(SingletonComponent::class)
abstract class PlaybackModule {

    @Binds
    @Singleton
    abstract fun bindPlayerController(impl: PlayerControllerImpl): PlayerController

    @Binds
    @Singleton
    abstract fun bindSleepTimerController(impl: SleepTimerControllerImpl): SleepTimerController
}

@Module
@InstallIn(SingletonComponent::class)
object PlaybackNetworkModule {

    // TODO: promote to a shared @Singleton OkHttpClient provided by :core:network once that module
    @Provides
    @Singleton
    @PlaybackHttpClient
    fun providePlaybackOkHttpClient(): OkHttpClient {
        val browserHeaderInterceptor = Interceptor { chain ->
            val original = chain.request()
            val builder = original.newBuilder()
            if (original.header("User-Agent") == null) {
                builder.header("User-Agent", InamiConstants.BROWSER_USER_AGENT)
            }
            if (original.header("Referer") == null) {
                builder.header("Referer", InamiConstants.YOUTUBE_ORIGIN)
            }
            if (original.header("Origin") == null) {
                builder.header("Origin", InamiConstants.YOUTUBE_ORIGIN)
            }
            chain.proceed(builder.build())
        }
        return OkHttpClient.Builder()
            .followRedirects(true)
            .followSslRedirects(true)
            .retryOnConnectionFailure(true)
            .addInterceptor(browserHeaderInterceptor)
            .build()
    }
}
