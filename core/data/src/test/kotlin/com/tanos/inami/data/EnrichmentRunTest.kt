package com.tanos.inami.data

import com.tanos.inami.model.CustomProviderCategory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class EnrichmentRunTest {
    @Test
    fun `snapshot round trips category progress`() {
        val snapshot = newEnrichmentRun(
            runId = "run-1",
            requestedCategories = setOf("lyrics", "artwork"),
            totalSongs = 2,
            previous = null,
            nowMillis = 100L,
        ).updateCategory(
            EnrichmentCategoryProgress(
                songId = 7L,
                songTitle = "Track",
                category = "lyrics",
                state = EnrichmentCategoryState.FAILED,
                reason = "No match",
                retrySafe = true,
                attempt = 2,
                updatedAtMillis = 200L,
            ),
        )

        val restored = requireNotNull(EnrichmentRunCodec.decode(EnrichmentRunCodec.encode(snapshot)))

        assertEquals(snapshot, restored)
        assertEquals(1, restored.warningCount)
        assertEquals("lyrics", restored.currentCategory)
    }

    @Test
    fun `replacement records superseded active run`() {
        val first = newEnrichmentRun("first", setOf("lyrics"), 10, null, 100L)
        val second = newEnrichmentRun("second", setOf("artwork"), 10, first, 200L)

        assertEquals(listOf("first"), second.supersededRunIds)
        assertEquals("second", second.runId)
    }

    @Test
    fun `completed run is not marked superseded`() {
        val first = newEnrichmentRun("first", setOf("lyrics"), 1, null, 100L)
            .copy(state = EnrichmentRunState.COMPLETED)
        val second = newEnrichmentRun("second", setOf("lyrics"), 1, first, 200L)

        assertTrue(second.supersededRunIds.isEmpty())
        assertFalse(first.isActive)
    }

    @Test
    fun `a long run stays small and still counts every warning`() {
        var run = newEnrichmentRun("run", setOf("lyrics", "covers"), 5_000, null, 100L)
        repeat(5_000) { index ->
            run = run.updateCategories(
                listOf(
                    progress(index.toLong(), "lyrics", EnrichmentCategoryState.NO_MATCH),
                    progress(index.toLong(), "covers", EnrichmentCategoryState.SUCCESSFUL),
                ),
            )
        }

        assertEquals(60, run.items.size)
        assertEquals(5_000, run.warningCount)
        assertEquals(4_999L, run.items.last().songId)
    }

    @Test
    fun `a request survives being stored`() {
        val request = EnrichmentRequest(EnrichmentMode.MISSES, setOf(CustomProviderCategory.LYRICS), askedAtMillis = 42L)

        assertEquals(request, EnrichmentRunCodec.decodeRequest(EnrichmentRunCodec.encodeRequest(request)))
        assertEquals(null, EnrichmentRunCodec.decodeRequest(null))
    }

    private fun progress(songId: Long, category: String, state: EnrichmentCategoryState) =
        EnrichmentCategoryProgress(songId, "Track", category, state, updatedAtMillis = songId)
}
