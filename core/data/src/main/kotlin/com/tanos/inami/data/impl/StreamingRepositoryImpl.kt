package com.tanos.inami.data.impl

import android.util.Log
import com.tanos.inami.common.Dispatcher
import com.tanos.inami.common.InamiDispatcher
import com.tanos.inami.common.InamiResult
import com.tanos.inami.common.unescapeHtml
import com.tanos.inami.data.SettingsRepository
import com.tanos.inami.data.SoulseekRepository
import com.tanos.inami.data.StreamingRepository
import com.tanos.inami.data.internal.CircuitBreaker
import com.tanos.inami.data.internal.ItunesLookup
import com.tanos.inami.model.MediaItemSpec
import com.tanos.inami.model.RemoteArtist
import com.tanos.inami.model.RemoteTrack
import com.tanos.inami.model.SongSource
import com.tanos.inami.model.SoulseekSearchItem
import com.tanos.inami.model.StreamResult
import com.tanos.inami.model.StreamSource
import com.tanos.inami.network.ArtistSearchService
import com.tanos.inami.network.StreamExtractor
import dagger.Lazy
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.async
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
internal class StreamingRepositoryImpl @Inject constructor(
    private val extractors: Set<@JvmSuppressWildcards StreamExtractor>,
    private val artistSearchService: ArtistSearchService,
    private val settingsRepository: SettingsRepository,
    private val soulseekRepository: Lazy<SoulseekRepository>,
    private val itunesLookup: ItunesLookup,
    @Dispatcher(InamiDispatcher.IO) private val ioDispatcher: CoroutineDispatcher,
) : StreamingRepository {

    private val resolveCircuitBreaker = CircuitBreaker()
    private val streamCache = ConcurrentHashMap<String, StreamResult>()

    private val searchCache = object : LinkedHashMap<String, List<RemoteTrack>>(
        SEARCH_CACHE_CAP,
        0.75f,
        true,
    ) {
        override fun removeEldestEntry(eldest: Map.Entry<String, List<RemoteTrack>>): Boolean =
            size > SEARCH_CACHE_CAP
    }

    private fun searchCacheKey(query: String, limit: Int, strict: Boolean): String =
        "${query.trim().lowercase()}#$limit#strict=$strict"

    private fun cachedSearch(key: String): List<RemoteTrack>? = synchronized(searchCache) {
        searchCache[key]
    }

    private fun putSearch(key: String, hits: List<RemoteTrack>) = synchronized(searchCache) {
        searchCache[key] = hits
    }

    private val resolveOrder: List<StreamExtractor> by lazy {
        extractors.sortedBy { ext ->
            when (ext.backend) {
                StreamSource.NEWPIPE -> 0
                StreamSource.YT_DLP -> 1
                StreamSource.SOULSEEK -> 2
            }
        }
    }

    private val searchOrder: List<StreamExtractor> by lazy {
        extractors.filter { it.backend == StreamSource.NEWPIPE }
    }

    override fun search(query: String, limit: Int): Flow<InamiResult<List<RemoteTrack>>> = flow {
        emit(InamiResult.Loading)
        if (query.isBlank()) {
            emit(InamiResult.Success(emptyList()))
            return@flow
        }
        val settings = settingsRepository.observeSettings().first()
        val includeStreaming = settings.streamingEnabled
        val includeSoulseek = settings.soulseekSearchEnabled
        if (!includeStreaming && !includeSoulseek) {
            emit(InamiResult.Success(emptyList()))
            return@flow
        }

        val cacheKey = searchCacheKey(query, limit, settings.strictYouTubeSearchEnabled)
        cachedSearch(cacheKey)?.let { cached ->
            emit(InamiResult.Success(cached))
            return@flow
        }

        val hits = mutableListOf<RemoteTrack>()
        var lastError: Throwable? = null

        if (includeStreaming) {
            searchStreamingBackends(query, limit)
                .onSuccess {
                    hits += applyStrictYouTubeSearch(
                        query = query,
                        tracks = it,
                        enabled = settings.strictYouTubeSearchEnabled,
                    )
                }
                .onFailure { lastError = it }
            if (hits.isNotEmpty()) {
                emit(InamiResult.Success(hits.distinctBy { it.backend.name + ":" + it.sourceId }))
            }
        }
        if (includeSoulseek) {
            searchSoulseek(query, limit)
                .onSuccess { hits += it }
                .onFailure { lastError = it }
        }

        if (hits.isNotEmpty()) {
            val deduped = hits.distinctBy { it.backend.name + ":" + it.sourceId }
            putSearch(cacheKey, deduped)
            emit(InamiResult.Success(deduped))
        } else {
            emit(InamiResult.Error(lastError ?: IllegalStateException("All search backends exhausted")))
        }
    }.flowOn(ioDispatcher)

    override suspend fun canonicalizeArtistName(name: String): String? =
        itunesLookup.canonicalArtist(name)

    override suspend fun cleanTrackMetadata(track: RemoteTrack): RemoteTrack {
        val (artist, title) = com.tanos.inami.data.internal.SoulseekMatching.normalizeArtistTitle(
            track.artist.orEmpty(),
            track.title,
        )
        val verified = itunesLookup.verify(artist, title) ?: return track
        return track.copy(artist = verified.first, title = verified.second)
    }

    override suspend fun albumTracks(artist: String, album: String) =
        itunesLookup.albumTracks(artist, album)

    override fun searchArtists(query: String, limit: Int): Flow<InamiResult<List<RemoteArtist>>> = flow {
        emit(InamiResult.Loading)
        if (query.isBlank()) {
            emit(InamiResult.Success(emptyList()))
            return@flow
        }
        val result = runCatching {
            withTimeout(ARTIST_SEARCH_TIMEOUT_MS) { artistSearchService.search(query, limit) }
        }
        result.onSuccess { artists ->
            Log.i(TAG, "Artist search returned ${artists.size} results for \"$query\"")
            emit(InamiResult.Success(artists))
        }.onFailure { error ->
            Log.w(TAG, "Artist search failed for \"$query\"", error)
            emit(InamiResult.Error(error))
        }
    }.flowOn(ioDispatcher)

    private suspend fun searchStreamingBackends(query: String, limit: Int): Result<List<RemoteTrack>> {
        if (searchOrder.isEmpty()) {
            return Result.failure(IllegalStateException("No streaming backend configured"))
        }
        var lastError: Throwable? = null
        for (extractor in searchOrder) {
            val result = runCatching {
                withTimeout(SEARCH_BACKEND_TIMEOUT_MS) { extractor.search(query, limit) }
            }
            result.onSuccess { hits ->
                Log.i(TAG, "${extractor.backend} search returned ${hits.size} results for \"$query\"")
                return Result.success(hits.map {
                    it.copy(
                        title = it.title.unescapeHtml(),
                        artist = it.artist?.unescapeHtml()
                    )
                })
            }.onFailure {
                Log.w(TAG, "${extractor.backend} search failed for \"$query\"", it)
                lastError = it
            }
        }
        return Result.failure(lastError ?: IllegalStateException("All streaming search backends exhausted"))
    }

    private suspend fun searchSoulseek(query: String, limit: Int): Result<List<RemoteTrack>> =
        runCatching {
            withTimeout(SOULSEEK_SEARCH_BACKEND_TIMEOUT_MS) {
                soulseekRepository.get().demoSearch(query, limit).items.map { it.toRemoteTrack() }
            }
        }.onSuccess { hits ->
            Log.i(TAG, "SOULSEEK search returned ${hits.size} results for \"$query\"")
        }.onFailure {
            if (it is kotlinx.coroutines.CancellationException && it !is kotlinx.coroutines.TimeoutCancellationException) throw it
            Log.w(TAG, "SOULSEEK search failed for \"$query\"", it)
        }

    override suspend fun resolve(track: RemoteTrack): InamiResult<StreamResult> =
        withContext(ioDispatcher) {
            if (track.backend == StreamSource.SOULSEEK) {
                return@withContext InamiResult.Error(
                    IllegalStateException("Soulseek results are download-only. Use the download action instead."),
                )
            }
            if (!settingsRepository.observeSettings().first().streamingEnabled) {
                return@withContext InamiResult.Error(IllegalStateException("Enable the YouTube engine in Settings > Providers to stream."))
            }
            streamCache[track.sourceUrl]
                ?.takeIf { stream ->
                    val expiresAt = stream.expiresAtMillis
                    expiresAt == null || expiresAt > System.currentTimeMillis() + CACHE_EXPIRY_MARGIN_MS
                }
                ?.let {
                    Log.i(TAG, "Using cached ${it.backend} stream URL for ${track.sourceId}")
                    return@withContext InamiResult.Success(it)
                }
            if (resolveOrder.isEmpty()) {
                return@withContext InamiResult.Error(IllegalStateException("No streaming backend configured"))
            }
            val ordered = resolveOrder.sortedByDescending { it.backend == track.backend }
            resolveFastest(track, ordered)
        }

    override suspend fun resolveToSpec(track: RemoteTrack): InamiResult<MediaItemSpec> =
        when (val resolved = resolve(track)) {
            is InamiResult.Success -> InamiResult.Success(resolved.data.toSpec(track))
            is InamiResult.Error -> resolved
            InamiResult.Loading -> InamiResult.Loading
        }

    private fun StreamResult.toSpec(track: RemoteTrack): MediaItemSpec = MediaItemSpec(
        id = track.sourceId,
        uri = url,
        title = track.title,
        artist = track.artist ?: "Unknown",
        artworkUri = track.thumbnailUrl,
        source = SongSource.STREAM,
        httpHeaders = httpHeaders,
        sourceUrl = track.sourceUrl,
        sourceBackend = backend.name,
    )

    private suspend fun resolveFastest(
        track: RemoteTrack,
        ordered: List<StreamExtractor>,
    ): InamiResult<StreamResult> = coroutineScope {
        val attempts = mutableListOf<String>()
        var lastError: Throwable? = null
        val available = ordered.filterNot { extractor ->
            resolveCircuitBreaker.isOpen(extractor.backend).also { open ->
                if (open) attempts += "${extractor.backend.name}: skipped because its circuit breaker is open"
            }
        }
        if (available.isEmpty()) {
            return@coroutineScope InamiResult.Error(
                IllegalStateException("All stream resolvers are temporarily unavailable. ${attempts.joinToString(" | ")}"),
            )
        }

        val results = Channel<Pair<StreamExtractor, Result<StreamResult>>>(available.size)
        val jobs = available.map { extractor ->
            async {
                val result = runCatching {
                    withTimeout(extractor.resolveTimeoutMs()) { extractor.resolve(track) }
                }
                results.send(extractor to result)
            }
        }

        repeat(available.size) {
            val (extractor, result) = results.receive()
            result.onSuccess { stream ->
                resolveCircuitBreaker.recordSuccess(extractor.backend)
                streamCache[track.sourceUrl] = stream
                Log.i(
                    TAG,
                    "Resolved ${track.sourceId} via ${extractor.backend}: " +
                        "host=${runCatching { java.net.URI(stream.url).host }.getOrNull()} " +
                        "mime=${stream.mimeType} bitrate=${stream.bitrateKbps} " +
                        "headers=${stream.httpHeaders.keys} expiresAt=${stream.expiresAtMillis}",
                )
                jobs.forEach { job -> job.cancel() }
                results.close()
                return@coroutineScope InamiResult.Success(stream)
            }.onFailure { error ->
                resolveCircuitBreaker.recordFailure(extractor.backend)
                Log.w(TAG, "${extractor.backend} failed for ${track.sourceId}", error)
                lastError = error
                attempts += "${extractor.backend.name}: ${error.message ?: error.javaClass.simpleName}"
            }
        }
        results.close()
        InamiResult.Error(
            IllegalStateException(
                "All stream resolvers failed. ${attempts.joinToString(" | ")}",
                lastError,
            ),
        )
    }

    private fun StreamExtractor.resolveTimeoutMs(): Long = when (backend) {
        StreamSource.NEWPIPE -> NEWPIPE_RESOLVE_TIMEOUT_MS
        StreamSource.YT_DLP -> YT_DLP_RESOLVE_TIMEOUT_MS
        StreamSource.SOULSEEK -> SOULSEEK_RESOLVE_TIMEOUT_MS
    }

    private fun SoulseekSearchItem.toRemoteTrack(): RemoteTrack {
        val displayName = fileName
            .substringAfterLast('\\')
            .substringAfterLast('/')
            .cleanSoulseekDisplayName()
            .ifBlank { fileName }
        val details = buildList {
            add(username)
            bitrateKbps?.let { add("$it kbps") }
            if (sizeBytes > 0) add(sizeBytes.formatBytes())
            if (freeUploadSlot) add("free slot")
        }.joinToString(" · ")
        val stableId = "soulseek:$username:$fileName:$sizeBytes"
        return RemoteTrack(
            sourceId = stableId,
            sourceUrl = stableId,
            title = displayName.unescapeHtml(),
            artist = details.ifBlank { username }.unescapeHtml(),
            durationMs = durationSeconds?.toLong()?.times(1000) ?: 0L,
            backend = StreamSource.SOULSEEK,
            soulseekItem = this,
        )
    }

    private fun Long.formatBytes(): String {
        val kb = this / 1024
        if (kb < 1024) return "$kb KB"
        val mb = kb / 1024
        if (mb < 1024) return "$mb MB"
        return "${mb / 1024} GB"
    }

    private fun String.cleanSoulseekDisplayName(): String {
        val normalizedUnderscores = if (' ' !in this && count { it == '_' } > 2) {
            replace('_', ' ')
        } else {
            this
        }
        return normalizedUnderscores
            .replaceFirst(SOULSEEK_DISC_TRACK_PREFIX_REGEX, "")
            .replaceFirst(SOULSEEK_TRACK_PREFIX_REGEX, "")
            .replace(WHITESPACE_REGEX, " ")
            .trim()
    }

    private companion object {
        const val TAG = "StreamingRepository"
        const val SEARCH_BACKEND_TIMEOUT_MS = 10_000L
        const val ARTIST_SEARCH_TIMEOUT_MS = 8_000L
        const val SOULSEEK_SEARCH_BACKEND_TIMEOUT_MS = 16_000L
        const val NEWPIPE_RESOLVE_TIMEOUT_MS = 12_000L
        const val YT_DLP_RESOLVE_TIMEOUT_MS = 30_000L
        const val SOULSEEK_RESOLVE_TIMEOUT_MS = 1L
        const val CACHE_EXPIRY_MARGIN_MS = 60_000L
        const val SEARCH_CACHE_CAP = 20
        val SOULSEEK_DISC_TRACK_PREFIX_REGEX = Regex("""^\s*\d{1,2}\s*-\s*\d{1,2}\s*""")
        val SOULSEEK_TRACK_PREFIX_REGEX = Regex("""^\s*\d{1,2}\s*(?:[.-]\s*)+""")
        val WHITESPACE_REGEX = Regex("""\s+""")
    }
}

internal fun applyStrictYouTubeSearch(
    query: String,
    tracks: List<RemoteTrack>,
    enabled: Boolean,
): List<RemoteTrack> {
    if (!enabled) return tracks
    val requiredTokens = SEARCH_TOKEN_REGEX.findAll(query.lowercase())
        .map { it.value }
        .toSet()
    if (requiredTokens.isEmpty()) return tracks

    var youtubeIndex = 0
    return tracks.filter { track ->
        if (track.backend == StreamSource.SOULSEEK) return@filter true
        youtubeIndex++
        if (youtubeIndex <= STRICT_SEARCH_FREE_RESULTS) return@filter true
        val resultTokens = SEARCH_TOKEN_REGEX.findAll(
            "${track.title} ${track.artist.orEmpty()}".lowercase(),
        ).map { it.value }.toSet()
        requiredTokens.all(resultTokens::contains)
    }
}

private const val STRICT_SEARCH_FREE_RESULTS = 3
private val SEARCH_TOKEN_REGEX = Regex("[\\p{L}\\p{N}]+")
