package com.tanos.inami.data.impl

import java.util.Optional
import com.tanos.inami.data.CrossSyncDownloadRequest
import com.tanos.inami.data.DownloadRepository
import com.tanos.inami.data.LibraryRepository
import com.tanos.inami.data.MetadataRepository
import com.tanos.inami.data.PendingCrossSyncState
import com.tanos.inami.data.PendingPlaylistTrack
import com.tanos.inami.data.PlaylistRepository
import com.tanos.inami.data.ScanState
import com.tanos.inami.data.SettingsRepository
import com.tanos.inami.data.SoulseekDownloadController
import com.tanos.inami.model.AppSettings
import com.tanos.inami.data.metadata.MetadataResult
import com.tanos.inami.model.DownloadState
import com.tanos.inami.model.MetadataEnricherOption
import com.tanos.inami.model.PlaylistImportItem
import com.tanos.inami.model.PlaylistImportLog
import com.tanos.inami.model.RemoteTrack
import com.tanos.inami.model.StreamSource
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.coVerifyOrder
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class CrossSyncTrackDownloaderImplTest {

    @Test
    fun `enqueue records association and failed job remains actionable`() = runTest {
        val state = MutableStateFlow<DownloadState>(DownloadState.Queued)
        val playlistRepository = playlistRepository()
        val downloader = downloader(
            downloadIds = listOf("download-a"),
            states = mapOf("download-a" to state),
            playlistRepository = playlistRepository,
        )
        runCurrent()

        assertEquals(1, downloader.enqueue(7, listOf(request("a", 3))))
        coVerify {
            playlistRepository.recordPendingCrossSyncDownload(
                playlistId = 7,
                request = match { it.track.sourceId == "a" && it.position == 3 },
                downloadId = "download-a",
            )
        }

        state.value = DownloadState.Failed("network")
        runCurrent()
        coVerify {
            playlistRepository.markPendingCrossSyncDownloadTerminal(
                "download-a",
                PendingCrossSyncState.FAILED,
                "network",
            )
        }
    }

    @Test
    fun `completed jobs replace independently`() = runTest {
        val first = MutableStateFlow<DownloadState>(DownloadState.Queued)
        val second = MutableStateFlow<DownloadState>(DownloadState.Queued)
        val playlistRepository = playlistRepository().also { repository ->
            coEvery { repository.matchLinkedPlaylistEntry(any()) } returns
                PlaylistImportLog(
                    sourceName = "sync",
                    importedAtSec = 1,
                    items = listOf(PlaylistImportItem(sourceEntry = "track", matchedSongId = 9)),
                )
            coEvery { repository.replacePendingCrossSyncDownload(any(), any(), any(), any()) } returns true
        }
        val metadata = mockk<MetadataRepository>()
        coEvery { metadata.enrich(any(), any(), any(), any(), any(), any(), any()) } returns
            (mockk<MetadataResult>() to emptyList())
        val downloader = downloader(
            downloadIds = listOf("download-a", "download-b"),
            states = mapOf("download-a" to first, "download-b" to second),
            playlistRepository = playlistRepository,
            appSettings = AppSettings(
                metadataEnricherOptions = setOf(MetadataEnricherOption.TAGS_MUSICBRAINZ),
            ),
            metadataRepository = metadata,
        )
        runCurrent()
        downloader.enqueue(7, listOf(request("a", 0), request("b", 1)))
        runCurrent()

        first.value = DownloadState.Completed("content://a")
        runCurrent()
        coVerifyOrder {
            metadata.enrich(9, any(), any(), any(), any(), any(), any())
            playlistRepository.replacePendingCrossSyncDownload(7, "a", 9, "download-a")
        }
        coVerify(exactly = 1) {
            playlistRepository.replacePendingCrossSyncDownload(7, "a", any(), "download-a")
        }
        coVerify(exactly = 0) {
            playlistRepository.replacePendingCrossSyncDownload(7, "b", any(), "download-b")
        }

        second.value = DownloadState.Completed("content://b")
        runCurrent()
        coVerify(exactly = 1) {
            playlistRepository.replacePendingCrossSyncDownload(7, "b", any(), "download-b")
        }
    }

    @Test
    fun `song already downloading for the playlist is not queued again`() = runTest {
        val downloading = PendingPlaylistTrack(
            playlistId = 7,
            remoteTrack = request("a", 0).track,
            downloadId = "download-old",
            position = 0,
            createdAtSec = 1,
        )
        val playlistRepository = playlistRepository(active = listOf(downloading))
        val downloader = downloader(
            downloadIds = listOf("download-b"),
            states = mapOf("download-b" to MutableStateFlow<DownloadState>(DownloadState.Queued)),
            playlistRepository = playlistRepository,
        )
        runCurrent()

        assertEquals(1, downloader.enqueue(7, listOf(request("a", 0), request("b", 1))))
        coVerify(exactly = 0) {
            playlistRepository.recordPendingCrossSyncDownload(7, match { it.track.sourceId == "a" }, any())
        }
        coVerify(exactly = 1) {
            playlistRepository.recordPendingCrossSyncDownload(7, match { it.track.sourceId == "b" }, "download-b")
        }
    }

    private fun kotlinx.coroutines.test.TestScope.downloader(
        downloadIds: List<String>,
        states: Map<String, MutableStateFlow<DownloadState>>,
        playlistRepository: PlaylistRepository,
        appSettings: AppSettings = AppSettings(),
        metadataRepository: MetadataRepository = mockk(relaxed = true),
    ): CrossSyncTrackDownloaderImpl {
        val controller = mockk<SoulseekDownloadController>()
        coEvery { controller.startDownload(any(), any(), any(), any(), any(), any()) } returnsMany downloadIds
        val settings = mockk<SettingsRepository> {
            every { observeSettings() } returns flowOf(appSettings)
        }
        val downloads = mockk<DownloadRepository>(relaxed = true) {
            every { observeAllDownloads() } returns flowOf(emptyList())
            states.forEach { (id, state) -> every { observeDownload(id) } returns state }
        }
        val library = mockk<LibraryRepository>(relaxed = true) {
            every { observeScanState() } returns flowOf(
                ScanState.Scanning(scanned = 0, total = 1),
                ScanState.Done(added = 1, updated = 0, removed = 0),
            )
        }
        return CrossSyncTrackDownloaderImpl(
            downloadControllerSlot = Optional.of(controller),
            settingsRepository = settings,
            downloadRepository = downloads,
            libraryRepository = library,
            playlistRepository = playlistRepository,
            metadataRepository = metadataRepository,
            streamingRepository = { mockk(relaxed = true) },
            appScope = backgroundScope,
        )
    }

    private fun playlistRepository(
        active: List<PendingPlaylistTrack> = emptyList(),
    ) = mockk<PlaylistRepository>(relaxed = true) {
        coEvery { pendingCrossSyncDownloads() } returns emptyList()
        every { observePendingCrossSyncDownloads(any()) } returns flowOf(active)
    }

    private fun request(id: String, position: Int) = CrossSyncDownloadRequest(
        track = RemoteTrack(
            sourceId = id,
            sourceUrl = "https://music.youtube.com/watch?v=$id",
            title = "Track $id",
            artist = "Artist",
            durationMs = 1_000,
            backend = StreamSource.NEWPIPE,
        ),
        position = position,
    )
}
