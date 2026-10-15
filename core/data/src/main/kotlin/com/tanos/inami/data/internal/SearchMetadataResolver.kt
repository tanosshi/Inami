package com.tanos.inami.data.internal

import com.tanos.inami.common.ApplicationScope
import com.tanos.inami.data.metadata.CoverMatch
import com.tanos.inami.data.metadata.MetadataFetcher
import com.tanos.inami.data.metadata.MetadataInput
import com.tanos.inami.model.AppSettings
import com.tanos.inami.model.CustomProviderCategory
import com.tanos.inami.model.MetadataEnricherOption
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.async
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withTimeoutOrNull
import java.util.Collections
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.abs

/**
 * Canonical title, album and cover for search results, found through the same sources the metadata customizer
 * has enabled (iTunes, Bandcamp, MusicBrainz / Cover Art Archive, custom cover providers). Looked up once per song
 * and shared by every peer that shares it, across searches, so retyping a query or tapping a result never refetches.
 */
@Singleton
internal class SearchMetadataResolver @Inject constructor(
    private val metadataFetcher: MetadataFetcher,
    @param:ApplicationScope private val appScope: CoroutineScope,
) {
    private val lookups = Collections.synchronizedMap(
        object : LinkedHashMap<String, Deferred<CoverMatch?>>(CACHE_SIZE, 0.75f, true) {
            override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Deferred<CoverMatch?>>) =
                size > CACHE_SIZE
        },
    )
    private val permits = Semaphore(MAX_PARALLEL_LOOKUPS)

    fun keyOf(info: SoulseekTrackInfo): String? {
        val artist = info.artist?.takeIf { it.isNotBlank() } ?: return null
        return SoulseekMatching.cleanForMatch(artist) + "|" + SoulseekMatching.cleanForMatch(info.title)
    }

    suspend fun resolve(info: SoulseekTrackInfo, durationSeconds: Int?, settings: AppSettings): CoverMatch? {
        if (!settings.enricherBehavior.allows(com.tanos.inami.model.EnrichmentContext.SEARCH)) return null
        val songKey = keyOf(info) ?: return null
        val options = settings.metadataEnricherOptions.ifEmpty { MetadataEnricherOption.entries.toSet() }
        val coverProviders = settings.customMetadataProviders
            .filter { it.enabled && it.category == CustomProviderCategory.COVERS }
        // Changing the customizer's sources must not keep serving covers found with the old ones.
        val key = "$songKey|${options.sorted().joinToString(",")}|${coverProviders.joinToString(",") { it.id }}"
        val input = MetadataInput(
            title = info.title,
            artist = info.artist.orEmpty(),
            album = info.album.orEmpty(),
            durationMs = durationSeconds?.takeIf { it > 0 }?.times(1000L),
        )
        val lookup = synchronized(lookups) {
            lookups.getOrPut(key) {
                appScope.async {
                    permits.withPermit {
                        withTimeoutOrNull(LOOKUP_TIMEOUT_MS) {
                            runCatching { metadataFetcher.fetchCover(input, options, coverProviders) }.getOrNull()
                        }
                    }?.takeIf { match -> sameArtist(info.artist.orEmpty(), match.artist) }
                }
            }
        }
        val match = lookup.await()
        // Misses are not remembered: a failed request (offline, timeout) must not hide the cover for good.
        if (match == null) synchronized(lookups) { if (lookups[key] === lookup) lookups.remove(key) }
        return match?.takeIf { durationsAgree(durationSeconds, it.durationMs) }
    }

    private fun sameArtist(expected: String, found: String): Boolean {
        val wanted = SoulseekMatching.tokenize(expected)
        if (wanted.isEmpty()) return false
        val actual = SoulseekMatching.tokenize(found).toSet()
        return wanted.count { it in actual }.toDouble() / wanted.size >= ARTIST_MATCH_RATIO
    }

    private fun durationsAgree(durationSeconds: Int?, durationMs: Long): Boolean =
        durationSeconds == null || durationSeconds <= 0 || durationMs <= 0L ||
            abs(durationSeconds * 1000L - durationMs) <= DURATION_TOLERANCE_MS

    private companion object {
        const val CACHE_SIZE = 256
        const val MAX_PARALLEL_LOOKUPS = 4
        const val LOOKUP_TIMEOUT_MS = 10_000L
        const val ARTIST_MATCH_RATIO = 0.5
        const val DURATION_TOLERANCE_MS = 6_000L
    }
}
