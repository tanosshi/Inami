package com.tanos.inami.data.metadata.di

import com.tanos.inami.network.http.ProviderDns
import com.tanos.inami.data.metadata.ArtworkDiskCache
import com.tanos.inami.data.metadata.DataSaverImageInterceptor
import com.tanos.inami.data.metadata.ServerCoverCalls
import com.tanos.inami.data.metadata.ServerCoverInterceptor
import com.tanos.inami.network.servers.MusicServerHttp
import com.tanos.inami.network.comments.OnlineCommentSource
import com.tanos.inami.network.http.NetworkAccessPolicy
import dagger.multibindings.Multibinds
import dagger.BindsOptionalOf
import com.tanos.inami.data.metadata.sources.AlbumCoverSource
import com.tanos.inami.data.metadata.sources.ArtistPageImageSource
import com.tanos.inami.data.metadata.sources.LastFmPageCommentsSource
import com.tanos.inami.data.metadata.sources.LastFmProfilePictureSource
import com.tanos.inami.data.metadata.sources.ListenerCountSource
import com.tanos.inami.data.metadata.sources.LyricsSource
import com.tanos.inami.data.metadata.sources.MetadataExtensions
import com.tanos.inami.data.metadata.sources.MetadataPolicy
import com.tanos.inami.data.metadata.sources.TranslationSource
import java.util.Optional
import kotlin.jvm.optionals.getOrNull
import android.content.Context
import coil3.ImageLoader
import coil3.PlatformContext
import coil3.memory.MemoryCache
import coil3.network.okhttp.OkHttpNetworkFetcherFactory
import com.tanos.inami.common.InamiConstants
import com.tanos.inami.common.diagnostics.PerfDiagnostics
import com.tanos.inami.data.metadata.MetadataFetcher
import com.tanos.inami.data.metadata.MusicBrainzRateLimiter
import com.tanos.inami.data.metadata.StreamArtworkMatcher
import com.tanos.inami.data.metadata.diagnostics.PerfImageEvents
import com.tanos.inami.data.metadata.translation.DefaultLyricsLanguageDetector
import com.tanos.inami.data.metadata.translation.LyricsLanguageDetector
import com.tanos.inami.network.ArtistSearchService
import com.tanos.inami.network.http.ChosenHosts
import com.tanos.inami.network.http.ChosenHostsInterceptor
import com.tanos.inami.network.http.HostGuardPolicy
import com.tanos.inami.network.http.HttpClientProvider
import com.tanos.inami.network.http.HostRateLimitInterceptor
import com.tanos.inami.network.http.HostRateLimiter
import com.tanos.inami.network.http.OfflineModeInterceptor
import com.tanos.inami.network.lastfm.LastFmConfigProvider
import com.tanos.inami.network.lastfm.LastFmGuard
import com.tanos.inami.network.lastfm.LastFmGuardInterceptor
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import okhttp3.Interceptor
import okhttp3.Cookie
import okhttp3.CookieJar
import okhttp3.HttpUrl
import okhttp3.OkHttpClient
import java.io.IOException
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicLong
import javax.inject.Qualifier
import javax.inject.Singleton

@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class MetadataHttpClient

/** Slots the full build's provider modules fill; empty in the play build. */
@Module
@InstallIn(SingletonComponent::class)
interface MetadataSlotsModule {
    @Multibinds
    fun commentSources(): Set<OnlineCommentSource>

    @Multibinds
    fun lyricsSources(): Set<LyricsSource>

    @Multibinds
    fun translationSources(): Set<TranslationSource>

    @Multibinds
    fun albumCoverSources(): Set<AlbumCoverSource>

    @Multibinds
    fun artistPageImageSources(): Set<ArtistPageImageSource>

    @BindsOptionalOf
    fun listenerCountSource(): ListenerCountSource

    @BindsOptionalOf
    fun lastFmPageCommentsSource(): LastFmPageCommentsSource

    @BindsOptionalOf
    fun lastFmProfilePictureSource(): LastFmProfilePictureSource

    @BindsOptionalOf
    fun metadataPolicy(): MetadataPolicy

    @BindsOptionalOf
    fun hostGuardPolicy(): HostGuardPolicy
}

