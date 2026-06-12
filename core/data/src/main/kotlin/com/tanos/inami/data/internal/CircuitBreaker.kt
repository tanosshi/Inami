package com.tanos.inami.data.internal

import com.tanos.inami.model.StreamSource
import java.util.concurrent.ConcurrentHashMap

internal class CircuitBreaker(
    private val failureThreshold: Int = 3,
    private val openDurationMs: Long = 5 * 60_000L,
    private val now: () -> Long = { System.currentTimeMillis() },
) {
    private data class State(val consecutiveFailures: Int = 0, val openUntilMs: Long = 0L)

    private val states = ConcurrentHashMap<StreamSource, State>()

    fun isOpen(backend: StreamSource): Boolean =
        (states[backend]?.openUntilMs ?: 0L) > now()

    fun recordSuccess(backend: StreamSource) {
        states[backend] = State()
    }

    fun recordFailure(backend: StreamSource) {
        val current = states[backend] ?: State()
        val failures = current.consecutiveFailures + 1
        states[backend] = if (failures >= failureThreshold) {
            State(consecutiveFailures = failures, openUntilMs = now() + openDurationMs)
        } else {
            State(consecutiveFailures = failures)
        }
    }
}
