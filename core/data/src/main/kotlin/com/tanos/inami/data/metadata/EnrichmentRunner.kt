package com.tanos.inami.data.metadata

import com.tanos.inami.data.SongInfoState
import com.tanos.inami.model.CustomProviderCategory
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.withTimeoutOrNull

internal sealed interface SongOutcome {
    /** The sources were asked; [states] says what became of every kind. */
    data class Looked(val states: Map<CustomProviderCategory, SongInfoState>) : SongOutcome

    /** Skipped by the person, or no longer in the library. */
    data object Skipped : SongOutcome

    /** A source asked for a pause. */
    data class Busy(val source: String) : SongOutcome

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
    /** Called when a pause leaves no song in progress; as long as one goes on, the run isn't waiting. */
    private val onBusy: suspend (source: String, resumesInMs: Long) -> Unit = { _, _ -> },
    /** Returns when busy sources are no longer worth a pause. */
    private val awaitSkip: suspend () -> Unit = { awaitCancellation() },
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
        val pauses = Pauses(working = minOf(parallelSongs, plan.size))
        val end = try {
            coroutineScope {
                val skip = launch {
                    awaitSkip()
                    pauses.skipped.complete(Unit)
                }
                val songs = List(pauses.working) {
                    launch {
                        while (true) {
                            val song = plan.getOrNull(next.getAndIncrement()) ?: break
                            val outcome = lookUpPatiently(song, pauses) { lastTry -> lookUp(song, tally.completed + tally.failed, lastTry) }
                            tally.add(outcome)?.let { throw Halt(it) }
                            onCount(tally.completed, tally.failed)
                        }
                    }
                }
                songs.joinAll()
                skip.cancel()
            }
            RunEnd.FINISHED
        } catch (halt: Halt) {
            halt.end
        }
        return RunResult(tally.completed, tally.failed, end)
    }

    /** A source that stays busy costs its kind for this song, never the rest of the run. */
    private suspend fun lookUpPatiently(
        song: PlannedEnrichment,
        pauses: Pauses,
        lookUp: suspend (lastTry: Boolean) -> SongOutcome,
    ): SongOutcome {
        for (round in 1..BUSY_ROUNDS) {
            val lastTry = round == BUSY_ROUNDS || pauses.skipped.isCompleted
            val outcome = lookUp(lastTry)
            if (outcome !is SongOutcome.Busy) return outcome
            if (lastTry) break
            if (pauses.waiting.incrementAndGet() == pauses.working) onBusy(outcome.source, busyPauseMs)
            try {
                withTimeoutOrNull(busyPauseMs) { pauses.skipped.await() }
            } finally {
                pauses.waiting.decrementAndGet()
            }
        }
        return SongOutcome.Looked(song.kinds.associateWith { SongInfoState.FAILED })
    }

    private class Pauses(val working: Int) {
        val waiting = AtomicInteger()
        val skipped = CompletableDeferred<Unit>()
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
                is SongOutcome.Busy -> Unit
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
