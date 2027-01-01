package com.tanos.inami.data.impl

import com.tanos.inami.data.DownloadFolderProblem
import com.tanos.inami.data.TrackDownloadStart
import java.util.Optional
import com.tanos.inami.data.DownloadRepository
import com.tanos.inami.data.LibraryRepository
import com.tanos.inami.data.MetadataRepository
import com.tanos.inami.data.MissingSongRecoveryState
import com.tanos.inami.data.PlaylistRepository
import com.tanos.inami.data.SettingsRepository
import com.tanos.inami.data.SoulseekDownloadController
import com.tanos.inami.data.StreamingRepository
import com.tanos.inami.data.YouTubeMusicRepository
import com.tanos.inami.model.AppSettings
import com.tanos.inami.model.PlaylistImportItem
import com.tanos.inami.model.PlaylistImportLog
import com.tanos.inami.model.Song
import com.tanos.inami.model.StreamLikeDownloadSource
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.coVerifyOrder
import com.tanos.inami.model.RemoteTrack
import com.tanos.inami.model.StreamSource
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class MissingSongRecoveryImplTest {
    private val song = Song(
        id = 5,
        title = "Breathe.",
        artist = "TOKYOPILL",
        album = "Welcome To The Wired!",
        durationMs = 180_000,
        sourceUri = "content://media/external/audio/media/5",
    )

    @Test
    fun `copy already in the library is relinked without downloading`() = runTest {
        val fixture = fixture(this, AppSettings())
        coEvery { fixture.playlists.matchLinkedPlaylistEntry(any()) } returns matched(99)
        coEvery { fixture.playlists.replaceMissingSong(5, 99) } returns 2

        fixture.recovery.recover(song)
        runCurrent()

        coVerify(exactly = 1) { fixture.playlists.replaceMissingSong(5, 99) }
        coVerify(exactly = 0) { fixture.downloads.startDownload(any(), any(), any(), any(), any()) }
        assertTrue(fixture.recovery.states.value.isEmpty())
    }

    @Test
    fun `yt-dlp recovery without a downloads folder fails with guidance`() = runTest {
        val fixture = fixture(
            this,
            AppSettings(streamLikeDownloadSource = StreamLikeDownloadSource.YOUTUBE_MUSIC, downloadTreeUri = null),
            folderProblem = DownloadFolderProblem.NOT_CHOSEN,
        )
        coEvery { fixture.playlists.matchLinkedPlaylistEntry(any()) } returns matched(null)

        fixture.recovery.recover(song)
        runCurrent()

        assertEquals(
            MissingSongRecoveryState.Failed(DownloadFolderProblem.NOT_CHOSEN.message),
            fixture.recovery.states.value[5],
        )
        fixture.recovery.dismiss(5)
        assertTrue(fixture.recovery.states.value.isEmpty())
    }

    @Test
    fun `a download that cannot start says why`() = runTest {
        val settings = AppSettings(soulseekSearchEnabled = true, streamLikeDownloadSource = StreamLikeDownloadSource.SOULSEEK)
        mapOf(
            TrackDownloadStart.Failed("Couldn't search Soulseek.") to "Couldn't search Soulseek.",
            TrackDownloadStart.WaitingForWifi to "The download waits for Wi-Fi. Try again once it's done.",
        ).forEach { (start, reason) ->
            val fixture = fixture(this, settings)
            coEvery { fixture.playlists.matchLinkedPlaylistEntry(any()) } returns matched(null)
            coEvery { fixture.youtube.searchTrack(any()) } returns Result.success(null)
            every { fixture.streaming.wantedUploads(any(), any()) } returns flowOf()
            coEvery { fixture.downloads.startDownload(any(), any(), any(), any(), any()) } returns start

            fixture.recovery.recover(song)
            runCurrent()

            assertEquals(MissingSongRecoveryState.Failed(reason), fixture.recovery.states.value[5])
        }
    }

    @Test
    fun `match pointing back at the missing song is not a relink`() = runTest {
        val fixture = fixture(this, AppSettings(downloadTreeUri = "content://tree"))
        coEvery { fixture.playlists.matchLinkedPlaylistEntry(any()) } returns matched(5)
        coEvery { fixture.youtube.searchTrack(any()) } returns Result.success(null)
        every { fixture.streaming.wantedUploads(any(), any()) } returns flowOf()

        fixture.recovery.recover(song)
        runCurrent()

        coVerify(exactly = 0) { fixture.playlists.replaceMissingSong(any(), any()) }
        assertEquals(
            MissingSongRecoveryState.Failed("No online match found for this song."),
            fixture.recovery.states.value[5],
        )
    }

    @Test
    fun `online entry replaces the missing song in that playlist`() = runTest {
        val fixture = fixture(this, AppSettings())
        val online = RemoteTrack(
            sourceId = "EW7A_0SqsVk",
            sourceUrl = "https://music.youtube.com/watch?v=EW7A_0SqsVk",
            title = "Breathe.",
            artist = "TOKYOPILL",
            durationMs = 181_000,
            backend = StreamSource.NEWPIPE,
        )
        coEvery { fixture.youtube.searchTrack(any()) } returns Result.success(online)

        fixture.recovery.addAsOnlineEntry(playlistId = 3, song = song)
        runCurrent()

        coVerifyOrder {
            fixture.playlists.addResolvedOnlineTracks(3, listOf(online))
            fixture.playlists.removeFromPlaylist(3, 5)
        }
        assertTrue(fixture.recovery.states.value.isEmpty())
    }

    @Test
    fun `a song of a removed server is replaced in its place`() = runTest {
        val fixture = fixture(this, AppSettings())
        val gone = RemoteTrack(
            sourceId = "inami-server://a/song/1", sourceUrl = "inami-server://a/song/1", title = "Breathe.", artist = "TOKYOPILL",
            durationMs = 181_000, backend = StreamSource.SERVER,
        )
        val online = gone.copy(sourceId = "x", sourceUrl = "https://music.youtube.com/watch?v=x", backend = StreamSource.NEWPIPE)
        coEvery { fixture.youtube.searchTrack(any()) } returns Result.success(online)

        fixture.recovery.replaceOnlineEntry(playlistId = 3, key = 9, track = gone)
        assertEquals(MissingSongRecoveryState.Searching, fixture.recovery.states.value[9])
        runCurrent()

        coVerify { fixture.playlists.replaceOnlineTrack(3, gone.sourceId, online) }
        assertTrue(fixture.recovery.states.value.isEmpty())
    }

    private fun matched(songId: Long?) = PlaylistImportLog(
        sourceName = "Downloaded track",
        importedAtSec = 0,
        items = listOf(PlaylistImportItem(sourceEntry = "TOKYOPILL - Breathe.", matchedSongId = songId)),
    )

    private fun fixture(scope: TestScope, settings: AppSettings, folderProblem: DownloadFolderProblem? = null): Fixture {
        val playlists = mockk<PlaylistRepository>(relaxed = true)
        val downloads = mockk<SoulseekDownloadController>(relaxed = true)
        val youtube = mockk<YouTubeMusicRepository>(relaxed = true)
        val streaming = mockk<StreamingRepository>(relaxed = true)
        val recovery = MissingSongRecoveryImpl(
            playlistRepository = playlists,
            libraryRepository = mockk<LibraryRepository>(relaxed = true),
            settingsRepository = mockk<SettingsRepository> { every { observeSettings() } returns flowOf(settings) },
            streamingRepository = streaming,
            youtubeMusicRepository = youtube,
            downloadControllerSlot = Optional.of(downloads),
            downloadRepository = mockk<DownloadRepository>(relaxed = true),
            downloadFolder = mockk(relaxed = true) { coEvery { check() } returns folderProblem },
            metadataRepository = mockk<MetadataRepository>(relaxed = true),
            appScope = scope.backgroundScope,
        )
        return Fixture(recovery, playlists, downloads, youtube, streaming)
    }

    private data class Fixture(
        val recovery: MissingSongRecoveryImpl,
        val playlists: PlaylistRepository,
        val downloads: SoulseekDownloadController,
        val youtube: YouTubeMusicRepository,
        val streaming: StreamingRepository,
    )
}
