package com.tanos.inami.feature.library.playlist

import com.tanos.inami.data.CrossSyncTrackDownloader
import com.tanos.inami.data.DownloadRepository
import com.tanos.inami.data.MusicRepository
import com.tanos.inami.data.PlayerController
import com.tanos.inami.data.PlaylistRepository
import com.tanos.inami.data.PlaylistResolveController
import com.tanos.inami.data.SettingsRepository
import com.tanos.inami.data.StreamingRepository
import com.tanos.inami.data.YouTubeMusicConnection
import com.tanos.inami.data.YouTubeMusicRepository
import com.tanos.inami.feature.library.MainDispatcherRule
import com.tanos.inami.model.AppSettings
import com.tanos.inami.model.PlaybackState
import com.tanos.inami.model.RemoteTrack
import com.tanos.inami.model.StreamSource
import com.tanos.inami.model.YouTubeMusicLibrary
import com.tanos.inami.model.YouTubeMusicPlaylist
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class BulkPlaylistImportViewModelTest {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    @Test
    fun `public playlist import persists online rows without downloads`() =
        runTest(mainDispatcherRule.dispatcher) {
            val fixture = fixture()
            advanceUntilIdle()

            fixture.viewModel.startBulkPlaylistImport(
                "https://music.youtube.com/playlist?list=PL_public",
            )
            advanceUntilIdle()

            val result = fixture.viewModel.bulkImportItems.value.single()
            assertEquals(BulkPlaylistImportStatus.SUCCEEDED, result.status)
            assertEquals("Public mix", result.playlist?.title)
            coVerify {
                fixture.playlists.linkYouTubeMusicPlaylist(
                    localPlaylistId = 77,
                    remotePlaylistId = "PL_public",
                    primary = any(),
                    missingTrackPolicy = any(),
                    autoLinked = true,
                )
            }
            coVerify {
                fixture.playlists.recordYouTubeMusicRemoteItems(
                    remotePlaylistId = "PL_public",
                    tracks = any(),
                    firstLoad = true,
                    loadedAtSec = any(),
                )
            }
            coVerify(exactly = 0) { fixture.downloads.enqueue(any()) }
            coVerify(exactly = 0) { fixture.crossSyncDownloads.enqueue(any(), any()) }
        }

    @Test
    fun `failed playlist exposes safe error and retries only its own request`() =
        runTest(mainDispatcherRule.dispatcher) {
            val fixture = fixture(
                metadataResults = listOf(
                    Result.failure(IllegalStateException("Playlist is private")),
                    Result.success(playlist()),
                ),
            )
            advanceUntilIdle()
            fixture.viewModel.startBulkPlaylistImport(
                """
                https://music.youtube.com/playlist?list=PL_retry
                not-a-url
                """.trimIndent(),
            )
            advanceUntilIdle()

            val failed = fixture.viewModel.bulkImportItems.value
                .first { it.request.playlistId == "PL_retry" }
            assertEquals(BulkPlaylistImportStatus.FAILED, failed.status)
            assertEquals("Could not import this playlist", failed.error)

            fixture.viewModel.retryBulkPlaylistImport(failed.request.key)
            advanceUntilIdle()

            val retried = fixture.viewModel.bulkImportItems.value
                .first { it.request.playlistId == "PL_retry" }
            val invalid = fixture.viewModel.bulkImportItems.value
                .first { it.request.playlistId == null }
            assertEquals(BulkPlaylistImportStatus.SUCCEEDED, retried.status)
            assertEquals(BulkPlaylistImportStatus.FAILED, invalid.status)
            coVerify(exactly = 2) { fixture.youtube.playlistMetadata("PL_retry") }
        }

    private fun fixture(
        metadataResults: List<Result<YouTubeMusicPlaylist>> = listOf(Result.success(playlist())),
    ): Fixture {
        val playlists = mockk<PlaylistRepository>(relaxed = true) {
            every { observePlaylists() } returns flowOf(emptyList())
            every { observeCrossSyncLinks() } returns flowOf(emptyList())
            coEvery { crossSyncLinks() } returns emptyList()
            coEvery { createPlaylist(any()) } returns 77
        }
        val youtube = mockk<YouTubeMusicRepository>(relaxed = true) {
            every { connection } returns MutableStateFlow(YouTubeMusicConnection.Disconnected)
            coEvery { refreshLibrary() } returns Result.success(YouTubeMusicLibrary())
            coEvery { playlistMetadata(any()) } returnsMany metadataResults
            coEvery { playlistTracks(any(), any()) } returns Result.success(listOf(remoteTrack()))
        }
        val downloads = mockk<DownloadRepository>(relaxed = true) {
            every { observeAllDownloads() } returns flowOf(emptyList())
        }
        val crossSyncDownloads = mockk<CrossSyncTrackDownloader>(relaxed = true)
        val player = mockk<PlayerController>(relaxed = true) {
            every { state } returns MutableStateFlow(PlaybackState())
        }
        val viewModel = PlaylistViewModel(
            playlistRepository = playlists,
            playerController = player,
            settingsRepository = mockk<SettingsRepository> {
                every { observeSettings() } returns flowOf(AppSettings(streamingEnabled = true))
            },
            youtubeMusicRepository = youtube,
            streamingRepository = mockk<StreamingRepository>(relaxed = true),
            musicRepository = mockk<MusicRepository>(relaxed = true),
            downloadRepository = downloads,
            crossSyncTrackDownloader = crossSyncDownloads,
            resolveController = mockk<PlaylistResolveController>(relaxed = true),
            libraryRepository = mockk<com.tanos.inami.data.LibraryRepository>(relaxed = true),
            missingSongRecovery = mockk<com.tanos.inami.data.MissingSongRecovery>(relaxed = true) {
                every { states } returns MutableStateFlow(emptyMap())
            },
            autoPlaylistRepository = mockk<com.tanos.inami.data.AutoPlaylistRepository>(relaxed = true) {
                every { observeStatus() } returns flowOf(emptyMap())
            },
            recommendationRepository = mockk<com.tanos.inami.data.RecommendationRepository>(relaxed = true),
        )
        return Fixture(viewModel, playlists, youtube, downloads, crossSyncDownloads)
    }

    private data class Fixture(
        val viewModel: PlaylistViewModel,
        val playlists: PlaylistRepository,
        val youtube: YouTubeMusicRepository,
        val downloads: DownloadRepository,
        val crossSyncDownloads: CrossSyncTrackDownloader,
    )

    private companion object {
        fun playlist() = YouTubeMusicPlaylist(
            id = "PL_public",
            title = "Public mix",
            trackCount = 1,
            thumbnailUrl = "https://img.example/cover.jpg",
        )

        fun remoteTrack() = RemoteTrack(
            sourceId = "video",
            sourceUrl = "https://music.youtube.com/watch?v=video",
            title = "Song",
            artist = "Artist",
            durationMs = 180_000,
            backend = StreamSource.NEWPIPE,
        )
    }
}
