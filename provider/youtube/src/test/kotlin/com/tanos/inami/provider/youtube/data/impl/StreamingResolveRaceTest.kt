package com.tanos.inami.provider.youtube.data.impl

import com.tanos.inami.provider.youtube.data.internal.HedgedTask
import com.tanos.inami.provider.youtube.data.internal.raceHedged
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class StreamingResolveRaceTest {

    @Test
    fun `yt-dlp leads once every quick source was refused for the song`() {
        fun order(quickRefused: Boolean, ytDlp: Long?) =
            engineStages(hasQuick = true, quickRefused = quickRefused, ytDlpStartAfterMs = ytDlp).map { it.key }

        assertEquals(listOf(EngineStage.QUICK, EngineStage.YT_DLP), order(quickRefused = false, ytDlp = 3_000L))
        assertEquals(listOf(EngineStage.YT_DLP, EngineStage.QUICK), order(quickRefused = true, ytDlp = 3_000L))
        assertEquals(listOf(EngineStage.QUICK), order(quickRefused = true, ytDlp = null))
    }

    @Test
    fun `returns the first success without waiting for an uncancellable loser`() = runTest {
        val (winner, failures) = raceHedged(
            scope = this,
            tasks = listOf(HedgedTask("direct", 0L), HedgedTask("ytdlp", 0L)),
            run = { task ->
                when (task) {
                    "direct" -> {
                        delay(10)
                        "stream-url"
                    }
                    else -> withContext(NonCancellable) {
                        delay(60_000)
                        "slow-url"
                    }
                }
            },
        )

        assertEquals("stream-url", winner)
        assertTrue(failures.isEmpty())
        assertTrue("winner must return before the slow loser finishes", currentTime < 60_000)
    }

    @Test
    fun `a fast lead never starts the hedge`() = runTest {
        val started = mutableListOf<String>()
        val (winner, _) = raceHedged(
            scope = this,
            tasks = listOf(HedgedTask("direct", 0L), HedgedTask("newpipe", 700L)),
            run = { task ->
                started += task
                delay(if (task == "direct") 300L else 50L)
                task
            },
        )
        advanceUntilIdle()

        assertEquals("direct", winner)
        assertEquals(listOf("direct"), started)
    }

    @Test
    fun `a slow lead is hedged once its time is up`() = runTest {
        val (winner, _) = raceHedged(
            scope = this,
            tasks = listOf(HedgedTask("direct", 0L), HedgedTask("newpipe", 700L)),
            run = { task ->
                delay(if (task == "direct") 5_000L else 100L)
                task
            },
        )

        assertEquals("newpipe", winner)
        assertEquals(800L, currentTime)
    }

    @Test
    fun `a failure starts the next task at once`() = runTest {
        val (winner, failures) = raceHedged(
            scope = this,
            tasks = listOf(HedgedTask("direct", 0L), HedgedTask("ytdlp", 30_000L)),
            run = { task ->
                delay(50L)
                if (task == "direct") error("bot check") else task
            },
        )

        assertEquals("ytdlp", winner)
        assertEquals(listOf("direct"), failures.map { it.first })
        assertEquals(100L, currentTime)
    }

    @Test
    fun `aggregates every failure when no task succeeds`() = runTest {
        val outcomes = mutableListOf<String>()
        val (winner, failures) = raceHedged(
            scope = this,
            tasks = listOf(HedgedTask("a", 0L), HedgedTask("b", 1_000L)),
            run = { task -> error("$task broke") },
            onOutcome = { task, outcome -> outcomes += "$task:${outcome.isSuccess}" },
        )

        assertNull(winner)
        assertEquals(2, failures.size)
        assertEquals(setOf("a:false", "b:false"), outcomes.toSet())
        assertEquals("the second task must not wait for its own start time", 0L, currentTime)
    }

    @Test
    fun `a task's own timeout counts as its failure`() = runTest {
        val outcomes = mutableListOf<String>()
        val (winner, failures) = raceHedged(
            scope = this,
            tasks = listOf(HedgedTask("hangs", 0L), HedgedTask("works", 10_000L)),
            run = { task ->
                if (task == "hangs") withTimeout(1_000L) { delay(60_000L) }
                task
            },
            onOutcome = { task, outcome -> outcomes += "$task:${outcome.isSuccess}" },
        )

        assertEquals("works", winner)
        assertEquals(listOf("hangs"), failures.map { it.first })
        assertEquals(listOf("hangs:false", "works:true"), outcomes)
        assertEquals(1_000L, currentTime)
    }

    @Test
    fun `cancelled loser is not reported as a failure`() = runTest {
        val outcomes = mutableListOf<String>()
        val (winner, _) = raceHedged(
            scope = this,
            tasks = listOf(HedgedTask("fast", 0L), HedgedTask("slow", 0L)),
            run = { task ->
                delay(if (task == "fast") 10L else 60_000L)
                task
            },
            onOutcome = { task, outcome -> outcomes += "$task:${outcome.isSuccess}" },
        )

        runCurrent()
        assertEquals("fast", winner)
        assertEquals(listOf("fast:true"), outcomes)
    }

    @Test
    fun `cancelling the caller cancels every task`() = runTest {
        val cancelled = CompletableDeferred<Unit>()
        val caller = launch {
            raceHedged(
                scope = this@runTest,
                tasks = listOf(HedgedTask("slow", 0L)),
                run = { task ->
                    try {
                        delay(60_000L)
                        task
                    } finally {
                        cancelled.complete(Unit)
                    }
                },
            )
        }
        delay(100L)
        caller.cancel()
        runCurrent()

        assertTrue(cancelled.isCompleted)
    }
}
