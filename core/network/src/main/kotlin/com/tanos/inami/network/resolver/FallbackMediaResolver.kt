package com.tanos.inami.network.resolver

import android.util.Log
import com.tanos.inami.common.ProviderFailureMapper
import com.tanos.inami.common.ProviderResult
import com.tanos.inami.model.RemoteTrack
import com.tanos.inami.model.ResolveError
import com.tanos.inami.model.StreamResult
import com.tanos.inami.model.StreamSource
import com.tanos.inami.network.StreamExtractor
import com.tanos.inami.network.health.ProviderCircuitOpenException
import com.tanos.inami.network.health.ProviderHealthRegistry
import kotlinx.coroutines.CancellationException
import javax.inject.Inject
import javax.inject.Named

class FallbackMediaResolver @Inject constructor(
    @Named("ytDlp") private val ytDlp: StreamExtractor,
    @Named("newPipe") private val newPipe: StreamExtractor,
    private val breaker: CircuitBreaker,
    private val healthRegistry: ProviderHealthRegistry = ProviderHealthRegistry(),
) {

    suspend fun search(query: String, limit: Int = 30): List<RemoteTrack> =
        monitoredCall(NEWPIPE_PROVIDER, "search") { newPipe.search(query, limit) }
            .getOrElse { primaryError ->
                Log.w(TAG, "NewPipe search failed -> yt-dlp fallback", primaryError)
                monitoredCall(YT_DLP_PROVIDER, "search") { ytDlp.search(query, limit) }
                    .getOrElse { fallbackError ->
                        Log.w(TAG, "yt-dlp search also failed", fallbackError)
                        emptyList()
                    }
            }

    suspend fun resolve(track: RemoteTrack): Result<StreamResult> {
        if (!breaker.isOpen()) {
            monitoredCall(YT_DLP_PROVIDER, "resolve") { ytDlp.resolve(track) }
                .onSuccess {
                    breaker.recordSuccess()
                    return Result.success(it)
                }
                .onFailure { error ->
                    breaker.recordFailure()
                    if (!error.isRetryableResolverFailure(StreamSource.YT_DLP)) {
                        return Result.failure(ResolveException(error.toResolveError(StreamSource.YT_DLP), error))
                    }
                    Log.w(TAG, "yt-dlp resolve failed -> NewPipe fallback", error)
                }
        } else {
            Log.d(TAG, "circuit breaker OPEN -> skipping yt-dlp, using NewPipe")
        }

        return monitoredCall(NEWPIPE_PROVIDER, "resolve") { newPipe.resolve(track) }
            .map { Result.success(it) }
            .getOrElse { newPipeError ->
                Log.w(TAG, "all backends exhausted for ${track.sourceId}", newPipeError)
                Result.failure(ResolveException(ResolveError.AllBackendsExhausted, newPipeError))
            }
    }

    private suspend fun <T> monitoredCall(
        provider: String,
        operation: String,
        block: suspend () -> T,
    ): Result<T> {
        val permit = healthRegistry.requestPermit(provider)
        if (!permit.allowed) {
            return Result.failure(ProviderCircuitOpenException(provider, permit.snapshot.cooldownUntilMillis))
        }
        val startedAtNanos = System.nanoTime()
        return resolverCall(block).also { result ->
            result.onSuccess {
                healthRegistry.recordSuccess(provider, elapsedMillis(startedAtNanos))
            }.onFailure { error ->
                val failure = ProviderFailureMapper.fromThrowable(provider, operation, error)
                if (failure is ProviderResult.Failure) {
                    healthRegistry.recordFailure(provider, failure.details, elapsedMillis(startedAtNanos))
                }
            }
        }
    }

    private fun elapsedMillis(startedAtNanos: Long): Long =
        (System.nanoTime() - startedAtNanos).coerceAtLeast(0L) / 1_000_000L

    private suspend fun <T> resolverCall(block: suspend () -> T): Result<T> = try {
        Result.success(block())
    } catch (cancel: CancellationException) {
        throw cancel
    } catch (error: Throwable) {
        Result.failure(error)
    }

    private companion object {
        const val TAG = "FallbackMediaResolver"
        const val YT_DLP_PROVIDER = "yt-dlp"
        const val NEWPIPE_PROVIDER = "NewPipe"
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

internal fun Throwable.isRetryableResolverFailure(backend: StreamSource): Boolean =
    when (val resolved = toResolveError(backend)) {
        ResolveError.Network -> true
        is ResolveError.ExtractorFailed -> {
            val detail = resolved.cause.message.orEmpty()
            resolved.cause !is IllegalArgumentException &&
                resolved.cause !is SecurityException &&
                PERMANENT_RESOLVE_MARKERS.none { marker -> detail.contains(marker, ignoreCase = true) }
        }
        ResolveError.NoAudioStream,
        ResolveError.AllBackendsExhausted,
        ResolveError.UnsupportedProtectedStream,
        -> false
    }

private val PERMANENT_RESOLVE_MARKERS = listOf(
    "unsupported url",
    "unsupported media",
    "video unavailable",
    "private video",
    "has been removed",
    "no audio",
    "drm protected",
    "sign in to confirm",
)
