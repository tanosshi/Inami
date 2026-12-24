package com.tanos.inami.feature.shell.settings.songinfo

import com.tanos.inami.data.LibraryRepository
import com.tanos.inami.data.MetadataService
import com.tanos.inami.data.PluginRepository
import com.tanos.inami.data.ScanState
import com.tanos.inami.data.SettingsRepository
import com.tanos.inami.data.SongInfoCounts
import com.tanos.inami.data.health.SourceChoice
import com.tanos.inami.data.health.SourceSetup
import com.tanos.inami.model.AppSettings
import com.tanos.inami.model.CustomProviderCategory.COVERS
import com.tanos.inami.model.CustomProviderCategory.LYRICS
import com.tanos.inami.model.MetadataEnricherOption
import com.tanos.inami.model.SourceKind
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class SongInfoViewModelTest {
    private val dispatcher = UnconfinedTestDispatcher()
    private val counts = MutableStateFlow(SongInfoCounts(songs = 10, missing = 4, missingByKind = mapOf(COVERS to 3, LYRICS to 2)))
    private val lyricsCounts = MutableStateFlow(SongInfoCounts(songs = 10, missing = 2))
    private val metadata = mockk<MetadataService>(relaxed = true) {
        every { observeSongInfoCounts(null) } returns counts
        every { observeSongInfoCounts(setOf(LYRICS)) } returns lyricsCounts
    }
    private val settings = mockk<SettingsRepository>(relaxed = true) {
        every { observeSettings() } returns MutableStateFlow(
            AppSettings(metadataEnricherOptions = setOf(MetadataEnricherOption.COVERS_DEEZER, MetadataEnricherOption.LYRICS_LRCLIB)),
        )
    }
    private val library = mockk<LibraryRepository> { every { observeScanState() } returns MutableStateFlow(ScanState.Idle) }
    private val sources = mockk<SourceSetup>(relaxed = true) { every { online } returns MutableStateFlow(true) }

    @Before
    fun setUp() = Dispatchers.setMain(dispatcher)

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun TestScope.viewModel() =
        SongInfoViewModel(metadata, settings, library, mockk<PluginRepository>(relaxed = true), sources).also {
            it.card.launchIn(backgroundScope)
            it.enrichSheet.launchIn(backgroundScope)
        }

    private fun choice(id: String, recommended: Boolean) = SourceChoice(
        id = id, name = id, description = "", hosts = emptyList(), recommended = recommended, contactsYouTube = false,
        installed = null, available = null,
    )

    @Test
    fun `the sheet counts what each choice would start`() = runTest(dispatcher) {
        val viewModel = viewModel()
        viewModel.openEnrichSheet()
        assertEquals(4, viewModel.enrichSheet.value?.target)
        assertEquals(listOf(KindChoice(COVERS, 3, true), KindChoice(LYRICS, 2, true)), viewModel.enrichSheet.value?.kinds)

        viewModel.setEnrichChoice(EnrichChoice.KINDS)
        viewModel.toggleKind(COVERS)
        assertEquals(2, viewModel.enrichSheet.value?.target)
        viewModel.setAgain(true)
        assertEquals("also songs that have lyrics", 10, viewModel.enrichSheet.value?.target)
        viewModel.toggleKind(LYRICS)
        assertEquals("nothing ticked", 0, viewModel.enrichSheet.value?.target)
    }

    @Test
    fun `each choice starts its own kind of run once`() = runTest(dispatcher) {
        val viewModel = viewModel()
        viewModel.openEnrichSheet(EnrichChoice.KINDS, LYRICS)
        viewModel.startFromSheet()
        viewModel.startFromSheet()
        verify(exactly = 1) { metadata.enrich(setOf(LYRICS)) }
        assertNull(viewModel.enrichSheet.value)

        viewModel.openEnrichSheet(EnrichChoice.KINDS, LYRICS)
        viewModel.setAgain(true)
        viewModel.startFromSheet()
        verify(exactly = 1) { metadata.enrichEverything(setOf(LYRICS)) }

        viewModel.openEnrichSheet(EnrichChoice.EVERYTHING)
        viewModel.startFromSheet()
        verify(exactly = 1) { metadata.enrichEverything(null) }
    }

    @Test
    fun `turning on automatic asks about the songs that are there already`() = runTest(dispatcher) {
        val viewModel = viewModel()
        viewModel.setAutomatic(true)
        assertEquals(4, viewModel.question.value)
        viewModel.answerQuestion(true)
        viewModel.answerQuestion(true)
        verify(exactly = 1) { metadata.enrich(null) }

        viewModel.setAutomatic(true)
        viewModel.setAutomatic(false)
        assertNull("switched off again before an answer", viewModel.question.value)
    }

    @Test
    fun `nothing is asked when nothing is missing`() = runTest(dispatcher) {
        counts.value = SongInfoCounts(songs = 10)
        val viewModel = viewModel()
        viewModel.setAutomatic(true)
        advanceTimeBy(6_000)
        counts.value = SongInfoCounts(songs = 11, missing = 1)
        assertNull(viewModel.question.value)
    }

    @Test
    fun `recommended sources are added for every kind and then the library is asked about`() = runTest(dispatcher) {
        val lrclib = choice("lrclib", recommended = true)
        val deezer = choice("deezer", recommended = true)
        coEvery { sources.choices(SourceKind.LYRICS) } returns Result.success(listOf(lrclib, choice("genius", recommended = false)))
        coEvery { sources.choices(SourceKind.SONG_INFO) } returns Result.success(listOf(deezer))
        coEvery { sources.enable(any(), any()) } returns Result.success(Unit)
        val viewModel = viewModel()
        viewModel.useRecommended()
        assertEquals(setOf("lrclib", "deezer"), viewModel.picker.state.value?.picked)
        viewModel.picker.confirm()
        coVerify(exactly = 1) { sources.enable(SourceKind.LYRICS, listOf(lrclib)) }
        coVerify(exactly = 1) { sources.enable(SourceKind.SONG_INFO, listOf(deezer)) }
        assertNull(viewModel.picker.state.value)
        assertEquals(4, viewModel.question.value)
    }

    @Test
    fun `sources that couldn't load can be tried again`() = runTest(dispatcher) {
        coEvery { sources.choices(any()) } returns Result.failure(IllegalStateException())
        val viewModel = viewModel()
        viewModel.chooseSources()
        assertEquals("Couldn't load the sources", viewModel.picker.state.value?.error)
        coEvery { sources.choices(any()) } returns Result.success(listOf(choice("lrclib", recommended = false)))
        viewModel.picker.load()
        assertNull(viewModel.picker.state.value?.error)
        assertEquals("one source for two kinds is one row", 1, viewModel.picker.state.value?.choices?.size)
        assertEquals(emptySet<String>(), viewModel.picker.state.value?.picked)
    }
}
