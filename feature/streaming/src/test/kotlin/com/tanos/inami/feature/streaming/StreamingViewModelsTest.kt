package com.tanos.inami.feature.streaming

import kotlinx.coroutines.delay
import com.tanos.inami.data.SongWithMatchedLyrics
import com.tanos.inami.feature.streaming.search.LyricsSearchStatus
import com.tanos.inami.data.DownloadFolderProblem
import com.tanos.inami.data.DownloadFolderAccess
import java.util.Optional
import com.tanos.inami.common.InamiResult
import com.tanos.inami.data.DownloadRepository
import com.tanos.inami.data.MusicRepository
import com.tanos.inami.data.PlayStatsRepository
import com.tanos.inami.data.PlayerController
import com.tanos.inami.data.SearchHistoryRepository
import com.tanos.inami.data.RecommendationRepository
import com.tanos.inami.data.SettingsRepository
import com.tanos.inami.data.SoulseekDownloadController
import com.tanos.inami.data.StreamingRepository
import com.tanos.inami.data.TelemetryRepository
import com.tanos.inami.data.YouTubeMusicRepository
import com.tanos.inami.feature.streaming.download.DownloadsViewModel
import com.tanos.inami.feature.streaming.search.SearchPhase
import com.tanos.inami.feature.streaming.search.SearchViewModel
import com.tanos.inami.model.AppSettings
import com.tanos.inami.model.DownloadFormat
import com.tanos.inami.model.DownloadState
import com.tanos.inami.model.PlaybackState
import com.tanos.inami.model.MediaItemSpec
import com.tanos.inami.model.RadioPage
import com.tanos.inami.model.RecommendationCandidate
import com.tanos.inami.model.RecommendationSource
import com.tanos.inami.model.SongSource
import com.tanos.inami.model.YouTubeRecommendationMode
import com.tanos.inami.model.RemoteArtist
import com.tanos.inami.model.RemoteTrack
import com.tanos.inami.model.Song
import com.tanos.inami.model.SoulseekSearchItem
import com.tanos.inami.model.SortOrder
import com.tanos.inami.model.StreamSource
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import kotlinx.coroutines.flow.first
import org.junit.Assert.assertFalse
import com.tanos.inami.common.UserFacingException
import org.junit.Test
import org.junit.rules.TestWatcher
import org.junit.runner.Description

@OptIn(ExperimentalCoroutinesApi::class)
class StreamingViewModelsTest {
    @get:Rule val mainDispatcherRule = MainDispatcherRule()

    @Test
    fun `downloads validate destination enqueue monitor cancel and consume feedback`() = runTest {
        val settings = MutableStateFlow(AppSettings(downloadTreeUri = null))
        val downloads = mockk<DownloadRepository>(relaxed = true) {
            every { observeAllDownloads() } returns flowOf(emptyList())
            every { observeMeteredNetwork() } returns flowOf(false)
            every { observeDownload("job") } returns flowOf(
                DownloadState.Queued,
                DownloadState.Running(.5f, 3, "working"),
                DownloadState.Completed("content://saved"),
            )
        }
        val settingsRepository = mockk<SettingsRepository> { every { observeSettings() } returns settings }
        val soulseek = soulseekControllerMock()
        coEvery { downloads.enqueueOnce(any()) } returns "job"
        val folderProblem = MutableStateFlow<DownloadFolderProblem?>(DownloadFolderProblem.NO_ACCESS)
        val folder = mockk<DownloadFolderAccess>(relaxed = true) {
            every { problem } returns folderProblem
            coEvery { usableFolder(any()) } answers { firstArg<String?>().takeIf { folderProblem.value == null } }
        }
        val viewModel = DownloadsViewModel(downloads, settingsRepository, Optional.of(soulseek), folder)
        viewModel.uiState.launchIn(backgroundScope)

        viewModel.download(track(), DownloadFormat.MP3)
        advanceUntilIdle()
        assertTrue(viewModel.uiState.value.message.orEmpty().contains("lost access"))
        coVerify(exactly = 0) { downloads.enqueueOnce(any()) }

        folderProblem.value = null
        settings.value = AppSettings(downloadTreeUri = "content://downloads")
        viewModel.download(track(), DownloadFormat.FLAC, embedThumbnail = false)
        advanceUntilIdle()
        coVerify { downloads.enqueueOnce(match { it.destTreeUri == "content://downloads" && it.format == DownloadFormat.FLAC }) }
        assertTrue(viewModel.uiState.value.message.orEmpty().contains("Saved"))
        viewModel.cancel("job")
        advanceUntilIdle()
        coVerify { downloads.cancel("job") }
        viewModel.clearCompleted()
        advanceUntilIdle()
        coVerify { downloads.clearCompleted() }
        viewModel.consumeMessage()
        advanceUntilIdle()
        assertEquals(null, viewModel.uiState.value.message)
    }

