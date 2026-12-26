package com.tanos.inami.feature.library

import com.tanos.inami.data.DownloadRepository
import com.tanos.inami.data.CrossSyncTrackDownloader
import com.tanos.inami.data.CrossSyncPlaylistLink
import com.tanos.inami.data.MetadataRepository
import com.tanos.inami.data.MusicRepository
import com.tanos.inami.data.PlayerController
import com.tanos.inami.data.PlaylistRepository
import com.tanos.inami.data.PlaylistResolveController
import com.tanos.inami.data.SettingsRepository
import com.tanos.inami.data.SmartPlaylistRepository
import com.tanos.inami.data.StreamingRepository
import com.tanos.inami.data.TagEditRepository
import com.tanos.inami.data.TagWriteResult
import com.tanos.inami.data.YouTubeMusicConnection
import com.tanos.inami.data.YouTubeMusicRepository
import com.tanos.inami.feature.library.model.UiState
import com.tanos.inami.feature.library.model.parentFolderPath
import com.tanos.inami.feature.library.model.songsInFolder
import com.tanos.inami.feature.library.model.toFolderNodes
import com.tanos.inami.feature.library.model.toUiState
import com.tanos.inami.feature.library.playlist.PlaylistViewModel
import com.tanos.inami.feature.library.smart.SmartPlaylistViewModel
import com.tanos.inami.feature.library.tageditor.TagEditorPhase
import com.tanos.inami.feature.library.tageditor.TagEditorViewModel
import com.tanos.inami.model.AppSettings
import com.tanos.inami.model.PlaybackState
import com.tanos.inami.model.RuleCombine
import com.tanos.inami.model.RuleField
import com.tanos.inami.model.RuleOp
import com.tanos.inami.model.SmartPlaylistRule
import com.tanos.inami.model.SmartPlaylistRuleSet
import com.tanos.inami.model.Song
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TestWatcher
import org.junit.runner.Description

@OptIn(ExperimentalCoroutinesApi::class)
class LibraryContractsTest {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    @Test
    fun `folder and ui state helpers cover uri forms grouping sorting and filtering`() {
        val songs = listOf(
            song(1, "file:///Music/Rock/a.mp3"),
            song(2, "content://Music/Rock/b.mp3?token=1"),
            song(3, "file:///Music/Jazz/c.mp3"),
            song(4, "root.mp3"),
        )
        assertEquals("Music/Rock", songs[0].parentFolderPath())
        assertEquals("(root)", songs[3].parentFolderPath())
        assertEquals(listOf("(root)", "Jazz", "Rock"), songs.toFolderNodes().map { it.displayName })
        assertEquals(2, songs.songsInFolder("Music/Rock").size)
        assertEquals(UiState.Empty, emptyList<Any>().toUiState())
        assertEquals(UiState.Content(listOf(1)), listOf(1).toUiState())
    }

