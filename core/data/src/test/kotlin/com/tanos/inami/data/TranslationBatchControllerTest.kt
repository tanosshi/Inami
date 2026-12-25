package com.tanos.inami.data

import com.tanos.inami.data.work.forEachBounded
import com.tanos.inami.data.work.translationSongParallelism
import com.tanos.inami.database.TranslationCandidateRow
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.yield
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.atomic.AtomicInteger

class TranslationBatchControllerTest {

    private fun row(id: Long, lang: String?, has: Boolean) =
        TranslationCandidateRow(songId = id, title = "T$id", artist = "A$id", translatedLang = lang, hasTranslation = has, lyricsBytes = 1_000)

    @Test
    fun `cached translations for the target are filtered out`() {
        val candidates = listOf(
            row(1, "en", true),   // cached hit — skip
            row(2, "de", true),   // wrong language — re-translate
            row(3, null, false),  // never translated
            row(4, "en", false),  // lang set but empty text — re-translate
        )
        val pending = pendingTranslationCandidates(candidates, "en")
        assertEquals(listOf(2L, 3L, 4L), pending.map { it.songId })
    }

    @Test
    fun `all cached yields empty pending`() {
        val candidates = listOf(row(1, "en", true), row(2, "en", true))
        assertTrue(pendingTranslationCandidates(candidates, "en").isEmpty())
    }

    @Test
    fun `the plan counts what is left and its data both ways`() {
        val left = pendingTranslationCandidates(listOf(row(1, "en", true), row(2, null, false), row(3, "de", true)), "en")
        assertEquals(LibraryTranslationPlan(songs = 2, bytes = 6_000), left.toPlan())
    }

    @Test
    fun `persisted worker reclaims its run after process recreation`() {
        val controller = TranslationBatchController()

        assertTrue(controller.claimRun("persisted-run"))
        assertTrue(controller.isCurrentRun("persisted-run"))
        assertTrue(controller.claimRun("persisted-run"))
        assertFalse(controller.claimRun("newer-run"))
    }

    @Test
    fun `begin sets running status with totals`() {
        val controller = TranslationBatchController()
        controller.begin(
            listOf(
                TranslationBatchItem(1, "Song A", "Artist"),
                TranslationBatchItem(2, "Song B", "Artist"),
            ),
        )
        val status = controller.status.value
        assertTrue(status is TranslationBatchStatus.Running)
        assertEquals(2, (status as TranslationBatchStatus.Running).total)
        assertEquals(2, controller.items.value.size)
        assertTrue(controller.items.value.all { it.state == TranslationItemState.PENDING })
    }

    @Test
    fun `updateItem changes only the matching song`() {
        val controller = TranslationBatchController()
        controller.begin(
            listOf(
                TranslationBatchItem(1, "Song A", "Artist"),
                TranslationBatchItem(2, "Song B", "Artist"),
            ),
        )
        controller.updateItem(2, TranslationItemState.TRANSLATED, detail = "Mozhi")
        assertEquals(TranslationItemState.PENDING, controller.items.value.first { it.songId == 1L }.state)
        val updated = controller.items.value.first { it.songId == 2L }
        assertEquals(TranslationItemState.TRANSLATED, updated.state)
        assertEquals("Mozhi", updated.detail)
    }

    @Test
    fun `complete and markStopped set terminal statuses`() {
        val controller = TranslationBatchController()
        controller.begin(listOf(TranslationBatchItem(1, "Song A", "Artist")))
        controller.updateItem(1, TranslationItemState.TRANSLATING)
        controller.complete(translated = 3, skipped = 2, failed = 1)
        assertEquals(
            TranslationBatchStatus.Completed(translated = 3, skipped = 2, failed = 1),
            controller.status.value,
        )
        controller.markStopped()
        assertEquals(TranslationBatchStatus.Stopped, controller.status.value)
        assertEquals(TranslationItemState.STOPPED, controller.items.value.single().state)
    }

    @Test
    fun `song parallelism remains bulk even with every provider enabled`() {
        assertEquals(4, translationSongParallelism(providerCount = 1))
        assertEquals(2, translationSongParallelism(providerCount = 5))
    }

    @Test
    fun `bounded processor translates multiple songs concurrently within limit`() = runTest {
        val active = AtomicInteger()
        val maxActive = AtomicInteger()
        val firstPairStarted = CompletableDeferred<Unit>()
        val processed = mutableListOf<Int>()

        listOf(1, 2, 3, 4).forEachBounded(parallelism = 2) { item ->
            val running = active.incrementAndGet()
            maxActive.updateAndGet { current -> maxOf(current, running) }
            if (running == 2) firstPairStarted.complete(Unit)
            firstPairStarted.await()
            yield()
            processed += item
            active.decrementAndGet()
        }

        assertEquals(2, maxActive.get())
        assertEquals(listOf(1, 2, 3, 4), processed.sorted())
    }

    @Test
    fun `logs are capped and keep the newest entries`() {
        val controller = TranslationBatchController()
        repeat(250) { controller.log("line $it") }
        assertEquals(200, controller.logs.value.size)
        assertEquals("line 249", controller.logs.value.last().message)
    }
}
