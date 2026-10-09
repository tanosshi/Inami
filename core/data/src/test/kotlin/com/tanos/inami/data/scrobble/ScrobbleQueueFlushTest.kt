package com.tanos.inami.data.scrobble

import com.tanos.inami.data.internal.PendingScrobble
import com.tanos.inami.model.Scrobble
import java.io.IOException
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ScrobbleQueueFlushTest {

    @Test
    fun `sends oldest first in batches and removes each sent batch`() = runTest {
        val queue = pending(120)
        val batches = mutableListOf<List<Long>>()
        val removed = mutableListOf<String>()
        val flush = ScrobbleQueueFlush(
            sendBatch = { batch -> batches += batch.map(Scrobble::timestampSec); ScrobbleSendOutcome.Accepted },
            sendOne = { error("single sends are only for refused batches") },
            remove = { removed += it },
            spacingMs = 0,
        )

        val result = flush.run(queue.shuffled())

        assertEquals(120, result.sent)
        assertNull(result.error)
        assertEquals(listOf(50, 50, 20), batches.map { it.size })
        assertEquals((0L until 120L).toList(), batches.flatten())
        assertEquals(queue.map(PendingScrobble::key).toSet(), removed.toSet())
    }

    @Test
    fun `network failure stops the run and keeps the rest queued`() = runTest {
        val failure = IOException("offline")
        var calls = 0
        val removed = mutableListOf<String>()
        val flush = ScrobbleQueueFlush(
            sendBatch = { if (calls++ == 0) ScrobbleSendOutcome.Accepted else ScrobbleSendOutcome.Retry(failure) },
            sendOne = { error("unused") },
            remove = { removed += it },
            spacingMs = 0,
        )

        val result = flush.run(pending(150))

        assertEquals(50, result.sent)
        assertEquals(failure, result.error)
        assertEquals(2, calls)
        assertEquals(50, removed.size)
    }

    @Test
    fun `refused batch is resent one by one so only the bad entry is dropped`() = runTest {
        val bad = 3L
        val sentSingles = mutableListOf<Long>()
        val removed = mutableListOf<String>()
        val flush = ScrobbleQueueFlush(
            sendBatch = { ScrobbleSendOutcome.Rejected(IllegalArgumentException("invalid parameters")) },
            sendOne = { scrobble ->
                if (scrobble.timestampSec == bad) {
                    ScrobbleSendOutcome.Rejected(IllegalArgumentException("bad"))
                } else {
                    sentSingles += scrobble.timestampSec
                    ScrobbleSendOutcome.Accepted
                }
            },
            remove = { removed += it },
            spacingMs = 0,
        )

        val result = flush.run(pending(5))

        assertEquals(4, result.sent)
        assertNull(result.error)
        assertEquals(listOf(0L, 1L, 2L, 4L), sentSingles)
        assertEquals(5, removed.size)
    }

    @Test
    fun `retry while isolating a refused batch keeps the unsent entries`() = runTest {
        val removed = mutableListOf<String>()
        val flush = ScrobbleQueueFlush(
            sendBatch = { ScrobbleSendOutcome.Rejected(IllegalStateException("refused")) },
            sendOne = { scrobble ->
                if (scrobble.timestampSec < 2L) ScrobbleSendOutcome.Accepted else ScrobbleSendOutcome.Retry(IOException("lost"))
            },
            remove = { removed += it },
            spacingMs = 0,
        )

        val result = flush.run(pending(6))

        assertEquals(2, result.sent)
        assertTrue(result.error is IOException)
        assertEquals(listOf("0", "1"), removed)
    }

    private fun pending(count: Int): List<PendingScrobble> = List(count) { index ->
        PendingScrobble(
            key = index.toString(),
            scrobble = Scrobble(artist = "Artist", track = "Track $index", album = null, timestampSec = index.toLong(), durationSec = 200),
        )
    }
}
