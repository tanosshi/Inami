package com.tanos.inami.feature.player

import java.util.Optional
import com.tanos.inami.data.DownloadRepository
import com.tanos.inami.data.PlayerController
import com.tanos.inami.data.SettingsRepository
import com.tanos.inami.data.SoulseekDownloadController
import com.tanos.inami.model.PlaybackState
import com.tanos.inami.model.RepeatMode
import com.tanos.inami.model.Song
import com.tanos.inami.playback.SleepTimerController
import com.tanos.inami.playback.SleepTimerState
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TestWatcher
import org.junit.runner.Description

@OptIn(ExperimentalCoroutinesApi::class)
class PlayerViewModelContractTest {
    @get:Rule val mainDispatcherRule = MainDispatcherRule()

    @Test
    fun `transport seek shuffle like and timer command matrix`() {
        val playback = MutableStateFlow(PlaybackState(durationMs = 1_000))
        val player = mockk<PlayerController>(relaxed = true)
        every { player.state } returns playback
        val timer = mockk<SleepTimerController>(relaxed = true)
        every { timer.state } returns MutableStateFlow(SleepTimerState.Inactive)
        val viewModel = PlayerViewModel(
            player,
            timer,
            mockk<DownloadRepository>(relaxed = true),
            mockk<SettingsRepository>(relaxed = true),
            Optional.of(mockk<SoulseekDownloadController>(relaxed = true)),
            mockk(relaxed = true),
            mockk(relaxed = true),
        )

        viewModel.playPause()
        playback.value = PlaybackState(isPlaying = true)
        viewModel.playPause()
        viewModel.skipToNext()
        viewModel.skipToPrevious()
        viewModel.seekTo(-1)
        playback.value = PlaybackState(durationMs = 1_000)
        viewModel.seekToFraction(1.5f)
        viewModel.playQueueIndex(3)
        viewModel.toggleShuffle()

        verify { player.play() }
        verify { player.pause() }
        verify { player.skipToNext() }
        verify { player.skipToPrevious() }
        verify { player.seekTo(0) }
        verify { player.seekTo(1_000) }
        verify { player.seekToIndex(3) }
        verify { player.setShuffleEnabled(true) }

        val song = song(7)
        playback.value = PlaybackState(currentSong = song)
        viewModel.toggleLike()
        playback.value = PlaybackState(currentSong = song, favoriteSongIds = setOf(7))
        viewModel.toggleLike()
        verify { player.setFavorite(7, true) }
        verify { player.setFavorite(7, false) }

        viewModel.startSleepTimer(10)
        viewModel.startSleepTimerEndOfTrack()
        viewModel.extendSleepTimer(20)
        viewModel.cancelSleepTimer()
        verify { timer.start(10, fadeOut = true) }
        verify { timer.startEndOfTrack() }
        verify { timer.extend(20) }
        verify { timer.cancel() }
    }

    @Test
    fun `repeat mode cycles through every state`() {
        val playback = MutableStateFlow(PlaybackState())
        val player = mockk<PlayerController>(relaxed = true)
        every { player.state } returns playback
        val timer = mockk<SleepTimerController>(relaxed = true)
        every { timer.state } returns MutableStateFlow(SleepTimerState.Inactive)
        val viewModel = PlayerViewModel(
            player,
            timer,
            mockk(relaxed = true),
            mockk(relaxed = true),
            mockk(relaxed = true),
            mockk(relaxed = true),
            mockk(relaxed = true),
        )

        RepeatMode.entries.forEach { mode ->
            playback.value = PlaybackState(repeatMode = mode)
            viewModel.cycleRepeatMode()
        }
        verify { player.setRepeatMode(RepeatMode.ALL) }
        verify { player.setRepeatMode(RepeatMode.ONE) }
        verify { player.setRepeatMode(RepeatMode.OFF) }
    }

    private fun song(id: Long) = Song(
        id = id,
        title = "Song",
        artist = "Artist",
        album = "Album",
        durationMs = 1,
        sourceUri = "content://song/$id",
    )
}

@OptIn(ExperimentalCoroutinesApi::class)
class MainDispatcherRule(
    private val dispatcher: TestDispatcher = StandardTestDispatcher(),
) : TestWatcher() {
    override fun starting(description: Description) = Dispatchers.setMain(dispatcher)
    override fun finished(description: Description) = Dispatchers.resetMain()
}
