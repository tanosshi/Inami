package com.tanos.inami.remote.server

import com.tanos.inami.remote.protocol.RemoteErrorCode
import kotlinx.coroutines.sync.Semaphore

/**
 * Per-client limits (D10). Buckets are keyed by the client's token hash plus a scope, such as one
 * collection, so a first sync that snapshots every collection once is never refused.
 */
class RemoteRateLimiter(private val clock: () -> Long = System::currentTimeMillis) {
    enum class Limit(val perMinute: Int) {
        BOOTSTRAP(10),
        SNAPSHOT_RESTART(6),
        ARTWORK_LARGE(60),
        AUDIO_SESSION(60),
        PLAY_REPORT(120),
    }

    private class Bucket(var tokens: Double, var updatedMs: Long)

    private val buckets = LinkedHashMap<String, Bucket>(64, 0.75f, true)
    private val artworkSlots = LinkedHashMap<String, Semaphore>(64, 0.75f, true)

    /** Takes one request from the bucket or refuses with RATE_LIMITED and the seconds until the next one. */
    @Synchronized fun take(limit: Limit, client: String, scope: String = "") {
        val now = clock()
        val key = "${limit.name}\u0000$client\u0000$scope"
        val bucket = buckets.getOrPut(key) { Bucket(limit.perMinute.toDouble(), now) }
        val perMs = limit.perMinute / 60_000.0
        bucket.tokens = (bucket.tokens + (now - bucket.updatedMs).coerceAtLeast(0) * perMs).coerceAtMost(limit.perMinute.toDouble())
        bucket.updatedMs = now
        if (bucket.tokens < 1.0) {
            val waitSeconds = kotlin.math.ceil((1.0 - bucket.tokens) / perMs / 1000.0).toInt().coerceAtLeast(1)
            throw RemoteServerException(RemoteErrorCode.RATE_LIMITED, retryAfterSeconds = waitSeconds)
        }
        bucket.tokens -= 1.0
        trim(buckets)
    }

    /** At most [ARTWORK_CONCURRENCY] large artwork reads per client at once; extra requests are refused, not queued. */
    suspend fun <T> withArtworkSlot(client: String, block: suspend () -> T): T {
        val slots = synchronized(this) { artworkSlots.getOrPut(client) { Semaphore(ARTWORK_CONCURRENCY) }.also { trim(artworkSlots) } }
        if (!slots.tryAcquire()) throw RemoteServerException(RemoteErrorCode.RATE_LIMITED, retryAfterSeconds = 1)
        try { return block() } finally { slots.release() }
    }

    private fun <V> trim(map: LinkedHashMap<String, V>) {
        while (map.size > MAX_KEYS) map.remove(map.keys.first())
    }

    companion object {
        const val ARTWORK_CONCURRENCY = 4
        private const val MAX_KEYS = 4096
    }
}
