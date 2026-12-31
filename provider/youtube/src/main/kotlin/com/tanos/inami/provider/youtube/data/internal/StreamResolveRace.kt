package com.tanos.inami.provider.youtube.data.internal

import com.tanos.inami.model.StreamSource
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.async
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

internal enum class ResolveLane(
    val backend: StreamSource,
    val label: String,
    val typicalLatencyMs: Long,
    val timeoutMs: Long,
) {
    DIRECT(StreamSource.NEWPIPE, "YouTube client", typicalLatencyMs = 600L, timeoutMs = 4_000L),
    NEWPIPE(StreamSource.NEWPIPE, "NewPipe", typicalLatencyMs = 1_500L, timeoutMs = 6_000L),
    SC_DIRECT(StreamSource.SOUNDCLOUD, "SoundCloud", typicalLatencyMs = 900L, timeoutMs = 4_000L),
    SC_NEWPIPE(StreamSource.SOUNDCLOUD, "SoundCloud (NewPipe)", typicalLatencyMs = 1_500L, timeoutMs = 6_000L),

    YT_DLP(StreamSource.YT_DLP, "yt-dlp", typicalLatencyMs = 6_000L, timeoutMs = 12_000L),
}

internal data class HedgedTask<K>(val key: K, val startAfterMs: Long)

internal class SharedCalls<K : Any, V>(private val scope: CoroutineScope) {
    private class Call<V>(val deferred: Deferred<V>) {
        var waiters = 0
    }

    private val calls = HashMap<K, Call<V>>()

    suspend fun join(key: K, block: suspend () -> V): V {
        val call = synchronized(calls) {
            calls.getOrPut(key) { Call(scope.async(start = CoroutineStart.LAZY) { block() }) }.also { it.waiters++ }
        }
        call.deferred.start()
        try {
            return call.deferred.await()
        } finally {
            synchronized(calls) {
                call.waiters--
                if (call.waiters == 0) {
                    if (calls[key] === call) calls.remove(key)
                    call.deferred.cancel()
                }
            }
        }
    }
}

internal class ResolveLaneHealth(
    private val failureThreshold: Int = 3,
    private val openDurationMs: Long = 5 * 60_000L,
    private val demotedForMs: Long = 10 * 60_000L,
    private val now: () -> Long = System::currentTimeMillis,
) {
    private data class Stats(
        val consecutiveFailures: Int = 0,
        val lastFailureAtMs: Long = 0L,
        val openUntilMs: Long = 0L,
        val latencyMs: Double? = null,
    )

    private val stats = ConcurrentHashMap<ResolveLane, Stats>()

    fun reset() = stats.clear()

    fun isOpen(lane: ResolveLane): Boolean = (stats[lane]?.openUntilMs ?: 0L) > now()

    fun recordSuccess(lane: ResolveLane, latencyMs: Long) {
        stats.compute(lane) { _, current ->
            val previous = current?.latencyMs
            Stats(latencyMs = previous?.let { it + LATENCY_WEIGHT * (latencyMs - it) } ?: latencyMs.toDouble())
        }
    }

    fun recordFailure(lane: ResolveLane) {
        stats.compute(lane) { _, current ->
            val failures = (current?.consecutiveFailures ?: 0) + 1
            val at = now()
            Stats(
                consecutiveFailures = failures,
                lastFailureAtMs = at,
                openUntilMs = if (failures >= failureThreshold) at + openDurationMs else current?.openUntilMs ?: 0L,
                latencyMs = current?.latencyMs,
            )
        }
    }

    fun schedule(lanes: List<ResolveLane>): List<HedgedTask<ResolveLane>> {
        val usable = lanes.filterNot(::isOpen).ifEmpty { lanes }
        var startAfterMs = 0L
        return usable.sortedBy(::isDemoted).map { lane ->
            HedgedTask(lane, startAfterMs).also { startAfterMs += hedgeAfterMs(lane) }
        }
    }

    fun scheduleEndMs(schedule: List<HedgedTask<ResolveLane>>): Long =
        schedule.lastOrNull()?.let { it.startAfterMs + hedgeAfterMs(it.key) } ?: 0L

    private fun hedgeAfterMs(lane: ResolveLane): Long {
        if (isDemoted(lane)) return MIN_HEDGE_MS
        val expected = stats[lane]?.latencyMs ?: lane.typicalLatencyMs.toDouble()
        return (expected * HEDGE_FACTOR).toLong().coerceIn(MIN_HEDGE_MS, MAX_HEDGE_MS)
    }

    private fun isDemoted(lane: ResolveLane): Boolean {
        val current = stats[lane] ?: return false
        return current.consecutiveFailures > 0 && now() - current.lastFailureAtMs < demotedForMs
    }

    private companion object {
        const val LATENCY_WEIGHT = 0.3
        const val HEDGE_FACTOR = 1.5
        const val MIN_HEDGE_MS = 300L
        const val MAX_HEDGE_MS = 2_500L
    }
}

internal suspend fun <K, V : Any> raceHedged(
    scope: CoroutineScope,
    tasks: List<HedgedTask<K>>,
    run: suspend (K) -> V,
    onOutcome: (K, Result<V>) -> Unit = { _, _ -> },
): Pair<V?, List<Pair<K, Throwable>>> {
    if (tasks.isEmpty()) return null to emptyList()
    val results = Channel<Pair<K, Result<V>>>(tasks.size)
    val started = List(tasks.size) { AtomicBoolean(false) }
    val gates = List(tasks.size) { CompletableDeferred<Unit>() }
    val jobs = tasks.mapIndexed { index, task ->
        scope.launch {
            val outcome = try {
                if (task.startAfterMs > 0L) withTimeoutOrNull(task.startAfterMs) { gates[index].await() }
                started[index].set(true)
                Result.success(run(task.key))
            } catch (error: Throwable) {
                Result.failure(error)
            }
            val error = outcome.exceptionOrNull()
            // A task's own timeout is a failure of that task; any other cancellation means it lost or was abandoned.
            if (error !is CancellationException || error is TimeoutCancellationException) {
                runCatching { onOutcome(task.key, outcome) }
            }
            results.trySend(task.key to outcome)
        }
    }
    val failures = mutableListOf<Pair<K, Throwable>>()
    try {
        repeat(tasks.size) {
            val (key, outcome) = results.receive()
            outcome.getOrNull()?.let { return it to failures }
            outcome.exceptionOrNull()?.let { failures += key to it }
            val next = started.indexOfFirst { it.compareAndSet(false, true) }
            if (next >= 0) gates[next].complete(Unit)
        }
    } finally {
        jobs.forEach { it.cancel() }
    }
    return null to failures
}
