package com.tanos.inami.feature.lyrics

import app.cash.turbine.test
import com.tanos.inami.common.InamiResult
import com.tanos.inami.data.LyricsRepository
import com.tanos.inami.data.PlayerController
import com.tanos.inami.data.SettingsRepository
import com.tanos.inami.model.AppSettings
import com.tanos.inami.model.LyricLine
import com.tanos.inami.model.Lyrics
import com.tanos.inami.model.PlaybackState
import com.tanos.inami.model.Song
import com.tanos.inami.model.TranslatedLyrics
import com.tanos.inami.model.TranslationProvider
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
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

@OptIn(ExperimentalCoroutinesApi::class)
class LyricsViewModelTranslationTest {

    private val dispatcher = UnconfinedTestDispatcher()

    private val song = Song(
        id = 7L,
        title = "夜に駆ける",
        artist = "YOASOBI",
        album = "The Book",
        durationMs = 240_000L,
        sourceUri = "content://media/7",
    )

    private val japaneseSynced = Lyrics.Synced(
        listOf(LyricLine(0L, "沈むように溶けてゆくように"), LyricLine(4_000L, "二人だけの空が広がる夜に")),
    )

    private val englishTranslation = TranslatedLyrics(
        lyrics = Lyrics.Synced(
            listOf(LyricLine(0L, "As if sinking, as if melting"), LyricLine(4_000L, "On a night where our sky unfolds")),
        ),
        language = "en",
        provider = TranslationProvider.GOOGLE_GTX,
    )

    private val translationSettings = AppSettings(
        translationProvidersEnabled = setOf(TranslationProvider.GOOGLE_GTX),
    )

    @Before fun setUp() = Dispatchers.setMain(dispatcher)

    @After fun tearDown() = Dispatchers.resetMain()

    private fun controller(): PlayerController = mockk(relaxed = true) {
        every { state } returns MutableStateFlow(PlaybackState(currentSong = song))
    }

    private fun settings(value: AppSettings): SettingsRepository = mockk(relaxed = true) {
        every { observeSettings() } returns flowOf(value)
    }

    private class FakeRepo(
        lyrics: Lyrics,
        private val translateResult: () -> InamiResult<TranslatedLyrics>,
    ) : LyricsRepository {
        val translationFlow = MutableStateFlow<TranslatedLyrics?>(null)
        var translateCount = 0
        val reports = com.tanos.inami.data.LyricsSourceReports()
        override fun observeSourceReport(songId: Long) = reports.observe(songId)
        private val lyricsFlow = MutableStateFlow(lyrics)
        override fun observeLyrics(songId: Long): Flow<Lyrics> = lyricsFlow
        fun replaceLyrics(lyrics: Lyrics) {
            lyricsFlow.value = lyrics
        }
        override suspend fun load(songId: Long, title: String, artist: String, album: String): InamiResult<Lyrics> =
            InamiResult.Success(lyricsFlow.value)
        override fun observeTranslation(songId: Long): Flow<TranslatedLyrics?> = translationFlow
        override fun observeTargetLanguage(): Flow<String> = flowOf("en")
        override suspend fun translate(songId: Long, title: String, artist: String): InamiResult<TranslatedLyrics> {
            translateCount++
            val result = translateResult()
            if (result is InamiResult.Success) translationFlow.value = result.data
            return result
        }
    }

