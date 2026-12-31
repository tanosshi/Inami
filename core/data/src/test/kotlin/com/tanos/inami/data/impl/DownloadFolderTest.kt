package com.tanos.inami.data.impl

import android.app.Application
import android.content.Context
import androidx.work.ListenableWorker
import androidx.work.NetworkType
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.WorkerFactory
import androidx.work.WorkerParameters
import androidx.work.testing.SynchronousExecutor
import androidx.work.testing.WorkManagerTestInitHelper
import com.tanos.inami.data.DownloadFolderException
import com.tanos.inami.data.DownloadFolderProblem
import com.tanos.inami.model.DownloadRequest
import com.tanos.inami.data.SettingsRepository
import com.tanos.inami.data.work.DownloadCancellations
import com.tanos.inami.data.work.DownloadWorker
import com.tanos.inami.network.YtDlpEngine
import com.tanos.inami.model.AppSettings
import com.tanos.inami.model.DownloadFormat
import com.tanos.inami.model.DownloadState
import com.tanos.inami.model.RemoteTrack
import com.tanos.inami.model.StreamSource
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import java.util.Optional
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import com.tanos.inami.model.DownloadFailureKind
import com.tanos.inami.data.work.DownloadFailure
import io.mockk.coVerify
import com.tanos.inami.network.YtDlpResult
import androidx.documentfile.provider.DocumentFile
import io.mockk.mockkStatic
import io.mockk.unmockkStatic

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [34])
class DownloadFolderTest {
    private val context: Context get() = RuntimeEnvironment.getApplication()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val settings = MutableStateFlow(AppSettings(downloadTreeUri = OLD))
    private val settingsRepository = mockk<SettingsRepository>(relaxed = true) {
        every { observeSettings() } returns settings
        coEvery { setDownloadTreeUri(any()) } answers { settings.update { it.copy(downloadTreeUri = firstArg()) } }
    }

    @Volatile
    private var writable = setOf(OLD)
    private val inspector = mockk<FolderInspector> {
        every { problemWith(any()) } answers {
            val uri = firstArg<String?>()
            when {
                uri.isNullOrBlank() -> DownloadFolderProblem.NOT_CHOSEN
                uri in writable -> null
                else -> DownloadFolderProblem.NO_ACCESS
            }
        }
        every { keepAccess(any()) } answers { writable = writable + firstArg<String>() }
    }
    private val engine = mockk<YtDlpEngine>(relaxed = true)
    private val access by lazy { DownloadFolderAccessImpl(inspector, settingsRepository, scope, Dispatchers.IO) }
    private val cancellations by lazy { DownloadCancellations(context) }

    @Before
    fun setUp() {
        val factory = object : WorkerFactory() {
            override fun createWorker(appContext: Context, workerClassName: String, parameters: WorkerParameters): ListenableWorker =
                DownloadWorker(
                    appContext = appContext,
                    params = parameters,
                    ytDlpEngineSlot = Optional.of(engine),
                    tagWriter = mockk(relaxed = true),
                    tagCleaner = mockk(relaxed = true),
                    libraryRepository = mockk(relaxed = true),
                    settingsRepository = settingsRepository,
                    metadataFetcher = mockk(relaxed = true),
                    cancellations = cancellations,
                    telemetry = mockk(relaxed = true),
                    downloadFolder = access,
                    streamingRepository = { mockk(relaxed = true) },
                )
        }
        val configuration = androidx.work.Configuration.Builder()
            .setWorkerFactory(factory)
            .setExecutor(SynchronousExecutor())
            .build()
        WorkManagerTestInitHelper.initializeTestWorkManager(context, configuration)
    }

    @After
    fun tearDown() = scope.cancel()

    private fun repository() = DownloadRepositoryImpl(
        context = context,
        workManager = WorkManager.getInstance(context),
        ytDlpEngine = Optional.of(engine),
        settingsRepository = settingsRepository,
        cancellations = cancellations,
        downloadFolder = access,
        appScope = scope,
        ioDispatcher = Dispatchers.IO,
    )

    private fun allowNetwork() {
        val manager = WorkManager.getInstance(context)
        val driver = WorkManagerTestInitHelper.getTestDriver(context)!!
        manager.getWorkInfosByTag(DownloadRepositoryImpl.ALL_DOWNLOADS_TAG).get()
            .filter { it.state == WorkInfo.State.ENQUEUED }
            .forEach { driver.setAllConstraintsMet(it.id) }
    }