    @Test
    fun `search actions cover local playback disclaimer queue and soulseek validation`() = runTest {
        val settings = MutableStateFlow(AppSettings(streamingEnabled = true))
        val streaming = mockk<StreamingRepository>(relaxed = true) {
            every { search(any(), any()) } returns flowOf(InamiResult.Success(emptyList()))
            every { searchArtists(any(), any()) } returns flowOf(InamiResult.Success(emptyList()))
        }
        val localSong = Song(1, "Local One", "Artist", "Album", 1, sourceUri = "content://local-1")
        val nextLocalSong = Song(2, "Local Two", "Artist", "Album", 1, sourceUri = "content://local-2")
        val finalLocalSong = Song(3, "Local Three", "Artist", "Album", 1, sourceUri = "content://local-3")
        val localResults = listOf(localSong, nextLocalSong, finalLocalSong)
        val music = mockk<MusicRepository> {
            stubIdleLibrary()
            every { observeSongs(SortOrder.TITLE_ASC) } returns flowOf(localResults)
            every { observeRecentlyAddedSongs(any()) } returns flowOf(localResults)
            every { observeArtists(SortOrder.TITLE_ASC) } returns flowOf(emptyList())
            every { search(any()) } returns flowOf(localResults)
        }
        val player = mockk<PlayerController>(relaxed = true)
        every { player.state } returns MutableStateFlow(PlaybackState())
        val settingsRepository = mockk<SettingsRepository>(relaxed = true)
        every { settingsRepository.observeSettings() } returns settings
        val soulseek = soulseekControllerMock()
        every { soulseek.status } returns MutableStateFlow(null)
        val telemetry = mockk<TelemetryRepository>(relaxed = true)
        val youtubeMusic = mockk<YouTubeMusicRepository>(relaxed = true) {
            coEvery { searchPlaylists(any(), any()) } returns Result.success(emptyList())
        }
        val viewModel = SearchViewModel(
            streaming,
            music,
            player,
            settingsRepository,
            Optional.of(soulseek),
            telemetry,
            youtubeMusic,
            mockk(relaxed = true),
            mockk(relaxed = true),
            mockk(relaxed = true),
            fakeSearchHistory(),
            fakePlayStats(),
            StandardTestDispatcher(testScheduler),
            { mockk<com.tanos.inami.data.LastFmRepository>(relaxed = true) },
            unmeteredNetwork(),
            com.tanos.inami.data.NoAiMusicBlocklist,
        )
        viewModel.uiState.launchIn(backgroundScope)

        viewModel.acceptDisclaimer()
        viewModel.onQueryChange("local")
        advanceTimeBy(351)
        advanceUntilIdle()
        assertTrue(viewModel.uiState.value.phase is SearchPhase.Empty)

        assertEquals(localResults.size, viewModel.uiState.value.localResults.size)
        viewModel.playLocal(nextLocalSong)
        viewModel.enqueue(track().copy(backend = StreamSource.SOULSEEK))
        advanceUntilIdle()
        coVerify { settingsRepository.setLegalDisclaimerAccepted(true) }
        verify {
            player.setQueue(
                match { queue ->
                    queue.map { it.uri } ==
                        listOf("content://local-1", "content://local-2", "content://local-3")
                },
                1,
            )
        }
        verify(exactly = 0) { player.appendRadioItems(any()) }
        verify { player.play() }
        assertTrue(viewModel.uiState.value.message.orEmpty().contains("download-only"))

        viewModel.play(track().copy(backend = StreamSource.SOULSEEK, soulseekItem = null))
        advanceUntilIdle()
        assertTrue(viewModel.uiState.value.message.orEmpty().contains("missing Soulseek"))
        viewModel.consumeMessage()
        advanceUntilIdle()
        assertEquals(null, viewModel.uiState.value.message)
    }

