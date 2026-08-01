package com.tanos.inami.data.history

import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

@Singleton
class LastFmRequestPacer @Inject constructor() {
    private val mutex = Mutex()
    private var nextRequestAtEpochMs = 0L

    suspend fun awaitSlot(
        minimumSpacingMs: Long = DEFAULT_SPACING_MS,
        clock: () -> Long = System::currentTimeMillis,
    ) {
        val delayMs = mutex.withLock {
            val now = clock()
            val slot = maxOf(now, nextRequestAtEpochMs)
            nextRequestAtEpochMs = slot + minimumSpacingMs
            slot - now
        }
        if (delayMs > 0) delay(delayMs)
    }

    companion object {
        const val DEFAULT_SPACING_MS = 400L
    }
}