    @Test
    fun `nothing is queued without a usable folder`() = runBlocking {
        writable = emptySet()
        val repository = repository()
        val error = runCatching { repository.enqueue(request("a")) }.exceptionOrNull()
        assertEquals(DownloadFolderProblem.NO_ACCESS, (error as DownloadFolderException).problem)
        assertTrue(repository.observeAllDownloads().first().isEmpty())
    }

    @Test
    fun `a queued song ends before it loads when access is gone and restarts after a new choice`() = runBlocking {
        val repository = repository()
        val id = repository.enqueue(request("a"))
        writable = emptySet()
        allowNetwork()
        withTimeout(TIMEOUT) { repository.observeDownload(id).first { it is DownloadState.WaitingForPermission } }
        verify { engine wasNot io.mockk.Called }

        access.choose(NEW)
        withTimeout(TIMEOUT) { repository.observeDownload(id).first { it == DownloadState.Queued } }
        assertEquals(NEW, settings.value.downloadTreeUri)
    }

    @Test
    fun `downloads wait for Wi-Fi until mobile data is allowed for them`() = runBlocking {
        val repository = repository()
        val first = repository.enqueue(request("a"))
        assertEquals(NetworkType.UNMETERED, networkOf(first))
        repository.useMobileData()
        assertEquals(NetworkType.CONNECTED, networkOf(first))
        assertEquals(NetworkType.UNMETERED, networkOf(repository.enqueue(request("b"))))
    }

    @Test
    fun `switching Wi-Fi only on takes mobile data back`() = runBlocking {
        val repository = repository()
        val id = repository.enqueue(request("a"))
        repository.useMobileData()
        settings.value = settings.value.copy(downloadOnWifiOnly = false)
        delay(200)
        settings.value = settings.value.copy(downloadOnWifiOnly = true)
        withTimeout(TIMEOUT) { while (networkOf(id) != NetworkType.UNMETERED) delay(20) }
    }

    private fun networkOf(id: String): NetworkType =
        WorkManager.getInstance(context).getWorkInfosByTag(DownloadRepositoryImpl.downloadTag(id)).get()
            .single().constraints.requiredNetworkType

    @Test
    fun `stopping several marks all of them`() = runBlocking {
        val repository = repository()
        val ids = listOf("a", "b", "c").map { repository.enqueue(request(it)) }
        repository.cancel(ids.take(2))
        val states = repository.observeAllDownloads().first().associate { it.id to it.state }
        assertEquals(listOf(DownloadState.Cancelled, DownloadState.Cancelled, DownloadState.Queued), ids.map(states::get))
    }

    @Test
    fun `paused and failed songs stay in the list after Android forgot their work`() = runBlocking {
        val repository = repository()
        val (paused, failed, gone) = listOf("a", "b", "c").map { repository.enqueue(request(it)) }
        repository.pause(paused)
        cancellations.fail(failed, DownloadFailure("No connection", DownloadFailureKind.NETWORK))
        WorkManager.getInstance(context).cancelAllWork().result.get()
        WorkManager.getInstance(context).pruneWork().result.get()

        val states = repository.observeAllDownloads().first().associate { it.id to it.state }
        assertEquals(DownloadState.Paused, states[paused])
        assertEquals("No connection", (states[failed] as DownloadState.Failed).reason)
        assertNull(states[gone])

        assertEquals(1, repository.retryFailed())
        repository.resume(paused)
        val again = repository.observeAllDownloads().first().associate { it.id to it.state }
        assertEquals(mapOf(paused to DownloadState.Queued, failed to DownloadState.Queued), again)
    }

