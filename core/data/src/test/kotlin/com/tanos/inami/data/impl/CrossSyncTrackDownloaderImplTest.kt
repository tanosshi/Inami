package com.tanos.inami.data.impl

import com.tanos.inami.common.InamiResult
import com.tanos.inami.data.DownloadRepository
import com.tanos.inami.data.LibraryRepository
import com.tanos.inami.data.PlaylistRepository
import com.tanos.inami.data.ScanState
import com.tanos.inami.data.SettingsRepository
import com.tanos.inami.data.SoulseekDownloadController
import com.tanos.inami.model.AppSettings
import com.tanos.inami.model.PlaylistImportItem
import com.tanos.inami.model.PlaylistImportLog
import com.tanos.inami.model.RemoteTrack
import com.tanos.inami.model.ScanSource
import com.tanos.inami.model.StreamSource
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

class CrossSyncTrackDownloaderImplTest {

    @Test
    fun `downloaded online track replaces remote row with matched local song`() = runTest {
        val track = RemoteTrack(
            sourceId = "video-1",
            sourceUrl = "https://music.youtube.com/watch?v=video-1",
            title = "Song",
            artist = "Artist",
            durationMs = 180_000,
            backend = StreamSource.NEWPIPE,
        )
        val downloadController = mockk<SoulseekDownloadController>()
        val settingsRepository = mockk<SettingsRepository>()
        val downloadRepository = mockk<DownloadRepository>()
        val libraryRepository = mockk<LibraryRepository>()
        val playlistRepository = mockk<PlaylistRepository>()

        coEvery {
            downloadController.startDownload(
                track = track,
                format = any(),
                embedThumbnail = true,
                fallbackToYtDlpIfNoMatch = true,
            )
        } returns null
        every { settingsRepository.observeSettings() } returns flowOf(AppSettings())
        every { libraryRepository.observeScanState() } returns flowOf(
            ScanState.Scanning(scanned = 0, total = 1),
            ScanState.Done(added = 1, updated = 0, removed = 0),
        )
        coEvery { libraryRepository.rescan(ScanSource.SAF_TREE) } returns InamiResult.Success(Unit)
        coEvery {
            playlistRepository.syncLinkedPlaylist(
                playlistId = 7,
                m3uContent = any(),
                replaceExisting = false,
                firstSync = false,
                syncedAtSec = any(),
                softDeleteRemovals = false,
            )
        } returns PlaylistImportLog(
            sourceName = "download",
            importedAtSec = 1,
            items = listOf(PlaylistImportItem(sourceEntry = track.sourceUrl, matchedSongId = 42)),
        )
        coEvery {
            playlistRepository.replaceOnlineTrackWithLocal(
                playlistId = 7,
                remoteTrackId = "video-1",
                localSongId = 42,
            )
        } returns true

        val downloader = CrossSyncTrackDownloaderImpl(
            downloadController = downloadController,
            settingsRepository = settingsRepository,
            downloadRepository = downloadRepository,
            libraryRepository = libraryRepository,
            playlistRepository = playlistRepository,
            appScope = backgroundScope,
        )

        assertEquals(1, downloader.enqueue(7, listOf(track)))
        coVerify(exactly = 1) {
            playlistRepository.replaceOnlineTrackWithLocal(
                playlistId = 7,
                remoteTrackId = "video-1",
                localSongId = 42,
            )
        }
    }
}
