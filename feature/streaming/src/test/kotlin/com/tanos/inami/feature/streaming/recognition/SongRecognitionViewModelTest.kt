package com.tanos.inami.feature.streaming.recognition

import com.tanos.inami.data.AmbienceToggle
import com.tanos.inami.data.MusicRepository
import com.tanos.inami.data.PlayerController
import com.tanos.inami.data.SearchHistoryRepository
import com.tanos.inami.data.SettingsRepository
import com.tanos.inami.data.StreamingRepository
import com.tanos.inami.data.recognition.HeardClip
import com.tanos.inami.data.recognition.RecognitionProblem
import com.tanos.inami.data.recognition.RecognitionStep
import com.tanos.inami.data.recognition.RecognizedSong
import com.tanos.inami.data.recognition.SongRecognizer
import com.tanos.inami.feature.streaming.MainDispatcherRule
import com.tanos.inami.model.AppSettings
import com.tanos.inami.model.PlaybackState
import com.tanos.inami.model.RemoteTrack
import com.tanos.inami.model.Song
import com.tanos.inami.model.StreamSource
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import java.util.Optional
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class SongRecognitionViewModelTest {
    @get:Rule val mainDispatcherRule = MainDispatcherRule()

    private val idol = RecognizedSong("Idol", "YOASOBI")
    private val playback = MutableStateFlow(PlaybackState())
    private val player = mockk<PlayerController>(relaxed = true) {
        every { state } returns playback
        every { pause() } answers { playback.value = PlaybackState(isPlaying = false) }
    }
    private val settings = mockk<SettingsRepository>(relaxed = true)
    private val music = mockk<MusicRepository> { every { search(any()) } returns flowOf(emptyList()) }
    private val streaming = mockk<StreamingRepository>(relaxed = true) { coEvery { searchSongs(any(), any()) } returns emptyList() }
    private val history = mockk<SearchHistoryRepository>(relaxed = true)
    private val ambience = mockk<AmbienceToggle>(relaxed = true) { every { isOn } returns MutableStateFlow(false) }
    private var identified = 0

    private fun viewModel(consent: Boolean = true, listen: Flow<RecognitionStep>): SongRecognitionViewModel {
        every { settings.observeSettings() } returns flowOf(AppSettings(songRecognitionConsent = consent))
        val recognizer = object : SongRecognizer {
            override fun listen() = listen
            override suspend fun identify(clip: HeardClip): RecognitionStep {
                identified++
                return RecognitionStep.Found(idol)
            }
        }
        return SongRecognitionViewModel(Optional.of(recognizer), settings, music, streaming, history, player, ambience)
    }

    @Test
    fun `nothing listens before the person agreed`() = runTest {
        var listened = false
        val viewModel = viewModel(consent = false, listen = flow { listened = true })
        viewModel.open()
        advanceUntilIdle()
        assertEquals(RecognitionUiState.AskConsent, viewModel.state.value)
        viewModel.listen()
        advanceUntilIdle()
        assertEquals(false, listened)
        viewModel.agree()
        advanceUntilIdle()
        assertEquals(RecognitionUiState.NeedsMicrophone, viewModel.state.value)
        coVerify { settings.setSongRecognitionConsent(true) }
    }

    @Test
    fun `a found song plays from the library first and is kept in recent searches`() = runTest {
        val own = mockk<Song>(relaxed = true) {
            every { title } returns "Idol"
            every { artist } returns "YOASOBI"
            every { durationMs } returns 213_000L
        }
        every { music.search("Idol") } returns flowOf(listOf(own))
        val viewModel = viewModel(listen = flowOf(RecognitionStep.Found(idol)))
        viewModel.open()
        advanceUntilIdle()
        viewModel.listen()
        advanceUntilIdle()
        assertEquals(RecognitionUiState.Found(idol, Playable.InLibrary(own)), viewModel.state.value)
        verify { history.record("YOASOBI Idol") }
        coVerify(exactly = 0) { streaming.searchSongs(any(), any()) }
    }

    @Test
    fun `an online match has to be the same song`() = runTest {
        fun track(title: String, artist: String) = RemoteTrack(
            sourceId = "$title$artist", sourceUrl = "https://example.org", title = title, artist = artist, backend = StreamSource.NEWPIPE,
        )
        val right = track("Idol", "YOASOBI")
        coEvery { streaming.searchSongs(any(), any()) } returns listOf(track("Idol", "Someone"), track("Idol Life", "YOASOBI"), right)
        val viewModel = viewModel(listen = flowOf(RecognitionStep.Found(idol)))
        viewModel.open()
        advanceUntilIdle()
        viewModel.listen()
        advanceUntilIdle()
        assertEquals(Playable.Online(right), (viewModel.state.value as RecognitionUiState.Found).playable)
    }

    @Test
    fun `music pauses while listening and goes on after closing, but not over a song that was picked`() = runTest {
        playback.value = PlaybackState(isPlaying = true)
        val viewModel = viewModel(listen = flow { awaitCancellation() })
        viewModel.open()
        advanceUntilIdle()
        viewModel.listen()
        advanceUntilIdle()
        verify(exactly = 1) { player.pause() }
        viewModel.onScreenLeft()
        verify(exactly = 1) { player.play() }
        assertEquals(RecognitionUiState.Closed, viewModel.state.value)

        playback.value = PlaybackState(isPlaying = true)
        viewModel.open()
        advanceUntilIdle()
        viewModel.listen()
        advanceUntilIdle()
        viewModel.closeForPlayback()
        verify(exactly = 1) { player.play() }
    }

    @Test
    fun `trying again sends the unsent clip instead of listening again`() = runTest {
        val failed = RecognitionStep.Failed(RecognitionProblem.OFFLINE, HeardClip("sig", 12_000))
        val viewModel = viewModel(listen = flowOf(failed))
        viewModel.open()
        advanceUntilIdle()
        viewModel.listen()
        advanceUntilIdle()
        assertEquals(RecognitionUiState.Failed(RecognitionProblem.OFFLINE), viewModel.state.value)
        viewModel.retry()
        advanceUntilIdle()
        assertEquals(1, identified)
        assertTrue(viewModel.state.value is RecognitionUiState.Found)
    }
}