    @Test
    fun `playlist validates inputs loads detail reorders and delegates mutations`() = runTest(mainDispatcherRule.dispatcher) {
        val repository = mockk<PlaylistRepository>(relaxed = true) {
            every { observePlaylists() } returns flowOf(emptyList())
            every { observePlaylist(9) } returns flowOf(null)
            every { observePlaylistTracks(9) } returns flowOf(listOf(song(1), song(2), song(3)))
            every { observeCrossSyncLinks() } returns flowOf(emptyList())
            every { observeCrossSyncOnlineTracks(9) } returns flowOf(emptyList())
            every { observePendingCrossSyncDownloads(9) } returns flowOf(emptyList())
            every { observeResolvedOnlineTracks(9) } returns flowOf(emptyList())
            every { observeUnavailableSongIds(9) } returns flowOf(setOf(2L))
            every { observeOnlineRows(9) } returns flowOf(emptyList())
            every { observePlaylistChanges() } returns flowOf(emptyList())
            every { observeOnlineCopies() } returns flowOf(emptyMap())
        }
        val player = mockk<PlayerController>(relaxed = true) { every { state } returns MutableStateFlow(PlaybackState()) }
        val settingsRepository = mockk<SettingsRepository> {
            every { observeSettings() } returns flowOf(AppSettings())
        }
        val youtubeMusicRepository = mockk<YouTubeMusicRepository>(relaxed = true) {
            every { connection } returns MutableStateFlow(YouTubeMusicConnection.Disconnected)
        }
        val spotifyRepository = mockk<com.tanos.inami.data.SpotifyRepository>(relaxed = true) {
            every { connection } returns MutableStateFlow(YouTubeMusicConnection.Disconnected)
        }
        coEvery { repository.createPlaylist("Mix") } returns 9
        coEvery { repository.crossSyncLinks() } returns listOf(
            CrossSyncPlaylistLink(localPlaylistId = 9, remotePlaylistId = "remote", createdAtSec = 1),
        )
        val viewModel = PlaylistViewModel(
            playlistRepository = repository,
            playerController = player,
            settingsRepository = settingsRepository,
            youtubeMusicRepository = youtubeMusicRepository,
            accounts = com.tanos.inami.data.OnlineAccounts(youtubeMusicRepository, spotifyRepository),
            spotifyPlaylistSource = mockk<com.tanos.inami.data.SpotifyPlaylistSource>(relaxed = true),
            streamingRepository = mockk<StreamingRepository>(relaxed = true),
            musicRepository = mockk<MusicRepository>(relaxed = true),
            downloadRepository = mockk<DownloadRepository>(relaxed = true) {
                every { observeAllDownloads() } returns flowOf(emptyList())
            },
            crossSyncTrackDownloader = mockk<CrossSyncTrackDownloader>(relaxed = true),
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
        var created: Long? = null
        viewModel.createPlaylist("   ") { created = it }
        viewModel.createPlaylist("  Mix  ") { created = it }
        viewModel.renamePlaylist(9, "  New  ")
        viewModel.renamePlaylist(9, " ")
        viewModel.addToPlaylist(9, emptyList())
        viewModel.addToPlaylist(9, listOf(1, 2))
        viewModel.observeDetail(9)
        advanceUntilIdle()

        assertEquals(9L, created)
        viewModel.moveTrack(0, 2)
        assertEquals(listOf(2L, 3L, 1L), viewModel.detail.value.tracks.map { it.id })
        assertTrue(viewModel.detail.value.isReordering)
        viewModel.commitReorder()
        viewModel.playPlaylist(9)
        viewModel.deletePlaylist(9)
        advanceUntilIdle()
        coVerify(exactly = 1) { repository.createPlaylist("Mix") }
        coVerify(exactly = 1) { repository.renamePlaylist(9, "New") }
        coVerify(exactly = 1) { repository.addToPlaylist(9, listOf(1, 2)) }
        coVerify { repository.reorder(9, listOf(2, 3, 1)) }
        verify { player.setShuffleEnabled(false) }
        verify { player.setQueue(match { queue -> queue.map { it.id } == listOf("1", "3") }, 0) }
        assertEquals(setOf(2L), viewModel.detail.value.unavailableSongIds)
        coVerify(exactly = 1) { repository.deletePlaylist(9) }
        assertFalse(viewModel.detail.value.isReordering)
    }

    @Test
    fun `smart playlist editor covers mutation validation create update and delete`() = runTest(mainDispatcherRule.dispatcher) {
        val repository = mockk<SmartPlaylistRepository>(relaxed = true)
        val viewModel = SmartPlaylistViewModel(repository)
        var saved = false
        viewModel.save { saved = true }
        assertFalse(saved)
        assertTrue(viewModel.state.value.validationError != null)

        viewModel.setName("  Focus  ")
        viewModel.addRule()
        viewModel.updateField(0, RuleField.YEAR)
        assertEquals(RuleOp.EQ, viewModel.state.value.ruleSet.rules.single().op)
        viewModel.updateOp(0, RuleOp.BETWEEN)
        viewModel.updateValue(0, 0, "1990")
        viewModel.updateValue(0, 1, "2000")
        viewModel.setCombine(RuleCombine.ANY)
        viewModel.save { saved = true }
        advanceUntilIdle()
        assertTrue(saved)
        coVerify { repository.create("Focus", match { it.combine == RuleCombine.ANY && it.rules.single().values.size == 2 }) }

        val loaded = SmartPlaylistRuleSet(
            RuleCombine.ALL,
            listOf(SmartPlaylistRule(RuleField.ARTIST, RuleOp.EQ, listOf("A"))),
        )
        coEvery { repository.getRuleSet(4) } returns loaded
        viewModel.load(4)
        advanceUntilIdle()
        viewModel.setName("Updated")
        viewModel.save {}
        viewModel.delete {}
        advanceUntilIdle()
        coVerify { repository.update(4, "Updated", loaded) }
        coVerify { repository.delete(4) }

        val legacyRating = SmartPlaylistRuleSet(
            RuleCombine.ALL,
            listOf(SmartPlaylistRule(RuleField.RATING, RuleOp.EQ, listOf("5"))),
        )
        coEvery { repository.getRuleSet(5) } returns legacyRating
        viewModel.load(5)
        advanceUntilIdle()
        viewModel.save {}
        advanceUntilIdle()
        assertTrue(viewModel.state.value.validationError != null)
        coVerify(exactly = 0) { repository.update(5, any(), any()) }
        viewModel.updateField(0, RuleField.DATE_ADDED)
        assertEquals(
            SmartPlaylistRule(RuleField.DATE_ADDED, RuleOp.IN_LAST_DAYS, emptyList()),
            viewModel.state.value.ruleSet.rules.single(),
        )
    }

    @Test
    fun `tag editor loads sanitizes fields and maps write outcomes`() = runTest(mainDispatcherRule.dispatcher) {
        val music = mockk<MusicRepository>()
        coEvery { music.getSong(1) } returns song(1).copy(genres = listOf("Rock"), year = 1999, trackNumber = 4)
        coEvery { music.getSong(404) } returns null
        val metadata = mockk<MetadataRepository>(relaxed = true)
        val writer = mockk<TagEditRepository>()
        coEvery { writer.write(any()) } returns TagWriteResult.Success
        val viewModel = TagEditorViewModel(music, metadata, writer)

        viewModel.load(404)
        advanceUntilIdle()
        assertEquals(TagEditorPhase.Error, viewModel.state.value.phase)
        viewModel.load(1)
        advanceUntilIdle()
        assertEquals("Rock", viewModel.state.value.editable.genre)
        viewModel.onTitleChange("  New title  ")
        viewModel.onYearChange("20x26")
        viewModel.onTrackNumberChange("#12")
        viewModel.confirmWrite()
        advanceUntilIdle()
        coVerify { writer.write(match { it.newTitle == "New title" && it.newYear == 2026 && it.newTrackNumber == 12 }) }
        assertEquals(TagEditorPhase.Written, viewModel.state.value.phase)

        coEvery { writer.write(any()) } returns TagWriteResult.NeedsSafGrant("Music")
        viewModel.confirmWrite()
        advanceUntilIdle()
        assertTrue(viewModel.state.value.needsSafGrant)
        assertTrue(viewModel.state.value.errorMessage.orEmpty().contains("Music"))
    }

    private fun song(id: Long, uri: String = "content://song/$id") = Song(
        id = id,
        title = "Song $id",
        artist = "Artist",
        album = "Album",
        durationMs = 1,
        sourceUri = uri,
    )
}

@OptIn(ExperimentalCoroutinesApi::class)
class MainDispatcherRule(
    val dispatcher: TestDispatcher = StandardTestDispatcher(),
) : TestWatcher() {
    override fun starting(description: Description) = Dispatchers.setMain(dispatcher)
    override fun finished(description: Description) = Dispatchers.resetMain()
}