    @Test
    fun `minimal quick filter applies to local and remote search results`() = runTest {
        val settings = MutableStateFlow(
            AppSettings(
                soundCloudSearchEnabled = true,
                deezerArtistSearchEnabled = true,
                minimalQuickFilterEnabled = true,
                newPipeResolveAmount = 1,
            ),
        )
        val visibleTrack = track().copy(
            sourceId = "visible",
            title = "Bloom - Single",
            artist = "Ichiko Aoba",
            album = "Bloom - EP",
        )
        val hiddenTrack = track().copy(sourceId = "hidden", artist = "<unknown>")
        val streaming = mockk<StreamingRepository>(relaxed = true) {
            every { search(any(), any()) } returns flowOf(
                InamiResult.Success(listOf(visibleTrack, hiddenTrack)),
            )
            every { searchArtists(any(), any()) } returns flowOf(
                InamiResult.Success(
                    listOf(
                        RemoteArtist("visible-artist", "Ichiko Aoba - EP"),
                        RemoteArtist("hidden-artist", "<unknown>"),
                    ),
                ),
            )
            coEvery { prefetchToSpec(any()) } returns InamiResult.Error(IllegalStateException("ignored"))
        }
        val visibleSong = Song(1, "Bloom - Single", "Ichiko Aoba", "Bloom - EP", 1, sourceUri = "content://1")
        val hiddenSong = Song(2, "Hidden", "<unknown>", "Album", 1, sourceUri = "content://2")
        val music = mockk<MusicRepository> {
            stubIdleLibrary()
            every { observeSongs(SortOrder.TITLE_ASC) } returns flowOf(emptyList())
            every { search(any()) } returns flowOf(listOf(visibleSong, hiddenSong))
            every { observeRecentlyAddedSongs(any()) } returns flowOf(emptyList())
        }
        val player = mockk<PlayerController>(relaxed = true) {
            every { state } returns MutableStateFlow(PlaybackState())
        }
        val settingsRepository = mockk<SettingsRepository>(relaxed = true) {
            every { observeSettings() } returns settings
        }
        val soulseek = soulseekControllerMock {
            every { status } returns MutableStateFlow(null)
        }
        val viewModel = SearchViewModel(
            streaming,
            music,
            player,
            settingsRepository,
            Optional.of(soulseek),
            mockk(relaxed = true),
            mockk(relaxed = true),
            mockk(relaxed = true),
            mockk(relaxed = true),
            mockk(relaxed = true),
            fakeSearchHistory(),
            fakePlayStats(),
            StandardTestDispatcher(testScheduler),
            { mockk<com.tanos.inami.data.LastFmRepository>(relaxed = true) },
            unmeteredNetwork(),
            com.tanos.inami.data.NoAiMusicBlocklist,
        )
        viewModel.uiState.launchIn(backgroundScope)

        viewModel.onQueryChange("bloom")
        advanceTimeBy(351)
        advanceUntilIdle()

        assertEquals(listOf("Bloom"), viewModel.uiState.value.localResults.map { it.title })
        val filteredPhase = viewModel.uiState.value.phase as SearchPhase.Results
        assertEquals(listOf("Bloom"), filteredPhase.tracks.map { it.title })
        assertEquals(listOf("Ichiko Aoba"), filteredPhase.artists.map { it.name })
        assertEquals(listOf("Bloom"), viewModel.uiState.value.localResults.map { it.title })

        settings.value = settings.value.copy(minimalQuickFilterEnabled = false)
        advanceUntilIdle()

        val unfilteredPhase = viewModel.uiState.value.phase as SearchPhase.Results
        assertEquals(2, unfilteredPhase.tracks.size)
        assertEquals("Bloom - Single", unfilteredPhase.tracks.first().title)
        assertEquals(2, viewModel.uiState.value.localResults.size)
    }

    @Test
    fun `a failed lyrics search is shown and can be tried again`() = runTest {
        val song = Song(1, "Bloom", "Ichiko Aoba", "Album", 1, sourceUri = "content://1")
        var fails = true
        val music = mockk<MusicRepository> {
            stubIdleLibrary()
            every { observeArtists(SortOrder.TITLE_ASC) } returns flowOf(emptyList())
            every { observeSongs(SortOrder.TITLE_ASC) } returns flowOf(emptyList())
            every { search(any()) } returns flowOf(emptyList())
            every { observeRecentlyAddedSongs(any()) } returns flowOf(emptyList())
            coEvery { searchByLyrics(any()) } coAnswers {
                delay(1_000)
                if (fails) error("index is broken") else listOf(SongWithMatchedLyrics(song, listOf("in the bloom")))
            }
        }
        val viewModel = SearchViewModel(
            mockk(relaxed = true),
            music,
            mockk(relaxed = true) { every { state } returns MutableStateFlow(PlaybackState()) },
            mockk(relaxed = true) { every { observeSettings() } returns flowOf(AppSettings(searchByLyricsEnabled = true)) },
            Optional.of(soulseekControllerMock { every { status } returns MutableStateFlow(null) }),
            mockk(relaxed = true),
            mockk(relaxed = true),
            mockk(relaxed = true),
            mockk(relaxed = true),
            mockk(relaxed = true),
            fakeSearchHistory(),
            fakePlayStats(),
            StandardTestDispatcher(testScheduler),
            { mockk<com.tanos.inami.data.LastFmRepository>(relaxed = true) },
            unmeteredNetwork(),
            com.tanos.inami.data.NoAiMusicBlocklist,
        )
        viewModel.uiState.launchIn(backgroundScope)

        viewModel.onQueryChange("in the bloom")
        advanceTimeBy(800)
        runCurrent()
        assertEquals(LyricsSearchStatus.Searching, viewModel.uiState.value.lyricsSearchStatus)
        advanceUntilIdle()
        assertEquals(LyricsSearchStatus.Failed, viewModel.uiState.value.lyricsSearchStatus)

        fails = false
        viewModel.retryLyricsSearch()
        advanceUntilIdle()
        assertEquals(LyricsSearchStatus.Idle, viewModel.uiState.value.lyricsSearchStatus)
        assertEquals(listOf("Bloom"), viewModel.uiState.value.localResults.map { it.title })
    }

