package com.tanos.inami.playback.controller

import androidx.media3.common.PlaybackException
import androidx.media3.datasource.HttpDataSource

internal fun Throwable.userFacingMessage(): String {
    val details = buildList {
        if (this@userFacingMessage is PlaybackException) add(errorCodeName)
        var current: Throwable? = this@userFacingMessage
        while (current != null) {
            if (current is HttpDataSource.InvalidResponseCodeException) {
                add("HTTP ${current.responseCode}")
            }
            current.message?.takeIf(String::isNotBlank)?.let(::add)
            current = current.cause
        }
    }
    return details.distinct().joinToString(": ").ifBlank { javaClass.simpleName }
}

internal fun Throwable.httpStatusCode(): Int? {
    var current: Throwable? = this
    while (current != null) {
        if (current is HttpDataSource.InvalidResponseCodeException) return current.responseCode
        current = current.cause
    }
    return null
}
