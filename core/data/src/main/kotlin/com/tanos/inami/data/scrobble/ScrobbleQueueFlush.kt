package com.tanos.inami.data.scrobble

import com.tanos.inami.data.internal.PendingScrobble
import com.tanos.inami.model.Scrobble
import kotlinx.coroutines.delay

internal sealed interface ScrobbleSendOutcome {
    data object Accepted : ScrobbleSendOutcome
    data object Ignored : ScrobbleSendOutcome

    /** Network trouble or a temporary refusal: keep it queued and try later. */
    data class Retry(val error: Throwable) : ScrobbleSendOutcome

    /** Last.fm will never take it as sent; drop it. */
    data class Rejected(val error: Throwable) : ScrobbleSendOutcome
}

internal data class ScrobbleFlushResult(val sent: Int, val error: Throwable?)

/**
 * Sends a queue oldest first in batches. A retryable failure stops the run and leaves the rest queued; a batch
 * Last.fm refuses outright is resent one by one so a single bad entry cannot take the others down with it.
 * Entries are removed from storage as soon as their fate is known, never by clearing the whole queue.
 */
internal class ScrobbleQueueFlush(
    private val sendBatch: suspend (List<Scrobble>) -> ScrobbleSendOutcome,
    private val sendOne: suspend (Scrobble) -> ScrobbleSendOutcome,
    private val remove: (Collection<String>) -> Unit,
    private val onProgress: () -> Unit = {},
    private val batchSize: Int = MAX_BATCH_SIZE,
    private val spacingMs: Long = SPACING_MS,
) {
    suspend fun run(pending: List<PendingScrobble>): ScrobbleFlushResult {
        var sent = 0
        for (batch in pending.sortedBy { it.scrobble.timestampSec }.chunked(batchSize)) {
            when (val outcome = sendBatch(batch.map(PendingScrobble::scrobble))) {
                ScrobbleSendOutcome.Accepted, ScrobbleSendOutcome.Ignored -> {
                    remove(batch.map(PendingScrobble::key))
                    sent += batch.size
                }
                is ScrobbleSendOutcome.Retry -> return ScrobbleFlushResult(sent, outcome.error)
                is ScrobbleSendOutcome.Rejected -> {
                    if (batch.size == 1) {
                        remove(batch.map(PendingScrobble::key))
                    } else {
                        val isolated = sendIndividually(batch)
                        sent += isolated.sent
                        if (isolated.error != null) return ScrobbleFlushResult(sent, isolated.error)
                    }
                }
            }
            onProgress()
            delay(spacingMs)
        }
        return ScrobbleFlushResult(sent, null)
    }

    private suspend fun sendIndividually(batch: List<PendingScrobble>): ScrobbleFlushResult {
        var sent = 0
        for (item in batch) {
            when (val outcome = sendOne(item.scrobble)) {
                ScrobbleSendOutcome.Accepted, ScrobbleSendOutcome.Ignored -> {
                    remove(listOf(item.key))
                    sent++
                }
                is ScrobbleSendOutcome.Rejected -> remove(listOf(item.key))
                is ScrobbleSendOutcome.Retry -> return ScrobbleFlushResult(sent, outcome.error)
            }
            delay(spacingMs)
        }
        return ScrobbleFlushResult(sent, null)
    }

    companion object {
        /** Last.fm's limit for one track.scrobble call. */
        const val MAX_BATCH_SIZE = 50
        private const val SPACING_MS = 250L
    }
}