    @Test
    fun `search prefetch uses cheap resolver once across progressive results`() = runTest {
        val settings = MutableStateFlow(
            AppSettings(
                streamingEnabled = true,
                soulseekSearchEnabled = true,
                newPipeResolveAmount = 1,
            ),
        )
        val trackResults = MutableSharedFlow<InamiResult<List<RemoteTrack>>>()
        val streaming = mockk<StreamingRepository>(relaxed = true) {
            every { search(any(), any()) } returns trackResults
            every { searchArtists(any(), any()) } returns flowOf(InamiResult.Success(emptyList()))
            coEvery { prefetchToSpec(any()) } returns InamiResult.Error(IllegalStateException("ignored"))
        }
        val music = mockk<MusicRepository> {
            stubIdleLibrary()
            every { observeSongs(SortOrder.TITLE_ASC) } returns flowOf(emptyList())
            every { observeArtists(SortOrder.TITLE_ASC) } returns flowOf(emptyList())
            every { search(any()) } returns flowOf(emptyList())
        }
        val player = mockk<PlayerController>(relaxed = true) {
            every { state } returns MutableStateFlow(PlaybackState())
        }
        val settingsRepository = mockk<SettingsRepository>(relaxed = true) {
            every { observeSettings() } returns settings
        }
        val soulseek = soulseekControllerMock {
            every { status } returns MutableStateFlow(null)
        }
        val youtubeMusic = mockk<YouTubeMusicRepository>(relaxed = true) {
            coEvery { searchPlaylists(any(), any()) } returns Result.success(emptyList())
        }
        val viewModel = SearchViewModel(
            streaming,
            music,
            player,
            settingsRepository,
            Optional.of(soulseek),
            mockk(relaxed = true),
            youtubeMusic,
            mockk(relaxed = true),
            mockk(relaxed = true),
            mockk(relaxed = true),
            fakeSearchHistory(),
            fakePlayStats(),
            StandardTestDispatcher(testScheduler),
            { mockk<com.tanos.inami.data.LastFmRepository>(relaxed = true) },
            unmeteredNetwork(),
            com.tanos.inami.data.NoAiMusicBlocklist,
        )
        viewModel.uiState.launchIn(backgroundScope)
        viewModel.onQueryChange("query")
        advanceTimeBy(351)
        runCurrent()

        val primary = track()
        trackResults.emit(InamiResult.Success(listOf(primary)))
        runCurrent()
        trackResults.emit(
            InamiResult.Success(
                listOf(primary, track().copy(sourceId = "soulseek", backend = StreamSource.SOULSEEK)),
            ),
        )
        advanceUntilIdle()

        coVerify(exactly = 1) { streaming.prefetchToSpec(match { it.sourceId == primary.sourceId }) }
        coVerify(exactly = 0) { streaming.resolveToSpec(any()) }
    }

    @Test
    fun `on mobile data only the first row is pre-resolved and its opening is not downloaded`() = runTest {
        val settings = MutableStateFlow(
            AppSettings(
                streamingEnabled = true,
                soulseekSearchEnabled = true,
                newPipeResolveAmount = 4,
            ),
        )
        val trackResults = MutableSharedFlow<InamiResult<List<RemoteTrack>>>()
        val streaming = mockk<StreamingRepository>(relaxed = true) {
            every { search(any(), any()) } returns trackResults
            every { searchArtists(any(), any()) } returns flowOf(InamiResult.Success(emptyList()))
            coEvery { prefetchToSpec(any()) } returns InamiResult.Success(mockk(relaxed = true))
        }
        val music = mockk<MusicRepository> {
            stubIdleLibrary()
            every { observeSongs(SortOrder.TITLE_ASC) } returns flowOf(emptyList())
            every { observeArtists(SortOrder.TITLE_ASC) } returns flowOf(emptyList())
            every { search(any()) } returns flowOf(emptyList())
        }
        val player = mockk<PlayerController>(relaxed = true) {
            every { state } returns MutableStateFlow(PlaybackState())
        }
        val settingsRepository = mockk<SettingsRepository>(relaxed = true) {
            every { observeSettings() } returns settings
        }
        val soulseek = soulseekControllerMock {
            every { status } returns MutableStateFlow(null)
        }
        val youtubeMusic = mockk<YouTubeMusicRepository>(relaxed = true) {
            coEvery { searchPlaylists(any(), any()) } returns Result.success(emptyList())
        }
        val viewModel = SearchViewModel(
            streaming,
            music,
            player,
            settingsRepository,
            Optional.of(soulseek),
            mockk(relaxed = true),
            youtubeMusic,
            mockk(relaxed = true),
            mockk(relaxed = true),
            mockk(relaxed = true),
            fakeSearchHistory(),
            fakePlayStats(),
            StandardTestDispatcher(testScheduler),
            { mockk<com.tanos.inami.data.LastFmRepository>(relaxed = true) },
            unmeteredNetwork(unmetered = false),
            com.tanos.inami.data.NoAiMusicBlocklist,
        )
        viewModel.uiState.launchIn(backgroundScope)
        viewModel.onQueryChange("query")
        advanceTimeBy(351)
        runCurrent()

        val primary = track()
        trackResults.emit(InamiResult.Success(listOf(primary)))
        runCurrent()
        trackResults.emit(
            InamiResult.Success(
                listOf(primary, track().copy(sourceId = "second"), track().copy(sourceId = "third")),
            ),
        )
        advanceUntilIdle()

        coVerify(exactly = 1) { streaming.prefetchToSpec(any()) }
        coVerify(exactly = 1) { streaming.prefetchToSpec(match { it.sourceId == primary.sourceId }) }
        verify(exactly = 0) { player.preloadStreamHead(any()) }
    }

