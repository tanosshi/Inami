package com.tanos.inami.feature.shell.settings

import com.tanos.inami.data.metadata.sources.MetadataExtensions
import com.tanos.inami.data.metadata.ProviderTestResult
import com.tanos.inami.data.metadata.ProviderTestStatus
import com.tanos.inami.model.CustomMetadataProvider
import com.tanos.inami.model.CustomProviderCategory
import com.tanos.inami.model.MetadataEnricherOption
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ProviderTestSectionsTest {

    @Test
    fun `only selected and enabled providers are grouped in enricher order`() {
        val custom = listOf(
            CustomMetadataProvider(id = "a", name = "My lyrics", category = CustomProviderCategory.LYRICS, urlTemplate = "https://x"),
            CustomMetadataProvider(
                id = "b",
                name = "Disabled",
                category = CustomProviderCategory.LYRICS,
                urlTemplate = "https://y",
                enabled = false,
            ),
        )

        val sections = providerTestSections(
            options = setOf(MetadataEnricherOption.TAGS_DISCOGS, MetadataEnricherOption.LYRICS_KUGOU),
            customProviders = custom,
            labels = labels,
        )

        assertEquals(listOf("Lyrics", "Tags and details"), sections.map { it.title })
        assertEquals(listOf("LYRICS_KUGOU", "custom:a"), sections.first().items.map { it.key })
        assertEquals(listOf("Kugou", "My lyrics"), sections.first().items.map { it.label })
    }

    @Test
    fun `nothing selected means nothing to test`() {
        val state = ProviderTestUiState(sections = providerTestSections(emptySet(), emptyList(), labels))

        assertTrue(state.sections.isEmpty())
        assertEquals(0, state.total)
        assertEquals(false, state.finished)
    }

    @Test
    fun `finished once every provider answered`() {
        val sections = providerTestSections(setOf(MetadataEnricherOption.LYRICS_LRCLIB), emptyList(), labels)
        val state = ProviderTestUiState(
            sections = sections,
            results = mapOf("LYRICS_LRCLIB" to ProviderTestResult("LYRICS_LRCLIB", ProviderTestStatus.FAILED, "HTTP 503")),
        )

        assertTrue(state.finished)
        assertEquals(1, state.count(ProviderTestStatus.FAILED))
    }

    private val labels = MetadataExtensions.BUILT_IN_LABELS + (MetadataEnricherOption.LYRICS_KUGOU to "Kugou")
}
