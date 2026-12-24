package com.tanos.inami.provider.youtube.data.internal

import android.content.Context
import android.util.Log
import com.tanos.inami.common.ApplicationScope
import com.tanos.inami.common.Dispatcher
import com.tanos.inami.common.InamiDispatcher
import com.tanos.inami.data.metadata.CoverMatch
import com.tanos.inami.data.metadata.MetadataFetcher
import com.tanos.inami.data.metadata.MetadataInput
import com.tanos.inami.model.AppSettings
import com.tanos.inami.model.CustomProviderCategory
import com.tanos.inami.model.EnrichmentContext
import com.tanos.inami.model.MetadataEnricherOption
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.util.Collections
import javax.inject.Inject
import javax.inject.Singleton
import com.tanos.inami.data.internal.SoulseekMatching
import com.tanos.inami.data.internal.SoulseekTrackInfo

@Singleton
internal class SearchMetadataResolver @Inject constructor(
    @ApplicationContext context: Context,
    private val metadataFetcher: MetadataFetcher,
    private val namer: TrackNamer,
    @param:ApplicationScope private val appScope: CoroutineScope,
    @param:Dispatcher(InamiDispatcher.IO) private val ioDispatcher: CoroutineDispatcher,
) {
    private val lookups = Collections.synchronizedMap(lruMap<Deferred<CoverMatch?>>(CACHE_SIZE))
    private val found = Collections.synchronizedMap(lruMap<StoredMatch>(STORED_SIZE))
    private val permits = Semaphore(MAX_PARALLEL_LOOKUPS)
    private val storeFile = File(context.noBackupFilesDir, STORE_FILE)
    private val json = Json { ignoreUnknownKeys = true }
    private var saveJob: Job? = null

    init {
        appScope.launch(ioDispatcher) { load() }
    }

    fun keyOf(info: SoulseekTrackInfo): String? = SearchNaming.keyOf(info)

    fun peek(info: SoulseekTrackInfo, durationSeconds: Int?, settings: AppSettings): CoverMatch? {
        val key = lookupKey(info, settings) ?: return null
        return remembered(key, info)?.takeIf { durationsAgree(durationSeconds, it.durationMs) }
    }

    /** Catalog songs for the typed query itself, see [TypedCatalog]. */
    suspend fun songsFor(typed: String, settings: AppSettings): List<CoverMatch> =
        if (settings.enricherBehavior.allows(EnrichmentContext.SEARCH)) namer.songsFor(typed) else emptyList()

    suspend fun resolve(info: SoulseekTrackInfo, durationSeconds: Int?, settings: AppSettings): CoverMatch? {
        val key = lookupKey(info, settings) ?: return null
        remembered(key, info)?.let { return it.takeIf { match -> durationsAgree(durationSeconds, match.durationMs) } }
        val options = enricherOptions(settings)
        val coverProviders = coverProviders(settings)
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
                            val named = namer.name(key, info, durationSeconds) {
                                runCatching { metadataFetcher.fetchCover(input, options, coverProviders) }.getOrNull()
                                    ?.takeIf { match ->
                                        (sameArtist(info.artist.orEmpty(), match.artist) && sameRecording(info.title, match) &&
                                            TrackNamer.coversUploadTitle(info, match)) ||
                                            TrackNamer.accepts(info, durationSeconds, match)
                                    }
                            }
                            named?.withArtwork(input, options, coverProviders)
                        }
                    }
                }
            }
        }
        val match = try {
            lookup.await()
        } catch (cancelled: kotlinx.coroutines.CancellationException) {
            synchronized(lookups) { if (lookups[key] === lookup) lookups.remove(key) }
            lookup.cancel()
            throw cancelled
        }
        if (match == null) {
            // Misses are not remembered: a failed request (offline, timeout) must not hide the cover for good.
            synchronized(lookups) { if (lookups[key] === lookup) lookups.remove(key) }
        } else {
            remember(key, match)
        }
        return match?.takeIf { durationsAgree(durationSeconds, it.durationMs) }
    }

    private suspend fun CoverMatch.withArtwork(
        input: MetadataInput,
        options: Set<MetadataEnricherOption>,
        coverProviders: List<com.tanos.inami.model.CustomMetadataProvider>,
    ): CoverMatch {
        if (artworkUrl != null) return this
        val renamed = input.copy(title = title, artist = artist, album = album ?: input.album)
        val cover = runCatching { metadataFetcher.fetchCover(renamed, options, coverProviders) }.getOrNull()?.artworkUrl
        return if (cover == null) this else copy(artworkUrl = cover)
    }

    private fun remembered(key: String, info: SoulseekTrackInfo): CoverMatch? {
        val match = found[key]?.toMatch() ?: return null
        if (sameRecording(info.title, match)) return match
        found.remove(key)
        return null
    }

    private fun lookupKey(info: SoulseekTrackInfo, settings: AppSettings): String? {
        if (!settings.enricherBehavior.allows(EnrichmentContext.SEARCH)) return null
        val songKey = keyOf(info) ?: return null
        // Changing the customizer's sources must not keep serving covers found with the old ones.
        return "$songKey|${enricherOptions(settings).sorted().joinToString(",")}|" +
            coverProviders(settings).joinToString(",") { it.id }
    }

    private fun enricherOptions(settings: AppSettings) =
        settings.metadataEnricherOptions.ifEmpty { MetadataEnricherOption.entries.toSet() }

    private fun coverProviders(settings: AppSettings) =
        settings.customMetadataProviders.filter { it.enabled && it.category == CustomProviderCategory.COVERS }

    private fun remember(key: String, match: CoverMatch) {
        if (found[key]?.toMatch() == match) return
        found[key] = StoredMatch.of(key, match, System.currentTimeMillis())
        synchronized(this) {
            saveJob?.cancel()
            saveJob = appScope.launch(ioDispatcher) {
                delay(SAVE_DELAY_MS)
                save()
            }
        }
    }

    private fun load() {
        if (!storeFile.exists()) return
        val stored = runCatching { json.decodeFromString<List<StoredMatch>>(storeFile.readText()) }
            .onFailure { Log.w(TAG, "search metadata store unreadable; starting fresh", it) }
            .getOrNull() ?: return
        val oldest = System.currentTimeMillis() - MAX_AGE_MS
        synchronized(found) {
            stored.filter { it.savedAt >= oldest }.forEach { entry -> found.putIfAbsent(entry.key, entry) }
        }
    }

    private fun save() {
        val snapshot = synchronized(found) { found.values.toList() }
        val temp = File(storeFile.parentFile, "$STORE_FILE.tmp")
        runCatching {
            temp.writeText(json.encodeToString(snapshot))
            if (!temp.renameTo(storeFile)) {
                temp.copyTo(storeFile, overwrite = true)
                temp.delete()
            }
        }.onFailure { Log.w(TAG, "could not save search metadata", it) }
    }

    private fun sameArtist(expected: String, candidate: String): Boolean {
        val wanted = SoulseekMatching.tokenize(expected)
        if (wanted.isEmpty()) return false
        val actual = SoulseekMatching.tokenize(candidate).toSet()
        return wanted.count { it in actual }.toDouble() / wanted.size >= ARTIST_MATCH_RATIO
    }

    private fun sameRecording(fileTitle: String, match: CoverMatch): Boolean =
        SoulseekMatching.isSameRecording(fileTitle, match.title, match.artist)

    private fun durationsAgree(durationSeconds: Int?, durationMs: Long): Boolean {
        if (durationSeconds == null || durationSeconds <= 0 || durationMs <= 0L) return true
        return TrackNamer.lengthsAgree(durationSeconds * 1000L, durationMs)
    }

    @Serializable
    private data class StoredMatch(
        val key: String,
        val artist: String,
        val title: String,
        val album: String? = null,
        val artworkUrl: String? = null,
        val durationMs: Long = 0L,
        val savedAt: Long,
        val displayTitle: String? = null,
    ) {
        fun toMatch() = CoverMatch(artist, title, album, artworkUrl, durationMs, displayTitle)

        companion object {
            fun of(key: String, match: CoverMatch, now: Long) =
                StoredMatch(key, match.artist, match.title, match.album, match.artworkUrl, match.durationMs, now, match.displayTitle)
        }
    }

    private companion object {
        const val TAG = "SearchMetadata"
        const val STORE_FILE = "search_metadata.json"
        const val CACHE_SIZE = 256
        const val STORED_SIZE = 1_500
        const val MAX_PARALLEL_LOOKUPS = 6
        const val LOOKUP_TIMEOUT_MS = 10_000L
        const val SAVE_DELAY_MS = 3_000L
        const val MAX_AGE_MS = 30L * 24 * 60 * 60 * 1000
        const val ARTIST_MATCH_RATIO = 0.5

        fun <V> lruMap(capacity: Int) = object : LinkedHashMap<String, V>(capacity, 0.75f, true) {
            override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, V>) = size > capacity
        }
    }
}