    @Test
    fun `uncollected search does not call online providers`() = runTest {
        val settings = MutableStateFlow(AppSettings(streamingEnabled = true))
        val streaming = mockk<StreamingRepository>(relaxed = true) {
            every { search(any(), any()) } returns flowOf(InamiResult.Success(emptyList()))
            every { searchArtists(any(), any()) } returns flowOf(InamiResult.Success(emptyList()))
        }
        val music = mockk<MusicRepository> {
            stubIdleLibrary()
            every { observeSongs(SortOrder.TITLE_ASC) } returns flowOf(emptyList())
            every { observeArtists(SortOrder.TITLE_ASC) } returns flowOf(emptyList())
            every { search(any()) } returns flowOf(emptyList())
        }
        val player = mockk<PlayerController>(relaxed = true) {
            every { state } returns MutableStateFlow(PlaybackState())
        }
        val settingsRepository = mockk<SettingsRepository>(relaxed = true) {
            every { observeSettings() } returns settings
        }
        val soulseek = soulseekControllerMock {
            every { status } returns MutableStateFlow(null)
        }
        val youtubeMusic = mockk<YouTubeMusicRepository>(relaxed = true) {
            coEvery { searchPlaylists(any(), any()) } returns Result.success(emptyList())
        }
        val viewModel = SearchViewModel(
            streaming,
            music,
            player,
            settingsRepository,
            Optional.of(soulseek),
            mockk(relaxed = true),
            youtubeMusic,
            mockk(relaxed = true),
            mockk(relaxed = true),
            mockk(relaxed = true),
            fakeSearchHistory(),
            fakePlayStats(),
            StandardTestDispatcher(testScheduler),
            { mockk<com.tanos.inami.data.LastFmRepository>(relaxed = true) },
            unmeteredNetwork(),
            com.tanos.inami.data.NoAiMusicBlocklist,
        )
        viewModel.onQueryChange("query")
        advanceTimeBy(351)
        runCurrent()
        verify(exactly = 0) { streaming.search(any(), any()) }

        val collection = viewModel.uiState.launchIn(backgroundScope)
        advanceUntilIdle()
        verify(exactly = 1) { streaming.search("query", any()) }

        collection.cancel()
        advanceTimeBy(5_001)
        viewModel.onQueryChange("another query")
        advanceTimeBy(351)
        runCurrent()
        verify(exactly = 1) { streaming.search(any(), any()) }
    }

