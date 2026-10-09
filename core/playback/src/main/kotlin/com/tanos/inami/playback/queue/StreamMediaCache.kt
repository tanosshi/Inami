package com.tanos.inami.playback.queue

import android.content.Context
import android.net.Uri
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.UnstableApi
import androidx.media3.database.StandaloneDatabaseProvider
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.cache.CacheDataSource
import androidx.media3.datasource.cache.CacheWriter
import androidx.media3.datasource.cache.LeastRecentlyUsedCacheEvictor
import androidx.media3.datasource.cache.SimpleCache
import androidx.media3.datasource.okhttp.OkHttpDataSource
import com.tanos.inami.model.MediaItemSpec
import com.tanos.inami.playback.di.PlaybackHttpClient
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.runInterruptible
import okhttp3.OkHttpClient

@UnstableApi
@Singleton
class StreamMediaCache @Inject constructor(
    @param:ApplicationContext private val context: Context,
    @param:PlaybackHttpClient private val okHttpClient: OkHttpClient,
) {
    val cache: SimpleCache by lazy {
        SimpleCache(
            context.cacheDir.resolve("media_stream_cache"),
            LeastRecentlyUsedCacheEvictor(STREAM_CACHE_BYTES),
            StandaloneDatabaseProvider(context),
        )
    }

    fun canPreload(spec: MediaItemSpec): Boolean {
        val uri = Uri.parse(spec.uri)
        val host = uri.host ?: return false
        if (uri.scheme != "https" && uri.scheme != "http") return false
        if (host == "127.0.0.1" || host == "localhost") return false
        return spec.mimeType != MimeTypes.APPLICATION_M3U8 && !spec.uri.contains(".m3u8")
    }

    suspend fun preloadFully(spec: MediaItemSpec, dispatcher: CoroutineDispatcher) {
        if (!canPreload(spec)) return
        val http = OkHttpDataSource.Factory(okHttpClient)
        if (spec.httpHeaders.isNotEmpty()) http.setDefaultRequestProperties(spec.httpHeaders)
        val dataSource = CacheDataSource.Factory()
            .setCache(cache)
            .setUpstreamDataSourceFactory(http)
            .setFlags(CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR)
            .createDataSource()
        val writer = CacheWriter(dataSource, DataSpec(Uri.parse(spec.uri)), null, null)
        runInterruptible(dispatcher) { writer.cache() }
    }

    companion object {
        const val STREAM_CACHE_BYTES = 512L * 1024L * 1024L
    }
}
