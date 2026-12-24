package com.tanos.inami.feature.shell.settings

import com.tanos.inami.data.EnrichmentStatus
import com.tanos.inami.data.LibraryRepository
import com.tanos.inami.data.MetadataService
import com.tanos.inami.data.ScanState
import com.tanos.inami.data.SongInfoCounts
import com.tanos.inami.model.AppSettings
import com.tanos.inami.model.CustomMetadataProvider
import com.tanos.inami.model.CustomProviderCategory.COMMENTS
import com.tanos.inami.model.CustomProviderCategory.COVERS
import com.tanos.inami.model.CustomProviderCategory.LYRICS
import com.tanos.inami.model.CustomProviderCategory.TAGS
import com.tanos.inami.model.MetadataEnricherOption
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class EnrichmentProgressViewModelTest {
    private val service = mockk<MetadataService>(relaxed = true) {
        every { state } returns MutableStateFlow(EnrichmentStatus.Idle)
        every { enrichmentRun } returns flowOf(null)
        every { enrichmentLogs } returns flowOf(emptyList())
        every { observeSongsNeedingEnrichment(any()) } returns flowOf(emptyList())
        every { observeEnrichedSongs(any()) } returns flowOf(emptyList())
        every { observeSongInfoMisses(any()) } returns flowOf(emptyList())
        every { observeSongInfoCounts(any()) } answers {
            val kinds = firstArg<Set<*>>()
            flowOf(SongInfoCounts(songs = 100, missing = if (LYRICS in kinds) 40 else 5))
        }
    }
    private val library = mockk<LibraryRepository> { every { observeScanState() } returns flowOf(ScanState.Idle) }
    private val ownLyrics = mockk<CustomMetadataProvider> {
        every { enabled } returns true
        every { category } returns LYRICS
    }

    @Before
    fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @After
    fun tearDown() = Dispatchers.resetMain()

    @Test
    fun `only the chosen kinds are looked up and counted`() = runTest(UnconfinedTestDispatcher()) {
        val settings = AppSettings(
            metadataEnricherOptions = setOf(MetadataEnricherOption.COVERS_ITUNES),
            customMetadataProviders = listOf(ownLyrics),
        )
        val viewModel = EnrichmentProgressViewModel(service, flowOf(settings), library)
        backgroundScope.launch { viewModel.uiState.collect {} }

        assertEquals(40, viewModel.uiState.value.backlogCount)
        // A source someone added themselves counts like any other.
        assertEquals(setOf(COVERS, LYRICS), viewModel.uiState.value.kinds.filter { it.enabledInSettings }.map { it.kind }.toSet())

        viewModel.setKindIncluded(LYRICS, false)
        viewModel.setKindIncluded(TAGS, false)
        viewModel.setKindIncluded(COMMENTS, false)
        assertEquals(5, viewModel.uiState.value.backlogCount)
        assertTrue(viewModel.uiState.value.canRun)
        viewModel.runSelected()
        verify(exactly = 1) { service.enrich(match { COVERS in it && LYRICS !in it && TAGS !in it && COMMENTS !in it }) }

        viewModel.setKindIncluded(COVERS, false)
        assertFalse(viewModel.uiState.value.canRun)
    }
}
