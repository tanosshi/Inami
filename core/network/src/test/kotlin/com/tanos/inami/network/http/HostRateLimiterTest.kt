package com.tanos.inami.network.http

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class HostRateLimiterTest {
    private val ms = 1_000_000L

    private fun rule(name: String) = HostRateLimiter.DEFAULT_RULES.first { it.name == name }

    @Test
    fun `itunes allows its burst then one request every 60 over 57 seconds`() {
        val bucket = HostRateLimiter.TokenBucket(rule("iTunes"), startNanos = 0L)
        val interval = 60_000L * ms / 57
        repeat(5) { assertEquals(0L, bucket.tryTake(0L)) }
        assertTrue(kotlin.math.abs(bucket.tryTake(0L) - interval) <= ms)
        assertEquals(0L, bucket.tryTake(interval + ms))
        assertTrue(bucket.tryTake(interval + ms) > 0L)
    }

    @Test
    fun `itunes never exceeds burst plus fifty seven in a minute`() {
        val bucket = HostRateLimiter.TokenBucket(rule("iTunes"), startNanos = 0L)
        var granted = 0
        var now = 0L
        while (now <= 60_000L * ms) {
            if (bucket.tryTake(now) == 0L) granted++
            now += 100L * ms
        }
        assertTrue("granted $granted", granted in 61..62)
    }

    @Test
    fun `musicbrainz is strictly one per second`() {
        val bucket = HostRateLimiter.TokenBucket(rule("MusicBrainz"), startNanos = 0L)
        assertEquals(0L, bucket.tryTake(0L))
        assertEquals(1_000L * ms, bucket.tryTake(0L))
        assertEquals(500L * ms, bucket.tryTake(500L * ms))
        assertEquals(0L, bucket.tryTake(1_000L * ms))
    }

    @Test
    fun `idle time never banks more than the burst`() {
        val bucket = HostRateLimiter.TokenBucket(rule("Last.fm"), startNanos = 0L)
        val later = 3_600_000L * ms
        repeat(5) { assertEquals(0L, bucket.tryTake(later)) }
        assertEquals(200L * ms, bucket.tryTake(later))
    }

    @Test
    fun `hosts match by suffix and unknown hosts pass through`() {
        val limiter = HostRateLimiter()
        assertEquals("Last.fm", limiter.ruleFor("ws.audioscrobbler.com")?.name)
        assertEquals("Last.fm", limiter.ruleFor("www.last.fm")?.name)
        assertEquals("Discogs", limiter.ruleFor("api.discogs.com")?.name)
        assertEquals("Cover Art Archive", limiter.ruleFor("coverartarchive.org")?.name)
        assertNull(limiter.ruleFor("lrclib.net"))
        assertNull(limiter.ruleFor("notlast.fm"))
        assertTrue(limiter.acquire("lrclib.net"))
    }

    @Test
    fun `acquire gives up when cancelled or when the wait passes the deadline`() {
        var now = 0L
        val limiter = HostRateLimiter(HostRateLimiter.DEFAULT_RULES) { now }
        assertTrue(limiter.acquire("musicbrainz.org"))
        assertFalse(limiter.acquire("musicbrainz.org", maxWaitMs = 500L))
        assertFalse(limiter.acquire("musicbrainz.org") { true })
        now = 1_000L * ms
        assertTrue(limiter.acquire("musicbrainz.org", maxWaitMs = 0L))
    }

    @Test
    fun `a host that keeps answering busy is left alone for a while`() {
        var now = 0L
        val limiter = HostRateLimiter(HostRateLimiter.DEFAULT_RULES) { now }
        repeat(2) { limiter.onAnswer("musicbrainz.org", 503) }
        assertFalse(limiter.isResting("musicbrainz.org"))
        limiter.onAnswer("musicbrainz.org", 503)
        assertTrue(limiter.isResting("musicbrainz.org"))
        assertFalse(limiter.acquire("musicbrainz.org"))
        now = 31_000L * ms
        assertTrue(limiter.acquire("musicbrainz.org"))
        limiter.onAnswer("musicbrainz.org", 503)
        now = 62_000L * ms
        assertTrue(limiter.isResting("musicbrainz.org"))
        now = 92_000L * ms
        limiter.onAnswer("musicbrainz.org", 200)
        assertFalse(limiter.isResting("musicbrainz.org"))
        repeat(3) { limiter.onAnswer("api.deezer.com", 503) }
        assertFalse(limiter.isResting("api.deezer.com"))
    }
}
