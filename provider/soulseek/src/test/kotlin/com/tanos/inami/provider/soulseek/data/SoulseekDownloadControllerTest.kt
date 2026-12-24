package com.tanos.inami.provider.soulseek.data

import android.util.Log
import com.tanos.inami.common.UserFacingException
import com.tanos.inami.data.DownloadFolderAccess
import com.tanos.inami.data.DownloadNetworkGate
import com.tanos.inami.data.DownloadRepository
import com.tanos.inami.data.FeatureHealth
import com.tanos.inami.data.SettingsRepository
import com.tanos.inami.data.SoulseekRepository
import com.tanos.inami.data.SoulseekTransferPhase
import com.tanos.inami.data.TrackDownloadStart
import com.tanos.inami.model.AppSettings
import com.tanos.inami.model.DownloadFormat
import com.tanos.inami.model.FeatureId
import com.tanos.inami.model.RemoteTrack
import com.tanos.inami.model.SoulseekDownloadResult
import com.tanos.inami.model.SoulseekRanked
import com.tanos.inami.model.SoulseekSearchItem
import com.tanos.inami.model.StreamLikeDownloadSource
import com.tanos.inami.model.StreamSource
import com.tanos.inami.provider.soulseek.share.SoulseekGate
import dagger.Lazy
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.unmockkStatic
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

