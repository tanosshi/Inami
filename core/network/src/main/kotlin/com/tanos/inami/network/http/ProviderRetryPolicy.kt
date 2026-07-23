package com.tanos.inami.network.http

import com.tanos.inami.common.ProviderFailure
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import kotlin.math.max
import kotlin.math.pow
import kotlin.random.Random

data class RetryDecision(
    val shouldRetry: Boolean,
    val delayMillis: Long = 0L,
    val nextAttempt: Int,
    val failure: ProviderFailure,
)

class ProviderRetryPolicy(
    val maxAttempts: Int = DEFAULT_MAX_ATTEMPTS,
    private val baseDelayMillis: Long = DEFAULT_BASE_DELAY_MS,
    private val maxDelayMillis: Long = DEFAULT_MAX_DELAY_MS,
    private val maxRetryAfterMillis: Long = DEFAULT_MAX_RETRY_AFTER_MS,
    private val jitterRatio: Double = DEFAULT_JITTER_RATIO,
    private val random: () -> Double = { Random.nextDouble() },
) {
    init {
        require(maxAttempts >= 1)
        require(baseDelayMillis >= 0L)
        require(maxDelayMillis >= baseDelayMillis)
        require(maxRetryAfterMillis >= 0L)
        require(jitterRatio in 0.0..1.0)
    }

    fun decide(
        attempt: Int,
        failure: ProviderFailure,
        nowMillis: Long = System.currentTimeMillis(),
    ): RetryDecision {
        require(attempt >= 1)
        val shouldRetry = failure.retrySafe && attempt < maxAttempts
        if (!shouldRetry) {
            return RetryDecision(
                shouldRetry = false,
                nextAttempt = attempt,
                failure = failure.copy(
                    attempt = attempt.coerceAtMost(maxAttempts),
                    maxAttempts = maxAttempts,
                    nextRetryAtMillis = null,
                ),
            )
        }

        val exponential = (baseDelayMillis * 2.0.pow((attempt - 1).toDouble()))
            .toLong()
            .coerceAtMost(maxDelayMillis)
        val jitter = (exponential * jitterRatio).toLong()
        val jittered = if (jitter == 0L) {
            exponential
        } else {
            val offset = ((random().coerceIn(0.0, 1.0) * (jitter * 2L + 1L)).toLong() - jitter)
            (exponential + offset).coerceAtLeast(0L)
        }
        val retryAfter = failure.retryAfterMillis?.coerceAtMost(maxRetryAfterMillis) ?: 0L
        val delay = max(jittered, retryAfter)
        return RetryDecision(
            shouldRetry = true,
            delayMillis = delay,
            nextAttempt = attempt + 1,
            failure = failure.copy(
                attempt = attempt,
                maxAttempts = maxAttempts,
                nextRetryAtMillis = nowMillis + delay,
            ),
        )
    }

    private companion object {
        const val DEFAULT_MAX_ATTEMPTS = 3
        const val DEFAULT_BASE_DELAY_MS = 500L
        const val DEFAULT_MAX_DELAY_MS = 15_000L
        const val DEFAULT_MAX_RETRY_AFTER_MS = 120_000L
        const val DEFAULT_JITTER_RATIO = 0.2
    }
}

fun parseRetryAfterMillis(
    value: String?,
    nowMillis: Long = System.currentTimeMillis(),
): Long? {
    val retryAfter = value?.trim()?.takeIf(String::isNotEmpty) ?: return null
    retryAfter.toLongOrNull()?.let { seconds ->
        return seconds.coerceAtLeast(0L)
            .coerceAtMost(MAX_RETRY_AFTER_SECONDS) * 1_000L
    }
    return runCatching {
        val retryAt = ZonedDateTime.parse(retryAfter, DateTimeFormatter.RFC_1123_DATE_TIME)
            .toInstant()
            .toEpochMilli()
        (retryAt - nowMillis).coerceAtLeast(0L)
            .coerceAtMost(MAX_RETRY_AFTER_MILLIS)
    }.getOrNull()
}

private const val MAX_RETRY_AFTER_SECONDS = 120L
private const val MAX_RETRY_AFTER_MILLIS = 120_000L