@Module
@InstallIn(SingletonComponent::class)
object MetadataModule {

    @Provides
    @Singleton
    @MetadataHttpClient
    fun provideMetadataOkHttpClient(
        offlineModeInterceptor: OfflineModeInterceptor,
        rateLimiter: HostRateLimiter,
        chosenHosts: ChosenHosts,
        hostGuard: Optional<HostGuardPolicy>,
        lastFmGuard: LastFmGuard,
        lastFmConfig: LastFmConfigProvider,
        dns: Optional<ProviderDns>,
    ): OkHttpClient {
        val userAgentInterceptor = Interceptor { chain ->
            val original = chain.request()
            val request = if (original.header("User-Agent") == null) {
                original.newBuilder().header("User-Agent", InamiConstants.USER_AGENT).build()
            } else {
                original
            }
            chain.proceed(request)
        }
        val lastFmHtmlPacingInterceptor = LastFmHtmlPacingInterceptor()
        return HttpClientProvider.instrument(
            OkHttpClient.Builder()
                .connectTimeout(12, TimeUnit.SECONDS)
                .readTimeout(18, TimeUnit.SECONDS)
                .cookieJar(LastFmCookieJar())
                .apply { dns.getOrNull()?.let(::dns) }
                .addInterceptor(offlineModeInterceptor)
                .addInterceptor(LastFmGuardInterceptor(lastFmGuard) { lastFmConfig.current().apiKey })
                .addInterceptor(userAgentInterceptor)
                .addInterceptor(lastFmHtmlPacingInterceptor)
                .addInterceptor(HostRateLimitInterceptor(rateLimiter))
                .apply { hostGuard.getOrNull()?.let { addNetworkInterceptor(ChosenHostsInterceptor(chosenHosts, it.mode)) } },
        ).build()
    }

    @Provides
    @Singleton
    fun provideMetadataExtensions(
        comments: Set<@JvmSuppressWildcards OnlineCommentSource>,
        lyrics: Set<@JvmSuppressWildcards LyricsSource>,
        translations: Set<@JvmSuppressWildcards TranslationSource>,
        albumCovers: Set<@JvmSuppressWildcards AlbumCoverSource>,
        artistPageImages: Set<@JvmSuppressWildcards ArtistPageImageSource>,
        listeners: Optional<ListenerCountSource>,
        pageComments: Optional<LastFmPageCommentsSource>,
        policy: Optional<MetadataPolicy>,
    ): MetadataExtensions = MetadataExtensions(
        comments = comments.toList(),
        lyrics = lyrics.sortedByDescending { it.rank },
        translations = translations.toList(),
        albumCovers = albumCovers.toList(),
        artistPageImages = artistPageImages.toList(),
        listeners = listeners.getOrNull(),
        pageComments = pageComments.getOrNull(),
        blockedOptions = policy.getOrNull()?.blockedOptions.orEmpty(),
    )

    @Provides
    @Singleton
    fun provideMetadataFetcher(
        @MetadataHttpClient client: OkHttpClient,
        rateLimiter: MusicBrainzRateLimiter,
        artistSearchService: ArtistSearchService,
        behaviorHolder: com.tanos.inami.data.metadata.EnricherBehaviorHolder,
        lastFmConfig: LastFmConfigProvider,
        lastFmGuard: LastFmGuard,
        extensions: MetadataExtensions,
        telemetry: javax.inject.Provider<com.tanos.inami.data.TelemetryRepository>,
        sourceHealth: com.tanos.inami.data.SourceHealthGate,
    ): MetadataFetcher = MetadataFetcher(
        client = client,
        musicBrainzRateLimit = { rateLimiter.awaitSlot() },
        // The Last.fm chips (tags, listeners, song lookup) answer only with the app's API key.
        lastFmApiKey = { lastFmConfig.current().apiKey },
        lastFmScrobblesOnly = { lastFmGuard.state.value.scrobblesOnly },
        artistSearchService = artistSearchService,
        behavior = { behaviorHolder.current },
        extensions = extensions,
        installedSources = { behaviorHolder.installedSources },
        telemetry = { category, key -> telemetry.get().record(category, key) },
        sourceHealth = sourceHealth,
    )

