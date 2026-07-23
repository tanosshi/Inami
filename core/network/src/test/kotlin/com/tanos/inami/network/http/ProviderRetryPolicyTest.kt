package com.tanos.inami.network.http

import com.tanos.inami.common.ProviderFailure
import com.tanos.inami.common.ProviderFailureType
import com.tanos.inami.common.ProviderUserAction
import java.time.Instant
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ProviderRetryPolicyTest {
    private fun failure(retrySafe: Boolean, retryAfterMillis: Long? = null) = ProviderFailure(
        provider = "provider",
        operation = "fetch",
        type = ProviderFailureType.RECOVERABLE_FAILURE,
        retrySafe = retrySafe,
        retryAfterMillis = retryAfterMillis,
        diagnosticCode = "TEST",
        userMessage = "Request failed.",
        userAction = ProviderUserAction.RETRY,
    )

    @Test
    fun `retry is bounded and exponential with deterministic jitter`() {
        val policy = ProviderRetryPolicy(
            maxAttempts = 3,
            baseDelayMillis = 1_000L,
            maxDelayMillis = 10_000L,
            jitterRatio = 0.0,
        )

        val first = policy.decide(attempt = 1, failure = failure(true), nowMillis = 10_000L)
        val second = policy.decide(attempt = 2, failure = failure(true), nowMillis = 10_000L)
        val third = policy.decide(attempt = 3, failure = failure(true), nowMillis = 10_000L)

        assertTrue(first.shouldRetry)
        assertEquals(1_000L, first.delayMillis)
        assertEquals(11_000L, first.failure.nextRetryAtMillis)
        assertEquals(2_000L, second.delayMillis)
        assertFalse(third.shouldRetry)
        assertEquals(3, third.failure.attempt)
        assertEquals(3, third.failure.maxAttempts)
    }

    @Test
    fun `unsafe failure is never retried`() {
        val decision = ProviderRetryPolicy().decide(attempt = 1, failure = failure(false))

        assertFalse(decision.shouldRetry)
        assertEquals(1, decision.nextAttempt)
    }

    @Test
    fun `retry after is respected and capped`() {
        val policy = ProviderRetryPolicy(
            baseDelayMillis = 100L,
            maxDelayMillis = 1_000L,
            maxRetryAfterMillis = 10_000L,
            jitterRatio = 0.0,
        )

        assertEquals(
            8_000L,
            policy.decide(1, failure(true, retryAfterMillis = 8_000L)).delayMillis,
        )
        assertEquals(
            10_000L,
            policy.decide(1, failure(true, retryAfterMillis = 60_000L)).delayMillis,
        )
    }

    @Test
    fun `retry after parses seconds and HTTP date`() {
        val now = Instant.parse("2026-07-24T12:00:00Z")
        val retryAt = DateTimeFormatter.RFC_1123_DATE_TIME.format(
            now.plusSeconds(30).atZone(ZoneOffset.UTC),
        )

        assertEquals(12_000L, parseRetryAfterMillis("12", now.toEpochMilli()))
        assertEquals(30_000L, parseRetryAfterMillis(retryAt, now.toEpochMilli()))
        assertEquals(null, parseRetryAfterMillis("not-a-date", now.toEpochMilli()))
    }
}
