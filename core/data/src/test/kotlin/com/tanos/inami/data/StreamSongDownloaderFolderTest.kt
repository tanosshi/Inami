package com.tanos.inami.data

import com.tanos.inami.model.AppSettings
import com.tanos.inami.model.FeatureId
import com.tanos.inami.model.Song
import com.tanos.inami.model.SongSource
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test
import java.util.Optional

class StreamSongDownloaderFolderTest {
    private val settings = MutableStateFlow(AppSettings(streamingEnabled = true))
    private val downloads = mockk<DownloadRepository>(relaxed = true)
    private val messages = UserMessages()
    private val retry = slot<suspend () -> Unit>()
    private val health = mockk<FeatureHealth> { coEvery { askFor(any(), any(), capture(retry)) } returns true }
    private val downloader = StreamSongDownloader(
        settingsRepository = mockk { every { observeSettings() } returns settings },
        downloadRepository = downloads,
        downloadFolder = mockk { coEvery { usableFolder(any()) } answers { firstArg() } },
        soulseekController = Optional.empty(),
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

    @Test
    fun `a download waits for the folder and then starts by itself`() = runTest {
        assertEquals(StreamDownloadResult.WAITING_FOR_FOLDER, downloader.download(song))
        coVerify { health.askFor(FeatureId.DOWNLOADS, once = false, any()) }
        coVerify(exactly = 0) { downloads.enqueueOnce(any()) }
        chooseFolder()
        retry.captured()
        coVerify(exactly = 1) { downloads.enqueueOnce(any()) }
        assertEquals("Downloading “Song”", messages.flow.first())
    }

    @Test
    fun `a like taken back while the folder is chosen saves nothing`() = runTest {
        assertEquals(StreamDownloadResult.WAITING_FOR_FOLDER, downloader.downloadForLike(song))
        coVerify { health.askFor(FeatureId.LIKE_DOWNLOADS, once = true, any()) }
        downloader.cancelLikeDownload(song)
        chooseFolder()
        retry.captured()
        coVerify(exactly = 0) { downloads.enqueueOnce(any()) }
    }
}