    @Provides
    @Singleton
    fun provideImageLoader(
        @ApplicationContext context: Context,
        @MetadataHttpClient client: OkHttpClient,
        networkAccessPolicy: NetworkAccessPolicy,
        artworkDiskCache: ArtworkDiskCache,
        musicServerHttp: dagger.Lazy<MusicServerHttp>,
    ): ImageLoader {
        val platformContext: PlatformContext = context
        return ImageLoader.Builder(platformContext)
            .components {
                add(DataSaverImageInterceptor(networkAccessPolicy))
                add(ServerCoverInterceptor())
                add(
                    OkHttpNetworkFetcherFactory(
                        callFactory = ServerCoverCalls(
                            servers = { musicServerHttp.get().client },
                            others = HttpClientProvider.originTaggedCallFactory(client, "image:metadata"),
                        ),
                    ),
                )
            }
            .diskCache(artworkDiskCache)
            .memoryCache {
                MemoryCache.Builder()
                    .maxSizeBytes(DESKTOP_SAFE_ARTWORK_MEMORY_CACHE_BYTES)
                    .build()
            }
            .apply { if (PerfDiagnostics.enabled) eventListenerFactory(PerfImageEvents("metadata")) }
            .build()
    }

    @Provides
    @Singleton
    fun provideStreamArtworkMatcher(@MetadataHttpClient client: OkHttpClient): StreamArtworkMatcher =
        StreamArtworkMatcher(client)

    @Provides
    @Singleton
    fun provideLyricsLanguageDetector(): LyricsLanguageDetector = DefaultLyricsLanguageDetector()

    private const val DESKTOP_SAFE_ARTWORK_MEMORY_CACHE_BYTES = 20L * 1024L * 1024L
}

internal class LastFmCookieJar : CookieJar {
    private val lock = Any()
    private val cookies = mutableListOf<Cookie>()

    override fun saveFromResponse(url: HttpUrl, cookies: List<Cookie>) {
        if (!url.isLastFmHost()) return
        val now = System.currentTimeMillis()
        synchronized(lock) {
            this.cookies.removeAll { saved ->
                saved.expiresAt <= now || cookies.any { incoming -> incoming.sameIdentityAs(saved) }
            }
            this.cookies += cookies.filter { it.expiresAt > now }
        }
    }

    override fun loadForRequest(url: HttpUrl): List<Cookie> {
        if (!url.isLastFmHost()) return emptyList()
        val now = System.currentTimeMillis()
        return synchronized(lock) {
            cookies.removeAll { it.expiresAt <= now }
            cookies.filter { it.matches(url) }
        }
    }
}

private fun HttpUrl.isLastFmHost(): Boolean =
    host.equals("last.fm", ignoreCase = true) || host.endsWith(".last.fm", ignoreCase = true)

private fun Cookie.sameIdentityAs(other: Cookie): Boolean =
    name == other.name && domain == other.domain && path == other.path

private class LastFmHtmlPacingInterceptor(
    private val minimumIntervalMs: Long = 5_000L,
) : Interceptor {
    private val nextRequestAtMs = AtomicLong()

    override fun intercept(chain: Interceptor.Chain): okhttp3.Response {
        if (chain.request().url.host.equals("www.last.fm", ignoreCase = true)) {
            val waitUntilMs = reserveRequestSlot(System.nanoTime() / 1_000_000L)
            while (true) {
                if (chain.call().isCanceled()) throw IOException("Last.fm request cancelled")
                val remainingMs = waitUntilMs - (System.nanoTime() / 1_000_000L)
                if (remainingMs <= 0L) break
                try {
                    Thread.sleep(minOf(remainingMs, CANCELLATION_POLL_MS))
                } catch (error: InterruptedException) {
                    Thread.currentThread().interrupt()
                    throw IOException("Interrupted while pacing Last.fm requests", error)
                }
            }
        }
        return chain.proceed(chain.request())
    }

    private fun reserveRequestSlot(nowMs: Long): Long {
        while (true) {
            val current = nextRequestAtMs.get()
            val reserved = maxOf(nowMs, current)
            if (nextRequestAtMs.compareAndSet(current, reserved + minimumIntervalMs)) return reserved
        }
    }

    private companion object {
        const val CANCELLATION_POLL_MS = 100L
    }
}
