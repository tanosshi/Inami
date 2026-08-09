package com.tanos.inami.network.di

import com.tanos.inami.network.ArtistSearchService
import com.tanos.inami.network.BuildConfig
import com.tanos.inami.network.LastFmApi
import com.tanos.inami.network.StreamExtractor
import com.tanos.inami.network.StreamResolver
import com.tanos.inami.network.SoulseekClient
import com.tanos.inami.network.YtDlpEngine
import com.tanos.inami.network.deezer.DeezerArtistSearchService
import com.tanos.inami.network.http.HttpClientProvider
import com.tanos.inami.network.http.OfflineModeInterceptor
import com.tanos.inami.network.lastfm.LastFmApiFactory
import com.tanos.inami.network.lastfm.LastFmConfigProvider
import com.tanos.inami.network.lastfm.MutableLastFmConfigProvider
import com.tanos.inami.network.newpipe.NewPipeStreamExtractor
import com.tanos.inami.network.newpipe.SoundCloudStreamExtractor
import com.tanos.inami.network.resolver.CircuitBreaker
import com.tanos.inami.network.resolver.FallbackStreamResolver
import com.tanos.inami.network.soulseek.RealSoulseekClient
import com.tanos.inami.network.ytdlp.RealYtDlpEngine
import com.tanos.inami.network.ytdlp.YtDlpStreamExtractor
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import dagger.multibindings.IntoSet
import okhttp3.OkHttpClient
import javax.inject.Named
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object NetworkModule {

    @Provides
    @Singleton
    fun provideOkHttpClient(offlineModeInterceptor: OfflineModeInterceptor): OkHttpClient =
        // TODO: pass enableLogging = BuildConfig.DEBUG from :app once buildConfig is on; the
        //   logger never logs at BODY level so the Last.fm session key is never written out.
        HttpClientProvider.build(
            enableLogging = false,
            extraInterceptors = listOf(offlineModeInterceptor),
        )

    @Provides
    @Singleton
    fun provideMutableLastFmConfigProvider(): MutableLastFmConfigProvider =
        MutableLastFmConfigProvider(
            apiKey = BuildConfig.LASTFM_API_KEY,
            sharedSecret = BuildConfig.LASTFM_SHARED_SECRET,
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

    @Provides
    @Singleton
    fun provideCircuitBreaker(): CircuitBreaker = CircuitBreaker()
}

@Module
@InstallIn(SingletonComponent::class)
interface NetworkBindsModule {

    @Binds
    @Singleton
    fun bindArtistSearchService(impl: DeezerArtistSearchService): ArtistSearchService

    @Binds
    @Singleton
    fun bindYtDlpEngine(impl: RealYtDlpEngine): YtDlpEngine

    @Binds
    @Singleton
    @Named("ytDlp")
    fun bindYtDlpExtractor(impl: YtDlpStreamExtractor): StreamExtractor

    @Binds
    @Singleton
    @Named("newPipe")
    fun bindNewPipeExtractor(impl: NewPipeStreamExtractor): StreamExtractor

    @Binds
    @Singleton
    @IntoSet
    fun bindYtDlpIntoSet(impl: YtDlpStreamExtractor): StreamExtractor

    @Binds
    @Singleton
    @IntoSet
    fun bindNewPipeIntoSet(impl: NewPipeStreamExtractor): StreamExtractor

    @Binds
    @Singleton
    @IntoSet
    fun bindSoundCloudIntoSet(impl: SoundCloudStreamExtractor): StreamExtractor

    @Binds
    @Singleton
    fun bindStreamResolver(impl: FallbackStreamResolver): StreamResolver

    @Binds
    @Singleton
    fun bindSoulseekClient(impl: RealSoulseekClient): SoulseekClient
}
