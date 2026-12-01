package com.tanos.inami.provider.youtube.data.internal

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SharedCallsTest {

    @Test
    fun `callers asking at the same time share one call`() = runTest {
        val calls = SharedCalls<String, String>(this)
        var runs = 0

        val results = List(3) {
            async {
                calls.join("song") {
                    runs++
                    delay(100L)
                    "url"
                }
            }
        }.awaitAll()

        assertEquals(listOf("url", "url", "url"), results)
        assertEquals(1, runs)
    }

    @Test
    fun `the call keeps running while anyone still waits`() = runTest {
        val calls = SharedCalls<String, String>(this)
        val first = launch { calls.join("song") { delay(1_000L); "url" } }
        runCurrent()
        val second = async { calls.join("song") { error("must join the running call") } }
        runCurrent()

        first.cancel()

        assertEquals("url", second.await())
    }

    @Test
    fun `the call stops once its last caller leaves`() = runTest {
        val calls = SharedCalls<String, String>(this)
        val stopped = CompletableDeferred<Unit>()
        val caller = launch {
            calls.join("song") {
                try {
                    delay(60_000L)
                    "url"
                } finally {
                    stopped.complete(Unit)
                }
            }
        }
        runCurrent()

        caller.cancel()
        runCurrent()

        assertTrue(stopped.isCompleted)
    }
}
