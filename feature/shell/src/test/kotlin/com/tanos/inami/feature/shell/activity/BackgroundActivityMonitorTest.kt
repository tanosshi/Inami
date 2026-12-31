package com.tanos.inami.feature.shell.activity

import com.tanos.inami.network.StreamingRepair
import com.tanos.inami.network.StreamingRepairState
import com.tanos.inami.network.StreamingRepairStep
import com.tanos.inami.data.SoulseekTransferPhase
import java.util.Optional
import com.tanos.inami.data.DownloadRecord
import com.tanos.inami.data.DownloadRepository
import com.tanos.inami.data.EnrichmentStatus
import com.tanos.inami.data.IndexState
import com.tanos.inami.data.LibraryRepository
import com.tanos.inami.data.LibraryUpgradeController
import com.tanos.inami.data.LibraryUpgradeState
import com.tanos.inami.data.LyricsIndexController
import com.tanos.inami.data.MetadataFileApplyState
import com.tanos.inami.data.UnfinishedFiles
import com.tanos.inami.data.MetadataService
import com.tanos.inami.data.PlaylistResolveController
import com.tanos.inami.data.ResolveStatus
import com.tanos.inami.data.ScanState
import com.tanos.inami.data.SoulseekDownloadController
import com.tanos.inami.data.SoulseekTransfer
import com.tanos.inami.data.TranslationBatchController
import com.tanos.inami.data.TranslationBatchStatus
import com.tanos.inami.model.DownloadState
import com.tanos.inami.model.Song
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BackgroundActivityMonitorTest {

    @Test
    fun `the Last fm history download shows its progress`() = runTest {
        val fixture = Fixture(this)
        val collector = launch { fixture.monitor.tasks.collect {} }

        fixture.lastFmHistory.value = com.tanos.inami.data.LastFmHistoryImportState.Downloading(
            username = "user",
            downloaded = 2_500,
            expectedTotal = 10_000,
            completedChunks = 3,
            currentChunkRecords = 200,
            estimatedRemainingRequests = 40,
            connectionLabel = "Wi-Fi",
        )
        runCurrent()
        val task = fixture.monitor.tasks.value.single()
        assertEquals(ActivityKind.LAST_FM, task.kind)
        assertEquals(ActivityPhase.RUNNING, task.phase)
        assertEquals(0.25f, task.progress)
        collector.cancel()
    }

    @Test
    fun `adding Last fm favourites shows in the app, not only in the notification`() = runTest {
        val fixture = Fixture(this)
        val collector = launch { fixture.monitor.tasks.collect {} }

        fixture.lastFmFavourites.value = com.tanos.inami.data.LastFmImportStatus(running = true, checked = 5, total = 20)
        runCurrent()
        val task = fixture.monitor.tasks.value.single()
        assertEquals(ActivityKind.LAST_FM, task.kind)
        assertEquals("Adding your Last.fm favourites", task.title)
        assertEquals(0.25f, task.progress)

        fixture.lastFmFavourites.value = com.tanos.inami.data.LastFmImportStatus(lastRunAtMs = 1, songCount = 20)
        runCurrent()
        assertEquals(ActivityPhase.DONE, fixture.monitor.tasks.value.single().phase)
        collector.cancel()
    }

    @Test
    fun `a finished download shows as done and clears itself`() = runTest {
        val fixture = Fixture(this)
        val collector = launch { fixture.monitor.tasks.collect {} }

        fixture.downloads.value = listOf(DownloadRecord("1", "Song", DownloadState.Running(0.5f, 10, "")))
        runCurrent()
        val running = fixture.monitor.tasks.value.single()
        assertEquals(ActivityPhase.RUNNING, running.phase)
        assertEquals(0.5f, running.progress)

        fixture.downloads.value = listOf(DownloadRecord("1", "Song", DownloadState.Completed("content://song")))
        runCurrent()
        assertEquals(ActivityPhase.DONE, fixture.monitor.tasks.value.single().phase)

        advanceTimeBy(4_100)
        runCurrent()
        assertTrue(fixture.monitor.tasks.value.isEmpty())
        collector.cancel()
    }

    @Test
    fun `a download waiting for a folder can be dismissed without hiding the next one`() = runTest {
        val fixture = Fixture(this)
        val collector = launch { fixture.monitor.tasks.collect {} }

        fixture.downloads.value = listOf(
            DownloadRecord(
                "1",
                "Song",
                DownloadState.WaitingForPermission("No folder permission", "Choose download folder"),
            ),
        )
        runCurrent()
        val blocked = fixture.monitor.tasks.value.single()
        assertEquals(ActivityPhase.BLOCKED, blocked.phase)
        assertEquals("Download needs a folder", blocked.title)

        fixture.monitor.dismiss(blocked)
        runCurrent()
        assertTrue(fixture.monitor.tasks.value.isEmpty())

        fixture.downloads.value = listOf(
            DownloadRecord(
                "1",
                "Song",
                DownloadState.WaitingForPermission("No folder permission", "Choose download folder"),
            ),
            DownloadRecord("2", "Next", DownloadState.Running(0.1f, 1, "")),
        )
        runCurrent()
        val next = fixture.monitor.tasks.value.single()
        assertEquals(ActivityPhase.RUNNING, next.phase)
        assertEquals("Downloading 2 songs", next.title)
        collector.cancel()
    }

    @Test
    fun `downloads that wait for Wi-Fi say so and can start anyway`() = runTest {
        val fixture = Fixture(this)
        val collector = launch { fixture.monitor.tasks.collect {} }
        fixture.downloads.value = listOf("1", "2").map { DownloadRecord(it, "Song", DownloadState.Queued, waitsForWifi = true) }
        runCurrent()
        val waiting = fixture.monitor.tasks.value.single()
        assertEquals(ActivityPhase.WAITING, waiting.phase)
        assertEquals("2 downloads wait for Wi-Fi", waiting.title)
        assertTrue(waiting.canStartNow)

        fixture.downloads.value = fixture.downloads.value.map { it.copy(waitsForWifi = false) }
        runCurrent()
        assertEquals(ActivityPhase.RUNNING, fixture.monitor.tasks.value.single().phase)
        collector.cancel()
    }

    @Test
    fun `old results are hidden but restored problems stay visible`() = runTest {
        val fixture = Fixture(this)
        fixture.downloads.value = listOf(DownloadRecord("1", "Song", DownloadState.Completed("content://song")))
        fixture.enrichment.value = EnrichmentStatus.Failed("Network error", failedCount = 3)
        val collector = launch { fixture.monitor.tasks.collect {} }
        runCurrent()

        val task = fixture.monitor.tasks.value.single()
        assertEquals(ActivityKind.ENRICHMENT, task.kind)
        assertEquals(ActivityPhase.ATTENTION, task.phase)
        collector.cancel()
    }

    @Test
    fun `dismissing a problem never hides the next run`() = runTest {
        val fixture = Fixture(this)
        val collector = launch { fixture.monitor.tasks.collect {} }
        val song = Song(id = 1, title = "Song", artist = "Artist", album = "Album", durationMs = 1, sourceUri = "x")

        fixture.enrichment.value = EnrichmentStatus.Processing(song, "Tags", completed = 1, total = 2)
        runCurrent()
        val firstRun = fixture.monitor.tasks.value.single().key
        fixture.enrichment.value = EnrichmentStatus.Completed(enriched = 1, failed = 1)
        runCurrent()
        val problem = fixture.monitor.tasks.value.single()
        fixture.monitor.dismiss(problem)
        runCurrent()
        assertTrue(fixture.monitor.tasks.value.isEmpty())
        verify { fixture.metadata.dismissEnrichmentRun() }

        fixture.enrichment.value = EnrichmentStatus.Processing(song, "Tags", completed = 0, total = 5)
        runCurrent()
        val secondRun = fixture.monitor.tasks.value.single()
        assertEquals(ActivityPhase.RUNNING, secondRun.phase)
        assertNotEquals(firstRun, secondRun.key)
        collector.cancel()
    }

    @Test
    fun `problems are listed before running work`() = runTest {
        val fixture = Fixture(this)
        val collector = launch { fixture.monitor.tasks.collect {} }

        fixture.scan.value = ScanState.Scanning(scanned = 10, total = 100)
        fixture.translation.value = TranslationBatchStatus.Running("Song", done = 1, total = 4)
        runCurrent()
        fixture.translation.value = TranslationBatchStatus.Completed(translated = 3, skipped = 0, failed = 1)
        runCurrent()

        assertEquals(
            listOf(ActivityKind.TRANSLATION, ActivityKind.LIBRARY_SCAN),
            fixture.monitor.tasks.value.map { it.kind },
        )
        collector.cancel()
        advanceUntilIdle()
    }

    @Test
    fun `a Soulseek download that waits for Wi-Fi can start now or be dropped`() = runTest {
        val fixture = Fixture(this)
        val collector = launch { fixture.monitor.tasks.collect {} }
        fixture.transfers.value = listOf(SoulseekTransfer(1, "Song", SoulseekTransferPhase.WAITING_FOR_WIFI))
        runCurrent()

        val task = fixture.monitor.tasks.value.single()
        assertEquals(ActivityPhase.WAITING, task.phase)
        assertTrue(task.canStartNow)
        fixture.monitor.resume(task)
        fixture.monitor.cancel(task)
        runCurrent()
        verify(exactly = 1) { fixture.soulseek.useMobileData() }
        verify(exactly = 1) { fixture.soulseek.dropWaiting() }
        collector.cancel()
    }

    @Test
    fun `demo jobs run alongside real ones and stop on cancel`() = runTest {
        val fixture = Fixture(this)
        val collector = launch { fixture.monitor.tasks.collect {} }
        fixture.scan.value = ScanState.Scanning(scanned = 1, total = 10)
        fixture.monitor.setDemo(ActivityKind.LIBRARY_SCAN, enabled = true)
        runCurrent()

        val tasks = fixture.monitor.tasks.value
        assertEquals(2, tasks.size)
        assertEquals(2, tasks.map { it.key }.toSet().size)
        val demo = tasks.single { it.demo }
        assertEquals(ActivityPhase.RUNNING, demo.phase)

        advanceTimeBy(1_000)
        runCurrent()
        assertTrue(fixture.monitor.tasks.value.single { it.demo }.completed > 0)

        fixture.monitor.cancel(fixture.monitor.tasks.value.single { it.demo })
        runCurrent()
        assertTrue(fixture.monitor.tasks.value.none { it.demo })
        assertTrue(fixture.monitor.demo.value.kinds.isEmpty())
        collector.cancel()
    }

    @Test
    fun `a YouTube repair shows its download and can be tried again when it found nothing`() = runTest {
        val fixture = Fixture(this)
        val collector = launch { fixture.monitor.tasks.collect {} }

        fixture.repair.value = StreamingRepairState(StreamingRepairStep.DOWNLOADING, progress = 0.4f)
        runCurrent()
        val running = fixture.monitor.tasks.value.single()
        assertEquals(ActivityPhase.RUNNING, running.phase)
        assertEquals(0.4f, running.progress)

        fixture.repair.value = StreamingRepairState(StreamingRepairStep.FAILED)
        runCurrent()
        val failed = fixture.monitor.tasks.value.single()
        assertEquals(ActivityPhase.ATTENTION, failed.phase)
        assertTrue(failed.canRetry)
        collector.cancel()
    }

    @Test
    fun `an unfinished song file stays listed while trying again doesn't help`() = runTest {
        val fixture = Fixture(this)
        val collector = launch { fixture.monitor.tasks.collect {} }

        fixture.fileWrites.value = MetadataFileApplyState(unfinished = UnfinishedFiles(songs = 1))
        runCurrent()
        val before = fixture.monitor.tasks.value.single()
        fixture.monitor.retry(before)
        fixture.fileWrites.value = MetadataFileApplyState(unfinished = UnfinishedFiles(songs = 1, triedAgain = true))
        runCurrent()

        verify { fixture.metadata.finishUnfinishedFiles() }
        val after = fixture.monitor.tasks.value.single()
        assertTrue(after.detail != before.detail)

        fixture.monitor.dismiss(after)
        runCurrent()
        verify { fixture.metadata.dismissUnfinishedFiles() }
        assertTrue(fixture.monitor.tasks.value.isEmpty())
        collector.cancel()
    }

    private class Fixture(scope: TestScope) {
        val enrichment = MutableStateFlow<EnrichmentStatus>(EnrichmentStatus.Idle)
        val downloads = MutableStateFlow<List<DownloadRecord>>(emptyList())
        val scan = MutableStateFlow<ScanState>(ScanState.Idle)
        val translation = MutableStateFlow<TranslationBatchStatus>(TranslationBatchStatus.Idle)
        val lastFmHistory = MutableStateFlow<com.tanos.inami.data.LastFmHistoryImportState>(
            com.tanos.inami.data.LastFmHistoryImportState.NotDownloaded,
        )
        val lastFmFavourites = MutableStateFlow(com.tanos.inami.data.LastFmImportStatus())

        val fileWrites = MutableStateFlow(MetadataFileApplyState())
        val metadata = mockk<MetadataService>(relaxed = true) {
            every { state } returns enrichment
            every { metadataFileApplyState } returns fileWrites
        }

        val transfers = MutableStateFlow(emptyList<SoulseekTransfer>())
        val soulseek = mockk<SoulseekDownloadController>(relaxed = true) {
            every { transfers } returns this@Fixture.transfers
        }

        val repair = MutableStateFlow(StreamingRepairState())

        val monitor = BackgroundActivityMonitor(
            context = mockk(relaxed = true),
            metadataService = metadata,
            libraryRepository = mockk<LibraryRepository> { every { observeScanState() } returns scan },
            downloadRepository = mockk<DownloadRepository> { every { observeAllDownloads() } returns downloads },
            soulseekSlot = Optional.of(soulseek),
            upgradesSlot = Optional.of(
                mockk<LibraryUpgradeController>(relaxed = true) {
                    every { state } returns MutableStateFlow(LibraryUpgradeState())
                },
            ),
            repairSlot = Optional.of(mockk<StreamingRepair>(relaxed = true) { every { state } returns repair }),
            resolve = mockk<PlaylistResolveController> { every { status } returns MutableStateFlow(ResolveStatus.Idle) },
            translation = mockk<TranslationBatchController>(relaxed = true) { every { status } returns translation },
            lyricsIndex = mockk<LyricsIndexController> {
                every { observeState() } returns MutableStateFlow<IndexState>(IndexState.Idle)
            },
            lastFmWarmup = mockk<com.tanos.inami.data.LastFmWarmup> {
                every { state } returns MutableStateFlow(com.tanos.inami.data.LastFmWarmupState.Idle)
            },
            lastFmHistory = mockk<com.tanos.inami.data.LastFmHistoryRepository> {
                every { importState } returns lastFmHistory
            },
            lastFmFavourites = mockk<com.tanos.inami.data.LastFmLibraryImporter> {
                every { status } returns lastFmFavourites
            },
            serverLibrary = mockk<com.tanos.inami.data.ServerLibraryRepository> {
                every { observeAll() } returns MutableStateFlow(emptyMap())
            },
            appScope = scope.backgroundScope,
        )
    }
}
