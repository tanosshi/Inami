package com.tanos.inami.data.impl

import com.tanos.inami.common.LocalBackend
import android.util.Log
import com.tanos.inami.common.Dispatcher
import com.tanos.inami.common.InamiDispatcher
import com.tanos.inami.common.InamiResult
import com.tanos.inami.common.unescapeHtml
import com.tanos.inami.data.LyricsRepository
import com.tanos.inami.data.SettingsRepository
import com.tanos.inami.data.SoulseekRepository
import com.tanos.inami.data.StreamingRepository
import com.tanos.inami.data.internal.CircuitBreaker
import com.tanos.inami.data.internal.ItunesLookup
import com.tanos.inami.model.MediaItemSpec
import com.tanos.inami.model.RemoteArtist
import com.tanos.inami.model.RemoteTrack
import com.tanos.inami.model.ResolveError
import com.tanos.inami.model.SongSource
import com.tanos.inami.model.SoulseekSearchItem
import com.tanos.inami.model.StreamResult
import com.tanos.inami.model.StreamSource
import com.tanos.inami.network.ArtistSearchService
import com.tanos.inami.network.StreamExtractor
import com.tanos.inami.network.resolver.ResolveException
import com.tanos.inami.common.ApplicationScope
import dagger.Lazy
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.supervisorScope
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import java.util.Collections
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
    @param:LocalBackend private val lyricsRepository: Lazy<LyricsRepository>,
    @ApplicationScope private val applicationScope: CoroutineScope,
    @Dispatcher(InamiDispatcher.IO) private val ioDispatcher: CoroutineDispatcher,
) : StreamingRepository {

    private val resolveCircuitBreaker = CircuitBreaker()
    private val streamCache = java.util.Collections.synchronizedMap(object : LinkedHashMap<String, StreamResult>(
        STREAM_CACHE_CAP,
        0.75f,
        true,
    ) {
        override fun removeEldestEntry(eldest: Map.Entry<String, StreamResult>): Boolean =
            size > STREAM_CACHE_CAP
    })

    private val searchCache = object : LinkedHashMap<String, List<RemoteTrack>>(
        SEARCH_CACHE_CAP,
        0.75f,
        true,
    ) {
        override fun removeEldestEntry(eldest: Map.Entry<String, List<RemoteTrack>>): Boolean =
            size > SEARCH_CACHE_CAP
    }

    private fun searchCacheKey(
        query: String,
        limit: Int,
        strict: Boolean,
        musicOnly: Boolean,
        sources: Set<StreamSource>,
    ): String =
        "${query.trim().lowercase()}#$limit#strict=$strict#musicOnly=$musicOnly#sources=${sources.sortedBy { it.name }}"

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
                StreamSource.SOUNDCLOUD -> 1
                StreamSource.YT_DLP -> 2
                StreamSource.SOULSEEK -> 3
            }
        }
    }

    private val searchOrder: List<StreamExtractor> by lazy {
        extractors.filter { it.backend == StreamSource.NEWPIPE || it.backend == StreamSource.SOUNDCLOUD }
    }

    override fun search(query: String, limit: Int): Flow<InamiResult<List<RemoteTrack>>> = channelFlow {
        send(InamiResult.Loading)
        if (query.isBlank()) {
            send(InamiResult.Success(emptyList()))
            return@channelFlow
        }
        val settings = settingsRepository.observeSettings().first()
        val enabledStreamSources = buildSet {
            if (settings.streamingEnabled) add(StreamSource.NEWPIPE)
            if (settings.soundCloudSearchEnabled) add(StreamSource.SOUNDCLOUD)
        }
        val includeSoulseek = settings.soulseekSearchEnabled
        if (enabledStreamSources.isEmpty() && !includeSoulseek) {
            send(InamiResult.Success(emptyList()))
            return@channelFlow
        }

        val cacheKey = searchCacheKey(
            query = query,
            limit = limit,
            strict = settings.strictYouTubeSearchEnabled,
            musicOnly = settings.ensureYouTubeMusicResults,
            sources = enabledStreamSources + setOfNotNull(StreamSource.SOULSEEK.takeIf { includeSoulseek }),
        )
        cachedSearch(cacheKey)?.let { cached ->
            send(InamiResult.Success(cached))
            return@channelFlow
        }

        val resultsMap = ConcurrentHashMap<StreamSource, List<RemoteTrack>>()
        var lastError: Throwable? = null

        coroutineScope {
            if (enabledStreamSources.isNotEmpty()) {
                val activeExtractors = searchOrder.filter { it.backend in enabledStreamSources }
                activeExtractors.forEach { extractor ->
                    launch {
                        runCatching {
                            withTimeout(SEARCH_BACKEND_TIMEOUT_MS) { extractor.search(query, limit) }
                        }.onSuccess { hits ->
                            val processed = applyStrictYouTubeSearch(
                                query = query,
                                tracks = hits,
                                enabled = settings.strictYouTubeSearchEnabled,
                            )
                                .filterYouTubeMusicResults(settings.ensureYouTubeMusicResults)
                                .map { track -> track.withNormalizedDisplay() }

                            if (processed.isNotEmpty()) {
                                resultsMap[extractor.backend] = processed
                                send(InamiResult.Success(roundRobinMerge(resultsMap.values.toList(), limit)))
                            }
                        }.onFailure { error ->
                            if (error is CancellationException) throw error
                            Log.w(TAG, "${extractor.backend} search failed", error)
                            lastError = error
                        }
                    }
                }
            }

            if (includeSoulseek) {
                launch {
                    runCatching {
                        withTimeout(SOULSEEK_SEARCH_BACKEND_TIMEOUT_MS) {
                            soulseekRepository.get().demoSearch(query, limit).items.map { it.toRemoteTrack() }
                        }
                    }.onSuccess { hits ->
                        if (hits.isNotEmpty()) {
                            resultsMap[StreamSource.SOULSEEK] = hits
                            send(InamiResult.Success(roundRobinMerge(resultsMap.values.toList(), limit)))
                        }
                    }.onFailure { error ->
                        if (error is CancellationException) throw error
                        Log.w(TAG, "Soulseek search failed", error)
                        lastError = error
                    }
                }
            }
        }

        if (resultsMap.isEmpty()) {
            send(InamiResult.Error(lastError ?: IllegalStateException("All search backends exhausted")))
        } else {
            val final = roundRobinMerge(resultsMap.values.toList(), limit)
            putSearch(cacheKey, final)
            send(InamiResult.Success(final))
        }
    }.flowOn(ioDispatcher)

    override suspend fun canonicalizeArtistName(name: String): String? =
        itunesLookup.canonicalArtist(name)

    private fun RemoteTrack.withNormalizedDisplay(): RemoteTrack {
        val (artist, title) = com.tanos.inami.data.internal.SoulseekMatching.normalizeArtistTitle(
            this.artist.orEmpty(),
            this.title,
        )
        return copy(
            artist = artist.takeIf { it.isNotBlank() } ?: this.artist,
            title = title.takeIf { it.isNotBlank() } ?: this.title,
        )
    }

    override suspend fun cleanTrackMetadata(track: RemoteTrack): RemoteTrack {
        val (artist, title) = com.tanos.inami.data.internal.SoulseekMatching.normalizeArtistTitle(
            track.artist.orEmpty(),
            track.title,
        )
        // Retry with the first credited artist when a multi-artist string ("A & B", "A, B")
        // finds nothing online.
        val verified = itunesLookup.verify(artist, title)
            ?: com.tanos.inami.data.internal.SoulseekMatching.primaryArtist(artist)
                ?.let { primary -> itunesLookup.verify(primary, title) }
        if (verified == null) {
            // Keep the local normalization even when the online lookup fails.
            return track.copy(
                artist = artist.takeIf { it.isNotBlank() } ?: track.artist,
                title = title.takeIf { it.isNotBlank() } ?: track.title,
            )
        }
        val wantsCover = runCatching {
            settingsRepository.observeSettings().first().metadataEnricherOptions
                .any { it.name.startsWith("COVERS_") }
        }.getOrDefault(false)
        return track.copy(
            artist = verified.artist,
            title = verified.title,
            thumbnailUrl = verified.artworkUrl?.takeIf { wantsCover } ?: track.thumbnailUrl,
        )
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
            if (error is CancellationException) throw error
            Log.w(TAG, "Artist search failed for \"$query\"", error)
            emit(InamiResult.Error(error))
        }
    }.flowOn(ioDispatcher)



    override suspend fun resolve(track: RemoteTrack): InamiResult<StreamResult> =
        resolveStream(track, onlyBackend = null)

    private suspend fun resolveStream(
        track: RemoteTrack,
        onlyBackend: StreamSource?,
        forceRefresh: Boolean = false,
    ): InamiResult<StreamResult> =
        withContext(ioDispatcher) {
            if (track.backend == StreamSource.SOULSEEK) {
                return@withContext InamiResult.Error(
                    IllegalStateException("Soulseek results are download-only. Use the download action instead."),
                )
            }
            val settings = settingsRepository.observeSettings().first()
            val providerEnabled = when (track.backend) {
                StreamSource.SOUNDCLOUD -> settings.soundCloudSearchEnabled
                else -> settings.streamingEnabled
            }
            if (!providerEnabled) {
                val provider = if (track.backend == StreamSource.SOUNDCLOUD) "SoundCloud" else "YouTube"
                return@withContext InamiResult.Error(
                    IllegalStateException("Enable $provider in Settings > Providers to stream."),
                )
            }
            if (forceRefresh) {
                streamCache.remove(track.sourceUrl)
            } else {
                streamCache[track.sourceUrl]
                    ?.takeIf { stream ->
                        val expiresAt = stream.expiresAtMillis
                        expiresAt == null || expiresAt > System.currentTimeMillis() + CACHE_EXPIRY_MARGIN_MS
                    }
                    ?.let {
                        Log.i(TAG, "Using cached ${it.backend} stream URL for ${track.sourceId}")
                        return@withContext InamiResult.Success(it)
                    }
            }
            val eligibleBackends = eligibleResolverBackends(track.backend, onlyBackend)
            val ordered = resolveOrder
                .filter { it.backend in eligibleBackends }
                .sortedByDescending { it.backend == track.backend }
            if (ordered.isEmpty()) {
                return@withContext InamiResult.Error(IllegalStateException("No streaming backend configured"))
            }
            resolveFastest(track, ordered)
        }

    override suspend fun resolveToSpec(
        track: RemoteTrack,
        forceRefresh: Boolean,
    ): InamiResult<MediaItemSpec> =
        when (val resolved = resolveStream(track, onlyBackend = null, forceRefresh = forceRefresh)) {
            is InamiResult.Success -> {
                val spec = resolved.data.toSpec(track)
                val songId = spec.id.toLongOrNull() ?: spec.id.hashCode().toLong()
                applicationScope.launch {
                    lyricsRepository.get().load(
                        songId = songId,
                        title = spec.title,
                        artist = spec.artist,
                        album = spec.album,
                    )
                }
                InamiResult.Success(spec)
            }
            is InamiResult.Error -> resolved
            InamiResult.Loading -> InamiResult.Loading
        }

    override suspend fun prefetchToSpec(track: RemoteTrack): InamiResult<MediaItemSpec> =
        when (
            val resolved = resolveStream(
                track,
                onlyBackend = if (track.backend == StreamSource.SOUNDCLOUD) {
                    StreamSource.SOUNDCLOUD
                } else {
                    StreamSource.NEWPIPE
                },
            )
        ) {
            is InamiResult.Success -> InamiResult.Success(resolved.data.toSpec(track))
            is InamiResult.Error -> resolved
            InamiResult.Loading -> InamiResult.Loading
        }

    private fun StreamResult.toSpec(track: RemoteTrack): MediaItemSpec = MediaItemSpec(
        id = track.sourceId,
        uri = url,
        title = track.title,
        artist = track.artist ?: artist ?: "Unknown",
        artworkUri = track.thumbnailUrl,
        source = SongSource.STREAM,
        httpHeaders = httpHeaders,
        mimeType = mimeType,
        deliveryMethod = deliveryMethod,
        sourceUrl = track.sourceUrl,
        sourceBackend = backend.name,
    )

    private suspend fun resolveFastest(
        track: RemoteTrack,
        ordered: List<StreamExtractor>,
    ): InamiResult<StreamResult> {
        val attempts = mutableListOf<String>()
        val available = ordered.filterNot { extractor ->
            resolveCircuitBreaker.isOpen(extractor.backend).also { open ->
                if (open) attempts += "${extractor.backend.name}: skipped because its circuit breaker is open"
            }
        }
        if (available.isEmpty()) {
            return InamiResult.Error(
                IllegalStateException("All stream resolvers are temporarily unavailable. ${attempts.joinToString(" | ")}"),
            )
        }

        // Losing extractors keep running detached on the application scope: yt-dlp is a
        // blocking native process that ignores cancellation, and structured concurrency
        // would make the winner wait for it. Outcomes still feed the circuit breaker and
        // stream cache whenever they eventually land.
        val (winner, failures) = raceFirstSuccess(
            scope = applicationScope,
            tasks = available,
            run = { extractor ->
                withTimeout(extractor.resolveTimeoutMs()) {
                    extractor.resolve(track).requirePlayableUrl()
                }
            },
            onOutcome = { extractor, outcome ->
                outcome
                    .onSuccess { stream ->
                        resolveCircuitBreaker.recordSuccess(extractor.backend)
                        streamCache[track.sourceUrl] = stream
                        Log.i(
                            TAG,
                            "Resolved ${track.sourceId} via ${extractor.backend}: " +
                                "host=${runCatching { java.net.URI(stream.url).host }.getOrNull()} " +
                                "mime=${stream.mimeType} delivery=${stream.deliveryMethod} " +
                                "bitrate=${stream.bitrateKbps} " +
                                "headers=${stream.httpHeaders.keys} expiresAt=${stream.expiresAtMillis}",
                        )
                    }
                    .onFailure { error ->
                        resolveCircuitBreaker.recordFailure(extractor.backend)
                        Log.w(TAG, "${extractor.backend} failed for ${track.sourceId}", error)
                    }
            },
        )
        if (winner != null) return InamiResult.Success(winner)
        val protectedFailure = failures.firstOrNull { (_, error) -> error.isProtectedStreamFailure() }
        if (protectedFailure != null) {
            return InamiResult.Error(
                ResolveException(ResolveError.UnsupportedProtectedStream, protectedFailure.second),
            )
        }
        failures.forEach { (extractor, error) ->
            attempts += "${extractor.backend.name}: ${error.message ?: error.javaClass.simpleName}"
        }
        return InamiResult.Error(
            IllegalStateException(
                "All stream resolvers failed. ${attempts.joinToString(" | ")}",
                failures.lastOrNull()?.second,
            ),
        )
    }

    private fun StreamResult.requirePlayableUrl(): StreamResult {
        val uri = runCatching { java.net.URI(url) }.getOrNull()
        require(
            uri?.host != null &&
                (uri.scheme.equals("http", ignoreCase = true) ||
                    uri.scheme.equals("https", ignoreCase = true)),
        ) {
            "Resolver returned a non-HTTP media URL"
        }
        return this
    }

    private fun Throwable.isProtectedStreamFailure(): Boolean {
        var current: Throwable? = this
        while (current != null) {
            val message = current.message.orEmpty()
            if (
                message.contains("DRM protected", ignoreCase = true) ||
                message.contains("DRM-protected", ignoreCase = true)
            ) {
                return true
            }
            current = current.cause
        }
        return false
    }

    private fun StreamExtractor.resolveTimeoutMs(): Long = when (backend) {
        StreamSource.NEWPIPE, StreamSource.SOUNDCLOUD -> NEWPIPE_RESOLVE_TIMEOUT_MS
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
        const val STREAM_CACHE_CAP = 12
        val SOULSEEK_DISC_TRACK_PREFIX_REGEX = Regex("""^\s*\d{1,2}\s*-\s*\d{1,2}\s*""")
        val SOULSEEK_TRACK_PREFIX_REGEX = Regex("""^\s*\d{1,2}\s*(?:[.-]\s*)+""")
        val WHITESPACE_REGEX = Regex("""\s+""")
    }
}