@OptIn(ExperimentalCoroutinesApi::class)
class SoulseekDownloadControllerTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val settings = MutableStateFlow(
        AppSettings(soulseekSearchEnabled = true, streamLikeDownloadSource = StreamLikeDownloadSource.SOULSEEK),
    )
    private val mustWait = MutableStateFlow(false)
    private val item = SoulseekSearchItem(username = "peer", fileName = "Artist - Title.flac", sizeBytes = 30_000_000)
    private val track = RemoteTrack(
        sourceId = "id", sourceUrl = "https://example.org/id", title = "Title", artist = "Artist", backend = StreamSource.NEWPIPE,
    )
    private val soulseek = mockk<SoulseekRepository> {
        coEvery { rankMatches(any(), any(), any()) } returns SoulseekRanked("q", listOf(item), item)
        coEvery { download(any(), any()) } returns SoulseekDownloadResult(ok = true, localFile = "content://song")
    }
    private val downloads = mockk<DownloadRepository>(relaxed = true) { coEvery { enqueue(any()) } returns "youtube" }
    private val gate = mockk<SoulseekGate> { every { problem() } returns null }
    private val networkGate = mockk<DownloadNetworkGate>(relaxed = true) {
        every { mustWait } returns this@SoulseekDownloadControllerTest.mustWait
        coEvery { mustWaitNow() } answers { this@SoulseekDownloadControllerTest.mustWait.value }
    }
    private val health = mockk<FeatureHealth> { coEvery { askFor(any(), any(), any()) } returns false }
    private val waitingFile by lazy { File(folder.root, "waiting.json") }

    @Before
    fun setUp() {
        mockkStatic(Log::class)
        every { Log.w(any(), any<String>(), any()) } returns 0
        every { Log.i(any(), any()) } returns 0
    }

    @After
    fun tearDown() = unmockkStatic(Log::class)

    private fun TestScope.controller() = SoulseekDownloadControllerImpl(
        context = mockk(relaxed = true),
        soulseek = Lazy { soulseek },
        downloads = downloads,
        downloadFolder = mockk<DownloadFolderAccess> { coEvery { check() } returns null },
        settings = mockk<SettingsRepository>(relaxed = true) { every { observeSettings() } returns settings },
        metadataFetcher = mockk { coEvery { identifyTrack(any(), any(), any(), any()) } returns null },
        streamServer = mockk(relaxed = true),
        peerStreams = Lazy { mockk(relaxed = true) },
        uploaderFilter = mockk(relaxed = true),
        player = Lazy { mockk(relaxed = true) },
        appScope = backgroundScope,
        ioDispatcher = UnconfinedTestDispatcher(testScheduler),
        telemetry = mockk(relaxed = true),
        gate = gate,
        networkGate = networkGate,
        waiting = SoulseekWaitingDownloads(waitingFile),
        health = health,
    )

    @Test
    fun `locked Soulseek asks for what is missing instead of showing an empty list`() = runTest(UnconfinedTestDispatcher()) {
        every { gate.problem() } returns "Sign in first."
        coEvery { health.askFor(FeatureId.DOWNLOADS, any(), any()) } returns true
        val controller = controller()
        assertEquals(TrackDownloadStart.Asked, controller.startDownload(track, DownloadFormat.FLAC))
        assertNull(controller.picker.value)
        coVerify(exactly = 0) { soulseek.rankMatches(any(), any(), any()) }

        coEvery { health.askFor(any(), any(), any()) } returns false
        assertEquals(TrackDownloadStart.Failed("Sign in first."), controller.startDownload(track, DownloadFormat.FLAC))
        assertEquals("Sign in first.", controller.status.value)
    }

    @Test
    fun `locked Soulseek leaves the song to YouTube when that is allowed`() = runTest(UnconfinedTestDispatcher()) {
        every { gate.problem() } returns "Sign in first."
        settings.value = settings.value.copy(downloadTreeUri = "content://tree")
        val start = controller().startDownload(track, DownloadFormat.FLAC, fallbackToYtDlpIfNoMatch = true)
        assertEquals(TrackDownloadStart.Queued("youtube"), start)
    }

    @Test
    fun `a failed search says so`() = runTest(UnconfinedTestDispatcher()) {
        coEvery { soulseek.rankMatches(any(), any(), any()) } throws UserFacingException("Soulseek didn't answer.")
        val controller = controller()
        assertEquals(TrackDownloadStart.Failed("Soulseek didn't answer."), controller.startDownload(track, DownloadFormat.FLAC))
        assertNull(controller.picker.value)
        assertEquals("Soulseek didn't answer.", controller.transfers.value.single().message)
    }

    @Test
    fun `leaving the page does not stop a transfer`() = runTest(UnconfinedTestDispatcher()) {
        val transfer = CompletableDeferred<SoulseekDownloadResult>()
        coEvery { soulseek.download(any(), any()) } coAnswers { transfer.await() }
        val controller = controller()
        val page = launch { controller.startDownload(track, DownloadFormat.FLAC) }
        page.cancelAndJoin()
        assertEquals(SoulseekTransferPhase.DOWNLOADING, controller.transfers.value.single().phase)
        transfer.complete(SoulseekDownloadResult(ok = true, localFile = "content://song"))
        assertEquals(SoulseekTransferPhase.SAVED, controller.transfers.value.single().phase)
    }

    @Test
    fun `a download waits for Wi-Fi, survives a restart and then runs once`() = runTest(UnconfinedTestDispatcher()) {
        mustWait.value = true
        val first = controller()
        assertEquals(TrackDownloadStart.WaitingForWifi, first.startDownload(track, DownloadFormat.FLAC))
        assertEquals(TrackDownloadStart.WaitingForWifi, first.startDownload(track, DownloadFormat.FLAC))
        assertEquals(SoulseekTransferPhase.WAITING_FOR_WIFI, first.transfers.value.single().phase)
        assertEquals(1, SoulseekWaitingDownloads(waitingFile).all().size)

        first.dropWaiting()
        assertTrue(first.transfers.value.isEmpty() && !waitingFile.exists())

        first.startDownload(track, DownloadFormat.FLAC)
        mustWait.value = false
        coVerify(exactly = 1) { soulseek.download(any(), any()) }
        assertEquals(SoulseekTransferPhase.SAVED, first.transfers.first { it.isNotEmpty() }.single().phase)
        assertTrue(SoulseekWaitingDownloads(waitingFile).all().isEmpty())
    }
}