    @Test
    fun `toggle fetches then shows the translation`() = runTest(dispatcher) {
        val repo = FakeRepo(japaneseSynced) { InamiResult.Success(englishTranslation) }
        val vm = LyricsViewModel(repo, controller(), settings(translationSettings))

        vm.uiState.test {
            var state = awaitItem()
            while (!state.translateIconVisible) state = awaitItem()
            assertNull(state.translated)

            vm.onToggleTranslate()
            while (!state.showTranslated) state = awaitItem()

            assertEquals(1, repo.translateCount)
            assertFalse(state.isTranslating)
            assertEquals(englishTranslation.lyrics, state.displayedLyrics)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `re-toggling hides and shows without refetching`() = runTest(dispatcher) {
        val repo = FakeRepo(japaneseSynced) { InamiResult.Success(englishTranslation) }
        val vm = LyricsViewModel(repo, controller(), settings(translationSettings))

        vm.uiState.test {
            var state = awaitItem()
            while (!state.translateIconVisible) state = awaitItem()

            vm.onToggleTranslate()
            while (!state.showTranslated) state = awaitItem()

            vm.onToggleTranslate() // hide
            while (state.showTranslated) state = awaitItem()
            assertEquals(japaneseSynced, state.displayedLyrics)

            vm.onToggleTranslate() // show cached
            while (!state.showTranslated) state = awaitItem()

            assertEquals("cached translation must not refetch", 1, repo.translateCount)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `cached translation shows instantly without a fetch`() = runTest(dispatcher) {
        val repo = FakeRepo(japaneseSynced) { InamiResult.Success(englishTranslation) }
        repo.translationFlow.value = englishTranslation
        val vm = LyricsViewModel(repo, controller(), settings(translationSettings))

        vm.uiState.test {
            var state = awaitItem()
            while (state.translated == null) state = awaitItem()

            vm.onToggleTranslate()
            while (!state.showTranslated) state = awaitItem()

            assertEquals(0, repo.translateCount)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `translation failure clears the spinner and surfaces a safe error`() = runTest(dispatcher) {
        val repo = FakeRepo(japaneseSynced) { InamiResult.Error(IllegalStateException("all providers failed")) }
        val vm = LyricsViewModel(repo, controller(), settings(translationSettings))

        vm.uiState.test {
            var state = awaitItem()
            while (!state.translateIconVisible) state = awaitItem()

            vm.onToggleTranslate()
            while (state.translationError == null) state = awaitItem()

            assertFalse(state.isTranslating)
            assertFalse(state.showTranslated)
            assertEquals("No translation is available for these lyrics", state.translationError)

            vm.onTranslationErrorShown()
            while (state.translationError != null) state = awaitItem()
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `auto translate fires once per song when enabled`() = runTest(dispatcher) {
        val repo = FakeRepo(japaneseSynced) { InamiResult.Success(englishTranslation) }
        val vm = LyricsViewModel(
            repo,
            controller(),
            settings(translationSettings.copy(autoTranslateLyrics = true)),
        )

        vm.uiState.test {
            var state = awaitItem()
            while (!state.showTranslated) state = awaitItem()
            advanceUntilIdle()
            assertEquals(1, repo.translateCount)
            assertEquals(englishTranslation.lyrics, state.displayedLyrics)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `auto translate shows an already available translation and respects a manual hide`() = runTest(dispatcher) {
        val repo = FakeRepo(japaneseSynced) { InamiResult.Success(englishTranslation) }
        repo.translationFlow.value = englishTranslation
        val vm = LyricsViewModel(
            repo,
            controller(),
            settings(translationSettings.copy(autoTranslateLyrics = true)),
        )

        vm.uiState.test {
            var state = awaitItem()
            while (!state.showTranslated) state = awaitItem()
            assertEquals(0, repo.translateCount)

            vm.onToggleTranslate()
            while (state.showTranslated) state = awaitItem()
            advanceUntilIdle()
            assertFalse(vm.uiState.value.showTranslated)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `auto translate retries once lyrics are replaced`() = runTest(dispatcher) {
        val repo = FakeRepo(japaneseSynced) { InamiResult.Success(englishTranslation) }
        val vm = LyricsViewModel(
            repo,
            controller(),
            settings(translationSettings.copy(autoTranslateLyrics = true)),
        )

        vm.uiState.test {
            var state = awaitItem()
            while (!state.showTranslated) state = awaitItem()

            repo.translationFlow.value = null
            repo.replaceLyrics(Lyrics.Synced(japaneseSynced.lines + LyricLine(8_000L, "夢を見ていた")))
            while (state.translated != null) state = awaitItem()
            while (!state.showTranslated) state = awaitItem()

            assertEquals(2, repo.translateCount)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `auto translate stays off without providers`() = runTest(dispatcher) {
        val repo = FakeRepo(japaneseSynced) { InamiResult.Success(englishTranslation) }
        val vm = LyricsViewModel(
            repo,
            controller(),
            settings(AppSettings(autoTranslateLyrics = true)),
        )

        vm.uiState.test {
            val state = awaitItem()
            advanceUntilIdle()
            assertFalse(state.translateIconVisible)
            assertEquals(0, repo.translateCount)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `toggle without a current song is a no-op`() = runTest(dispatcher) {
        val repo = FakeRepo(japaneseSynced) { InamiResult.Success(englishTranslation) }
        val noSong: PlayerController = mockk(relaxed = true) {
            every { state } returns MutableStateFlow(PlaybackState(currentSong = null))
        }
        val vm = LyricsViewModel(repo, noSong, settings(translationSettings))

        vm.uiState.test {
            awaitItem()
            vm.onToggleTranslate()
            advanceUntilIdle()
            assertEquals(0, repo.translateCount)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `translation in a stale target language is ignored`() = runTest(dispatcher) {
        val repo = FakeRepo(japaneseSynced) { InamiResult.Success(englishTranslation) }
        // Cached translation is German but the target is English → treat as absent.
        repo.translationFlow.value = englishTranslation.copy(language = "de")
        val vm = LyricsViewModel(repo, controller(), settings(translationSettings))

        vm.uiState.test {
            var state = awaitItem()
            while (!state.translateIconVisible) state = awaitItem()
            assertNull(state.translated)
            assertTrue(state.displayedLyrics is Lyrics.Synced)
            cancelAndIgnoreRemainingEvents()
        }
    }
}
