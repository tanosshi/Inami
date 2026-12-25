package com.tanos.inami.network.health

import com.tanos.inami.common.ProviderFailure
import com.tanos.inami.common.ProviderFailureType
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton

enum class ProviderHealthState {
    HEALTHY,
    SLOW,
    RATE_LIMITED,
    AUTHENTICATION_REQUIRED,
    TEMPORARILY_UNAVAILABLE,
    BROKEN_RESPONSE_FORMAT,
    DISABLED_BY_USER,
    DISABLED_BY_BUILD,
    MISCONFIGURED,
}

data class ProviderHealthSnapshot(
    val provider: String,
    val state: ProviderHealthState,
    val lastSuccessAtMillis: Long? = null,
    val lastFailureAtMillis: Long? = null,
    val recentFailureCount: Int = 0,
    val averageResponseMillis: Long? = null,
    val cooldownUntilMillis: Long? = null,
    val lastFailureType: ProviderFailureType? = null,
)

data class ProviderRequestPermit(
    val allowed: Boolean,
    val snapshot: ProviderHealthSnapshot,
)

@Singleton
class ProviderHealthRegistry(
    private val nowMillis: () -> Long,
    private val failureThreshold: Int,
    private val defaultCooldownMillis: Long,
    private val slowThresholdMillis: Long,
) {
    @Inject
    constructor() : this(
        nowMillis = System::currentTimeMillis,
        failureThreshold = DEFAULT_FAILURE_THRESHOLD,
        defaultCooldownMillis = DEFAULT_COOLDOWN_MS,
        slowThresholdMillis = DEFAULT_SLOW_THRESHOLD_MS,
    )

    private val snapshots = linkedMapOf<String, ProviderHealthSnapshot>()

    init {
        require(failureThreshold >= 1)
        require(defaultCooldownMillis >= 0L)
        require(slowThresholdMillis >= 0L)
    }

    /** A cool-down keeps background work away from a host in trouble; a person who [askedByPerson] may always try again. */
    @Synchronized
    fun requestPermit(provider: String, askedByPerson: Boolean = false): ProviderRequestPermit {
        val current = snapshot(provider)
        val disabled = current.state == ProviderHealthState.DISABLED_BY_USER || current.state == ProviderHealthState.DISABLED_BY_BUILD
        val coolingDown = current.cooldownUntilMillis?.let { it > nowMillis() } == true
        return ProviderRequestPermit(
            allowed = !disabled && (askedByPerson || !coolingDown),
            snapshot = current,
        )
    }

    @Synchronized
    fun recordSuccess(provider: String, durationMillis: Long) {
        val current = snapshot(provider)
        val average = current.averageResponseMillis?.let { previous ->
            ((previous * 3L) + durationMillis.coerceAtLeast(0L)) / 4L
        } ?: durationMillis.coerceAtLeast(0L)
        snapshots[provider] = current.copy(
            state = if (average >= slowThresholdMillis) {
                ProviderHealthState.SLOW
            } else {
                ProviderHealthState.HEALTHY
            },
            lastSuccessAtMillis = nowMillis(),
            recentFailureCount = 0,
            averageResponseMillis = average,
            cooldownUntilMillis = null,
            lastFailureType = null,
        )
    }

    @Synchronized
    fun recordFailure(provider: String, failure: ProviderFailure, durationMillis: Long) {
        val current = snapshot(provider)
        val now = nowMillis()
        val penalizesProvider = failure.type != ProviderFailureType.OFFLINE
        val failureCount = if (penalizesProvider) current.recentFailureCount + 1 else current.recentFailureCount
        val immediateState = when (failure.type) {
            ProviderFailureType.RATE_LIMITED -> ProviderHealthState.RATE_LIMITED
            ProviderFailureType.AUTHENTICATION_REQUIRED,
            ProviderFailureType.PERMISSION_REQUIRED,
            -> ProviderHealthState.AUTHENTICATION_REQUIRED
            ProviderFailureType.INVALID_PROVIDER_RESPONSE -> ProviderHealthState.BROKEN_RESPONSE_FORMAT
            ProviderFailureType.INVALID_USER_CONFIGURATION -> ProviderHealthState.MISCONFIGURED
            else -> null
        }
        val opensCircuit = penalizesProvider && failureCount >= failureThreshold
        val state = immediateState
            ?: if (opensCircuit) ProviderHealthState.TEMPORARILY_UNAVAILABLE else current.state
        val cooldown = if (!penalizesProvider) current.cooldownUntilMillis else when (state) {
            ProviderHealthState.RATE_LIMITED -> now + (
                failure.retryAfterMillis ?: defaultCooldownMillis
                )
            ProviderHealthState.TEMPORARILY_UNAVAILABLE,
            ProviderHealthState.BROKEN_RESPONSE_FORMAT,
            // Nothing tells this registry about a new sign-in, so these expire like the others.
            ProviderHealthState.AUTHENTICATION_REQUIRED,
            ProviderHealthState.MISCONFIGURED,
            -> now + defaultCooldownMillis
            else -> null
        }
        val average = current.averageResponseMillis?.let { previous ->
            ((previous * 3L) + durationMillis.coerceAtLeast(0L)) / 4L
        } ?: durationMillis.coerceAtLeast(0L)
        snapshots[provider] = current.copy(
            state = state,
            lastFailureAtMillis = now,
            recentFailureCount = failureCount,
            averageResponseMillis = average,
            cooldownUntilMillis = cooldown,
            lastFailureType = failure.type,
        )
    }

    @Synchronized
    fun setDisabled(provider: String, byBuild: Boolean, disabled: Boolean) {
        val current = snapshot(provider)
        snapshots[provider] = if (disabled) {
            current.copy(
                state = if (byBuild) {
                    ProviderHealthState.DISABLED_BY_BUILD
                } else {
                    ProviderHealthState.DISABLED_BY_USER
                },
                cooldownUntilMillis = null,
            )
        } else {
            current.copy(
                state = ProviderHealthState.HEALTHY,
                recentFailureCount = 0,
                cooldownUntilMillis = null,
                lastFailureType = null,
            )
        }
    }

    @Synchronized
    fun snapshot(provider: String): ProviderHealthSnapshot =
        snapshots.getOrPut(provider) {
            ProviderHealthSnapshot(provider = provider, state = ProviderHealthState.HEALTHY)
        }

    @Synchronized
    fun snapshots(): List<ProviderHealthSnapshot> = snapshots.values.toList()

    private companion object {
        const val DEFAULT_FAILURE_THRESHOLD = 3
        const val DEFAULT_COOLDOWN_MS = 5 * 60_000L
        const val DEFAULT_SLOW_THRESHOLD_MS = 5_000L
    }
}

class ProviderCircuitOpenException(
    val provider: String,
    val cooldownUntilMillis: Long?,
) : IOException("$provider is cooling down")
