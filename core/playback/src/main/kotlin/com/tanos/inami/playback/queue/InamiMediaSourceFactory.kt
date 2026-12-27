package com.tanos.inami.playback.queue

import com.tanos.inami.data.SongTrimRepository
import android.content.Context
import android.net.Uri
import androidx.media3.datasource.ResolvingDataSource
import com.tanos.inami.common.MusicServerUris
import com.tanos.inami.common.diagnostics.FakeLibrary
import com.tanos.inami.network.servers.MusicServerHttp
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.cache.Cache
import androidx.media3.datasource.cache.CacheDataSource
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.hls.HlsMediaSource
import androidx.media3.exoplayer.source.MediaSource
import androidx.media3.exoplayer.source.ProgressiveMediaSource
import com.tanos.inami.model.SongSource
import com.tanos.inami.remote.backend.RemoteUris
import com.tanos.inami.playback.audio.dsd.InamiExtractorsFactory
import com.tanos.inami.network.http.HttpClientProvider
import com.tanos.inami.network.http.RemoteLanDns
import com.tanos.inami.network.http.RemoteLanHost
import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit

@UnstableApi
class InamiMediaSourceFactory(
    context: Context,
    private val okHttpClient: OkHttpClient,
    private val streamCache: Cache,
    private val musicServerHttp: Lazy<MusicServerHttp>,
    private val trims: SongTrimRepository,
) : MediaSource.Factory {

    private val appContext = context.applicationContext

    // Performance lab songs have no file; they all play one generated tone so the real player paths still run.
    private val localDataSourceFactory = ResolvingDataSource.Factory(DefaultDataSource.Factory(context)) { spec ->
        if (spec.uri.scheme == FakeLibrary.SCHEME) spec.withUri(Uri.fromFile(FakeLibrary.toneFile(appContext))) else spec
    }

    private val loopbackHttpFactory by lazy {
        OkHttpDataSource.Factory(
            okHttpClient.newBuilder()
                .readTimeout(0, TimeUnit.MILLISECONDS)
                .callTimeout(0, TimeUnit.MILLISECONDS)
                .retryOnConnectionFailure(false)
                .build(),
        )
    }
    // Another Inami device's audio session over the LAN: no interceptors or cache, and its own resolver for the
    // cleartext-allowed LAN names (RemoteLanHost).
    private val remoteLanHttpFactory by lazy {
        OkHttpDataSource.Factory(
            HttpClientProvider.instrument(
                OkHttpClient.Builder()
                    .dns(RemoteLanDns())
                    .proxy(java.net.Proxy.NO_PROXY)
                    .connectTimeout(10, TimeUnit.SECONDS)
                    .readTimeout(30, TimeUnit.SECONDS)
                    .retryOnConnectionFailure(false),
            ).build(),
        )
    }
    // Cached under the song's own address, which stays the same when the server moves or the user signs in again.
    private val serverSongFactory by lazy {
        val http = ResolvingDataSource.Factory(OkHttpDataSource.Factory(musicServerHttp.value.client)) { spec ->
            MusicServerHttp.mediaUrl(spec.uri.toString())?.let { spec.withUri(Uri.parse(it)) } ?: spec
        }
        CacheDataSource.Factory()
            .setCache(streamCache)
            .setUpstreamDataSourceFactory(http)
            .setFlags(CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR)
    }
    private val extractorsFactory = InamiExtractorsFactory()

    private var loadErrorHandlingPolicy:
        androidx.media3.exoplayer.upstream.LoadErrorHandlingPolicy? = null

    override fun setDrmSessionManagerProvider(
        provider: androidx.media3.exoplayer.drm.DrmSessionManagerProvider,
    ): MediaSource.Factory = this // DRM not used for local/streamed audio.

    override fun setLoadErrorHandlingPolicy(
        policy: androidx.media3.exoplayer.upstream.LoadErrorHandlingPolicy,
    ): MediaSource.Factory {
        loadErrorHandlingPolicy = policy
        return this
    }

    override fun getSupportedTypes(): IntArray = intArrayOf(
        androidx.media3.common.C.CONTENT_TYPE_HLS,
        androidx.media3.common.C.CONTENT_TYPE_OTHER,
    )

    override fun createMediaSource(mediaItem: MediaItem): MediaSource {
        val dataSourceFactory = dataSourceFactoryFor(mediaItem)
        val policy = loadErrorHandlingPolicy ?: StreamLoadErrorPolicy
        val configuration = mediaItem.localConfiguration
        val hls = configuration?.mimeType == MimeTypes.APPLICATION_M3U8 ||
            configuration?.uri?.toString()?.let(::isHlsPlaylistUri) == true
        val source = if (hls) {
            HlsMediaSource.Factory(dataSourceFactory)
                .setLoadErrorHandlingPolicy(policy)
                .createMediaSource(mediaItem)
        } else {
            ProgressiveMediaSource.Factory(dataSourceFactory, extractorsFactory)
                .setLoadErrorHandlingPolicy(policy)
                .createMediaSource(mediaItem)
        }
        return source.trimmed(trims.trims.value[MediaItemMapper.songIdOf(mediaItem.mediaId)])
    }

    private fun dataSourceFactoryFor(mediaItem: MediaItem): DataSource.Factory {
        val isStream = MediaItemMapper.sourceOf(mediaItem) == SongSource.STREAM
        // Another device's songs (REMOTE) never reach the stream cache: their session URLs are one-off, and
        // saved copies live in the Remote audio cache instead (I07).
        if (isUnresolvedRemote(mediaItem)) return UnresolvedRemoteDataSource.Factory
        if (isRemoteLan(mediaItem)) return remoteLanHttpFactory
        if (MusicServerUris.isServer(mediaItem.localConfiguration?.uri?.toString())) return serverSongFactory
        if (!isStream) return localDataSourceFactory
        if (MediaItemMapper.isPendingStream(mediaItem)) return PendingStreamDataSource.Factory
        if (isLoopback(mediaItem)) return loopbackHttpFactory

        val httpFactory = OkHttpDataSource.Factory(okHttpClient)
        val headers = mediaItem.requestMetadata.extras
            ?.keySet()
            ?.filter { it.startsWith(HEADER_PREFIX) }
            ?.associate { key ->
                key.removePrefix(HEADER_PREFIX) to (mediaItem.requestMetadata.extras?.getString(key) ?: "")
            }
        if (!headers.isNullOrEmpty()) httpFactory.setDefaultRequestProperties(headers)
        val factory = CacheDataSource.Factory()
            .setCache(streamCache)
            .setUpstreamDataSourceFactory(RangedStreamDataSource.Factory(httpFactory))
            .setFlags(CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR)
        val itemUri = mediaItem.localConfiguration?.uri ?: return factory
        val stableKey = stableStreamCacheKey(itemUri.toString(), MediaItemMapper.streamSourceUrlOf(mediaItem))
            ?: return factory
        return factory.setCacheKeyFactory { dataSpec ->
            dataSpec.key ?: if (dataSpec.uri == itemUri) stableKey else dataSpec.uri.toString()
        }
    }

    private fun isUnresolvedRemote(mediaItem: MediaItem): Boolean =
        mediaItem.localConfiguration?.uri?.toString()?.let(RemoteUris::isRemote) == true

    private fun isRemoteLan(mediaItem: MediaItem): Boolean {
        val host = mediaItem.localConfiguration?.uri?.host ?: return false
        return RemoteLanHost.unwrap(host) != null
    }

    private fun isLoopback(mediaItem: MediaItem): Boolean {
        val host = mediaItem.localConfiguration?.uri?.host ?: return false
        return host == "127.0.0.1" || host == "localhost"
    }

    companion object {
        const val HEADER_PREFIX = "http_header:"
    }
}
