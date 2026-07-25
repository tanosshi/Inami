package com.tanos.inami.data.impl

import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class StreamingResolveRaceTest {

    @Test
    fun `returns the first success without waiting for an uncancellable loser`() = runTest {
        val (winner, failures) = raceFirstSuccess(
            scope = this,
            tasks = listOf("newpipe", "ytdlp"),
            run = { task ->
                when (task) {
                    "newpipe" -> {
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
    fun `aggregates every failure when no task succeeds`() = runTest {
        val outcomes = mutableListOf<String>()
        val (winner, failures) = raceFirstSuccess(
            scope = this,
            tasks = listOf("a", "b"),
            run = { task -> error("$task broke") },
            onOutcome = { task, outcome -> outcomes += "$task:${outcome.isSuccess}" },
        )

        assertNull(winner)
        assertEquals(2, failures.size)
        assertEquals(setOf("a:false", "b:false"), outcomes.toSet())
    }

    @Test
    fun `cancelled loser is not reported as a backend failure`() = runTest {
        val outcomes = mutableListOf<String>()
        val (winner, _) = raceFirstSuccess(
            scope = this,
            tasks = listOf("fast", "slow"),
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
    fun `late loser outcome is still reported after the winner returns`() = runTest {
        val outcomes = mutableListOf<String>()
        val (winner, _) = raceFirstSuccess(
            scope = this,
            tasks = listOf("fast", "slow"),
            run = { task ->
                if (task == "slow") withContext(NonCancellable) { delay(5_000) }
                task
            },
            onOutcome = { task, outcome -> synchronized(outcomes) { outcomes += "$task:${outcome.isSuccess}" } },
        )

        assertEquals("fast", winner)
        delay(10_000)
        assertTrue("slow:true" in outcomes)
    }
}
