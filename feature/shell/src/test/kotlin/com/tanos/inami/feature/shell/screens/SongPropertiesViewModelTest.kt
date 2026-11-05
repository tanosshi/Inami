package com.tanos.inami.feature.shell.screens

import com.tanos.inami.data.MetadataRepository
import com.tanos.inami.data.MusicRepository
import com.tanos.inami.data.SettingsRepository
import com.tanos.inami.data.StreamingRepository
import com.tanos.inami.data.metadata.MetadataResult
import com.tanos.inami.feature.shell.MainDispatcherRule
import com.tanos.inami.model.AppSettings
import com.tanos.inami.model.MetadataEnricherOption
import com.tanos.inami.model.Song
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertFalse
import org.junit.Rule
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class SongPropertiesViewModelTest {

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    @Test
    fun `selective enrichment uses configured chips for local song`() = runTest {
        val song = localSong()
        val option = MetadataEnricherOption.LYRICS_LRCLIB
        val result = metadataResult(title = "Clean title", sources = listOf("LRCLIB"))
        val music = mockk<MusicRepository> {
            coEvery { getSong(song.id) } returns song
            every { observeSong(song.id) } returns flowOf(song)
        }
        val metadata = mockk<MetadataRepository> {
            every { observe(song.id) } returns flowOf(metadataResult())
            coEvery {
                enrich(
                    songId = song.id,
                    input = any(),
                    batchCompleted = 0,
                    batchTotal = 0,
                    options = setOf(option),
                    onProgress = any(),
                )
            } returns (result to emptyList())
        }
        val settings = mockk<SettingsRepository> {
            every { observeSettings() } returns flowOf(
                AppSettings(metadataEnricherOptions = setOf(option)),
            )
        }
        val testDispatcher = StandardTestDispatcher(testScheduler)
        val viewModel = SongPropertiesViewModel(
            context = mockk(relaxed = true),
            musicRepository = music,
            metadataRepository = metadata,
            streamingRepository = mockk<StreamingRepository>(relaxed = true),
            settingsRepository = settings,
            tagEditRepository = mockk(relaxed = true),
            ioDispatcher = testDispatcher,
        )

        viewModel.loadLocal(song.id)
        advanceUntilIdle()
        viewModel.startEditing(enrichNow = true)
        advanceUntilIdle()

        coVerify(exactly = 1) {
            metadata.enrich(
                songId = song.id,
                input = match { it.title == song.title && it.artist == song.artist },
                batchCompleted = 0,
                batchTotal = 0,
                options = setOf(option),
                onProgress = any(),
            )
        }
        assertFalse(viewModel.state.value.editor?.enriching == true)
    }

    @Test
    fun `selective enrichment requires configured source`() = runTest {
        val song = localSong()
        val music = mockk<MusicRepository> {
            coEvery { getSong(song.id) } returns song
            every { observeSong(song.id) } returns flowOf(song)
        }
        val metadata = mockk<MetadataRepository> {
            every { observe(song.id) } returns flowOf(metadataResult())
        }
        val settings = mockk<SettingsRepository> {
            every { observeSettings() } returns flowOf(AppSettings())
        }
        val testDispatcher = StandardTestDispatcher(testScheduler)
        val viewModel = SongPropertiesViewModel(
            context = mockk(relaxed = true),
            musicRepository = music,
            metadataRepository = metadata,
            streamingRepository = mockk<StreamingRepository>(relaxed = true),
            settingsRepository = settings,
            tagEditRepository = mockk(relaxed = true),
            ioDispatcher = testDispatcher,
        )

        viewModel.loadLocal(song.id)
        advanceUntilIdle()
        viewModel.startEditing(enrichNow = true)
        advanceUntilIdle()

        coVerify(exactly = 0) { metadata.enrich(any(), any(), any(), any(), any(), any()) }
        assertFalse(viewModel.state.value.editor?.enriching == true)
    }

    private fun metadataResult(
        title: String? = null,
        sources: List<String> = emptyList(),
    ) = MetadataResult(
        title = title,
        artist = null,
        album = null,
        artworkUrl = null,
        lyrics = null,
        releaseDate = null,
        genres = emptyList(),
        artistMbid = null,
        artistCountry = null,
        sources = sources,
        notes = emptyList(),
    )

    private fun localSong() = Song(
        id = 7L,
        title = "Title",
        artist = "Artist",
        album = "Album",
        durationMs = 180_000L,
        sourceUri = "content://song/7",
    )
}
