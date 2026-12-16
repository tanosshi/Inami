package com.tanos.inami.network.http

import com.tanos.inami.common.ProviderFailure
import com.tanos.inami.common.ProviderFailureMapper
import com.tanos.inami.common.ProviderResult
import com.tanos.inami.network.health.ProviderCircuitOpenException
import com.tanos.inami.network.health.ProviderHealthRegistry
import java.io.IOException
import java.io.InterruptedIOException
import okhttp3.Interceptor
import okhttp3.Response

fun interface RetryWaiter {
    @Throws(InterruptedIOException::class)
    fun await(delayMillis: Long, isCancelled: () -> Boolean)
}

class BoundedRetryInterceptor(
    private val policy: ProviderRetryPolicy = ProviderRetryPolicy(),
    private val waiter: RetryWaiter = CancellableRetryWaiter,
    private val healthRegistry: ProviderHealthRegistry = ProviderHealthRegistry(),
    private val isCaptchaWallHost: (String) -> Boolean = { false },
    private val isPerRequestRefusal: (String, String) -> Boolean = { _, _ -> false },
) : Interceptor {
    override fun intercept(chain: Interceptor.Chain): Response {
        val request = chain.request()
        val provider = request.url.host
        val operation = request.method.lowercase()
        val permit = healthRegistry.requestPermit(provider)
        if (!permit.allowed) {
            throw ProviderCircuitOpenException(provider, permit.snapshot.cooldownUntilMillis)
        }
        val startedAtNanos = System.nanoTime()
        var attempt = 1

        while (true) {
            if (chain.call().isCanceled()) throw InterruptedIOException("cancelled")
            val response = try {
                chain.proceed(request)
            } catch (error: IOException) {
                if (chain.call().isCanceled()) throw error
                val failure = ProviderFailureMapper.fromThrowable(provider, operation, error).failureOrNull()
                    ?: throw error
                val decision = policy.decide(attempt, failure)
                if (!decision.shouldRetry) {
                    healthRegistry.recordFailure(provider, decision.failure, elapsedMillis(startedAtNanos))
                    throw error
                }
                waiter.await(decision.delayMillis) { chain.call().isCanceled() }
                attempt = decision.nextAttempt
                continue
            }

            if (response.code in 200..399 || response.code == 404) {
                healthRegistry.recordSuccess(provider, elapsedMillis(startedAtNanos))
                return response
            }
            if (response.code == 403 && isPerRequestRefusal(provider, request.url.encodedPath)) {
                return response
            }
            val retryAfterMillis = parseRetryAfterMillis(response.header("Retry-After"))
            val failure = ProviderFailureMapper.fromHttpStatus(
                provider = provider,
                operation = operation,
                statusCode = response.code,
                retryAfterMillis = retryAfterMillis,
            ).failureOrNull()?.let { mapped ->
                // YouTube's 429 is its captcha wall ("unusual traffic"), not a busy server: waiting inside the call
                // only burns the caller's timeout and keeps the address flagged longer. Fail now and cool down.
                if (response.code == 429 && isCaptchaWallHost(provider)) mapped.copy(retrySafe = false) else mapped
            } ?: return response

            val decision = policy.decide(attempt, failure)
            if (!decision.shouldRetry) {
                healthRegistry.recordFailure(provider, decision.failure, elapsedMillis(startedAtNanos))
                return response
            }
            response.close()
            waiter.await(decision.delayMillis) { chain.call().isCanceled() }
            attempt = decision.nextAttempt
        }
    }

    private fun elapsedMillis(startedAtNanos: Long): Long =
        (System.nanoTime() - startedAtNanos).coerceAtLeast(0L) / 1_000_000L
}

private object CancellableRetryWaiter : RetryWaiter {
    override fun await(delayMillis: Long, isCancelled: () -> Boolean) {
        var remaining = delayMillis
        while (remaining > 0L) {
            if (isCancelled()) throw InterruptedIOException("cancelled")
            val slice = remaining.coerceAtMost(CANCEL_CHECK_INTERVAL_MS)
            try {
                Thread.sleep(slice)
            } catch (interrupt: InterruptedException) {
                Thread.currentThread().interrupt()
                throw InterruptedIOException("retry interrupted").apply { initCause(interrupt) }
            }
            remaining -= slice
        }
        if (isCancelled()) throw InterruptedIOException("cancelled")
    }
}

private fun ProviderResult<Nothing>.failureOrNull(): ProviderFailure? =
    (this as? ProviderResult.Failure)?.details

private const val CANCEL_CHECK_INTERVAL_MS = 100L
