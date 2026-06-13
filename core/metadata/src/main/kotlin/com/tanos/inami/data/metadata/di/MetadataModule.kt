package com.tanos.inami.data.metadata.di

import android.content.Context
import coil3.ImageLoader
import coil3.PlatformContext
import coil3.disk.DiskCache
import coil3.disk.directory
import coil3.network.okhttp.OkHttpNetworkFetcherFactory
import com.tanos.inami.common.InamiConstants
import com.tanos.inami.data.metadata.EnrichmentSettings
import com.tanos.inami.data.metadata.EnrichmentSongSource
import com.tanos.inami.data.metadata.MetadataFetcher
import com.tanos.inami.data.metadata.MusicBrainzRateLimiter
import com.tanos.inami.data.metadata.NoOpWordTimingProvider
import com.tanos.inami.data.metadata.WordTimingProvider
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit
import javax.inject.Qualifier
import javax.inject.Singleton

@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class MetadataHttpClient

@Module
@InstallIn(SingletonComponent::class)
object MetadataModule {

    @Provides
    @Singleton
    @MetadataHttpClient
    fun provideMetadataOkHttpClient(): OkHttpClient {
        val userAgentInterceptor = Interceptor { chain ->
            val original = chain.request()
            val request = if (original.header("User-Agent") == null) {
                original.newBuilder().header("User-Agent", InamiConstants.USER_AGENT).build()
            } else {
                original
            }
            chain.proceed(request)
        }
        return OkHttpClient.Builder()
            .connectTimeout(12, TimeUnit.SECONDS)
            .readTimeout(18, TimeUnit.SECONDS)
            .addInterceptor(userAgentInterceptor)
            .build()
    }

    @Provides
    @Singleton
    fun provideMetadataFetcher(
        @MetadataHttpClient client: OkHttpClient,
        rateLimiter: MusicBrainzRateLimiter,
    ): MetadataFetcher = MetadataFetcher(
        client = client,
        musicBrainzRateLimit = { rateLimiter.awaitSlot() },
        lastFmApiKey = { "" },
    )

    @Provides
    @Singleton
    fun provideImageLoader(
        @ApplicationContext context: Context,
        @MetadataHttpClient client: OkHttpClient,
    ): ImageLoader {
        val platformContext: PlatformContext = context
        return ImageLoader.Builder(platformContext)
            .components {
                add(OkHttpNetworkFetcherFactory(callFactory = { client }))
            }
            .diskCache {
                DiskCache.Builder()
                    .directory(context.cacheDir.resolve(ARTWORK_CACHE_DIR))
                    .maxSizePercent(0.05)
                    .build()
            }
            .build()
    }

    @Provides
    @Singleton
    fun provideWordTimingProvider(): WordTimingProvider = NoOpWordTimingProvider()

    private const val ARTWORK_CACHE_DIR = "inami_artwork_cache"
}
