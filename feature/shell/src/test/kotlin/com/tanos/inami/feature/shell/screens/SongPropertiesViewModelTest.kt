package com.tanos.inami.feature.shell.screens

import com.tanos.inami.data.MetadataRepository
import com.tanos.inami.data.MusicRepository
import com.tanos.inami.data.SettingsRepository
import com.tanos.inami.data.SongLookup
import com.tanos.inami.data.StreamingRepository
import com.tanos.inami.data.TagEditRepository
import com.tanos.inami.data.TagWriteResult
import com.tanos.inami.data.metadata.MetadataInput
import com.tanos.inami.data.metadata.MetadataResult
import com.tanos.inami.feature.shell.MainDispatcherRule
import com.tanos.inami.model.AppSettings
import com.tanos.inami.model.CustomProviderCategory
import com.tanos.inami.model.MetadataEnricherOption
import com.tanos.inami.model.Song
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.coVerifyOrder
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestCoroutineScheduler
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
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
                lookUp(
                    songId = song.id,
                    input = any(),
                    options = setOf(option),
                    onProgress = any(),
                )
            } returns lookup(result)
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
            metadata.lookUp(
                songId = song.id,
                input = match { it.title == song.title && it.artist == song.artist },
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

        coVerify(exactly = 0) { metadata.lookUp(any(), any(), any(), any()) }
        assertFalse(viewModel.state.value.editor?.enriching == true)
    }

    private val found = metadataResult(title = "Clean title", sources = listOf("LRCLIB")).copy(
        artist = "The Artist",
        lyrics = "la la",
        releaseDate = "2001-02-03",
        artistImageUrl = "https://example.org/artist.jpg",
    )

    private inner class Editor(song: Song, scheduler: TestCoroutineScheduler, result: MetadataResult = found) {
        val metadata = mockk<MetadataRepository> {
            every { observe(song.id) } returns flowOf(metadataResult())
            coEvery { lookUp(any(), any(), any(), any()) } returns lookup(result)
            coEvery { keep(any(), any()) } returns Unit
        }
        val tags = mockk<TagEditRepository> { coEvery { write(any()) } returns TagWriteResult.Success }
        val viewModel = SongPropertiesViewModel(
            context = mockk(relaxed = true),
            musicRepository = mockk { every { observeSong(song.id) } returns flowOf(song) },
            metadataRepository = metadata,
            streamingRepository = mockk<StreamingRepository>(relaxed = true),
            settingsRepository = mockk {
                every { observeSettings() } returns
                    flowOf(AppSettings(metadataEnricherOptions = setOf(MetadataEnricherOption.LYRICS_LRCLIB)))
            },
            tagEditRepository = tags,
            ioDispatcher = StandardTestDispatcher(scheduler),
        )
        val state get() = requireNotNull(viewModel.state.value.editor)

        init {
            viewModel.loadLocal(song.id)
            scheduler.advanceUntilIdle()
            viewModel.startEditing(enrichNow = true)
            scheduler.advanceUntilIdle()
        }
    }

    @Test
    fun `nothing found is stored without saving`() = runTest {
        val editor = Editor(localSong(), testScheduler)
        assertTrue(editor.state.hasChanges)
        assertEquals(listOf(FoundInfo.ArtistPicture), editor.state.foundMore)
        editor.viewModel.revertAll()
        assertFalse(editor.state.hasChanges)
        editor.viewModel.enrich()
        advanceUntilIdle()
        editor.viewModel.cancelEditing()
        advanceUntilIdle()

        coVerify(exactly = 0) { editor.metadata.keep(any(), any()) }
        coVerify(exactly = 0) { editor.metadata.enrich(any(), any(), any(), any(), any(), any()) }
        coVerify(exactly = 0) { editor.tags.write(any()) }
    }

    @Test
    fun `saving stores the tags first and then what is left of the lookup`() = runTest {
        val editor = Editor(localSong(), testScheduler)
        editor.viewModel.revertField(SongTagField.Title)
        editor.viewModel.setEmbedLyrics(false)
        editor.viewModel.save()
        advanceUntilIdle()

        coVerifyOrder {
            editor.tags.write(match { it.newTitle == "Title" && it.newArtist == "The Artist" && it.newLyrics == null })
            editor.metadata.keep(
                any(),
                match {
                    it.title == "Title" && it.artist == "The Artist" && it.releaseDate == "2001-02-03" &&
                        it.lyrics == "la la" && it.artistImageUrl == found.artistImageUrl
                },
            )
        }
        assertNull(editor.viewModel.state.value.editor)
    }

    @Test
    fun `info about another artist is left out when the person types their own`() = runTest {
        val editor = Editor(localSong(), testScheduler)
        editor.viewModel.updateField(SongTagField.Artist, "Somebody else")
        editor.viewModel.save()
        advanceUntilIdle()
        coVerify { editor.metadata.keep(any(), match { it.artist == "Somebody else" && it.artistImageUrl == null }) }
    }

    @Test
    fun `a found picture alone is saved without writing the file`() = runTest {
        val onlyPicture = metadataResult().copy(artistImageUrl = found.artistImageUrl)
        val editor = Editor(localSong(), testScheduler, onlyPicture)
        assertTrue(editor.state.canSave)
        editor.viewModel.save()
        advanceUntilIdle()
        coVerify(exactly = 0) { editor.tags.write(any()) }
        coVerify(exactly = 1) { editor.metadata.keep(any(), any()) }
    }

    @Test
    fun `lyrics of an online song can be left out`() = runTest {
        val online = localSong().copy(sourceUri = "https://www.youtube.com/watch?v=abc")
        val editor = Editor(online, testScheduler)
        assertFalse(editor.state.fileBacked)
        editor.viewModel.setEmbedLyrics(false)
        editor.viewModel.save()
        advanceUntilIdle()
        coVerify { editor.tags.write(match { it.newLyrics == null }) }
        coVerify { editor.metadata.keep(any(), match { it.lyrics == null }) }
    }

    @Test
    fun `a refused write stores nothing and leaves the editor open`() = runTest {
        val editor = Editor(localSong(), testScheduler)
        coEvery { editor.tags.write(any()) } returns TagWriteResult.Failed("No space left")
        editor.viewModel.save()
        advanceUntilIdle()
        coVerify(exactly = 0) { editor.metadata.keep(any(), any()) }
        assertFalse(editor.state.saving)
        assertTrue(editor.state.hasChanges)
    }

    private fun lookup(result: MetadataResult) =
        SongLookup(7L, MetadataInput("Title", "Artist", "Album"), result, setOf(CustomProviderCategory.LYRICS))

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
