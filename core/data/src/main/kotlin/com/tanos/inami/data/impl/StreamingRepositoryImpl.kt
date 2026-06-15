package com.tanos.inami.data.impl

import android.util.Log
import com.tanos.inami.common.Dispatcher
import com.tanos.inami.common.InamiDispatcher
import com.tanos.inami.common.InamiResult
import com.tanos.inami.data.SettingsRepository
import com.tanos.inami.data.StreamingRepository
import com.tanos.inami.data.internal.CircuitBreaker
import com.tanos.inami.model.MediaItemSpec
import com.tanos.inami.model.RemoteTrack
import com.tanos.inami.model.SongSource
import com.tanos.inami.model.StreamResult
import com.tanos.inami.model.StreamSource
import com.tanos.inami.network.StreamExtractor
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
    private val settingsRepository: SettingsRepository,
    @Dispatcher(InamiDispatcher.IO) private val ioDispatcher: CoroutineDispatcher,
) : StreamingRepository {

    private val resolveCircuitBreaker = CircuitBreaker()
    private val streamCache = ConcurrentHashMap<String, StreamResult>()

    private val resolveOrder: List<StreamExtractor>
        get() = extractors.sortedBy { ext ->
            when (ext.backend) {
                StreamSource.NEWPIPE -> 0
                StreamSource.YT_DLP -> 1
            }
        }

    private val searchOrder: List<StreamExtractor>
        get() = extractors.filter { it.backend == StreamSource.NEWPIPE }

    override fun search(query: String, limit: Int): Flow<InamiResult<List<RemoteTrack>>> = flow {
        emit(InamiResult.Loading)
        if (query.isBlank()) {
            emit(InamiResult.Success(emptyList()))
            return@flow
        }
        if (!settingsRepository.observeSettings().first().streamingEnabled) {
            emit(InamiResult.Error(IllegalStateException("Enable the YouTube engine in Settings > Providers to search online.")))
            return@flow
        }
        if (searchOrder.isEmpty()) {
            // TODO: no extractor wired (needs youtubedl-android init / NewPipe Downloader).
            emit(InamiResult.Error(IllegalStateException("No streaming backend configured")))
            return@flow
        }
        var lastError: Throwable? = null
        for (extractor in searchOrder) {
            val result = runCatching {
                withTimeout(SEARCH_BACKEND_TIMEOUT_MS) { extractor.search(query, limit) }
            }
            result.onSuccess { hits ->
                Log.i(TAG, "${extractor.backend} search returned ${hits.size} results for \"$query\"")
                emit(InamiResult.Success(hits))
                return@flow
            }.onFailure {
                Log.w(TAG, "${extractor.backend} search failed for \"$query\"", it)
                lastError = it
            }
        }
        emit(InamiResult.Error(lastError ?: IllegalStateException("All search backends exhausted")))
    }.flowOn(ioDispatcher)

    override suspend fun resolve(track: RemoteTrack): InamiResult<StreamResult> =
        withContext(ioDispatcher) {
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
    }

    private companion object {
        const val TAG = "StreamingRepository"
        const val SEARCH_BACKEND_TIMEOUT_MS = 10_000L
        const val NEWPIPE_RESOLVE_TIMEOUT_MS = 12_000L
        const val YT_DLP_RESOLVE_TIMEOUT_MS = 30_000L
        const val CACHE_EXPIRY_MARGIN_MS = 60_000L
    }
}
