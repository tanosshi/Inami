package com.tanos.inami.data

import com.tanos.inami.database.TranslationCandidateRow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TranslationBatchControllerTest {

    private fun row(id: Long, lang: String?, has: Boolean) =
        TranslationCandidateRow(songId = id, title = "T$id", artist = "A$id", translatedLang = lang, hasTranslation = has)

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
        controller.complete(translated = 3, skipped = 2, failed = 1)
        assertEquals(
            TranslationBatchStatus.Completed(translated = 3, skipped = 2, failed = 1),
            controller.status.value,
        )
        controller.markStopped()
        assertEquals(TranslationBatchStatus.Stopped, controller.status.value)
    }

    @Test
    fun `logs are capped and keep the newest entries`() {
        val controller = TranslationBatchController()
        repeat(250) { controller.log("line $it") }
        assertEquals(200, controller.logs.value.size)
        assertEquals("line 249", controller.logs.value.last().message)
    }
}
