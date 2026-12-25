package com.tanos.inami.data.metadata

import com.tanos.inami.data.metadata.fetchers.ArtworkFetcher
import com.tanos.inami.data.metadata.fetchers.MetadataHttp
import com.tanos.inami.model.AppSettings
import com.tanos.inami.model.MetadataEnricherOption
import com.tanos.inami.network.http.HttpClientProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.isActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import okhttp3.OkHttpClient

/** Shared cover-only matching; null results are cached too. No player or tag mutations. */
class StreamArtworkMatcher(private val client: OkHttpClient = HttpClientProvider.instrument(OkHttpClient.Builder()).build()) {
    companion object {
        fun enabled(settings: AppSettings) = settings.improveStreamedAlbumCovers &&
            settings.networking.looksUpByItself && (settings.metadataEnricherOptions.isEmpty() ||
            MetadataEnricherOption.COVERS_ITUNES in settings.metadataEnricherOptions)
    }
    private val mutex = Mutex()
    private val cache = object : LinkedHashMap<List<String>, String?>(64, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<List<String>, String?>) = size > 64
    }

    suspend fun match(artist: String, title: String, album: String, durationMs: Long, settings: AppSettings): String? {
        if (!enabled(settings)) return null
        val key = listOf(artist.lowercase(), title.lowercase(), album.lowercase(), durationMs.toString())
        return mutex.withLock {
            if (cache.containsKey(key)) return@withLock cache[key]
            val http = MetadataHttp(client)
            val result = coroutineScope {
                val lookup = async(Dispatchers.IO) { ArtworkFetcher(http).fetchMatchedTrack(artist, title, album, durationMs) }
                try {
                    lookup.await()
                } finally {
                    if (!isActive) http.cancelActiveRequests()
                }
            }
            cache[key] = result
            result
        }
    }
}
