package com.tanos.inami.feature.shell.settings

import com.tanos.inami.data.EnrichmentCategoryProgress
import com.tanos.inami.data.EnrichmentCategoryState
import com.tanos.inami.data.EnrichmentRunSnapshot
import com.tanos.inami.data.EnrichmentRunState
import com.tanos.inami.data.EnrichmentStatus
import com.tanos.inami.data.ScanState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class EnrichmentIndicatorTest {
    @Test
    fun `running warning keeps progress and exposes actions`() {
        val model = enrichmentIndicatorUiModel(
            scanState = ScanState.Idle,
            status = EnrichmentStatus.Idle,
            run = run(
                state = EnrichmentRunState.RUNNING,
                completed = 8,
                total = 10,
                items = listOf(
                    EnrichmentCategoryProgress(
                        songId = 1,
                        songTitle = "Song",
                        category = "LYRICS",
                        state = EnrichmentCategoryState.FAILED,
                        retrySafe = true,
                        updatedAtMillis = 2,
                    ),
                ),
            ),
        )

        assertEquals(EnrichmentIndicatorMode.WARNING, model.mode)
        assertEquals(0.8f, model.progress)
        assertEquals(1, model.failed)
        assertTrue(model.retryable)
        assertFalse(model.dismissible)
    }

    @Test
    fun `completed warning remains actionable`() {
        val model = enrichmentIndicatorUiModel(
            scanState = ScanState.Idle,
            status = EnrichmentStatus.Completed(enriched = 8, failed = 2),
            run = run(
                state = EnrichmentRunState.COMPLETED_WITH_WARNINGS,
                completed = 8,
                total = 10,
                failed = 2,
            ),
        )

        assertEquals(EnrichmentIndicatorMode.WARNING, model.mode)
        assertTrue(model.retryable)
        assertTrue(model.dismissible)
    }

    @Test
    fun `successful completion has stable result count`() {
        val model = enrichmentIndicatorUiModel(
            scanState = ScanState.Idle,
            status = EnrichmentStatus.Completed(enriched = 10, failed = 0),
            run = run(
                state = EnrichmentRunState.COMPLETED,
                completed = 10,
                total = 10,
            ),
        )

        assertEquals(EnrichmentIndicatorMode.SUCCESS, model.mode)
        assertEquals(10, model.completed)
        assertFalse(model.retryable)
    }

    @Test
    fun `scan status takes visual priority`() {
        val model = enrichmentIndicatorUiModel(
            scanState = ScanState.Scanning(scanned = 2, total = 4),
            status = EnrichmentStatus.Failed("Stopped", failedCount = 3),
            run = run(state = EnrichmentRunState.FAILED, failed = 3),
        )

        assertEquals(EnrichmentIndicatorMode.SCANNING, model.mode)
        assertEquals("Scanning library", model.description)
    }

    @Test
    fun `error dialog explains failure and reports provider reason`() {
        val message = enrichmentErrorDialogMessage(
            status = EnrichmentStatus.Failed("Enrichment stopped because the network was unavailable", failedCount = 1),
            run = run(
                state = EnrichmentRunState.FAILED,
                failed = 1,
                items = listOf(
                    EnrichmentCategoryProgress(
                        songId = 1,
                        songTitle = "Song",
                        category = "LYRICS",
                        state = EnrichmentCategoryState.FAILED,
                        reason = "Provider timed out",
                        updatedAtMillis = 2,
                    ),
                ),
            ),
        )

        assertTrue(message.contains("network was unavailable"))
        assertTrue(message.contains("Provider timed out"))
        assertTrue(message.contains("adjust providers"))
    }

    private fun run(
        state: EnrichmentRunState,
        completed: Int = 0,
        failed: Int = 0,
        total: Int = 0,
        items: List<EnrichmentCategoryProgress> = emptyList(),
    ) = EnrichmentRunSnapshot(
        runId = "run-1",
        state = state,
        requestedCategories = setOf("LYRICS"),
        startedAtMillis = 1,
        updatedAtMillis = 2,
        completedSongs = completed,
        failedSongs = failed,
        totalSongs = total,
        items = items,
    )
}
