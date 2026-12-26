package com.tanos.inami.feature.library.playlist

import com.tanos.inami.data.CrossSyncTrackDownloader
import com.tanos.inami.data.DownloadRepository
import com.tanos.inami.data.MusicRepository
import com.tanos.inami.data.PlayerController
import com.tanos.inami.data.PlaylistRepository
import com.tanos.inami.data.PlaylistResolveController
import com.tanos.inami.data.SettingsRepository
import com.tanos.inami.data.SongSearchUnavailableException
import com.tanos.inami.data.SpotifyPlaylistSource
import com.tanos.inami.data.StreamingRepository
import com.tanos.inami.data.YouTubeMusicConnection
import com.tanos.inami.data.YouTubeMusicRepository
import com.tanos.inami.feature.library.MainDispatcherRule
import com.tanos.inami.model.AppSettings
import com.tanos.inami.model.PlaybackState
import com.tanos.inami.model.RemoteTrack
import com.tanos.inami.model.SpotifyImportTrack
import com.tanos.inami.model.SpotifyPlaylistSnapshot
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
                    missingTrackPolicy = any(),
                    autoLinked = false,
                    followOnly = true,
                    fromYouTubeMusic = true,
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

    @Test
    fun `spotify playlist import matches songs onto resolved online rows`() =
        runTest(mainDispatcherRule.dispatcher) {
            val fixture = fixture(
                spotifyResult = Result.success(
                    SpotifyPlaylistSnapshot(
                        id = "4jPmFX3Cc6pL626TZZGpG2",
                        title = "main",
                        owner = "tanos",
                        description = null,
                        coverUrl = "https://img.example/spotify.jpg",
                        totalTracks = 2,
                        tracks = listOf(
                            SpotifyImportTrack("spotify:track:one", "Song", "Artist", 180_000),
                            SpotifyImportTrack("spotify:track:two", "Missing", "Nobody", 200_000),
                        ),
                    ),
                ),
                searchSongs = { query -> if (query.startsWith("Artist")) listOf(remoteTrack()) else emptyList() },
            )
            advanceUntilIdle()

            fixture.viewModel.startBulkPlaylistImport(
                "https://open.spotify.com/playlist/4jPmFX3Cc6pL626TZZGpG2",
            )
            advanceUntilIdle()

            val result = fixture.viewModel.bulkImportItems.value.single()
            assertEquals(BulkPlaylistImportStatus.SUCCEEDED, result.status)
            assertEquals(77L, result.localPlaylistId)
            assertEquals("1 of 2 songs matched", result.note)
            coVerify { fixture.playlists.addResolvedOnlineTracks(77, match { it.single().title == "Song" }) }
            coVerify { fixture.playlists.setPlaylistCover(77, "https://img.example/spotify.jpg") }
            coVerify(exactly = 0) {
                fixture.playlists.linkYouTubeMusicPlaylist(any(), any(), any(), any(), any(), any())
            }
        }

    @Test
    fun `spotify mosaic cover is skipped so the cover follows the songs`() =
        runTest(mainDispatcherRule.dispatcher) {
            val fixture = fixture(
                spotifyResult = Result.success(
                    SpotifyPlaylistSnapshot(
                        id = "4jPmFX3Cc6pL626TZZGpG2",
                        title = "mix",
                        owner = "tanos",
                        description = null,
                        coverUrl = "https://mosaic.scdn.co/640/ab67616d00001e02aaaa",
                        totalTracks = 1,
                        tracks = listOf(SpotifyImportTrack("spotify:track:one", "Song", "Artist", 180_000)),
                    ),
                ),
                searchSongs = { listOf(remoteTrack()) },
            )
            advanceUntilIdle()

            fixture.viewModel.startBulkPlaylistImport(
                "https://open.spotify.com/playlist/4jPmFX3Cc6pL626TZZGpG2",
            )
            advanceUntilIdle()

            assertEquals(BulkPlaylistImportStatus.SUCCEEDED, fixture.viewModel.bulkImportItems.value.single().status)
            coVerify(exactly = 0) { fixture.playlists.setPlaylistCover(any(), any()) }
        }

    @Test
    fun `spotify songs refused by a paused search are searched again after the cooldown`() =
        runTest(mainDispatcherRule.dispatcher) {
            var refusals = 1
            val fixture = fixture(
                spotifyResult = Result.success(
                    SpotifyPlaylistSnapshot(
                        id = "4jPmFX3Cc6pL626TZZGpG2",
                        title = "main",
                        owner = "tanos",
                        description = null,
                        coverUrl = null,
                        totalTracks = 1,
                        tracks = listOf(SpotifyImportTrack("spotify:track:one", "Song", "Artist", 180_000)),
                    ),
                ),
                searchResult = {
                    if (refusals-- > 0) {
                        Result.failure(SongSearchUnavailableException(retryAtMillis = 60_000L))
                    } else {
                        Result.success(listOf(remoteTrack()))
                    }
                },
            )
            advanceUntilIdle()

            fixture.viewModel.startBulkPlaylistImport(
                "https://open.spotify.com/playlist/4jPmFX3Cc6pL626TZZGpG2",
            )
            advanceUntilIdle()

            val result = fixture.viewModel.bulkImportItems.value.single()
            assertEquals(BulkPlaylistImportStatus.SUCCEEDED, result.status)
            assertEquals(null, result.note)
            coVerify { fixture.playlists.addResolvedOnlineTracks(77, match { it.single().title == "Song" }) }
            coVerify {
                fixture.playlists.saveSpotifyPlaylistLink(
                    match { it.matchedSongs == 1 && it.syncedAtSec > 0L },
                )
            }
        }

    private fun fixture(
        metadataResults: List<Result<YouTubeMusicPlaylist>> = listOf(Result.success(playlist())),
        spotifyResult: Result<SpotifyPlaylistSnapshot> = Result.failure(IllegalStateException("unused")),
        searchSongs: (String) -> List<RemoteTrack> = { emptyList() },
        searchResult: ((String) -> Result<List<RemoteTrack>>)? = null,
    ): Fixture {
        val playlists = mockk<PlaylistRepository>(relaxed = true) {
            every { observePlaylists() } returns flowOf(emptyList())
            every { observeCrossSyncLinks() } returns flowOf(emptyList())
            every { observeOnlineCopies() } returns flowOf(emptyMap())
            coEvery { crossSyncLinks() } returns emptyList()
            coEvery { createPlaylist(any()) } returns 77
            coEvery { spotifyPlaylistLink(any()) } returns null
        }
        val youtube = mockk<YouTubeMusicRepository>(relaxed = true) {
            every { connection } returns MutableStateFlow(YouTubeMusicConnection.Disconnected)
            coEvery { refreshLibrary() } returns Result.success(YouTubeMusicLibrary())
            coEvery { playlistMetadata(any()) } returnsMany metadataResults
            coEvery { playlistTracks(any(), any()) } returns Result.success(listOf(remoteTrack()))
        }
        val spotifyAccount = mockk<com.tanos.inami.data.SpotifyRepository>(relaxed = true) {
            every { connection } returns MutableStateFlow(YouTubeMusicConnection.Disconnected)
        }
        val downloads = mockk<DownloadRepository>(relaxed = true) {
            every { observeAllDownloads() } returns flowOf(emptyList())
        }
        val crossSyncDownloads = mockk<CrossSyncTrackDownloader>(relaxed = true)
        val spotify = mockk<SpotifyPlaylistSource>(relaxed = true) {
            coEvery { readPlaylist(any()) } returns spotifyResult
        }
        val streaming = mockk<StreamingRepository>(relaxed = true) {
            coEvery { searchVideosResult(any(), any()) } returns Result.success(emptyList())
            coEvery { searchSongsResult(any(), any()) } answers {
                val query = invocation.args[0] as String
                searchResult?.invoke(query) ?: Result.success(searchSongs(query))
            }
        }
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
            accounts = com.tanos.inami.data.OnlineAccounts(youtube, spotifyAccount),
            spotifyPlaylistSource = spotify,
            streamingRepository = streaming,
            musicRepository = mockk<MusicRepository>(relaxed = true),
            downloadRepository = downloads,
            crossSyncTrackDownloader = crossSyncDownloads,
            crossSyncRepository = mockk<com.tanos.inami.data.CrossSyncRepository>(relaxed = true),
            offlineController = mockk<com.tanos.inami.data.PlaylistOfflineController>(relaxed = true) {
                every { preparing } returns MutableStateFlow(emptySet())
            },
            defaultDispatcher = mainDispatcherRule.dispatcher,
            resolveController = mockk<PlaylistResolveController>(relaxed = true),
            libraryRepository = mockk<com.tanos.inami.data.LibraryRepository>(relaxed = true),
            missingSongRecovery = mockk<com.tanos.inami.data.MissingSongRecovery>(relaxed = true) {
                every { states } returns MutableStateFlow(emptyMap())
            },
            musicServers = mockk { every { servers } returns MutableStateFlow(emptyList()) },
            autoPlaylistRepository = mockk<com.tanos.inami.data.AutoPlaylistRepository>(relaxed = true) {
                every { observeStatus() } returns flowOf(emptyMap())
            },
            soundPlaylistRepository = mockk<com.tanos.inami.data.SoundPlaylistRepository> {
                every { observePlaylists() } returns flowOf(com.tanos.inami.data.SoundPlaylistsStatus())
            },
            recommendationRepository = mockk<com.tanos.inami.data.RecommendationRepository>(relaxed = true),
            applicationScope = kotlinx.coroutines.CoroutineScope(mainDispatcherRule.dispatcher),
            playlistSorts = mockk<com.tanos.inami.data.PlaylistSortStore> {
                every { sorts } returns flowOf(emptyMap())
            },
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
