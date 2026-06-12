package com.tanos.inami.network.resolver

import android.util.Log
import com.tanos.inami.model.RemoteTrack
import com.tanos.inami.model.ResolveError
import com.tanos.inami.model.StreamResult
import com.tanos.inami.model.StreamSource
import com.tanos.inami.network.StreamExtractor
import javax.inject.Inject
import javax.inject.Named

class FallbackMediaResolver @Inject constructor(
    @Named("ytDlp") private val ytDlp: StreamExtractor,
    @Named("newPipe") private val newPipe: StreamExtractor,
    private val breaker: CircuitBreaker,
) {

    suspend fun search(query: String, limit: Int = 30): List<RemoteTrack> =
        runCatching { newPipe.search(query, limit) }
            .getOrElse { primaryError ->
                Log.w(TAG, "NewPipe search failed -> yt-dlp fallback", primaryError)
                runCatching { ytDlp.search(query, limit) }
                    .getOrElse { fallbackError ->
                        Log.w(TAG, "yt-dlp search also failed", fallbackError)
                        emptyList()
                    }
            }

    suspend fun resolve(track: RemoteTrack): Result<StreamResult> {
        if (!breaker.isOpen()) {
            runCatching { ytDlp.resolve(track) }
                .onSuccess {
                    breaker.recordSuccess()
                    return Result.success(it)
                }
                .onFailure {
                    breaker.recordFailure()
                    Log.w(TAG, "yt-dlp resolve failed -> NewPipe fallback", it)
                }
        } else {
            Log.d(TAG, "circuit breaker OPEN -> skipping yt-dlp, using NewPipe")
        }

        return runCatching { newPipe.resolve(track) }
            .map { Result.success(it) }
            .getOrElse { newPipeError ->
                Log.w(TAG, "all backends exhausted for ${track.sourceId}", newPipeError)
                Result.failure(ResolveException(ResolveError.AllBackendsExhausted, newPipeError))
            }
    }

    private companion object {
        const val TAG = "FallbackMediaResolver"
    }
}

class ResolveException(
    val error: ResolveError,
    cause: Throwable? = null,
) : Exception(error.toString(), cause)

fun Throwable.toResolveError(backend: StreamSource): ResolveError = when {
    this is ResolveException -> error
    this is java.io.IOException -> ResolveError.Network
    message?.contains("no audio", ignoreCase = true) == true -> ResolveError.NoAudioStream
    else -> ResolveError.ExtractorFailed(backend, this)
}
