package com.tanos.inami.provider.youtube.network.resolver

import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong

class CircuitBreaker(
    private val failureThreshold: Int = DEFAULT_THRESHOLD,
    private val openDurationMs: Long = DEFAULT_OPEN_MS,
    private val clock: () -> Long = { System.currentTimeMillis() },
) {
    private val consecutiveFailures = AtomicInteger(0)
    private val openedAtMs = AtomicLong(NOT_OPEN)

    fun isOpen(): Boolean {
        val opened = openedAtMs.get()
        if (opened == NOT_OPEN) return false
        if (clock() - opened >= openDurationMs) {
            openedAtMs.compareAndSet(opened, NOT_OPEN)
            consecutiveFailures.set(0)
            return false
        }
        return true
    }

    fun recordSuccess() {
        consecutiveFailures.set(0)
        openedAtMs.set(NOT_OPEN)
    }

    fun recordFailure() {
        val failures = consecutiveFailures.incrementAndGet()
        if (failures >= failureThreshold) {
            openedAtMs.set(clock())
        }
    }

    companion object {
        const val DEFAULT_THRESHOLD = 3
        const val DEFAULT_OPEN_MS = 5L * 60L * 1000L // 5 minutes
        private const val NOT_OPEN = -1L
    }
}
