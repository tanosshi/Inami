package com.tanos.inami.data.impl

import com.tanos.inami.data.EnrichedComment
import com.tanos.inami.data.metadata.CommentsFetchException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import java.util.concurrent.ConcurrentHashMap

/**
 * Runs one network comment fetch per request key at a time, in the app scope so a joiner never loses
 * the result when the caller that started it leaves, and remembers keys that found nothing for a while.
 */
internal class CommentFetchCoalescer<K : Any>(
    private val scope: CoroutineScope,
    private val dispatcher: CoroutineDispatcher,
    private val emptyTtlMs: Long = EMPTY_RESULT_TTL_MS,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    private class Flight {
        val partial = MutableStateFlow<List<EnrichedComment>>(emptyList())
        val result = CompletableDeferred<List<EnrichedComment>>()
    }

    private val flights = ConcurrentHashMap<K, Flight>()
    private val emptyUntil = ConcurrentHashMap<K, Long>()

    suspend fun fetch(
        key: K,
        forceRefresh: Boolean,
        onPartial: (suspend (List<EnrichedComment>) -> Unit)?,
        block: suspend (publish: (List<EnrichedComment>) -> Unit) -> List<EnrichedComment>,
    ): List<EnrichedComment> {
        if (forceRefresh) {
            emptyUntil.remove(key)
        } else {
            emptyUntil[key]?.let { until ->
                if (clock() < until) throw CommentsFetchException(NO_COMMENTS)
                emptyUntil.remove(key, until)
            }
        }
        val created = Flight()
        val flight = flights.putIfAbsent(key, created) ?: created.also { start(key, it, block) }
        return coroutineScope {
            val relay = onPartial?.let { callback ->
                launch { flight.partial.collect { if (it.isNotEmpty()) callback(it) } }
            }
            try {
                flight.result.await()
            } finally {
                relay?.cancel()
            }
        }
    }

    private fun start(
        key: K,
        flight: Flight,
        block: suspend (publish: (List<EnrichedComment>) -> Unit) -> List<EnrichedComment>,
    ) {
        scope.launch(dispatcher) {
            try {
                flight.result.complete(block { flight.partial.value = it })
            } catch (error: Throwable) {
                if (error is CommentsFetchException) rememberEmpty(key)
                flight.result.completeExceptionally(error)
            } finally {
                flights.remove(key, flight)
            }
        }
    }

    private fun rememberEmpty(key: K) {
        val now = clock()
        if (emptyUntil.size >= MAX_EMPTY_KEYS) {
            emptyUntil.entries.removeIf { it.value <= now }
            if (emptyUntil.size >= MAX_EMPTY_KEYS) emptyUntil.clear()
        }
        emptyUntil[key] = now + emptyTtlMs
    }

    private companion object {
        const val EMPTY_RESULT_TTL_MS = 30 * 60 * 1000L
        const val MAX_EMPTY_KEYS = 512
        const val NO_COMMENTS = "The selected comment sources returned no comments"
    }
}