    @Test
    fun `a song that is in the folder already stops before it loads`() = runBlocking {
        val repository = repository()
        mockkStatic(DocumentFile::class)
        try {
            every { DocumentFile.fromTreeUri(any(), any()) } returns mockk { every { findFile("My Song.mp3") } returns mockk() }
            every { engine.isInitialized } returns true
            coEvery { engine.download(any(), any(), any(), any(), any(), any()) } answers {
                arg<(Float, Long, String) -> Unit>(5)(0f, -1L, "[name] /cache/My Song.webm")
                YtDlpResult.Err("Download cancelled")
            }
            val id = repository.enqueue(request("a"))
            allowNetwork()
            val state = withTimeout(10_000) { repository.observeDownload(id).first { it is DownloadState.Failed } }
            assertEquals(DownloadFailureKind.DESTINATION_EXISTS, (state as DownloadState.Failed).kind)
            verify(exactly = 1) { engine.cancel(any()) }
        } finally {
            unmockkStatic(DocumentFile::class)
        }
    }

    private val bySong = compareBy<WorkInfo> { DownloadRepositoryImpl.generationOf(it.tags) }

    /** The newest attempt of each download, in the order of [ids]. */
    private fun newest(ids: List<String>): List<WorkInfo> =
        ids.map { id -> WorkManager.getInstance(context).getWorkInfosByTag(DownloadRepositoryImpl.downloadTag(id)).get().maxWith(bySong) }

    private suspend fun DownloadRepositoryImpl.changeLanes(from: Int, to: Int): List<String> {
        coEvery { engine.isInitialized } returns true
        coEvery { engine.download(any(), any(), any(), any(), any(), any()) } returns YtDlpResult.Err("broken")
        settings.update { it.copy(maxConcurrentDownloads = from, downloadOnWifiOnly = true) }
        delay(1_500)
        val ids = List(6) { enqueue(request("song$it")) }
        val before = newest(ids).map { it.id }
        settings.update { it.copy(maxConcurrentDownloads = to) }
        withTimeout(10_000) { while (newest(ids.takeLast(1)).single().id == before.last()) delay(50) }
        delay(500)
        return ids
    }

    private suspend fun assertEachLoadsOnce(repository: DownloadRepositoryImpl, ids: List<String>) {
        assertEquals(ids.toSet(), repository.observeAllDownloads().first().mapTo(HashSet()) { it.id })
        assertEquals(6, repository.observeActiveDownloadCount().first())
        withTimeout(20_000) {
            while (repository.observeActiveDownloadCount().first() > 0) {
                allowNetwork()
                delay(100)
            }
        }
        repeat(6) { coVerify(exactly = 1) { engine.download(match { url -> url.endsWith("song$it") }, any(), any(), any(), any(), any()) } }
        assertTrue(repository.observeAllDownloads().first().all { it.state is DownloadState.Failed })
    }

    @Test
    fun `more downloads at once also counts for songs that wait already`() = runBlocking {
        val repository = repository()
        val ids = repository.changeLanes(from = 1, to = 3)
        assertEquals(3, newest(ids).count { it.state == WorkInfo.State.ENQUEUED })
        assertEachLoadsOnce(repository, ids)
    }

    @Test
    fun `fewer downloads at once also counts for songs that wait already`() = runBlocking {
        val repository = repository()
        val ids = repository.changeLanes(from = 3, to = 1)
        // The first song of each old lane was next already; the others wait behind one another now.
        assertTrue(newest(ids.takeLast(3)).all { it.state == WorkInfo.State.BLOCKED })
        assertEachLoadsOnce(repository, ids)
    }

    @Test
    fun `a backup never replaces a working folder with one out of reach`() = runBlocking {
        access.restoreFromBackup(NEW)
        assertEquals(OLD, settings.value.downloadTreeUri)
        writable = emptySet()
        access.restoreFromBackup(NEW)
        assertEquals(NEW, settings.value.downloadTreeUri)
    }

    @Test
    fun `a request for an old folder goes to the current one`() = runBlocking {
        settings.value = AppSettings(downloadTreeUri = NEW)
        writable = setOf(NEW)
        assertEquals(NEW, access.usableFolder(OLD))
        writable = emptySet()
        assertNull(access.usableFolder(OLD))
    }

    private fun request(id: String) = DownloadRequest(
        track = RemoteTrack(
            sourceId = id,
            sourceUrl = "https://example.invalid/$id",
            title = id,
            artist = "Artist",
            backend = StreamSource.YT_DLP,
        ),
        format = DownloadFormat.MP3,
        destTreeUri = OLD,
    )

    private companion object {
        const val OLD = "content://tree/old"
        const val NEW = "content://tree/new"
        const val TIMEOUT = 10_000L
    }
}