    @Test
    fun `reopening search on the same query keeps its results without searching again`() = runTest {
        val streaming = mockk<StreamingRepository>(relaxed = true) {
            every { search(any(), any()) } returns flowOf(InamiResult.Success(listOf(track())))
            every { searchArtists(any(), any()) } returns flowOf(InamiResult.Success(emptyList()))
        }
        val music = mockk<MusicRepository> {
            stubIdleLibrary()
            every { observeSongs(SortOrder.TITLE_ASC) } returns flowOf(emptyList())
            every { observeArtists(SortOrder.TITLE_ASC) } returns flowOf(emptyList())
            every { search(any()) } returns flowOf(emptyList())
        }
        val player = mockk<PlayerController>(relaxed = true) {
            every { state } returns MutableStateFlow(PlaybackState())
        }
        val settingsRepository = mockk<SettingsRepository>(relaxed = true) {
            every { observeSettings() } returns MutableStateFlow(AppSettings(streamingEnabled = true))
        }
        val soulseek = soulseekControllerMock {
            every { status } returns MutableStateFlow(null)
        }
        val youtubeMusic = mockk<YouTubeMusicRepository>(relaxed = true) {
            coEvery { searchPlaylists(any(), any()) } returns Result.success(emptyList())
        }
        val viewModel = SearchViewModel(
            streaming,
            music,
            player,
            settingsRepository,
            Optional.of(soulseek),
            mockk(relaxed = true),
            youtubeMusic,
            mockk(relaxed = true),
            mockk(relaxed = true),
            mockk(relaxed = true),
            fakeSearchHistory(),
            fakePlayStats(),
            StandardTestDispatcher(testScheduler),
            { mockk<com.tanos.inami.data.LastFmRepository>(relaxed = true) },
            unmeteredNetwork(),
            com.tanos.inami.data.NoAiMusicBlocklist,
        )
        viewModel.onQueryChange("query")
        val open = viewModel.uiState.launchIn(backgroundScope)
        advanceUntilIdle()
        assertTrue(viewModel.uiState.value.phase is SearchPhase.Results)

        open.cancel()
        advanceTimeBy(10_000)
        val reopened = viewModel.uiState.launchIn(backgroundScope)
        advanceUntilIdle()

        verify(exactly = 1) { streaming.search("query", any()) }
        coVerify(exactly = 1) { youtubeMusic.searchPlaylists(any(), any()) }
        assertTrue(viewModel.uiState.value.phase is SearchPhase.Results)
        reopened.cancel()
    }

    @Test
    fun `only the search key puts a query in the YouTube search history`() = runTest {
        val streaming = mockk<StreamingRepository>(relaxed = true) {
            every { search(any(), any()) } returns flowOf(InamiResult.Success(emptyList()))
            every { searchArtists(any(), any()) } returns flowOf(InamiResult.Success(emptyList()))
        }
        val music = mockk<MusicRepository> {
            stubIdleLibrary()
            every { observeSongs(SortOrder.TITLE_ASC) } returns flowOf(emptyList())
            every { observeArtists(SortOrder.TITLE_ASC) } returns flowOf(emptyList())
            every { search(any()) } returns flowOf(emptyList())
        }
        val player = mockk<PlayerController>(relaxed = true) {
            every { state } returns MutableStateFlow(PlaybackState())
        }
        val settingsRepository = mockk<SettingsRepository>(relaxed = true) {
            every { observeSettings() } returns MutableStateFlow(AppSettings(streamingEnabled = true))
        }
        val soulseek = soulseekControllerMock {
            every { status } returns MutableStateFlow(null)
        }
        val youtubeMusic = mockk<YouTubeMusicRepository>(relaxed = true) {
            coEvery { searchPlaylists(any(), any()) } returns Result.success(emptyList())
        }
        val viewModel = SearchViewModel(
            streaming,
            music,
            player,
            settingsRepository,
            Optional.of(soulseek),
            mockk(relaxed = true),
            youtubeMusic,
            mockk(relaxed = true),
            mockk(relaxed = true),
            mockk(relaxed = true),
            fakeSearchHistory(),
            fakePlayStats(),
            StandardTestDispatcher(testScheduler),
            { mockk<com.tanos.inami.data.LastFmRepository>(relaxed = true) },
            unmeteredNetwork(),
            com.tanos.inami.data.NoAiMusicBlocklist,
        )
        val collection = viewModel.uiState.launchIn(backgroundScope)
        listOf("qu", "quer", "query").forEach { typed ->
            viewModel.onQueryChange(typed)
            advanceUntilIdle()
        }
        coVerify(exactly = 1) { youtubeMusic.searchPlaylists("query", any()) }
        coVerify(exactly = 0) { youtubeMusic.recordSearch(any()) }

        repeat(2) {
            viewModel.submitTypedQuery()
            advanceUntilIdle()
        }
        coVerify(exactly = 1) { youtubeMusic.recordSearch(any()) }
        coVerify(exactly = 1) { youtubeMusic.recordSearch("query") }
        collection.cancel()
    }

