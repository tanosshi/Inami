package com.tanos.inami.playback.queue

import android.content.Context
import android.net.Uri
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.UnstableApi
import androidx.media3.database.StandaloneDatabaseProvider
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.cache.CacheDataSource
import androidx.media3.datasource.cache.CacheWriter
import androidx.media3.datasource.cache.SimpleCache
import androidx.media3.datasource.okhttp.OkHttpDataSource
import com.tanos.inami.model.CacheLimits
import com.tanos.inami.model.MediaItemSpec
import com.tanos.inami.network.streamContentLengthOf
import com.tanos.inami.network.youtubeVideoIdOf
import com.tanos.inami.playback.di.PlaybackHttpClient
import dagger.hilt.android.qualifiers.ApplicationContext
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import okhttp3.OkHttpClient

@UnstableApi
@Singleton
class StreamMediaCache @Inject constructor(
    @param:ApplicationContext private val context: Context,
    @param:PlaybackHttpClient private val okHttpClient: OkHttpClient,
) {
    // Nothing is evicted before the user's limit is known, or a larger cache would lose songs on every start.
    private val evictor = HeadProtectingCacheEvictor(CacheLimits.NO_LIMIT_BYTES)

    val cache: SimpleCache by lazy {
        SimpleCache(context.cacheDir.resolve("media_stream_cache"), evictor, StandaloneDatabaseProvider(context))
    }

    /** Blocking disk work when songs have to go. */
    fun limitTo(bytes: Long) = evictor.limit(cache, bytes)

    private val headWrites = Semaphore(HEAD_WRITES_AT_ONCE)
    private val headsInFlight: MutableSet<String> = ConcurrentHashMap.newKeySet()

    fun canPreload(spec: MediaItemSpec): Boolean {
        val uri = Uri.parse(spec.uri)
        val host = uri.host ?: return false
        if (uri.scheme != "https" && uri.scheme != "http") return false
        if (host == "127.0.0.1" || host == "localhost") return false
        if (spec.sourceUrl != null && spec.uri == spec.sourceUrl) return false
        return spec.mimeType != MimeTypes.APPLICATION_M3U8 && !spec.uri.contains(".m3u8")
    }

    suspend fun preloadFully(spec: MediaItemSpec, dispatcher: CoroutineDispatcher) {
        if (!canPreload(spec)) return
        val writer = CacheWriter(dataSourceFor(spec), dataSpecFor(spec, length = null), null, null)
        runInterruptible(dispatcher) { writer.cache() }
    }

    /**
     * Caches the whole stream under the key playback reads it with. Returns the bytes it now holds for the song,
     * or null when the stream can't be cached for later (no stable key, HLS, local relay).
     */
    suspend fun warmFully(spec: MediaItemSpec, dispatcher: CoroutineDispatcher): Long? {
        if (!canPreload(spec)) return null
        val key = stableStreamCacheKey(spec.uri, spec.sourceUrl) ?: return null
        val length = streamContentLengthOf(spec.uri) ?: return null
        if (!cache.isCached(key, 0L, length)) {
            val writer = CacheWriter(dataSourceFor(spec), dataSpecFor(spec, length = null), null, null)
            runInterruptible(dispatcher) { writer.cache() }
        }
        return length
    }

    suspend fun preloadHead(spec: MediaItemSpec, dispatcher: CoroutineDispatcher) {
        if (!canPreload(spec)) return
        val dataSpec = dataSpecFor(spec, length = streamHeadBytes(spec.uri, HEAD_SECONDS))
        val key = dataSpec.key ?: spec.uri
        if (!headsInFlight.add(key)) return
        try {
            headWrites.withPermit {
                if (cache.isCached(key, 0L, dataSpec.length)) return
                val writer = CacheWriter(dataSourceFor(spec), dataSpec, null, null)
                runInterruptible(dispatcher) { writer.cache() }
            }
        } finally {
            headsInFlight.remove(key)
        }
    }

    /**
     * A YouTube song held complete on disk, as a URL playback can read entirely from the cache. The host is never
     * contacted: the URL only carries what [stableStreamCacheKey] needs to name the cached bytes. Null when no format
     * of the video is complete, because a partial copy would stop where its bytes end.
     */
    fun cachedCopy(sourceUrl: String): CachedStreamCopy? {
        val videoId = youtubeVideoIdOf(sourceUrl) ?: return null
        val prefix = "yt:$videoId:"
        return cache.keys.asSequence()
            .filter { it.startsWith(prefix) }
            .mapNotNull { key ->
                val (itag, length) = key.removePrefix(prefix).split(':').takeIf { it.size == 2 } ?: return@mapNotNull null
                val itagNumber = itag.toIntOrNull() ?: return@mapNotNull null
                val bytes = length.toLongOrNull()?.takeIf { it > 0 } ?: return@mapNotNull null
                if (!cache.isCached(key, 0L, bytes)) return@mapNotNull null
                CachedStreamCopy(
                    uri = "https://$CACHE_ONLY_HOST/videoplayback?id=$videoId&itag=$itagNumber&clen=$bytes",
                    mimeType = mimeTypeOfItag(itagNumber),
                    bytes = bytes,
                )
            }
            .maxByOrNull { it.bytes }
    }

    private fun mimeTypeOfItag(itag: Int): String? = when (itag) {
        139, 140, 141 -> MimeTypes.AUDIO_MP4
        249, 250, 251 -> MimeTypes.AUDIO_WEBM
        else -> null
    }

    private fun dataSpecFor(spec: MediaItemSpec, length: Long?): DataSpec =
        DataSpec.Builder()
            .setUri(Uri.parse(spec.uri))
            .setKey(stableStreamCacheKey(spec.uri, spec.sourceUrl))
            .apply { if (length != null) setLength(length) }
            .build()

    private fun dataSourceFor(spec: MediaItemSpec): CacheDataSource {
        val http = OkHttpDataSource.Factory(okHttpClient)
        if (spec.httpHeaders.isNotEmpty()) http.setDefaultRequestProperties(spec.httpHeaders)
        return CacheDataSource.Factory()
            .setCache(cache)
            .setUpstreamDataSourceFactory(RangedStreamDataSource.Factory(http))
            .setFlags(CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR)
            .createDataSource()
    }

    companion object {
        private const val HEAD_SECONDS = 12
        private const val HEAD_WRITES_AT_ONCE = 2
        private const val CACHE_ONLY_HOST = "cached.googlevideo.com"
    }
}

data class CachedStreamCopy(val uri: String, val mimeType: String?, val bytes: Long)
