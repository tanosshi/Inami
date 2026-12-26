package com.tanos.inami.feature.streaming.download

import com.tanos.inami.model.DownloadState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DownloadsPageTest {
    private fun items(vararg states: DownloadState) = states.mapIndexed { index, state -> DownloadItem("$index", "Song $index", state) }
    private fun running(progress: Float) = DownloadState.Running(progress = progress, etaSeconds = 0, line = "")
    private val failed = DownloadState.Failed("No connection")
    private val saved = DownloadState.Completed("content://song")

    @Test
    fun `problems come before the queue and saved songs last`() {
        val groups = items(saved, DownloadState.Queued, running(0.5f), DownloadState.Cancelled, failed).toGroups(emptySet())

        assertEquals(
            listOf(
                DownloadSection.ATTENTION, DownloadSection.RUNNING, DownloadSection.QUEUED,
                DownloadSection.STOPPED, DownloadSection.SAVED,
            ),
            groups.map { it.section },
        )
    }

    @Test
    fun `a long queue is cut until it is opened`() {
        val queue = List(300) { DownloadItem("$it", "Song $it", DownloadState.Queued) }

        val cut = queue.toGroups(emptySet()).single()
        assertEquals(GROUP_PREVIEW, cut.items.size)
        assertEquals(295, cut.hidden)
        assertEquals(0, queue.toGroups(setOf(DownloadSection.QUEUED)).single().hidden)
        // "Show 1 more" would take as much room as the row itself.
        assertEquals(0, queue.take(GROUP_PREVIEW + 1).toGroups(emptySet()).single().hidden)
    }

    @Test
    fun `progress grows when a song of the batch finishes`() {
        val before = batchProgress(DownloadCounts.of(items(running(0.9f), DownloadState.Queued, DownloadState.Queued)), batchSize = 3)
        val after = batchProgress(DownloadCounts.of(items(saved, running(0f), DownloadState.Queued)), batchSize = 3)

        assertTrue("$before then $after", after > before)
    }

    @Test
    fun `the card leaves when nothing is left`() {
        assertNull(heroState(DownloadCounts.of(items(saved, failed)), batchSize = 0))
        assertEquals("2 songs left", heroState(DownloadCounts.of(items(running(0f), DownloadState.Queued)), 2)?.title)
        assertEquals(HeroPhase.PAUSED, heroState(DownloadCounts.of(items(DownloadState.Paused)), 1)?.phase)
        val wifi = DownloadItem("1", "Song", DownloadState.Queued, waitsForWifi = true)
        assertEquals(HeroPhase.WAITING_FOR_WIFI, heroState(DownloadCounts.of(listOf(wifi)), 1)?.phase)
    }

    @Test
    fun `search only mentions downloads that are news`() {
        assertNull(downloadSummary(items(saved, DownloadState.Cancelled)))
        assertEquals("Saving 1 song, 1 failed", downloadSummary(items(running(0f), failed))?.text)
        assertEquals("1 download failed", downloadSummary(items(saved, failed))?.text)
        assertEquals("1 song can't be saved yet", downloadSummary(items(DownloadState.WaitingForPermission("No folder")))?.text)
    }
}
