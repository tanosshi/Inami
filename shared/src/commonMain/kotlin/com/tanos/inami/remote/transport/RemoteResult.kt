package com.tanos.inami.remote.transport

import com.tanos.inami.remote.protocol.RemoteErrorCode
import com.tanos.inami.remote.protocol.RemoteProtocolCompatibility

/**
 * Outcome of one Remote call. Failures carry a protocol error code only: never raw exception text,
 * response bodies, URLs or credentials (FOCUS §82-83, §119). The UI maps codes to plain messages.
 */
sealed interface RemoteResult<out T> {
    data class Success<out T>(val value: T) : RemoteResult<T>

    data class Failure(
        val code: RemoteErrorCode,
        val httpStatus: Int? = null,
        val retryable: Boolean = false,
        /** For PROTOCOL_UNSUPPORTED: which device must update, or null when that is unknown. */
        val compatibility: RemoteProtocolCompatibility? = null,
    ) : RemoteResult<Nothing>
}

inline fun <T, R> RemoteResult<T>.map(transform: (T) -> R): RemoteResult<R> = when (this) {
    is RemoteResult.Success -> RemoteResult.Success(transform(value))
    is RemoteResult.Failure -> this
}

fun <T> RemoteResult<T>.getOrNull(): T? = (this as? RemoteResult.Success)?.value

fun <T> RemoteResult<T>.failureCode(): RemoteErrorCode? = (this as? RemoteResult.Failure)?.code
