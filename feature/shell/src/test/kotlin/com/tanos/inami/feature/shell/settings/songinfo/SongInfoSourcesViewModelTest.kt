package com.tanos.inami.feature.shell.settings.songinfo

import com.tanos.inami.data.SettingsRepository
import com.tanos.inami.data.health.SourceSetup
import com.tanos.inami.model.AppSettings
import com.tanos.inami.model.CustomMetadataProvider
import com.tanos.inami.model.CustomProviderCategory
import com.tanos.inami.model.EnricherBehavior
import com.tanos.inami.model.EnrichmentContext
import com.tanos.inami.model.MetadataEnricherOption
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class SongInfoSourcesViewModelTest {
    private val dispatcher = UnconfinedTestDispatcher()
    private val settings = MutableStateFlow(AppSettings())
    private val repository = mockk<SettingsRepository>(relaxed = true) {
        every { observeSettings() } returns settings
        coEvery { setMetadataSources(any(), any()) } answers {
            val options = firstArg<Set<MetadataEnricherOption>>()
            val on = secondArg<Boolean>()
            settings.update { it.copy(metadataEnricherOptions = if (on) it.metadataEnricherOptions + options else it.metadataEnricherOptions - options) }
        }
        coEvery { updateCustomMetadataProviders(any()) } answers {
            val transform = firstArg<(List<CustomMetadataProvider>) -> List<CustomMetadataProvider>>()
            settings.update { it.copy(customMetadataProviders = transform(it.customMetadataProviders)) }
        }
        coEvery { updateEnricherBehavior(any()) } answers {
            val transform = firstArg<(EnricherBehavior) -> EnricherBehavior>()
            settings.update { it.copy(enricherBehavior = transform(it.enricherBehavior)) }
        }
        coEvery { setAutoEnrichEnabled(any()) } answers {
            val on = firstArg<Boolean>()
            settings.update { it.copy(autoEnrichEnabled = on) }
        }
    }
    private val notices = mutableListOf<UndoNotice>()

    @Before
    fun setUp() = Dispatchers.setMain(dispatcher)

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun TestScope.viewModel(): SongInfoSourcesViewModel {
        val viewModel = SongInfoSourcesViewModel(repository, mockk<SourceSetup>(relaxed = true), CoroutineScope(dispatcher))
        viewModel.notices.onEach { notices += it }.launchIn(backgroundScope)
        return viewModel
    }

    private fun source(id: String) =
        CustomMetadataProvider(id = id, name = id, category = CustomProviderCategory.TAGS, urlTemplate = "https://example.com/{song}")

    @Test
    fun `undo of one source leaves a later change alone`() = runTest(dispatcher) {
        val viewModel = viewModel()
        val deezer = MetadataEnricherOption.COVERS_DEEZER
        val itunes = MetadataEnricherOption.COVERS_ITUNES
        viewModel.setSource(SourceRow("deezer", "Deezer", option = deezer), true)
        viewModel.setSource(SourceRow("itunes", "iTunes", option = itunes), true)
        assertEquals(listOf("Deezer on", "iTunes on"), notices.map { it.text })
        viewModel.undo(notices.first())
        assertEquals(setOf(itunes), settings.value.metadataEnricherOptions)
    }

    @Test
    fun `a deleted source comes back in its old place`() = runTest(dispatcher) {
        val viewModel = viewModel()
        settings.update { it.copy(customMetadataProviders = listOf(source("a"), source("b"), source("c"))) }
        viewModel.deleteOwnSource(source("b"))
        assertEquals(listOf("a", "c"), settings.value.customMetadataProviders.map { it.id })
        viewModel.undo(notices.single())
        viewModel.undo(notices.single())
        assertEquals(listOf("a", "b", "c"), settings.value.customMetadataProviders.map { it.id })
    }

    @Test
    fun `only when I ask also stops new songs, and undo brings both back`() = runTest(dispatcher) {
        val viewModel = viewModel()
        settings.update { it.copy(autoEnrichEnabled = true) }
        viewModel.setMoments(LookupLevel.ASKED)
        assertEquals(LookupLevel.ASKED, settings.value.lookupLevel())
        assertEquals(false, settings.value.autoEnrichEnabled)
        viewModel.undo(notices.single())
        assertEquals(true, settings.value.autoEnrichEnabled)
        assertEquals(EnrichmentContext.entries.toSet(), settings.value.enricherBehavior.contexts)
    }

    @Test
    fun `a move that changes nothing says nothing`() = runTest(dispatcher) {
        val viewModel = viewModel()
        val rows = listOf(SourceRow("a", "a", customIds = setOf("a")), SourceRow("b", "b", customIds = setOf("b")))
        viewModel.moveSource(CustomProviderCategory.COVERS, rows + SourceRow("d", "Deezer", option = MetadataEnricherOption.COVERS_DEEZER), 0, 1)
        val before = notices.size
        viewModel.moveSource(CustomProviderCategory.COVERS, rows + SourceRow("d", "Deezer", option = MetadataEnricherOption.COVERS_DEEZER), 0, 1)
        assertEquals(before, notices.size)
    }
}
