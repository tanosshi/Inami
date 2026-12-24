package com.tanos.inami.data.impl

import com.tanos.inami.data.SoulseekStandingSource
import com.tanos.inami.model.SoulseekAccess
import com.tanos.inami.model.SoulseekStanding
import org.robolectric.annotation.Config
import org.robolectric.RobolectricTestRunner
import org.junit.runner.RunWith
import com.tanos.inami.data.DownloadFolderProblem
import com.tanos.inami.data.CrossSyncDownloadRequest
import com.tanos.inami.data.DownloadRecord
import com.tanos.inami.data.DownloadRepository
import com.tanos.inami.data.LibraryRepository
import com.tanos.inami.data.PendingCrossSyncState
import com.tanos.inami.data.PendingPlaylistTrack
import com.tanos.inami.data.PlaylistRepository
import com.tanos.inami.data.ScanState
import com.tanos.inami.data.SettingsRepository
import com.tanos.inami.data.SoulseekDownloadController
import com.tanos.inami.data.TrackDownloadStart
import com.tanos.inami.database.SongEntity
import com.tanos.inami.model.AppSettings
import com.tanos.inami.model.DownloadFormat
import com.tanos.inami.model.DownloadState
import com.tanos.inami.model.RemoteTrack
import com.tanos.inami.model.StreamLikeDownloadSource
import com.tanos.inami.model.StreamSource
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import java.util.Optional
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = android.app.Application::class)
class CrossSyncTrackDownloaderImplTest {
    private val pending = MutableStateFlow<List<PendingPlaylistTrack>>(emptyList())
    private val downloads = MutableStateFlow<List<DownloadRecord>>(emptyList())
    private val linked = mutableMapOf<String, Long>()
    private val controller = mockk<SoulseekDownloadController>(relaxed = true)
    private val downloadRepository = mockk<DownloadRepository>(relaxed = true) {
        every { observeAllDownloads() } returns downloads
    }
    private var library = emptyList<SongEntity>()
    private val libraryRepository = mockk<LibraryRepository>(relaxed = true) {
        every { observeScanState() } returns flowOf(
            ScanState.Scanning(scanned = 0, total = 1),
            ScanState.Done(added = 1, updated = 0, removed = 0),
        )
    }

    private val playlists = mockk<PlaylistRepository>(relaxed = true) {
        coEvery { pendingCrossSyncDownloads() } answers { pending.value }
        every { observeAllPendingCrossSyncDownloads() } returns pending
        every { observePendingCrossSyncDownloads(any()) } returns pending
        coEvery { recordPendingCrossSyncDownload(any(), any(), any()) } answers {
            val request = secondArg<CrossSyncDownloadRequest>()
            pending.update { rows ->
                rows.filterNot { it.remoteTrack.sourceId == request.track.sourceId } + PendingPlaylistTrack(
                    playlistId = firstArg(),
                    remoteTrack = request.track,
                    downloadId = thirdArg(),
                    position = request.position,
                    createdAtSec = System.currentTimeMillis() / 1_000,
                )
            }
        }
        coEvery { markPendingCrossSyncDownloadTerminal(any(), any(), any()) } answers {
            change(firstArg()) { it.copy(state = secondArg(), errorReason = thirdArg()) }
        }
        coEvery { markPendingCrossSyncDownloadActive(any()) } answers {
            change(firstArg()) { it.copy(state = PendingCrossSyncState.ACTIVE, errorReason = null) }
        }
        coEvery { removePendingCrossSyncDownload(any()) } answers {
            val id = firstArg<String>()
            pending.update { rows -> rows.filterNot { it.downloadId == id } }
        }
        coEvery { replacePendingCrossSyncDownload(any(), any(), any(), any()) } answers {
            linked[secondArg()] = thirdArg()
            val id = arg<String>(3)
            pending.update { rows -> rows.filterNot { it.downloadId == id } }
            true
        }
    }

    private fun change(id: String, edit: (PendingPlaylistTrack) -> PendingPlaylistTrack) =
        pending.update { rows -> rows.map { if (it.downloadId == id) edit(it) else it } }

    @Test
    fun `a download uses the preferred format and its failure stays visible`() = runTest {
        starts("a" to TrackDownloadStart.Queued("d-a"))
        val downloader = downloader(AppSettings(defaultDownloadFormat = DownloadFormat.FLAC))

        assertEquals(1, downloader.enqueue(7, listOf(request("a"))))
        coVerify { controller.startQuietDownload(match { it.sourceId == "a" }, DownloadFormat.FLAC) }
        report("d-a", DownloadState.Failed("network"))

        assertEquals(PendingCrossSyncState.FAILED, pending.value.single().state)
        assertEquals("network", pending.value.single().errorReason)
    }

    @Test
    fun `a download that cannot start is a failed row, not a queued one`() = runTest {
        starts("a" to TrackDownloadStart.Failed("Nobody shares this song."))
        downloader().enqueue(7, listOf(request("a")))
        runCurrent()

        assertEquals("Nobody shares this song.", pending.value.single().errorReason)
        assertEquals(PendingCrossSyncState.FAILED, pending.value.single().state)
    }

    @Test
    fun `retrying from the downloads list makes the row active and links the file`() = runTest {
        starts("a" to TrackDownloadStart.Queued("d-a"))
        val downloader = downloader()
        downloader.enqueue(7, listOf(request("a")))
        report("d-a", DownloadState.Failed("network"))

        report("d-a", DownloadState.Queued)
        assertEquals(PendingCrossSyncState.ACTIVE, pending.value.single().state)

        library = listOf(song(9, "Track a"))
        report("d-a", DownloadState.Completed("content://9"))
        assertEquals(mapOf("a" to 9L), linked)
        assertTrue(pending.value.isEmpty())
    }

