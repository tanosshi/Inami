package com.tanos.inami.network.http

import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.ceil
import kotlin.math.min
import okhttp3.Interceptor
import okhttp3.Response

/**
 * One rule per provider. [permits] per [periodMs] is the sustained rate; [burst] tokens are banked while idle so a
 * single screen can fire a few lookups at once. Burst plus one period of refill stays under each provider's own cap.
 */
data class HostRateRule(
    val name: String,
    val hosts: Set<String>,
    val permits: Int,
    val periodMs: Long,
    val burst: Int,
) {
    fun matches(host: String): Boolean =
        hosts.any { host.equals(it, ignoreCase = true) || host.endsWith(".$it", ignoreCase = true) }
}

/** Marks a request whose caller already took a permit before starting the call, so the interceptor skips it. */
object RateLimitPermit

class LocalRateLimitException(host: String) : IOException("Waited too long for a $host request slot")

/**
 * Per-host token buckets shared by every OkHttp client in the app. A batch enrich of a large library would otherwise
 * fire thousands of lookups and get the device's IP or the app's API keys blocked.
 */
@Singleton
class HostRateLimiter internal constructor(
    private val rules: List<HostRateRule>,
    private val nanoTime: () -> Long,
) {
    @Inject
    constructor() : this(DEFAULT_RULES, System::nanoTime)

    private val buckets: Map<HostRateRule, TokenBucket> = rules.associateWith { TokenBucket(it, nanoTime()) }

    fun ruleFor(host: String): HostRateRule? = rules.firstOrNull { it.matches(host) }

    /**
     * Blocks the calling thread until [host] has a free permit. Hosts without a rule pass straight through. Returns
     * false when [isCancelled] turns true, the thread is interrupted, or no permit frees up within [maxWaitMs]. Waiting
     * never reserves a slot, so a waiter that gives up leaves nothing behind for the others.
     */
    fun acquire(host: String, maxWaitMs: Long = MAX_WAIT_MS, isCancelled: () -> Boolean = { false }): Boolean {
        val bucket = ruleFor(host)?.let(buckets::getValue) ?: return true
        val deadline = nanoTime() + maxWaitMs * NANOS_PER_MS
        while (true) {
            if (isCancelled()) return false
            val now = nanoTime()
            val waitNanos = bucket.tryTake(now)
            if (waitNanos == 0L) return true
            if (now + waitNanos > deadline) return false
            try {
                Thread.sleep(min(waitNanos, POLL_NANOS) / NANOS_PER_MS + 1)
            } catch (_: InterruptedException) {
                Thread.currentThread().interrupt()
                return false
            }
        }
    }

    internal class TokenBucket(private val rule: HostRateRule, startNanos: Long) {
        private val nanosPerToken = rule.periodMs * NANOS_PER_MS.toDouble() / rule.permits
        private var tokens = rule.burst.toDouble()
        private var refilledAt = startNanos

        /** Takes a permit and returns 0, or returns the nanoseconds until the next one frees up. */
        @Synchronized
        fun tryTake(now: Long): Long {
            val elapsed = now - refilledAt
            if (elapsed > 0) {
                tokens = min(rule.burst.toDouble(), tokens + elapsed / nanosPerToken)
                refilledAt = now
            }
            if (tokens >= 1.0) {
                tokens -= 1.0
                return 0L
            }
            return ceil((1.0 - tokens) * nanosPerToken).toLong().coerceAtLeast(1L)
        }
    }

    companion object {
        private const val NANOS_PER_MS = 1_000_000L
        private const val POLL_NANOS = 100L * NANOS_PER_MS
        const val MAX_WAIT_MS = 90_000L

        val DEFAULT_RULES = listOf(
            HostRateRule("iTunes", setOf("itunes.apple.com"), permits = 15, periodMs = 60_000L, burst = 3),
            HostRateRule("Discogs", setOf("api.discogs.com"), permits = 20, periodMs = 60_000L, burst = 3),
            HostRateRule("Last.fm", setOf("audioscrobbler.com", "last.fm"), permits = 5, periodMs = 1_000L, burst = 5),
            HostRateRule("MusicBrainz", setOf("musicbrainz.org"), permits = 1, periodMs = 1_000L, burst = 1),
            HostRateRule("Cover Art Archive", setOf("coverartarchive.org"), permits = 1, periodMs = 1_000L, burst = 1),
            HostRateRule("Deezer", setOf("api.deezer.com"), permits = 50, periodMs = 5_000L, burst = 10),
            HostRateRule("TheAudioDB", setOf("theaudiodb.com"), permits = 30, periodMs = 60_000L, burst = 5),
            HostRateRule("Tumblr", setOf("api.tumblr.com"), permits = 10, periodMs = 10_000L, burst = 3),
        )
    }
}

class HostRateLimitInterceptor(val limiter: HostRateLimiter) : Interceptor {
    override fun intercept(chain: Interceptor.Chain): Response {
        val request = chain.request()
        if (request.tag(RateLimitPermit::class.java) == null) {
            val call = chain.call()
            if (!limiter.acquire(request.url.host, isCancelled = call::isCanceled)) {
                throw if (call.isCanceled()) IOException("Canceled") else LocalRateLimitException(request.url.host)
            }
        }
        return chain.proceed(request)
    }
}
