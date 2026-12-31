package com.tanos.inami.feature.shell

import com.tanos.inami.data.NoFeatureHealth
import com.tanos.inami.common.InamiResult
import com.tanos.inami.data.DownloadRepository
import com.tanos.inami.data.PlayerController
import com.tanos.inami.data.SettingsRepository
import com.tanos.inami.data.StreamingRepository
import com.tanos.inami.model.AppSettings
import com.tanos.inami.model.CatalogTrack
import com.tanos.inami.model.DownloadFormat
import com.tanos.inami.model.DownloadRequest
import com.tanos.inami.model.MediaItemSpec
import com.tanos.inami.model.NetworkingSettings
import com.tanos.inami.model.RemoteTrack
import com.tanos.inami.model.StreamSource
import io.mockk.Runs
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.just
import io.mockk.mockk
import io.mockk.slot
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class AlbumMissingViewModelTest {

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    @Test
    fun `missing song playback keeps catalog metadata`() = runTest {
        val queue = slot<List<MediaItemSpec>>()
        val player = mockk<PlayerController>(relaxed = true) {
            every { setPendingStreamQueue(capture(queue), 0) } just Runs
        }
        val fixture = fixture(player = player)

        fixture.viewModel.load("Catalog Artist", "Catalog Album", emptyList())
        advanceUntilIdle()
        fixture.viewModel.play(fixture.catalog)
        advanceUntilIdle()

        val played = queue.captured.single()
        assertEquals("Catalog Title", played.title)
        assertEquals("Catalog Artist", played.artist)
        assertEquals("https://img.example/cover.jpg", played.artworkUri)
    }

    @Test
    fun `missing song download uses preferred format and enriched metadata`() = runTest {
        val request = slot<DownloadRequest>()
        val downloads = mockk<DownloadRepository>(relaxed = true) {
            coEvery { enqueue(capture(request)) } returns "download-id"
        }
        val fixture = fixture(downloads = downloads)

        fixture.viewModel.load("Catalog Artist", "Catalog Album", emptyList())
        advanceUntilIdle()
        fixture.viewModel.download(fixture.catalog)
        advanceUntilIdle()

        assertEquals(DownloadFormat.FLAC, request.captured.format)
        assertEquals("Catalog Title", request.captured.track.title)
        assertEquals("Catalog Artist", request.captured.track.artist)
        assertEquals("Catalog Album", request.captured.track.album)
    }

    @Test
    fun `missing song stays loading until stream resolves`() = runTest {
        val fixture = fixture()
        fixture.viewModel.load("Catalog Artist", "Catalog Album", emptyList())
        advanceUntilIdle()
        val gate = CompletableDeferred<InamiResult<MediaItemSpec>>()
        coEvery { fixture.streaming.resolveToSpec(any()) } coAnswers { gate.await() }

        fixture.viewModel.playNext(fixture.catalog)
        runCurrent()

        assertTrue(fixture.catalog.title in fixture.viewModel.state.value.resolvingTrackKeys)
        gate.complete(InamiResult.Success(resolvedSpec()))
        advanceUntilIdle()
        assertFalse(fixture.catalog.title in fixture.viewModel.state.value.resolvingTrackKeys)
    }

    @Test
    fun `disabling setting clears cached missing tracks on reload`() = runTest {
        val settings = MutableStateFlow(AppSettings(findMissingAlbumSongs = true))
        val fixture = fixture(settingsFlow = settings)

        fixture.viewModel.load("Catalog Artist", "Catalog Album", emptyList())
        advanceUntilIdle()
        assertTrue(fixture.viewModel.state.value.tracks.isNotEmpty())

        settings.value = AppSettings(findMissingAlbumSongs = false)
        fixture.viewModel.load("Catalog Artist", "Catalog Album", emptyList())
        advanceUntilIdle()

        coVerify(exactly = 1) { fixture.streaming.albumTracks(any(), any()) }
        assertEquals(AlbumMissingUiState(), fixture.viewModel.state.value)
    }

    @Test
    fun `disabled setting skips missing album lookup without visible state`() = runTest {
        val fixture = fixture(appSettings = AppSettings(findMissingAlbumSongs = false))

        fixture.viewModel.load("Catalog Artist", "Catalog Album", emptyList())
        advanceUntilIdle()

        coVerify(exactly = 0) { fixture.streaming.albumTracks(any(), any()) }
        assertEquals(AlbumMissingUiState(), fixture.viewModel.state.value)
    }

    @Test
    fun `offline mode skips missing album lookup without visible state`() = runTest {
        val fixture = fixture(
            appSettings = AppSettings(
                findMissingAlbumSongs = true,
                networking = NetworkingSettings(offlineMode = true),
            ),
        )

        fixture.viewModel.load("Catalog Artist", "Catalog Album", emptyList())
        advanceUntilIdle()

        coVerify(exactly = 0) { fixture.streaming.albumTracks(any(), any()) }
        assertEquals(AlbumMissingUiState(), fixture.viewModel.state.value)
    }

    private fun fixture(
        player: PlayerController = mockk(relaxed = true),
        downloads: DownloadRepository = mockk(relaxed = true),
        appSettings: AppSettings = AppSettings(
            findMissingAlbumSongs = true,
            downloadTreeUri = "content://downloads",
            defaultDownloadFormat = DownloadFormat.FLAC,
        ),
        settingsFlow: Flow<AppSettings> = flowOf(appSettings),
    ): Fixture {
        val catalog = CatalogTrack(
            title = "Catalog Title",
            artist = "Catalog Artist",
            trackNumber = 4,
        )
        val remote = RemoteTrack(
            sourceId = "video-id",
            sourceUrl = "https://music.youtube.com/watch?v=video-id",
            title = "Provider Title",
            artist = "Provider Artist",
            album = "Provider Album",
            durationMs = 180_000L,
            thumbnailUrl = "https://img.example/cover.jpg",
            backend = StreamSource.NEWPIPE,
        )
        val streaming = mockk<StreamingRepository> {
            every { isAvailable } returns true
            coEvery { albumTracks("Catalog Artist", "Catalog Album") } returns listOf(catalog)
            every { search(any(), any()) } returns flowOf(InamiResult.Success(listOf(remote)))
            coEvery { resolveToSpec(any()) } returns InamiResult.Success(resolvedSpec())
        }
        val settings = mockk<SettingsRepository> {
            every { observeSettings() } returns settingsFlow
        }
        return Fixture(
            catalog = catalog,
            streaming = streaming,
            viewModel = AlbumMissingViewModel(
                streamingRepository = streaming,
                playerController = player,
                settingsRepository = settings,
                downloadRepository = downloads,
                health = NoFeatureHealth,
                defaultDispatcher = Dispatchers.Main,
            ),
        )
    }

    private data class Fixture(
        val catalog: CatalogTrack,
        val streaming: StreamingRepository,
        val viewModel: AlbumMissingViewModel,
    )

    private companion object {
        fun resolvedSpec() = MediaItemSpec(
            id = "video-id",
            uri = "https://media.example/audio",
            title = "Provider Title",
            artist = "Provider Artist",
        )
    }
}
