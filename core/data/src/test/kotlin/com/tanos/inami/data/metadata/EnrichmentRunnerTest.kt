package com.tanos.inami.data.metadata

import com.tanos.inami.data.SongInfoState
import com.tanos.inami.model.CustomProviderCategory.COVERS
import com.tanos.inami.model.CustomProviderCategory.LYRICS
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class EnrichmentRunnerTest {
    private val found = SongOutcome.Looked(mapOf(LYRICS to SongInfoState.FOUND))
    private val unanswered = SongOutcome.Looked(mapOf(LYRICS to SongInfoState.FAILED, COVERS to SongInfoState.FAILED))

    private fun songs(count: Int) = List(count) { PlannedEnrichment(it + 1L, setOf(LYRICS, COVERS)) }

    @Test
    fun `every song is looked up once and the count ends at the total`() = runTest {
        val seen = mutableListOf<Long>()
        val counts = mutableListOf<Int>()

        val result = EnrichmentRunner(onCount = { completed, failed -> counts += completed + failed })
            .run(songs(25), completedBefore = 10) { song, _, _ ->
                delay(song.songId)
                seen += song.songId
                if (song.songId % 5 == 0L) SongOutcome.Skipped else found
            }

        assertEquals((1L..25L).toList(), seen.sorted())
        assertEquals(RunResult(completed = 35, failed = 0, end = RunEnd.FINISHED), result)
        assertEquals(35, counts.last())
    }

    @Test
    fun `a slow song holds up only its own place`() = runTest {
        EnrichmentRunner().run(songs(31)) { song, _, _ ->
            delay(if (song.songId == 1L) 1_000 else 100)
            found
        }

        assertEquals(1_000L, currentTime)
    }

    @Test
    fun `a source that stays busy is asked three times and then costs one song`() = runTest {
        val tries = mutableListOf<Boolean>()

        val result = EnrichmentRunner(parallelSongs = 1).run(songs(3)) { song, _, lastTry ->
            if (song.songId != 1L) return@run found
            tries += lastTry
            SongOutcome.Busy("Deezer")
        }

        assertEquals(listOf(false, false, true), tries)
        assertEquals(RunResult(completed = 2, failed = 1, end = RunEnd.FINISHED), result)
        assertEquals(120_000L, currentTime)
    }

    @Test
    fun `the run only counts as waiting when every song waits`() = runTest {
        val waits = mutableListOf<Pair<String, Long>>()

        EnrichmentRunner(parallelSongs = 2, onBusy = { source, _ -> waits += source to currentTime }).run(songs(3)) { song, _, lastTry ->
            when {
                lastTry || song.songId == 1L && currentTime > 0 -> found
                song.songId == 1L -> SongOutcome.Busy("Deezer")
                else -> {
                    delay(1_000)
                    if (song.songId == 3L) SongOutcome.Busy("iTunes") else found
                }
            }
        }

        assertEquals("iTunes" to 2_000L, waits.first())
    }

    @Test
    fun `skipping a busy source ends the pause and later ones`() = runTest {
        val skip = CompletableDeferred<Unit>()
        val result = async {
            EnrichmentRunner(parallelSongs = 1, awaitSkip = { skip.await() }).run(songs(3)) { _, _, _ -> SongOutcome.Busy("Deezer") }
        }
        advanceTimeBy(5_000)
        skip.complete(Unit)

        assertEquals(RunResult(completed = 0, failed = 3, end = RunEnd.FINISHED), result.await())
        assertEquals(5_000L, currentTime)
    }

    @Test
    fun `eight unanswered songs in a row stop the run`() = runTest {
        var asked = 0
        val result = EnrichmentRunner(parallelSongs = 1).run(songs(100)) { _, _, _ ->
            asked++
            unanswered
        }

        assertEquals(RunEnd.UNANSWERED, result.end)
        assertEquals(8, asked)
    }

    @Test
    fun `an answer in between keeps the run going`() = runTest {
        val result = EnrichmentRunner(parallelSongs = 1).run(songs(40)) { song, _, _ ->
            if (song.songId % 7 == 0L) found else unanswered
        }

        assertEquals(RunEnd.FINISHED, result.end)
        assertEquals(5, result.completed)
        assertEquals(35, result.failed)
    }

    @Test
    fun `three broken songs in a row stop the run`() = runTest {
        val result = EnrichmentRunner(parallelSongs = 1).run(songs(100)) { _, _, _ -> SongOutcome.Failed }

        assertEquals(RunResult(completed = 0, failed = 3, end = RunEnd.FAILING), result)
    }

    @Test
    fun `losing the connection ends the songs in progress at once`() = runTest {
        var finishedLate = 0
        val result = EnrichmentRunner().run(songs(100)) { song, _, _ ->
            if (song.songId == 2L) return@run SongOutcome.Offline
            delay(10_000)
            finishedLate++
            found
        }

        assertEquals(RunEnd.OFFLINE, result.end)
        assertEquals(0, finishedLate)
        assertTrue(currentTime < 10_000L)
    }
}