    @Test
    fun `disabled online recommendations never start radio`() = runTest {
        val track = track().copy(sourceId = "j1DnOm0DdQU")
        val seedSpec = MediaItemSpec(
            id = track.sourceId,
            uri = "https://cdn.test/audio",
            title = track.title,
            artist = track.artist.orEmpty(),
            source = SongSource.STREAM,
            sourceUrl = track.sourceUrl,
            sourceBackend = StreamSource.NEWPIPE.name,
        )
        val recommendation = mockk<RecommendationRepository>(relaxed = true)
        val streaming = mockk<StreamingRepository>(relaxed = true) {
            coEvery { resolveToSpec(track) } returns InamiResult.Success(seedSpec)
        }
        val player = mockk<PlayerController>(relaxed = true) {
            every { state } returns MutableStateFlow(PlaybackState())
        }
        val settings = mockk<SettingsRepository>(relaxed = true) {
            every { observeSettings() } returns flowOf(
                AppSettings(streamingEnabled = true, queueEnd = com.tanos.inami.model.QueueEnd.STOP, enricherBehavior = com.tanos.inami.model.EnricherBehavior(contexts = emptySet())),
            )
        }
        val music = mockk<MusicRepository>(relaxed = true) {
            stubIdleLibrary()
            every { observeSongs(any<SortOrder>()) } returns flowOf(emptyList())
            every { observeArtists(any<SortOrder>()) } returns flowOf(emptyList())
        }
        val soulseek = soulseekControllerMock {
            every { status } returns MutableStateFlow(null)
        }
        val viewModel = SearchViewModel(
            streaming,
            music,
            player,
            settings,
            Optional.of(soulseek),
            mockk(relaxed = true),
            mockk(relaxed = true),
            mockk(relaxed = true),
            recommendation,
            mockk(relaxed = true),
            fakeSearchHistory(),
            fakePlayStats(),
            StandardTestDispatcher(testScheduler),
            { mockk<com.tanos.inami.data.LastFmRepository>(relaxed = true) },
            unmeteredNetwork(),
            com.tanos.inami.data.NoAiMusicBlocklist,
        )

        viewModel.play(track)
        advanceUntilIdle()

        coVerify(exactly = 0) { recommendation.startSongRadio(any(), any()) }
        verify { player.setPendingStreamQueue(match { it.single().id == track.sourceId }, 0) }
        verify { player.replaceCurrentIfStream(track.sourceId, seedSpec) }
        verify(exactly = 0) { player.appendRadioItems(any()) }
    }

    @Test
    fun `online seed starts before radio response and recommendations append later`() = runTest {
        val track = track().copy(sourceId = "j1DnOm0DdQU")
        val seedSpec = MediaItemSpec(
            id = track.sourceId,
            uri = "https://cdn.test/audio",
            title = track.title,
            artist = track.artist.orEmpty(),
            source = SongSource.STREAM,
            sourceUrl = track.sourceUrl,
            sourceBackend = StreamSource.NEWPIPE.name,
        )
        val radioGate = CompletableDeferred<RadioPage?>()
        val recommendation = mockk<RecommendationRepository>(relaxed = true) {
            coEvery { startSongRadio(any(), any()) } coAnswers { radioGate.await() }
        }
        val streaming = mockk<StreamingRepository>(relaxed = true) {
            coEvery { resolveToSpec(track) } returns InamiResult.Success(seedSpec)
        }
        val player = mockk<PlayerController>(relaxed = true) {
            every { state } returns MutableStateFlow(PlaybackState())
        }
        val settings = mockk<SettingsRepository>(relaxed = true) {
            every { observeSettings() } returns flowOf(
                AppSettings(streamingEnabled = true, queueEnd = com.tanos.inami.model.QueueEnd.SIMILAR, enricherBehavior = com.tanos.inami.model.EnricherBehavior(contexts = emptySet())),
            )
        }
        val music = mockk<MusicRepository>(relaxed = true) {
            stubIdleLibrary()
            every { observeSongs(any<SortOrder>()) } returns flowOf(emptyList())
            every { observeArtists(any<SortOrder>()) } returns flowOf(emptyList())
        }
        val soulseek = soulseekControllerMock {
            every { status } returns MutableStateFlow(null)
        }
        val viewModel = SearchViewModel(
            streaming,
            music,
            player,
            settings,
            Optional.of(soulseek),
            mockk(relaxed = true),
            mockk(relaxed = true),
            mockk(relaxed = true),
            recommendation,
            mockk(relaxed = true),
            fakeSearchHistory(),
            fakePlayStats(),
            StandardTestDispatcher(testScheduler),
            { mockk<com.tanos.inami.data.LastFmRepository>(relaxed = true) },
            unmeteredNetwork(),
            com.tanos.inami.data.NoAiMusicBlocklist,
        )

        viewModel.play(track)
        runCurrent()

        verify { player.setPendingStreamQueue(match { it.single().id == track.sourceId }, 0) }
        verify { player.replaceCurrentIfStream(track.sourceId, seedSpec) }
        verify { player.play() }
        verify(exactly = 0) { player.appendRadioItems(any()) }

        val candidate = RecommendationCandidate(
            remoteId = "candidate01",
            title = "Related",
            artists = listOf("Related artist"),
            source = RecommendationSource.YOUTUBE_MUSIC,
            providerRank = 0,
        )
        radioGate.complete(
            RadioPage(
                candidates = listOf(candidate),
                providerPlaylistId = "RDAMVMj1DnOm0DdQU",
                continuation = "token",
                youtubeMode = YouTubeRecommendationMode.ANONYMOUS,
                source = RecommendationSource.YOUTUBE_MUSIC,
            ),
        )
        advanceUntilIdle()

        verify { player.appendRadioItems(listOf(candidate)) }
    }

