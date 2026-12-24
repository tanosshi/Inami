package com.tanos.inami.data

import com.tanos.inami.model.AccountService
import com.tanos.inami.model.AppSettings
import com.tanos.inami.model.FeatureId
import com.tanos.inami.model.Need
import com.tanos.inami.model.Song
import com.tanos.inami.model.SongSource
import com.tanos.inami.model.StreamLikeDownloadSource
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Optional

class StreamSongDownloaderFolderTest {
    private val settings = MutableStateFlow(AppSettings(streamingEnabled = true))
    private val metered = MutableStateFlow(false)
    private val downloads = mockk<DownloadRepository>(relaxed = true) { every { observeMeteredNetwork() } returns metered }
    private val messages = UserMessages()
    private val retry = slot<suspend () -> Unit>()
    private val missing = MutableStateFlow<List<Need>>(emptyList())
    private val health = mockk<FeatureHealth> {
        coEvery { askFor(any(), any(), capture(retry)) } returns true
        every { missing(any()) } returns this@StreamSongDownloaderFolderTest.missing
    }
    private val soulseek = mockk<SoulseekDownloadController>()
    private val downloader = StreamSongDownloader(
        settingsRepository = mockk { every { observeSettings() } returns settings },
        downloadRepository = downloads,
        downloadFolder = mockk { coEvery { usableFolder(any()) } answers { firstArg() } },
        soulseekController = Optional.of(soulseek),
        telemetryRepository = mockk(relaxed = true),
        health = health,
        messages = messages,
    )
    private val song = Song(
        id = 7, title = "Song", artist = "Artist", album = "Album", durationMs = 1_000, sourceUri = "",
        source = SongSource.STREAM, streamSourceUrl = "https://example.org/watch?v=1",
    )

    private fun chooseFolder() {
        settings.value = settings.value.copy(downloadTreeUri = "content://tree/music")
    }

    private fun saveFromSoulseek() {
        settings.value = settings.value.copy(
            soulseekSearchEnabled = true,
            streamLikeDownloadSource = StreamLikeDownloadSource.SOULSEEK,
        )
    }

    @Test
    fun `a download waits for the folder and then starts by itself`() = runTest {
        assertEquals(StreamDownloadResult.WAITING_FOR_ANSWER, downloader.download(song))
        coVerify { health.askFor(FeatureId.DOWNLOADS, once = false, any()) }
        coVerify(exactly = 0) { downloads.enqueueOnce(any()) }
        chooseFolder()
        retry.captured()
        coVerify(exactly = 1) { downloads.enqueueOnce(any()) }
        assertEquals("Downloading “Song”", messages.flow.first())
    }

    @Test
    fun `on mobile data a download says that it waits`() = runTest {
        chooseFolder()
        metered.value = true
        assertEquals(StreamDownloadResult.WAITING_FOR_WIFI, downloader.download(song))
        settings.value = settings.value.copy(downloadOnWifiOnly = false)
        assertEquals(StreamDownloadResult.STARTED, downloader.download(song))
    }

    @Test
    fun `a Soulseek download asks for the account instead of finding nothing`() = runTest {
        saveFromSoulseek()
        missing.value = listOf(Need.SignIn(AccountService.SOULSEEK))
        assertEquals(StreamDownloadResult.WAITING_FOR_ANSWER, downloader.download(song))
        coVerify(exactly = 0) { soulseek.startDownload(any(), any(), any(), any(), any()) }

        missing.value = emptyList()
        coEvery { soulseek.startDownload(any(), any(), any(), any(), any()) } returns TrackDownloadStart.Saved("content://song")
        retry.captured()
        coVerify(exactly = 1) { soulseek.startDownload(any(), any(), any(), any(), any()) }
    }

    @Test
    fun `a second song is searched while the first still runs`() = runTest {
        saveFromSoulseek()
        val first = CompletableDeferred<TrackDownloadStart>()
        coEvery { soulseek.startDownload(match { it.title == "Song" }, any(), any(), any(), any()) } coAnswers { first.await() }
        coEvery { soulseek.startDownload(match { it.title == "Other" }, any(), any(), any(), any()) } returns
            TrackDownloadStart.Saved("content://other")
        val running = async { downloader.download(song) }
        runCurrent()
        assertEquals(StreamDownloadResult.BUSY, downloader.download(song))
        assertEquals(StreamDownloadResult.REPORTED, downloader.download(song.copy(id = 8, title = "Other")))
        assertTrue(downloader.findingSources.value)
        first.complete(TrackDownloadStart.Failed("Not found on Soulseek."))
        assertEquals(StreamDownloadResult.REPORTED, running.await())
        assertFalse(downloader.findingSources.value)
    }

    @Test
    fun `a like taken back while the folder is chosen saves nothing`() = runTest {
        assertEquals(StreamDownloadResult.WAITING_FOR_ANSWER, downloader.downloadForLike(song))
        coVerify { health.askFor(FeatureId.LIKE_DOWNLOADS, once = true, any()) }
        downloader.cancelLikeDownload(song)
        chooseFolder()
        retry.captured()
        coVerify(exactly = 0) { downloads.enqueueOnce(any()) }
    }
}
