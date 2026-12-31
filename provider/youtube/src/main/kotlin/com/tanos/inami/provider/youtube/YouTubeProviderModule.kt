package com.tanos.inami.provider.youtube

import com.tanos.inami.data.SponsorBlockRepository
import com.tanos.inami.data.StreamingRepository
import com.tanos.inami.data.YouTubeMusicRepository
import com.tanos.inami.provider.youtube.data.impl.SponsorBlockRepositoryImpl
import com.tanos.inami.provider.youtube.data.impl.StreamingFallbackSettingsProviderImpl
import com.tanos.inami.provider.youtube.data.impl.StreamingRepositoryImpl
import com.tanos.inami.provider.youtube.data.impl.YouTubeMusicRepositoryImpl
import com.tanos.inami.provider.youtube.data.impl.YtDlpRequestOptionsProviderImpl
import com.tanos.inami.network.RelatedTracksSource
import com.tanos.inami.network.StreamExtractor
import com.tanos.inami.provider.youtube.network.StreamResolver
import com.tanos.inami.provider.youtube.network.StreamingFallbackSettingsProvider
import com.tanos.inami.network.YtDlpEngine
import com.tanos.inami.network.comments.OnlineCommentService
import com.tanos.inami.network.comments.OnlineCommentSource
import com.tanos.inami.network.http.ProviderDns
import com.tanos.inami.network.StreamingRepair
import com.tanos.inami.provider.youtube.network.http.ChosenYouTubeDns
import com.tanos.inami.provider.youtube.network.recovery.StreamingRepairImpl
import com.tanos.inami.provider.newpipe.NewPipeCommentSource
import com.tanos.inami.provider.youtube.network.newpipe.NewPipeRelatedItemsProvider
import com.tanos.inami.provider.youtube.network.newpipe.NewPipeStreamExtractor
import com.tanos.inami.provider.youtube.network.resolver.CircuitBreaker
import com.tanos.inami.provider.youtube.network.resolver.FallbackStreamResolver
import com.tanos.inami.provider.youtube.network.ytdlp.RealYtDlpEngine
import com.tanos.inami.provider.youtube.network.ytdlp.YtDlpRequestOptionsProvider
import com.tanos.inami.provider.youtube.network.ytdlp.YtDlpStreamExtractor
import com.tanos.inami.provider.ProviderCapability
import com.tanos.inami.provider.ProviderIds
import com.tanos.inami.provider.ProviderPlugin
import com.tanos.inami.provider.ProviderStartup
import com.tanos.inami.provider.ui.ProviderUi
import kotlinx.coroutines.CoroutineScope
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import dagger.multibindings.IntoSet
import javax.inject.Named
import javax.inject.Singleton
import okhttp3.OkHttpClient

internal object YouTubePlugin : ProviderPlugin {
    override val id = ProviderIds.YOUTUBE
    override val displayName = "YouTube"
    override val capabilities = setOf(
        ProviderCapability.SEARCH,
        ProviderCapability.STREAM,
        ProviderCapability.DOWNLOAD,
        ProviderCapability.ACCOUNT,
        ProviderCapability.CROSS_SYNC,
        ProviderCapability.COMMENTS,
        ProviderCapability.RECOMMENDATIONS,
    )
}

@Module
@InstallIn(SingletonComponent::class)
internal interface YouTubeProviderModule {
    @Binds
    @Singleton
    fun bindYtDlpEngine(impl: RealYtDlpEngine): YtDlpEngine

    @Binds
    @Singleton
    fun bindYtDlpUpdater(impl: com.tanos.inami.provider.youtube.network.ytdlp.RealYtDlpUpdater): com.tanos.inami.network.YtDlpUpdater

    @Binds
    @Singleton
    fun bindStreamingRepair(impl: StreamingRepairImpl): StreamingRepair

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
    fun bindStreamResolver(impl: FallbackStreamResolver): StreamResolver

    @Binds
    @IntoSet
    fun bindYouTubeUi(impl: YouTubeUi): ProviderUi

    @Binds
    @Singleton
    fun bindRelatedTracksSource(impl: NewPipeRelatedItemsProvider): RelatedTracksSource

    @Binds
    @Singleton
    fun bindStreamingRepository(impl: StreamingRepositoryImpl): StreamingRepository

    @Binds
    @Singleton
    fun bindYouTubeMusicRepository(impl: YouTubeMusicRepositoryImpl): YouTubeMusicRepository

    @Binds
    @Singleton
    fun bindSponsorBlockRepository(impl: SponsorBlockRepositoryImpl): SponsorBlockRepository

    @Binds
    @Singleton
    fun bindProviderDns(impl: ChosenYouTubeDns): ProviderDns

    @Binds
    @Singleton
    fun bindYtDlpRequestOptionsProvider(impl: YtDlpRequestOptionsProviderImpl): YtDlpRequestOptionsProvider

    @Binds
    @Singleton
    fun bindStreamingFallbackSettingsProvider(
        impl: StreamingFallbackSettingsProviderImpl,
    ): StreamingFallbackSettingsProvider

    companion object {
        @Provides
        @IntoSet
        fun provideYouTubePlugin(): ProviderPlugin = YouTubePlugin

        @Provides
        @IntoSet
        fun provideSponsorBlockStartup(sponsorBlock: dagger.Lazy<SponsorBlockRepositoryImpl>): ProviderStartup =
            object : ProviderStartup {
                override val name = "SponsorBlock"

                override suspend fun start(scope: CoroutineScope) {
                    sponsorBlock.get().attach(scope)
                }
            }

        @Provides
        @IntoSet
        fun provideStreamingRepairStartup(repair: dagger.Lazy<StreamingRepairImpl>): ProviderStartup =
            object : ProviderStartup {
                override val name = "YouTube repair"

                override suspend fun start(scope: CoroutineScope) {
                    repair.get().attach(scope)
                }
            }

        @Provides
        @Singleton
        fun provideCircuitBreaker(): CircuitBreaker = CircuitBreaker()

        @Provides
        @IntoSet
        fun provideYouTubeComments(client: OkHttpClient): OnlineCommentSource =
            NewPipeCommentSource(OnlineCommentService.YOUTUBE, client)
    }
}
