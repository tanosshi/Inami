package com.tanos.inami.network.resolver

import com.tanos.inami.model.ResolveError
import com.tanos.inami.model.StreamSource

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
