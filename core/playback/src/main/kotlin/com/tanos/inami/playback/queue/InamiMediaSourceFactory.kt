package com.tanos.inami.playback.queue

import android.content.Context
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.cache.CacheDataSource
import androidx.media3.datasource.cache.LeastRecentlyUsedCacheEvictor
import androidx.media3.datasource.cache.SimpleCache
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.database.StandaloneDatabaseProvider
import androidx.media3.exoplayer.hls.HlsMediaSource
import androidx.media3.exoplayer.source.MediaSource
import androidx.media3.exoplayer.source.ProgressiveMediaSource
import com.tanos.inami.model.SongSource
import com.tanos.inami.playback.audio.dsd.InamiExtractorsFactory
import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit

@UnstableApi
class InamiMediaSourceFactory(
    context: Context,
    private val okHttpClient: OkHttpClient,
) : MediaSource.Factory {

    private val localDataSourceFactory = DefaultDataSource.Factory(context)

    private val loopbackHttpFactory by lazy {
        OkHttpDataSource.Factory(
            okHttpClient.newBuilder()
                .readTimeout(0, TimeUnit.MILLISECONDS)
                .callTimeout(0, TimeUnit.MILLISECONDS)
                .retryOnConnectionFailure(false)
                .build(),
        )
    }
    private val extractorsFactory = InamiExtractorsFactory()
    private val streamCache = SimpleCache(
        context.cacheDir.resolve("media_stream_cache"),
        LeastRecentlyUsedCacheEvictor(STREAM_CACHE_BYTES),
        StandaloneDatabaseProvider(context),
    )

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
        val policy = loadErrorHandlingPolicy
        return if (mediaItem.localConfiguration?.mimeType == MimeTypes.APPLICATION_M3U8) {
            HlsMediaSource.Factory(dataSourceFactory)
                .also { factory -> policy?.let(factory::setLoadErrorHandlingPolicy) }
                .createMediaSource(mediaItem)
        } else {
            ProgressiveMediaSource.Factory(dataSourceFactory, extractorsFactory)
                .also { factory -> policy?.let(factory::setLoadErrorHandlingPolicy) }
                .createMediaSource(mediaItem)
        }
    }

    private fun dataSourceFactoryFor(mediaItem: MediaItem): DataSource.Factory {
        val isStream = MediaItemMapper.sourceOf(mediaItem) == SongSource.STREAM
        // Another device's songs (REMOTE) never reach the stream cache: their session URLs are one-off, and
        // saved copies live in the Remote audio cache instead (I07).
        if (!isStream) return localDataSourceFactory
        if (isLoopback(mediaItem)) return loopbackHttpFactory

        val httpFactory = OkHttpDataSource.Factory(okHttpClient)
        val headers = mediaItem.requestMetadata.extras
            ?.keySet()
            ?.filter { it.startsWith(HEADER_PREFIX) }
            ?.associate { key ->
                key.removePrefix(HEADER_PREFIX) to (mediaItem.requestMetadata.extras?.getString(key) ?: "")
            }
        if (!headers.isNullOrEmpty()) httpFactory.setDefaultRequestProperties(headers)
        return CacheDataSource.Factory()
            .setCache(streamCache)
            .setUpstreamDataSourceFactory(httpFactory)
            .setFlags(CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR)
    }

    private fun isLoopback(mediaItem: MediaItem): Boolean {
        val host = mediaItem.localConfiguration?.uri?.host ?: return false
        return host == "127.0.0.1" || host == "localhost"
    }

    companion object {
        const val HEADER_PREFIX = "http_header:"
        const val STREAM_CACHE_BYTES = 512L * 1024L * 1024L
    }
}
