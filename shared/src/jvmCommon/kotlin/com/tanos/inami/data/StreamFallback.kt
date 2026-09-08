package com.tanos.inami.data

import kotlinx.coroutines.CancellationException

internal fun Throwable.extractionDetails(): String =
    generateSequence(this) { it.cause }.take(6)
        .joinToString(": ") { it.message ?: it.javaClass.simpleName }

internal suspend fun <T> resolveWithFallback(
    primary: suspend () -> T,
    fallbackAvailable: () -> Boolean,
    fallback: suspend () -> T,
): T {
    val first = try {
        return primary()
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (error: Exception) {
        error
    }
    if (!fallbackAvailable()) {
        throw IllegalStateException("NewPipe: ${first.extractionDetails()}. Install or update yt-dlp in Settings to try the fallback.", first)
    }
    try {
        return fallback()
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (error: Exception) {
        throw IllegalStateException("NewPipe: ${first.extractionDetails()}; yt-dlp: ${error.extractionDetails()}", error)
            .also { it.addSuppressed(first) }
    }
}
