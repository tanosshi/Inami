package com.tanos.inami.data.impl

import com.tanos.inami.data.AutoDownloadScope
import com.tanos.inami.data.CrossSyncRepository
import com.tanos.inami.data.CrossSyncReport
import com.tanos.inami.data.DownloadRepository
import com.tanos.inami.data.PlaylistRepository
import com.tanos.inami.data.SettingsRepository
import com.tanos.inami.data.YouTubeMusicRepository
import com.tanos.inami.database.CrossSyncPendingDownloadEntity
import com.tanos.inami.database.CrossSyncPlaylistLinkEntity
import com.tanos.inami.database.PlaylistDao
import com.tanos.inami.model.AppSettings
import com.tanos.inami.model.YouTubeMusicLibrary
import com.tanos.inami.model.YouTubeMusicPlaylist
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class YouTubeMusicAutoDownloaderImplTest {

    private val playlistDao = mockk<PlaylistDao>(relaxed = true) {
        coEvery { youtubeMusicLinks() } returns emptyList()
        coEvery { autoDownloadClaims(any()) } returns emptyList()
        coEvery { pendingCrossSyncDownloadsFor(any()) } returns emptyList()
    }
    private val playlistRepository = mockk<PlaylistRepository>(relaxed = true)
    private val downloads = mockk<DownloadRepository>(relaxed = true)
    private val youtubeMusic = mockk<YouTubeMusicRepository>(relaxed = true) {
        coEvery { refreshLibrary() } returns Result.success(
            YouTubeMusicLibrary(listOf(YouTubeMusicPlaylist(id = "VLmix", title = "Mix"))),
        )
    }
    private val crossSync = mockk<CrossSyncRepository> {
        coEvery { syncYouTubeMusicPlaylist(any(), any(), any()) } returns
            Result.success(CrossSyncReport(playlistsSynced = 1, tracksMatched = 0, tracksNotFound = 0, playlistsFailed = 0))
    }

    @Test
    fun `switching straight back off changes nothing`() = runTest {
        val downloader = downloader()

        downloader.setEnabled(AutoDownloadScope.PLAYLISTS, true)
        advanceTimeBy(300)
        downloader.setEnabled(AutoDownloadScope.PLAYLISTS, false)
        settle()

        coVerify(exactly = 0) { youtubeMusic.refreshLibrary() }
        coVerify(exactly = 0) { playlistDao.insertAutoDownloadCopy(any(), any()) }
    }

    @Test
    fun `switching off cancels downloads and deletes the copies it made`() = runTest {
        coEvery { playlistDao.youtubeMusicLinks() } returns emptyList()
        coEvery { playlistDao.insertAutoDownloadCopy(any(), any()) } returns 42
        val downloader = downloader()

        downloader.setEnabled(AutoDownloadScope.PLAYLISTS, true)
        settle()
        coVerify(exactly = 1) {
            playlistDao.insertAutoDownloadCopy(any(), match { it.autoDownloadOwner == "PLAYLISTS" && it.autoDownloadCreatedPlaylist })
        }
        coVerify(exactly = 1) { crossSync.syncYouTubeMusicPlaylist(42, any(), any()) }

        coEvery { playlistDao.autoDownloadClaims("PLAYLISTS") } returns listOf(
            link(localId = 42, owner = "PLAYLISTS", created = true),
        )
        coEvery { playlistDao.pendingCrossSyncDownloadsFor(42) } returns listOf(
            pending("running", terminal = null),
            pending("failed", terminal = "FAILED"),
        )
        downloader.setEnabled(AutoDownloadScope.PLAYLISTS, false)
        settle()

        coVerify(exactly = 1) { downloads.cancel("running") }
        coVerify(exactly = 0) { downloads.cancel("failed") }
        coVerify { playlistDao.deletePendingCrossSyncDownload("failed") }
        coVerify(exactly = 1) { playlistRepository.deletePlaylist(42) }
    }

    @Test
    fun `switching off gives an opened online playlist back its old link`() = runTest {
        val opened = link(localId = 5, owner = null, created = false).copy(
            primarySource = "LOCAL",
            missingTrackPolicy = "SHOW_ONLINE",
            autoLinked = true,
        )
        coEvery { playlistDao.youtubeMusicLinks() } returns listOf(opened)
        val downloader = downloader()

        downloader.setEnabled(AutoDownloadScope.PLAYLISTS, true)
        settle()
        coVerify {
            playlistDao.upsertCrossSyncLink(
                match {
                    it.localPlaylistId == 5L && !it.autoLinked && it.primarySource == "YOUTUBE_MUSIC" &&
                        it.missingTrackPolicy == "DOWNLOAD_AND_ADD" && it.restoreAutoLinked &&
                        it.restorePrimarySource == "LOCAL"
                },
            )
        }

        coEvery { playlistDao.autoDownloadClaims("PLAYLISTS") } returns listOf(
            opened.copy(
                primarySource = "YOUTUBE_MUSIC",
                missingTrackPolicy = "DOWNLOAD_AND_ADD",
                autoLinked = false,
                autoDownloadOwner = "PLAYLISTS",
                restorePrimarySource = "LOCAL",
                restoreMissingTrackPolicy = "SHOW_ONLINE",
                restoreAutoLinked = true,
            ),
        )
        downloader.setEnabled(AutoDownloadScope.PLAYLISTS, false)
        settle()

        coVerify {
            playlistDao.upsertCrossSyncLink(
                match {
                    it.localPlaylistId == 5L && it.autoLinked && it.primarySource == "LOCAL" &&
                        it.missingTrackPolicy == "SHOW_ONLINE" && it.autoDownloadOwner == null
                },
            )
        }
        coVerify(exactly = 0) { playlistRepository.deletePlaylist(any()) }
    }

    // advanceUntilIdle ignores backgroundScope work, where the downloader runs.
    private fun TestScope.settle() {
        advanceTimeBy(5_000)
        runCurrent()
    }

    private fun TestScope.downloader(): YouTubeMusicAutoDownloaderImpl {
        val settings = mockk<SettingsRepository>(relaxed = true) {
            every { observeSettings() } returns flowOf(AppSettings(downloadTreeUri = "content://tree"))
        }
        return YouTubeMusicAutoDownloaderImpl(
            settingsRepository = settings,
            youtubeMusicRepository = youtubeMusic,
            crossSyncRepository = crossSync,
            playlistRepository = playlistRepository,
            playlistDao = playlistDao,
            downloadRepository = downloads,
            appScope = backgroundScope,
            ioDispatcher = StandardTestDispatcher(testScheduler),
        )
    }

    private fun link(localId: Long, owner: String?, created: Boolean) = CrossSyncPlaylistLinkEntity(
        localPlaylistId = localId,
        provider = "YOUTUBE_MUSIC",
        remotePlaylistId = "VLmix",
        createdAtSec = 1,
        primarySource = "YOUTUBE_MUSIC",
        missingTrackPolicy = "DOWNLOAD_AND_ADD",
        autoDownloadOwner = owner,
        autoDownloadCreatedPlaylist = created,
    )

    private fun pending(downloadId: String, terminal: String?) = CrossSyncPendingDownloadEntity(
        playlistId = 42,
        remoteTrackId = downloadId,
        downloadId = downloadId,
        position = 0,
        createdAtSec = 1,
        terminalState = terminal,
    )
}
