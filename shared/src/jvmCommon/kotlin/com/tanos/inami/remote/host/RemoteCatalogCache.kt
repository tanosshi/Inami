package com.tanos.inami.remote.host

import com.tanos.inami.remote.protocol.RemoteErrorCode
import com.tanos.inami.remote.server.RemoteServerException
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Keeps a derived catalog only while a change observer is attached, because only that observer can
 * invalidate it. A build that races a change is retried before the client hears about a conflict.
 */
class RemoteCatalogCache<T>(private val attempts: Int = 2) {
    init { require(attempts > 0) }
    private val lock = Mutex()
    private val generation = AtomicLong()
    private val observers = AtomicInteger()
    @Volatile private var snapshot: Pair<Long, T>? = null

    fun invalidate() {
        generation.incrementAndGet()
        snapshot = null
    }

    /** A catalog built before the observer existed may already be stale, so it is dropped. */
    fun observerAttached() {
        observers.incrementAndGet()
        invalidate()
    }

    fun observerDetached() {
        observers.decrementAndGet()
        invalidate()
    }

    suspend fun get(build: suspend () -> T): T = lock.withLock {
        repeat(attempts) {
            val cacheable = observers.get() > 0
            val started = generation.get()
            snapshot?.takeIf { it.first == started }?.let { return@withLock it.second }
            val built = build()
            if (started == generation.get()) {
                if (cacheable) snapshot = started to built
                return@withLock built
            }
        }
        throw RemoteServerException(RemoteErrorCode.CONFLICT)
    }
}
