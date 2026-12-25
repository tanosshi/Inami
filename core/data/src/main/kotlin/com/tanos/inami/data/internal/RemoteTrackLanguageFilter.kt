package com.tanos.inami.data.internal

import com.tanos.inami.data.metadata.MetadataFetcher
import com.tanos.inami.data.metadata.translation.LyricsLanguageDetector
import com.tanos.inami.model.LyricsAttribution
import com.tanos.inami.model.RemoteTrack
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit

/**
 * Filters online search hits by lyric language. Fetches lyrics when needed, detects top languages,
 * and caches the result keyed by remote identity + lyric content hash.
 *
 * Tracks without lyrics never match a language filter (unknown ≠ requested).
 */
@Singleton
class RemoteTrackLanguageFilter @Inject constructor(
    private val metadataFetcher: MetadataFetcher,
    private val languageDetector: LyricsLanguageDetector,
) {
    private val cache = ConcurrentHashMap<String, CachedLanguages>()

    suspend fun filter(tracks: List<RemoteTrack>, languageCode: String): List<RemoteTrack> {
        if (tracks.isEmpty()) return emptyList()
        val code = languageCode.lowercase()
        return coroutineScope {
            val semaphore = Semaphore(MAX_CONCURRENT_FETCHES)
            tracks.map { track ->
                async {
                    semaphore.withPermit {
                        if (trackMatchesLanguage(track, code)) track else null
                    }
                }
            }.awaitAll().filterNotNull()
        }
    }

    private suspend fun trackMatchesLanguage(track: RemoteTrack, languageCode: String): Boolean {
        val lyrics = fetchLyricsText(track) ?: return false
        val cacheKey = cacheKey(track, lyrics)
        val languages = cache[cacheKey]?.languages ?: run {
            val detected = languageDetector.detectTopLanguages(lyrics)
                .take(2)
                .map { it.code }
                .distinct()
            cache[cacheKey] = CachedLanguages(detected)
            // Bound memory: drop oldest-ish entries when oversized (ConcurrentHashMap has no LRU;
            // clear half when over cap — rare for a search session).
            if (cache.size > MAX_CACHE_ENTRIES) {
                val keys = cache.keys.take(cache.size / 2)
                keys.forEach { cache.remove(it) }
            }
            detected
        }
        return languageCode in languages
    }

    private suspend fun fetchLyricsText(track: RemoteTrack): String? {
        val artist = track.artist.orEmpty().trim()
        val title = track.title.trim()
        if (artist.isBlank() || title.isBlank()) return null
        return runCatching {
            metadataFetcher.fetchLyrics(
                artist = artist,
                title = title,
                playbackDurationMs = track.durationMs,
            )?.lyrics?.let(LyricsAttribution::strip)?.takeIf { it.isNotBlank() }
        }.getOrNull()
    }

    private fun cacheKey(track: RemoteTrack, lyrics: String): String =
        "${track.backend.name}:${track.sourceId}:${lyrics.hashCode()}"

    private data class CachedLanguages(val languages: List<String>)

    private companion object {
        const val MAX_CONCURRENT_FETCHES = 4
        const val MAX_CACHE_ENTRIES = 256
    }
}