internal fun <T> roundRobinMerge(groups: List<List<T>>, limit: Int): List<T> {
    if (limit <= 0) return emptyList()
    val result = ArrayList<T>(limit)
    var index = 0
    while (result.size < limit) {
        var added = false
        groups.forEach { group ->
            group.getOrNull(index)?.let { item ->
                if (result.size < limit) result += item
                added = true
            }
        }
        if (!added) break
        index++
    }
    return result
}

internal fun eligibleResolverBackends(
    trackBackend: StreamSource,
    requestedBackend: StreamSource?,
): Set<StreamSource> = requestedBackend?.let(::setOf) ?: when (trackBackend) {
    StreamSource.SOUNDCLOUD -> setOf(StreamSource.SOUNDCLOUD)
    StreamSource.SOULSEEK -> emptySet()
    StreamSource.NEWPIPE, StreamSource.YT_DLP -> setOf(StreamSource.NEWPIPE, StreamSource.YT_DLP)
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
        if (track.backend == StreamSource.SOULSEEK || track.backend == StreamSource.SOUNDCLOUD) return@filter true
        youtubeIndex++
        if (youtubeIndex <= STRICT_SEARCH_FREE_RESULTS) return@filter true
        val resultTokens = SEARCH_TOKEN_REGEX.findAll(
            "${track.title} ${track.artist.orEmpty()}".lowercase(),
        ).map { it.value }.toSet()
        requiredTokens.all(resultTokens::contains)
    }
}

