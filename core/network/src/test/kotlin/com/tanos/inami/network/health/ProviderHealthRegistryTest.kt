package com.tanos.inami.network.health

import com.tanos.inami.common.ProviderFailure
import com.tanos.inami.common.ProviderFailureType
import com.tanos.inami.common.ProviderUserAction
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ProviderHealthRegistryTest {
    private var now = 1_000L
    private val registry = ProviderHealthRegistry(
        nowMillis = { now },
        failureThreshold = 3,
        defaultCooldownMillis = 5_000L,
        slowThresholdMillis = 2_000L,
    )

    @Test
    fun `repeated transient failures open circuit then cooldown allows probe`() {
        repeat(3) {
            registry.recordFailure("provider", failure(ProviderFailureType.RECOVERABLE_FAILURE), 100L)
        }

        val open = registry.requestPermit("provider")
        assertFalse(open.allowed)
        assertEquals(ProviderHealthState.TEMPORARILY_UNAVAILABLE, open.snapshot.state)
        assertEquals(6_000L, open.snapshot.cooldownUntilMillis)

        now = 6_001L
        assertTrue(registry.requestPermit("provider").allowed)
        registry.recordSuccess("provider", 200L)
        assertEquals(ProviderHealthState.HEALTHY, registry.snapshot("provider").state)
        assertEquals(0, registry.snapshot("provider").recentFailureCount)
    }

    @Test
    fun `rate limit uses provider cooldown and only a person gets past it`() {
        registry.recordFailure(
            provider = "provider",
            failure = failure(ProviderFailureType.RATE_LIMITED, retryAfterMillis = 9_000L),
            durationMillis = 50L,
        )

        assertFalse(registry.requestPermit("provider").allowed)
        assertEquals(10_000L, registry.snapshot("provider").cooldownUntilMillis)

        assertTrue(registry.requestPermit("provider", askedByPerson = true).allowed)
        assertFalse(registry.requestPermit("provider").allowed)
    }

    @Test
    fun `refused requests stop at once and are tried again later`() {
        registry.recordFailure(
            "auth",
            failure(ProviderFailureType.AUTHENTICATION_REQUIRED, retrySafe = false),
            10L,
        )
        registry.recordFailure(
            "custom",
            failure(ProviderFailureType.INVALID_USER_CONFIGURATION, retrySafe = false),
            10L,
        )

        assertFalse(registry.requestPermit("auth").allowed)
        assertFalse(registry.requestPermit("custom").allowed)
        assertEquals(ProviderHealthState.AUTHENTICATION_REQUIRED, registry.snapshot("auth").state)
        assertEquals(ProviderHealthState.MISCONFIGURED, registry.snapshot("custom").state)

        now = 6_001L
        assertTrue(registry.requestPermit("auth").allowed)
        assertTrue(registry.requestPermit("custom").allowed)
    }

    @Test
    fun `a switched off provider stays off for everyone`() {
        registry.setDisabled("provider", byBuild = true, disabled = true)
        assertFalse(registry.requestPermit("provider", askedByPerson = true).allowed)
    }

    @Test
    fun `going offline doesn't make a cooldown longer`() {
        repeat(3) { registry.recordFailure("provider", failure(ProviderFailureType.RECOVERABLE_FAILURE), 100L) }
        now = 5_000L
        registry.recordFailure("provider", failure(ProviderFailureType.OFFLINE), 20L)
        assertEquals(6_000L, registry.snapshot("provider").cooldownUntilMillis)
    }

    @Test
    fun `offline does not damage provider health`() {
        registry.recordFailure("provider", failure(ProviderFailureType.OFFLINE), 20L)

        val snapshot = registry.snapshot("provider")
        assertEquals(ProviderHealthState.HEALTHY, snapshot.state)
        assertEquals(0, snapshot.recentFailureCount)
        assertEquals(ProviderFailureType.OFFLINE, snapshot.lastFailureType)
        assertTrue(registry.requestPermit("provider").allowed)
    }

    @Test
    fun `slow success reports slow without opening circuit`() {
        registry.recordSuccess("provider", 3_000L)

        assertEquals(ProviderHealthState.SLOW, registry.snapshot("provider").state)
        assertTrue(registry.requestPermit("provider").allowed)
    }

    private fun failure(
        type: ProviderFailureType,
        retrySafe: Boolean = true,
        retryAfterMillis: Long? = null,
    ) = ProviderFailure(
        provider = "provider",
        operation = "fetch",
        type = type,
        retrySafe = retrySafe,
        retryAfterMillis = retryAfterMillis,
        diagnosticCode = "TEST",
        userMessage = "Request failed.",
        userAction = ProviderUserAction.RETRY,
    )
}