    @Test
    fun `a saved file hidden behind another copy links that copy, without a scan`() = runTest {
        starts("a" to TrackDownloadStart.Queued("d-a"))
        downloader().enqueue(7, listOf(request("a")))
        library = listOf(song(3, "My own tags"), song(9, "Track a").copy(isDeleted = true, duplicateOfId = 3))
        report("d-a", DownloadState.Completed("content://9"))

        assertEquals(mapOf("a" to 3L), linked)
        coVerify(exactly = 0) { libraryRepository.rescan(any()) }
    }

    @Test
    fun `a finished download without a song in the library fails`() = runTest {
        starts("a" to TrackDownloadStart.Queued("d-a"))
        downloader().enqueue(7, listOf(request("a")))
        report("d-a", DownloadState.Completed("content://missing"))

        assertTrue(linked.isEmpty())
        assertEquals(PendingCrossSyncState.FAILED, pending.value.single().state)
    }

    @Test
    fun `a song that already downloads is not queued again`() = runTest {
        starts("a" to TrackDownloadStart.Queued("d-a"), "b" to TrackDownloadStart.Queued("d-b"))
        val downloader = downloader()
        downloader.enqueue(7, listOf(request("a")))
        assertEquals(1, downloader.enqueue(7, listOf(request("a"), request("b"))))
        coVerify(exactly = 1) { controller.startQuietDownload(match { it.sourceId == "a" }, any()) }
    }

    @Test
    fun `removing a running soulseek song stops its transfer`() = runTest {
        val stopped = CompletableDeferred<Unit>()
        coEvery { controller.startQuietDownload(any(), any()) } coAnswers {
            try {
                awaitCancellation()
            } finally {
                stopped.complete(Unit)
            }
        }
        val downloader = downloader(AppSettings(streamLikeDownloadSource = StreamLikeDownloadSource.SOULSEEK, soulseekSearchEnabled = true))
        downloader.enqueue(7, listOf(request("a")))
        runCurrent()

        downloader.remove(pending.value.single())
        runCurrent()

        assertTrue(stopped.isCompleted)
        assertTrue(pending.value.isEmpty())
    }

    @Test
    fun `soulseek transfers cut off by a restart are reported`() = runTest {
        pending.value = listOf(
            PendingPlaylistTrack(7, request("a").track, "soulseek:old", position = 0, createdAtSec = 1),
        )
        downloader()
        assertEquals(PendingCrossSyncState.FAILED, pending.value.single().state)
    }

    @Test
    fun `an unusable folder blocks downloads with its own reason`() = runTest {
        assertEquals(
            DownloadFolderProblem.NO_ACCESS.message,
            downloader(folderProblem = DownloadFolderProblem.NO_ACCESS).downloadBlockedReason(),
        )
        assertEquals(null, downloader().downloadBlockedReason())
    }

    @Test
    fun `removing many stops them in one go`() = runTest {
        val rows = listOf("a", "b").mapIndexed { index, id ->
            PendingPlaylistTrack(
                playlistId = 1,
                remoteTrack = mockk(relaxed = true),
                downloadId = id,
                position = index,
                createdAtSec = 1,
            )
        }
        downloader().removeAll(rows)
        coVerify(exactly = 1) { downloadRepository.cancel(listOf("a", "b")) }
        coVerify(exactly = 0) { downloadRepository.cancel(any<String>()) }
    }

    private fun starts(vararg results: Pair<String, TrackDownloadStart>) = results.forEach { (id, result) ->
        coEvery { controller.startQuietDownload(match { it.sourceId == id }, any()) } returns result
    }

    private fun TestScope.report(id: String, state: DownloadState) {
        downloads.update { rows -> rows.filterNot { it.id == id } + DownloadRecord(id, id, state) }
        runCurrent()
    }

    private fun TestScope.downloader(
        settings: AppSettings = AppSettings(),
        folderProblem: DownloadFolderProblem? = null,
    ): CrossSyncTrackDownloaderImpl =
        CrossSyncTrackDownloaderImpl(
            downloadControllerSlot = Optional.of(controller),
            soulseekStanding = Optional.of(
                mockk<SoulseekStandingSource> { every { standing } returns flowOf(SoulseekStanding(SoulseekAccess.STARTER)) },
            ),
            settingsRepository = mockk<SettingsRepository> { every { observeSettings() } returns flowOf(settings) },
            downloadRepository = downloadRepository,
            libraryRepository = libraryRepository,
            playlistRepository = playlists,
            metadataRepository = mockk(relaxed = true),
            streamingRepository = { mockk(relaxed = true) },
            downloadFolder = mockk(relaxed = true) { coEvery { check() } returns folderProblem },
            linkedPlaylists = mockk { coEvery { downloadedSongs() } answers { DownloadedSongs(library) } },
            appScope = backgroundScope,
        ).also { runCurrent() }

    private fun song(id: Long, title: String) = SongEntity(
        id = id,
        mediaUri = "content://$id",
        displayName = "$title.mp3",
        title = title,
        artist = "Artist",
        album = "Album",
        durationMs = 1_000,
    )

    private fun request(id: String) = CrossSyncDownloadRequest(
        track = RemoteTrack(
            sourceId = id,
            sourceUrl = "https://music.youtube.com/watch?v=$id",
            title = "Track $id",
            artist = "Artist",
            durationMs = 1_000,
            backend = StreamSource.NEWPIPE,
        ),
        position = 0,
    )
}
