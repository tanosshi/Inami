package com.tanos.inami.data.internal

import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
internal class MusicBrainzRateLimiter @Inject constructor() {
    private val mutex = Mutex()
    private var lastRequestMs = 0L

    suspend fun awaitSlot() {
        mutex.withLock {
            val now = System.currentTimeMillis()
            val elapsed = now - lastRequestMs
            if (elapsed < MIN_INTERVAL_MS) {
                delay(MIN_INTERVAL_MS - elapsed)
            }
            lastRequestMs = System.currentTimeMillis()
        }
    }

    private companion object {
        const val MIN_INTERVAL_MS = 1_000L
    }
}
