package com.tanos.inami.data.impl

import com.tanos.inami.common.Dispatcher
import com.tanos.inami.common.InamiDispatcher
import com.tanos.inami.common.InamiResult
import com.tanos.inami.data.StreamingRepository
import com.tanos.inami.data.internal.CircuitBreaker
import com.tanos.inami.model.MediaItemSpec
import com.tanos.inami.model.RemoteTrack
import com.tanos.inami.model.SongSource
import com.tanos.inami.model.StreamResult
import com.tanos.inami.model.StreamSource
import com.tanos.inami.network.StreamExtractor
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
internal class StreamingRepositoryImpl @Inject constructor(
    private val extractors: Set<@JvmSuppressWildcards StreamExtractor>,
    @Dispatcher(InamiDispatcher.IO) private val ioDispatcher: CoroutineDispatcher,
) : StreamingRepository {

    private val circuitBreaker = CircuitBreaker()

    private val resolveOrder: List<StreamExtractor>
        get() = extractors.sortedBy { ext ->
            when (ext.backend) {
                StreamSource.NEWPIPE -> 0
                StreamSource.YT_DLP -> 1
            }
        }

    private val searchOrder: List<StreamExtractor>
        get() = extractors.sortedBy { ext ->
            when (ext.backend) {
                StreamSource.NEWPIPE -> 0
                StreamSource.YT_DLP -> 1
            }
        }

    override fun search(query: String, limit: Int): Flow<InamiResult<List<RemoteTrack>>> = flow {
        emit(InamiResult.Loading)
        if (query.isBlank()) {
            emit(InamiResult.Success(emptyList()))
            return@flow
        }
        if (searchOrder.isEmpty()) {
            // TODO: no extractor wired (needs youtubedl-android init / NewPipe Downloader).
            emit(InamiResult.Error(IllegalStateException("No streaming backend configured")))
            return@flow
        }
        var lastError: Throwable? = null
        for (extractor in searchOrder) {
            if (circuitBreaker.isOpen(extractor.backend)) continue
            val result = runCatching {
                withTimeout(SEARCH_BACKEND_TIMEOUT_MS) { extractor.search(query, limit) }
            }
            result.onSuccess { hits ->
                circuitBreaker.recordSuccess(extractor.backend)
                emit(InamiResult.Success(hits))
                return@flow
            }.onFailure {
                circuitBreaker.recordFailure(extractor.backend)
                lastError = it
            }
        }
        emit(InamiResult.Error(lastError ?: IllegalStateException("All search backends exhausted")))
    }.flowOn(ioDispatcher)

    override suspend fun resolve(track: RemoteTrack): InamiResult<StreamResult> =
        withContext(ioDispatcher) {
            if (resolveOrder.isEmpty()) {
                return@withContext InamiResult.Error(IllegalStateException("No streaming backend configured"))
            }
            var lastError: Throwable? = null
            val ordered = resolveOrder.sortedByDescending { it.backend == track.backend }
            for (extractor in ordered) {
                if (circuitBreaker.isOpen(extractor.backend)) continue
                runCatching { extractor.resolve(track) }
                    .onSuccess {
                        circuitBreaker.recordSuccess(extractor.backend)
                        return@withContext InamiResult.Success(it)
                    }
                    .onFailure {
                        circuitBreaker.recordFailure(extractor.backend)
                        lastError = it
                    }
            }
            InamiResult.Error(lastError ?: IllegalStateException("All resolve backends exhausted"))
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
        sourceBackend = track.backend.name,
    )

    private companion object {
        const val SEARCH_BACKEND_TIMEOUT_MS = 20_000L
    }
}
