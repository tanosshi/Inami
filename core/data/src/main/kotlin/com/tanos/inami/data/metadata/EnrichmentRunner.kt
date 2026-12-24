package com.tanos.inami.data.metadata

import com.tanos.inami.data.SongInfoState
import com.tanos.inami.model.CustomProviderCategory
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicInteger

internal sealed interface SongOutcome {
    /** The sources were asked; [states] says what became of every kind. */
    data class Looked(val states: Map<CustomProviderCategory, SongInfoState>) : SongOutcome

    /** Skipped by the person, or no longer in the library. */
    data object Skipped : SongOutcome

    /** A source asked for a pause. */
    data object Busy : SongOutcome

    data object Offline : SongOutcome

    data object Failed : SongOutcome
}

internal enum class RunEnd { FINISHED, OFFLINE, FAILING, UNANSWERED }

internal data class RunResult(val completed: Int, val failed: Int, val end: RunEnd)

/**
 * Works through the songs of a run, a few at a time: each spends most of its time waiting for a source, and the limits
 * per host keep the traffic polite. A slow song only holds up its own place.
 */
internal class EnrichmentRunner(
    private val parallelSongs: Int = 4,
    private val busyPauseMs: Long = 60_000L,
    private val onBusy: suspend (PlannedEnrichment, resumesInMs: Long) -> Unit = { _, _ -> },
    private val onCount: suspend (completed: Int, failed: Int) -> Unit = { _, _ -> },
) {
    private class Halt(val end: RunEnd) : Exception()

    suspend fun run(
        plan: List<PlannedEnrichment>,
        completedBefore: Int = 0,
        lookUp: suspend (PlannedEnrichment, done: Int, lastTry: Boolean) -> SongOutcome,
    ): RunResult {
        val next = AtomicInteger()
        val tally = Tally(completedBefore)
        val end = try {
            coroutineScope {
                repeat(minOf(parallelSongs, plan.size)) {
                    launch {
                        while (true) {
                            val song = plan.getOrNull(next.getAndIncrement()) ?: break
                            val outcome = lookUpPatiently(song) { lastTry -> lookUp(song, tally.completed + tally.failed, lastTry) }
                            tally.add(outcome)?.let { throw Halt(it) }
                            onCount(tally.completed, tally.failed)
                        }
                    }
                }
            }
            RunEnd.FINISHED
        } catch (halt: Halt) {
            halt.end
        }
        return RunResult(tally.completed, tally.failed, end)
    }

    /** A source that stays busy costs its kind for this song, never the rest of the run. */
    private suspend fun lookUpPatiently(song: PlannedEnrichment, lookUp: suspend (lastTry: Boolean) -> SongOutcome): SongOutcome {
        for (round in 1..BUSY_ROUNDS) {
            val outcome = lookUp(round == BUSY_ROUNDS)
            if (outcome != SongOutcome.Busy) return outcome
            if (round < BUSY_ROUNDS) {
                onBusy(song, busyPauseMs)
                delay(busyPauseMs)
            }
        }
        return SongOutcome.Looked(song.kinds.associateWith { SongInfoState.FAILED })
    }

    private class Tally(completedBefore: Int) {
        private var failedInRow = 0
        private var unansweredInRow = 0

        @Volatile
        var completed = completedBefore
            private set

        @Volatile
        var failed = 0
            private set

        /** Not null when the run has to stop. */
        @Synchronized
        fun add(outcome: SongOutcome): RunEnd? {
            when (outcome) {
                is SongOutcome.Looked -> {
                    val unanswered = outcome.states.isNotEmpty() && outcome.states.values.all { it == SongInfoState.FAILED }
                    if (unanswered) failed++ else completed++
                    failedInRow = 0
                    unansweredInRow = if (unanswered) unansweredInRow + 1 else 0
                }
                SongOutcome.Failed -> {
                    failed++
                    failedInRow++
                }
                SongOutcome.Offline -> return RunEnd.OFFLINE
                SongOutcome.Skipped -> completed++
                SongOutcome.Busy -> Unit
            }
            return when {
                failedInRow >= MAX_FAILED_IN_ROW -> RunEnd.FAILING
                unansweredInRow >= MAX_UNANSWERED_IN_ROW -> RunEnd.UNANSWERED
                else -> null
            }
        }
    }

    private companion object {
        const val BUSY_ROUNDS = 3
        const val MAX_FAILED_IN_ROW = 3
        const val MAX_UNANSWERED_IN_ROW = 8
    }
}
