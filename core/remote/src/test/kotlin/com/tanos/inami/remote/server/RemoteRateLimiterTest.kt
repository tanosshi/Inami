package com.tanos.inami.remote.server

import com.tanos.inami.remote.protocol.RemoteErrorCode
import io.ktor.client.request.*
import io.ktor.http.*
import io.ktor.server.testing.*
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class RemoteRateLimiterTest {
    private var now = 0L
    private val limiter = RemoteRateLimiter { now }

    private fun refused(block: () -> Unit): RemoteServerException =
        try { block(); throw AssertionError("Expected RATE_LIMITED") } catch (failure: RemoteServerException) { failure }

    @Test fun eachClientAndCollectionHasItsOwnBucketThatRefills() {
        repeat(10) { limiter.take(RemoteRateLimiter.Limit.BOOTSTRAP, "pc") }
        val failure = refused { limiter.take(RemoteRateLimiter.Limit.BOOTSTRAP, "pc") }
        assertEquals(RemoteErrorCode.RATE_LIMITED, failure.code)
        assertEquals(6, failure.retryAfterSeconds)
        limiter.take(RemoteRateLimiter.Limit.BOOTSTRAP, "laptop")
        now += 6_000
        limiter.take(RemoteRateLimiter.Limit.BOOTSTRAP, "pc")

        // A first sync restarts every collection once; only repeating one collection is limited.
        listOf("SONG", "ALBUM", "ARTIST", "GENRE", "FOLDER", "PLAYLIST", "FAVORITE", "HISTORY")
            .forEach { limiter.take(RemoteRateLimiter.Limit.SNAPSHOT_RESTART, "pc", it) }
        repeat(5) { limiter.take(RemoteRateLimiter.Limit.SNAPSHOT_RESTART, "pc", "SONG") }
        assertEquals(10, refused { limiter.take(RemoteRateLimiter.Limit.SNAPSHOT_RESTART, "pc", "SONG") }.retryAfterSeconds)
    }

    @Test fun onlyFourLargeArtworkReadsRunAtOnce() = runBlocking<Unit> {
        val release = CompletableDeferred<Unit>()
        val running = List(RemoteRateLimiter.ARTWORK_CONCURRENCY) {
            async { limiter.withArtworkSlot("pc") { release.await() } }
        }
        kotlinx.coroutines.yield()
        val failure = try { limiter.withArtworkSlot("pc") { }; null } catch (e: RemoteServerException) { e }
        assertEquals(RemoteErrorCode.RATE_LIMITED, failure?.code)
        limiter.withArtworkSlot("laptop") { }
        release.complete(Unit)
        running.forEach { it.await() }
        limiter.withArtworkSlot("pc") { }
    }

    @Test fun refusedRequestsAnswer429WithRetryAfter() = testApplication {
        val fixture = RemoteServerFixture()
        application { installRemoteHost(fixture.server) }
        repeat(10) {
            assertEquals(HttpStatusCode.OK, client.get("/api/v1/bootstrap") { bearerAuth(fixture.token) }.status)
        }
        val refused = client.get("/api/v1/bootstrap") { bearerAuth(fixture.token) }
        assertEquals(HttpStatusCode.TooManyRequests, refused.status)
        assertNotNull(refused.headers[HttpHeaders.RetryAfter])
    }
}
