package com.tanos.inami.provider.youtube.data.internal

import com.tanos.inami.data.SourceHealthGate
import com.tanos.inami.model.SourceHealthStatus
import com.tanos.inami.model.SourceOutcome
import com.tanos.inami.model.StreamFallbackSource
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.delay

internal class StreamFallbackGate(
    private val health: SourceHealthGate,
    private val pause: suspend (Long) -> Unit = { delay(it) },
) {

    fun status(source: String): SourceHealthStatus = health.status(StreamFallbackSource.AREA, source)

    fun isOff(source: String): Boolean = status(source) == SourceHealthStatus.OFF

    fun headStartMs(source: String): Long =
        if (status(source) == SourceHealthStatus.SLOWED) SLOWED_HEAD_START_MS else 0L

    fun running(sources: List<String>): List<String> = sources.filterNot(::isOff).ifEmpty { sources }

    fun order(sources: List<String>): List<String> = sources.sortedBy(::rank)

    fun rank(source: String): Int = when (status(source)) {
        SourceHealthStatus.HEALTHY -> 0
        SourceHealthStatus.SLOWED -> 1
        SourceHealthStatus.OFF -> 2
    }

    suspend fun <T> stage(
        source: String,
        outcomes: MutableMap<String, SourceOutcome>,
        conclusive: (Throwable) -> Boolean = { true },
        block: suspend () -> T?,
    ): T? {
        waitForTurn(source)
        val value = try {
            block()
        } catch (timeout: TimeoutCancellationException) {
            outcomes[source] = SourceOutcome.FAILED
            throw timeout
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (error: Throwable) {
            if (conclusive(error)) outcomes[source] = SourceOutcome.FAILED
            throw error
        }
        if (value != null) outcomes[source] = SourceOutcome.USEFUL
        return value
    }

    suspend fun <T> attempt(
        source: String,
        outcomes: MutableMap<String, SourceOutcome>,
        conclusive: (Throwable) -> Boolean = { true },
        block: suspend () -> Result<T>,
    ): Result<T> {
        waitForTurn(source)
        return block()
            .onSuccess { outcomes[source] = SourceOutcome.USEFUL }
            .onFailure { error -> if (conclusive(error)) outcomes[source] = SourceOutcome.FAILED }
    }

    fun report(outcomes: Map<String, SourceOutcome>) {
        if (outcomes.isNotEmpty()) health.reportRace(StreamFallbackSource.AREA, outcomes)
    }

    fun report(source: String, outcome: SourceOutcome) {
        health.reportRace(StreamFallbackSource.AREA, mapOf(source to outcome))
    }

    private suspend fun waitForTurn(source: String) {
        val wait = headStartMs(source)
        if (wait > 0L) pause(wait)
    }

    companion object {
        const val SLOWED_HEAD_START_MS = 1_000L

        fun newOutcomes(): MutableMap<String, SourceOutcome> = ConcurrentHashMap()
    }
}
