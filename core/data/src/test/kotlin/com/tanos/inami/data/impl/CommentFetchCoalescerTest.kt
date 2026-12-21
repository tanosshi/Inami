package com.tanos.inami.data.impl

import com.tanos.inami.data.EnrichedComment
import com.tanos.inami.data.metadata.CommentsFetchException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class CommentFetchCoalescerTest {

    private val dispatcher = StandardTestDispatcher()
    private var now = 0L

    private fun TestScope.coalescer() =
        CommentFetchCoalescer<String>(backgroundScope, dispatcher, emptyTtlMs = 1_000L, clock = { now })

    @Test
    fun `concurrent callers share one fetch and partials reach the waiting caller`() = runTest(dispatcher) {
        val coalescer = coalescer()
        val release = CompletableDeferred<Unit>()
        var runs = 0
        val partials = mutableListOf<List<EnrichedComment>>()
        val block: suspend ((List<EnrichedComment>) -> Unit) -> List<EnrichedComment> = { publish ->
            runs++
            publish(listOf(comment("early")))
            release.await()
            listOf(comment("early"), comment("late"))
        }

        val first = async { coalescer.fetch("song", false, { partials += it }, block) }
        val second = async { coalescer.fetch("song", false, null, block) }
        advanceUntilIdle()
        release.complete(Unit)

        assertEquals(listOf("early", "late"), first.await().map { it.text })
        assertEquals(listOf("early", "late"), second.await().map { it.text })
        assertEquals(1, runs)
        assertEquals(listOf("early"), partials.first().map { it.text })
    }

    @Test
    fun `empty result is remembered until ttl or forced retry`() = runTest(dispatcher) {
        val coalescer = coalescer()
        var runs = 0
        val empty: suspend ((List<EnrichedComment>) -> Unit) -> List<EnrichedComment> = {
            runs++
            throw CommentsFetchException("none")
        }

        repeat(2) { expectEmpty { coalescer.fetch("song", false, null, empty) } }
        assertEquals(1, runs)

        expectEmpty { coalescer.fetch("song", true, null, empty) }
        assertEquals(2, runs)

        now += 1_001L
        expectEmpty { coalescer.fetch("song", false, null, empty) }
        assertEquals(3, runs)
    }

    @Test
    fun `failures other than empty are not remembered`() = runTest(dispatcher) {
        val coalescer = coalescer()
        var runs = 0
        val offline: suspend ((List<EnrichedComment>) -> Unit) -> List<EnrichedComment> = {
            runs++
            throw IllegalStateException("offline")
        }

        repeat(2) {
            runCatching { coalescer.fetch("song", false, null, offline) }
                .onSuccess { fail("expected failure") }
                .onFailure { assertTrue(it is IllegalStateException) }
        }
        assertEquals(2, runs)
    }

    private suspend fun expectEmpty(call: suspend () -> Unit) {
        runCatching { call() }
            .onSuccess { fail("expected CommentsFetchException") }
            .onFailure { assertTrue(it is CommentsFetchException) }
    }

    private fun comment(text: String) = EnrichedComment(
        provider = "YouTube",
        user = "listener",
        text = text,
        profile = "",
        date = "",
        streamPositionMs = null,
    )
}
