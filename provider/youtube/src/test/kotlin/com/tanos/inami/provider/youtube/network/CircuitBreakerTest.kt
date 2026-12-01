package com.tanos.inami.provider.youtube.network

import com.tanos.inami.provider.youtube.network.resolver.CircuitBreaker
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CircuitBreakerTest {

    @Test
    fun `opens after threshold consecutive failures`() {
        val breaker = CircuitBreaker(failureThreshold = 3, openDurationMs = 1_000L, clock = { 0L })
        assertFalse(breaker.isOpen())
        breaker.recordFailure()
        breaker.recordFailure()
        assertFalse("not open before threshold", breaker.isOpen())
        breaker.recordFailure()
        assertTrue("open at threshold", breaker.isOpen())
    }

    @Test
    fun `success resets failure count and closes breaker`() {
        val breaker = CircuitBreaker(failureThreshold = 2, openDurationMs = 1_000L, clock = { 0L })
        breaker.recordFailure()
        breaker.recordFailure()
        assertTrue(breaker.isOpen())
        breaker.recordSuccess()
        assertFalse(breaker.isOpen())
    }

    @Test
    fun `half-closes after open window elapses`() {
        var now = 0L
        val breaker = CircuitBreaker(failureThreshold = 1, openDurationMs = 5_000L, clock = { now })
        breaker.recordFailure()
        assertTrue(breaker.isOpen())
        now = 5_000L // window elapsed
        assertFalse("breaker half-closes after window", breaker.isOpen())
    }
}