    @Test
    fun `refresh reruns the search and keeps old rows until new ones arrive`() = runTest {
        val first = track()
        val second = track().copy(sourceId = "fresh", title = "Fresh")
        val streaming = mockk<StreamingRepository>(relaxed = true) {
            every { search(any(), any()) } returnsMany listOf(
                flowOf(InamiResult.Loading, InamiResult.Success(listOf(first))),
                kotlinx.coroutines.flow.flow {
                    emit(InamiResult.Loading)
                    kotlinx.coroutines.delay(1_000)
                    emit(InamiResult.Success(listOf(second)))
                },
            )
            every { searchArtists(any(), any()) } returns flowOf(InamiResult.Success(emptyList()))
        }
        val music = mockk<MusicRepository> {
            stubIdleLibrary()
            every { observeSongs(SortOrder.TITLE_ASC) } returns flowOf(emptyList())
            every { observeArtists(SortOrder.TITLE_ASC) } returns flowOf(emptyList())
            every { search(any()) } returns flowOf(emptyList())
        }
        val player = mockk<PlayerController>(relaxed = true) {
            every { state } returns MutableStateFlow(PlaybackState())
        }
        val settingsRepository = mockk<SettingsRepository>(relaxed = true) {
            every { observeSettings() } returns MutableStateFlow(AppSettings(streamingEnabled = true))
        }
        val soulseek = soulseekControllerMock {
            every { status } returns MutableStateFlow(null)
        }
        val youtubeMusic = mockk<YouTubeMusicRepository>(relaxed = true) {
            coEvery { searchPlaylists(any(), any()) } returns Result.success(emptyList())
        }
        val viewModel = SearchViewModel(
            streaming,
            music,
            player,
            settingsRepository,
            Optional.of(soulseek),
            mockk(relaxed = true),
            youtubeMusic,
            mockk(relaxed = true),
            mockk(relaxed = true),
            mockk(relaxed = true),
            fakeSearchHistory(),
            fakePlayStats(),
            StandardTestDispatcher(testScheduler),
            { mockk<com.tanos.inami.data.LastFmRepository>(relaxed = true) },
            unmeteredNetwork(),
            com.tanos.inami.data.NoAiMusicBlocklist,
        )
        viewModel.uiState.launchIn(backgroundScope)
        viewModel.onQueryChange("query")
        advanceUntilIdle()
        assertEquals(listOf("Track"), (viewModel.uiState.value.phase as SearchPhase.Results).tracks.map { it.title })

        viewModel.refresh()
        advanceTimeBy(500)
        runCurrent()

        assertTrue(viewModel.uiState.value.isRefreshing)
        assertEquals(listOf("Track"), (viewModel.uiState.value.phase as SearchPhase.Results).tracks.map { it.title })

        advanceUntilIdle()

        assertEquals(false, viewModel.uiState.value.isRefreshing)
        assertEquals(listOf("Fresh"), (viewModel.uiState.value.phase as SearchPhase.Results).tracks.map { it.title })
        verify { streaming.invalidateSearch("query") }
        verify(exactly = 2) { streaming.search("query", any()) }
    }

    private fun track() = RemoteTrack(
        sourceId = "id",
        sourceUrl = "https://example.test/watch",
        title = "Track",
        artist = "Artist",
        backend = StreamSource.YT_DLP,
    )
}

@OptIn(ExperimentalCoroutinesApi::class)
class MainDispatcherRule(
    private val dispatcher: TestDispatcher = StandardTestDispatcher(),
) : TestWatcher() {
    override fun starting(description: Description) = Dispatchers.setMain(dispatcher)
    override fun finished(description: Description) = Dispatchers.resetMain()
}

private fun MusicRepository.stubIdleLibrary() {
    every { observeMostPopulatedArtists(any()) } returns flowOf(emptyList())
    every { observeArtists(any<List<Long>>()) } returns flowOf(emptyList())
}

private fun fakeSearchHistory(): SearchHistoryRepository = mockk(relaxed = true) {
    every { observeRecentSearches() } returns MutableStateFlow(emptyList())
}

private fun fakePlayStats(): PlayStatsRepository = mockk(relaxed = true) {
    every { observeTopArtists(any()) } returns flowOf(emptyList())
    every { observeGenreHistogram() } returns flowOf(emptyList())
}

private fun soulseekControllerMock(block: SoulseekDownloadController.() -> Unit = {}) =
    mockk<SoulseekDownloadController>(relaxed = true) {
        every { hiddenUploaders } returns MutableStateFlow(emptySet())
        every { soulseekAccount } returns flowOf("me")
        block()
    }

private fun unmeteredNetwork(unmetered: Boolean = true) = mockk<com.tanos.inami.network.http.ConnectivityMonitor> {
    every { isUnmetered } returns MutableStateFlow(unmetered)
}
