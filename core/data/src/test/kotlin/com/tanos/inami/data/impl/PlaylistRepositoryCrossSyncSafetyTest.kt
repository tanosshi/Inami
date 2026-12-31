package com.tanos.inami.data.impl

import org.robolectric.annotation.Config
import org.robolectric.RobolectricTestRunner
import org.junit.runner.RunWith
import android.content.Context
import com.tanos.inami.database.PlaylistDao
import com.tanos.inami.database.SongDao
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Test

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = android.app.Application::class)
class PlaylistRepositoryCrossSyncSafetyTest {

    @Test
    fun `linked playlist replacement never recycles library songs`() = runTest {
        val playlistDao = mockk<PlaylistDao>(relaxed = true)
        val songDao = mockk<SongDao>(relaxed = true)
        coEvery { songDao.getAllActive() } returns emptyList()
        val repository = PlaylistRepositoryImpl(
            context = mockk<Context>(relaxed = true),
            playlistDao = playlistDao,
            songDao = songDao,
            settingsRepository = mockk(relaxed = true),
            autoPlaylists = { mockk(relaxed = true) },
            features = com.tanos.inami.common.DistributionFeatures(onlineMusic = true),
            linkedPlaylists = mockk(relaxed = true),
            shelfStore = mockk(relaxed = true),
            songLinks = mockk(relaxed = true),
            ioDispatcher = StandardTestDispatcher(testScheduler),
        )

        repository.syncLinkedPlaylist(
            playlistId = 7L,
            m3uContent = "#EXTM3U",
            replaceExisting = true,
            firstSync = false,
            syncedAtSec = 1_000L,
        )

        coVerify(exactly = 1) {
            playlistDao.syncLinkedPlaylistMembers(
                playlistId = 7L,
                matchedSongIds = emptyList(),
                replaceExisting = true,
                firstSync = false,
                syncedAtSec = 1_000L,
            )
        }
        coVerify(exactly = 0) { songDao.recycle(any(), any()) }
    }
}
