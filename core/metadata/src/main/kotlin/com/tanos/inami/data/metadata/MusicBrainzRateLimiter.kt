package com.tanos.inami.data.metadata

import com.tanos.inami.common.InamiConstants
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class MusicBrainzRateLimiter(
    private val minIntervalMs: Long = InamiConstants.MUSICBRAINZ_MIN_INTERVAL_MS,
    private val nowMs: () -> Long = { System.nanoTime() / 1_000_000L },
) {
    @Inject
    constructor() : this(InamiConstants.MUSICBRAINZ_MIN_INTERVAL_MS, { System.nanoTime() / 1_000_000L })

    private val mutex = Mutex()

    private var lastGrantMs: Long = -1L

    /** Returns at once while [isResting]: those requests are never sent, so queueing for them only holds up the caller. */
    suspend fun awaitSlot(isResting: () -> Boolean = { false }) = mutex.withLock {
        if (isResting()) return@withLock
        if (lastGrantMs >= 0L) {
            val elapsed = nowMs() - lastGrantMs
            val wait = minIntervalMs - elapsed
            if (wait > 0L) delay(wait)
        }
        lastGrantMs = nowMs()
    }
}
