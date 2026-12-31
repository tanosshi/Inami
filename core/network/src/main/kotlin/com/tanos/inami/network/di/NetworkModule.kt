package com.tanos.inami.network.di

import com.tanos.inami.network.ArtistSearchService
import com.tanos.inami.network.BuildConfig
import com.tanos.inami.network.LastFmApi
import com.tanos.inami.network.StreamExtractor
import com.tanos.inami.network.RelatedTracksSource
import com.tanos.inami.network.YtDlpEngine
import com.tanos.inami.network.StreamingRepair
import com.tanos.inami.network.YtDlpUpdater
import com.tanos.inami.network.deezer.DeezerArtistSearchService
import com.tanos.inami.network.http.HostRateLimiter
import com.tanos.inami.network.http.HttpClientProvider
import com.tanos.inami.network.http.OfflineModeInterceptor
import com.tanos.inami.network.lastfm.LastFmApiFactory
import android.content.Context
import com.tanos.inami.network.lastfm.LastFmConfigProvider
import com.tanos.inami.network.lastfm.LastFmGuard
import com.tanos.inami.network.lastfm.LastFmGuardInterceptor
import com.tanos.inami.network.lastfm.LastFmKeyRouter
import com.tanos.inami.network.lastfm.LastFmKeyStore
import dagger.hilt.android.qualifiers.ApplicationContext
import com.tanos.inami.network.lastfm.MutableLastFmConfigProvider
import com.tanos.inami.network.http.ProviderDns
import dagger.Binds
import dagger.BindsOptionalOf
import java.util.Optional
import kotlin.jvm.optionals.getOrNull
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import okhttp3.OkHttpClient
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object NetworkModule {

    @Provides
    @Singleton
    fun provideOkHttpClient(
        offlineModeInterceptor: OfflineModeInterceptor,
        rateLimiter: HostRateLimiter,
        dns: Optional<ProviderDns>,
        lastFmGuard: LastFmGuard,
        lastFmKeys: LastFmKeyRouter,
    ): OkHttpClient =
        HttpClientProvider.build(
            enableLogging = BuildConfig.DEBUG,
            extraInterceptors = listOf(offlineModeInterceptor, LastFmGuardInterceptor(lastFmGuard, lastFmKeys)),
            rateLimiter = rateLimiter,
            dns = dns.getOrNull(),
        )

    @Provides
    @Singleton
    fun provideMutableLastFmConfigProvider(@ApplicationContext context: Context): MutableLastFmConfigProvider =
        MutableLastFmConfigProvider(
            apiKey = BuildConfig.LASTFM_API_KEY,
            sharedSecret = BuildConfig.LASTFM_SHARED_SECRET,
            keyStore = LastFmKeyStore(context),
        )

    @Provides
    @Singleton
    fun provideLastFmConfigProvider(provider: MutableLastFmConfigProvider): LastFmConfigProvider = provider

    @Provides
    @Singleton
    fun provideLastFmApi(
        configProvider: LastFmConfigProvider,
        okHttpClient: OkHttpClient,
    ): LastFmApi = LastFmApiFactory.create(configProvider, okHttpClient)
}

@Module
@InstallIn(SingletonComponent::class)
interface NetworkBindsModule {

    @BindsOptionalOf
    fun providerDns(): ProviderDns

    @Binds
    @Singleton
    fun bindArtistSearchService(impl: DeezerArtistSearchService): ArtistSearchService

    @BindsOptionalOf
    fun ytDlpEngine(): YtDlpEngine

    @BindsOptionalOf
    fun ytDlpUpdater(): YtDlpUpdater

    @BindsOptionalOf
    fun streamingRepair(): StreamingRepair

    @BindsOptionalOf
    fun relatedTracksSource(): RelatedTracksSource

}
