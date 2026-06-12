package com.tanos.inami.feature.lyrics

import app.cash.turbine.test
import com.tanos.inami.common.InamiResult
import com.tanos.inami.data.LyricsRepository
import com.tanos.inami.data.PlayerController
import com.tanos.inami.model.Lyrics
import com.tanos.inami.model.MediaItemSpec
import com.tanos.inami.model.PlaybackState
import com.tanos.inami.model.RepeatMode
import com.tanos.inami.model.Song
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class LyricsViewModelTest {

    private val dispatcher = UnconfinedTestDispatcher()

    private val song = Song(
        id = 42L,
        title = "Title",
        artist = "Artist",
        album = "Album",
        durationMs = 200_000L,
        sourceUri = "content://media/42",
    )

    @Before fun setUp() = Dispatchers.setMain(dispatcher)

    @After fun tearDown() = Dispatchers.resetMain()

    @Test
    fun `emits None then Synced for the current track`() = runTest(dispatcher) {
        val lyrics = MutableStateFlow<Lyrics>(Lyrics.None)
        val repo = FakeLyricsRepository(lyrics)
        val controller = FakePlayerController(PlaybackState(currentSong = song))
        val vm = LyricsViewModel(repo, controller)

        vm.uiState.test {
            assertEquals(Lyrics.None, awaitItem().lyrics)
            lyrics.value = Lyrics.Synced(emptyList())
            assertTrue(awaitItem().lyrics is Lyrics.Synced)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `onLoad surfaces error from repository`() = runTest(dispatcher) {
        val repo = FakeLyricsRepository(
            MutableStateFlow(Lyrics.None),
            loadResult = InamiResult.Error(IllegalStateException("offline")),
        )
        val controller = FakePlayerController(PlaybackState(currentSong = song))
        val vm = LyricsViewModel(repo, controller)

        vm.uiState.test {
            assertEquals(Lyrics.None, awaitItem().lyrics)
            vm.onLoad()
            val errored = awaitItem()
            assertFalse(errored.isLoading)
            assertEquals("offline", errored.errorMessage)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `onSeek delegates to player controller`() {
        val controller = FakePlayerController(PlaybackState(currentSong = song))
        val vm = LyricsViewModel(FakeLyricsRepository(MutableStateFlow(Lyrics.None)), controller)
        vm.onSeek(12_345L)
        assertEquals(12_345L, controller.lastSeekMs)
    }

    @Test
    fun `no current song yields empty state`() = runTest(dispatcher) {
        val controller = FakePlayerController(PlaybackState(currentSong = null))
        val vm = LyricsViewModel(FakeLyricsRepository(MutableStateFlow(Lyrics.None)), controller)
        vm.uiState.test {
            val state = awaitItem()
            assertNull(state.songId)
            assertEquals(Lyrics.None, state.lyrics)
            cancelAndIgnoreRemainingEvents()
        }
    }

    private class FakeLyricsRepository(
        private val flow: Flow<Lyrics>,
        private val loadResult: InamiResult<Lyrics> = InamiResult.Success(Lyrics.None),
    ) : LyricsRepository {
        override fun observeLyrics(songId: Long): Flow<Lyrics> = flow
        override suspend fun load(songId: Long, title: String, artist: String, album: String): InamiResult<Lyrics> =
            loadResult
    }

    private class FakePlayerController(initial: PlaybackState) : PlayerController {
        private val _state = MutableStateFlow(initial)
        override val state: StateFlow<PlaybackState> = _state
        var lastSeekMs: Long = -1L
        override fun setQueue(items: List<MediaItemSpec>, startIndex: Int) = Unit
        override fun play() = Unit
        override fun pause() = Unit
        override fun seekTo(positionMs: Long) { lastSeekMs = positionMs }
        override fun seekToIndex(index: Int) = Unit
        override fun skipToNext() = Unit
        override fun skipToPrevious() = Unit
        override fun setRepeatMode(mode: RepeatMode) = Unit
        override fun setShuffleEnabled(enabled: Boolean) = Unit
        override fun setFavorite(mediaId: Long, favorite: Boolean) = Unit
        override fun enqueueResolved(spec: MediaItemSpec) = Unit
        override fun release() = Unit
    }
}
