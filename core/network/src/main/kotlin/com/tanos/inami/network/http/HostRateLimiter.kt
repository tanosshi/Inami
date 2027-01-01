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
    val restsWhenBusy: Boolean = false,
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

    private val rests: Map<HostRateRule, Rest> = rules.filter(HostRateRule::restsWhenBusy).associateWith { Rest() }

    fun ruleFor(host: String): HostRateRule? = rules.firstOrNull { it.matches(host) }

    /**
     * Blocks the calling thread until [host] has a free permit. Hosts without a rule pass straight through. Returns
     * false when [isCancelled] turns true, the thread is interrupted, or no permit frees up within [maxWaitMs]. Waiting
     * never reserves a slot, so a waiter that gives up leaves nothing behind for the others.
     */
    fun acquire(host: String, maxWaitMs: Long = MAX_WAIT_MS, isCancelled: () -> Boolean = { false }): Boolean {
        val rule = ruleFor(host) ?: return true
        val bucket = buckets.getValue(rule)
        val rest = rests[rule]
        val deadline = nanoTime() + maxWaitMs * NANOS_PER_MS
        while (true) {
            if (isCancelled()) return false
            val now = nanoTime()
            if (rest?.isOn(now) == true) return false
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

    /** True while [host] is left alone because it keeps answering that it is too busy. */
    fun isResting(host: String): Boolean = ruleFor(host)?.let(rests::get)?.isOn(nanoTime()) == true

    fun onAnswer(host: String, code: Int) {
        val rest = ruleFor(host)?.let(rests::get) ?: return
        if (code == HTTP_TOO_MANY_REQUESTS || code == HTTP_UNAVAILABLE) rest.busy(nanoTime()) else rest.clear()
    }

    /** Starts after a few busy answers in a row, and doubles each time the host is still busy afterwards. */
    private class Rest {
        private var busyInARow = 0
        private var untilNanos: Long? = null

        @Synchronized
        fun isOn(now: Long): Boolean = untilNanos?.let { now < it } == true

        @Synchronized
        fun busy(now: Long) {
            if (isOn(now)) return
            busyInARow++
            val rounds = busyInARow - BUSY_BEFORE_REST
            if (rounds < 0) return
            untilNanos = now + min(FIRST_REST_MS shl min(rounds, MAX_DOUBLINGS), LONGEST_REST_MS) * NANOS_PER_MS
        }

        @Synchronized
        fun clear() {
            busyInARow = 0
            untilNanos = null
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
        private const val HTTP_TOO_MANY_REQUESTS = 429
        private const val HTTP_UNAVAILABLE = 503
        private const val BUSY_BEFORE_REST = 3
        private const val FIRST_REST_MS = 30_000L
        private const val LONGEST_REST_MS = 5 * 60_000L
        private const val MAX_DOUBLINGS = 4

        val DEFAULT_RULES = listOf(
            HostRateRule("iTunes", setOf("itunes.apple.com"), permits = 57, periodMs = 60_000L, burst = 5),
            HostRateRule("Discogs", setOf("api.discogs.com"), permits = 20, periodMs = 60_000L, burst = 3),
            HostRateRule("Last.fm", setOf("audioscrobbler.com", "last.fm"), permits = 5, periodMs = 1_000L, burst = 5),
            HostRateRule("MusicBrainz", setOf("musicbrainz.org"), permits = 1, periodMs = 1_000L, burst = 1, restsWhenBusy = true),
            HostRateRule("Cover Art Archive", setOf("coverartarchive.org"), permits = 1, periodMs = 1_000L, burst = 1),
            HostRateRule("Deezer", setOf("api.deezer.com"), permits = 50, periodMs = 5_000L, burst = 10),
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
        return chain.proceed(request).also { limiter.onAnswer(request.url.host, it.code) }
    }
}