internal fun List<RemoteTrack>.filterYouTubeMusicResults(enabled: Boolean): List<RemoteTrack> {
    if (!enabled) return this
    return filter { track ->
        if (track.backend == StreamSource.SOULSEEK || track.backend == StreamSource.SOUNDCLOUD) return@filter true
        val info = track.youtubeInfo
        val resultType = info?.resultType?.trim()?.lowercase()
        val category = info?.category?.trim()?.lowercase()
        when {
            resultType != null -> resultType == "song"
            category != null -> category == "songs"
            info?.videoId?.isNotBlank() == true -> true
            else -> false
        }
    }
}

private const val STRICT_SEARCH_FREE_RESULTS = 3
private val SEARCH_TOKEN_REGEX = Regex("[\\p{L}\\p{N}]+")

/**
 * Runs every task on [scope] (detached from the caller) and returns as soon as one
 * succeeds, without waiting for tasks that ignore cancellation. Losers are cancelled
 * best-effort; every non-cancellation outcome — including late ones — is reported through [onOutcome].
 */
internal suspend fun <K, V : Any> raceFirstSuccess(
    scope: CoroutineScope,
    tasks: List<K>,
    run: suspend (K) -> V,
    onOutcome: (K, Result<V>) -> Unit = { _, _ -> },
): Pair<V?, List<Pair<K, Throwable>>> {
    val results = Channel<Pair<K, Result<V>>>(tasks.size)
    val jobs = tasks.map { task ->
        scope.launch {
            val outcome = runCatching { run(task) }
            if (outcome.exceptionOrNull() !is CancellationException) {
                runCatching { onOutcome(task, outcome) }
            }
            results.trySend(task to outcome)
        }
    }
    val failures = mutableListOf<Pair<K, Throwable>>()
    repeat(tasks.size) {
        val (task, outcome) = results.receive()
        val value = outcome.getOrNull()
        if (value != null) {
            jobs.forEach { it.cancel() }
            return value to failures
        }
        outcome.exceptionOrNull()?.let { failures += task to it }
    }
    return null to failures
}
