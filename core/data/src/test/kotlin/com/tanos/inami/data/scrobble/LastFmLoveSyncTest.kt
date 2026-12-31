package com.tanos.inami.data.scrobble

import com.tanos.inami.common.InamiResult
import com.tanos.inami.data.FavoritesRepository
import com.tanos.inami.data.LastFmRepository
import com.tanos.inami.data.MusicRepository
import com.tanos.inami.data.PlayerController
import com.tanos.inami.data.SettingsRepository
import com.tanos.inami.model.AppSettings
import com.tanos.inami.model.LikeAction
import com.tanos.inami.model.PlaybackState
import com.tanos.inami.model.Song
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import java.io.IOException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class LastFmLoveSyncTest {

    private val favorites = MutableStateFlow(emptySet<Long>())
    private val lastFm = mockk<LastFmRepository>(relaxed = true)
    private val queue = mockk<LastFmLoveQueue>(relaxed = true)
    private val song = mockk<Song> {
        every { id } returns 1L
        every { artist } returns "Artist"
        every { title } returns "Title"
    }

    @Test
    fun `like and unlike within the wait sends nothing`() = runTest {
        attach()

        favorites.value = setOf(1L)
        settle(3_000)
        favorites.value = emptySet()
        settle(3_000)
        favorites.value = setOf(1L)
        settle(3_000)
        favorites.value = emptySet()
        settle(20_000)

        coVerify(exactly = 0) { lastFm.setLoved(any(), any(), any()) }
    }

    @Test
    fun `a like that stays put is sent once after ten quiet seconds`() = runTest {
        attach()

        favorites.value = setOf(1L)
        settle(3_000)
        favorites.value = emptySet()
        settle(3_000)
        favorites.value = setOf(1L)
        settle(9_000)
        coVerify(exactly = 0) { lastFm.setLoved(any(), any(), any()) }

        settle(2_000)
        coVerify(exactly = 1) { lastFm.setLoved("Artist", "Title", true) }
    }

    @Test
    fun `a like that can't be sent waits on disk`() = runTest {
        coEvery { lastFm.setLoved(any(), any(), any()) } returns InamiResult.Error(IOException())
        attach()

        favorites.value = setOf(1L)
        settle(1_000)
        verify { queue.put(LoveChange("Artist", "Title", true)) }

        settle(10_000)
        verify { queue.sendLater() }
        verify(exactly = 0) { queue.remove(any()) }
    }

    @Test
    fun `a like that moves to another file of the song sends nothing`() = runTest {
        favorites.value = setOf(1L)
        attach()

        favorites.value = setOf(2L)
        settle(20_000)

        coVerify(exactly = 0) { lastFm.setLoved(any(), any(), any()) }
    }

    private fun TestScope.attach() {
        val favoritesRepository = mockk<FavoritesRepository> { every { observeFavorites() } returns favorites }
        val music = mockk<MusicRepository> { coEvery { getSong(any()) } returns song }
        val player = mockk<PlayerController> { every { state } returns MutableStateFlow(PlaybackState()) }
        val settings = mockk<SettingsRepository> {
            every { observeSettings() } returns flowOf(
                AppSettings(scrobblingEnabled = false, likeActions = setOf(LikeAction.LAST_FM_LOVE)),
            )
        }
        LastFmLoveSync(
            favorites = { favoritesRepository },
            music = { music },
            playerController = player,
            settingsRepository = settings,
            lastFmRepository = { lastFm },
            queue = queue,
        ).attach(backgroundScope)
        runCurrent()
    }

    private fun TestScope.settle(ms: Long) {
        advanceTimeBy(ms)
        runCurrent()
    }
}
