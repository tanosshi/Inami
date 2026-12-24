package com.tanos.inami.feature.shell.settings.songinfo

import com.tanos.inami.model.AppSettings
import com.tanos.inami.model.CoverSource
import com.tanos.inami.model.CustomMetadataProvider
import com.tanos.inami.model.CustomProviderCategory
import com.tanos.inami.model.EnricherBehavior
import com.tanos.inami.model.EnrichmentContext
import com.tanos.inami.model.MetadataEnricherOption
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SourceListsTest {
    private val labels = mapOf(
        MetadataEnricherOption.COVERS_ITUNES to "iTunes",
        MetadataEnricherOption.COVERS_DEEZER to "Deezer",
        MetadataEnricherOption.COVERS_BANDCAMP to "Bandcamp",
    )
    private val covers = CustomProviderCategory.COVERS

    private fun source(id: String, enabled: Boolean = true) =
        CustomMetadataProvider(id = id, name = id, category = covers, urlTemplate = "https://example.com/{song}", enabled = enabled)

    private fun settings(
        vararg options: MetadataEnricherOption,
        added: List<CustomMetadataProvider> = emptyList(),
        order: List<CoverSource> = CoverSource.entries,
    ) = AppSettings(
        metadataEnricherOptions = options.toSet(),
        customMetadataProviders = added,
        enricherBehavior = EnricherBehavior(coverOrder = order),
    )

    private fun SourceLists.names() = used.map { it.name } to off.map { it.name }

    @Test
    fun `used sources are listed in the order they are asked`() {
        val lists = settings(
            MetadataEnricherOption.COVERS_ITUNES,
            MetadataEnricherOption.COVERS_DEEZER,
            added = listOf(source("mine"), source("plugin:x", enabled = false)),
            order = listOf(CoverSource.CUSTOM, CoverSource.DEEZER, CoverSource.ITUNES),
        ).sourceLists(covers, labels)
        assertEquals(listOf("mine", "Deezer", "iTunes") to listOf("Bandcamp", "plugin:x"), lists.names())
        assertEquals(3, lists.movable)
        assertEquals("Your own source", lists.used.first().detail)
        assertNull(lists.off.last().detail)
    }

    @Test
    fun `sources without a label are not installed and stay out`() {
        val lists = settings(MetadataEnricherOption.COVERS_COVER_ART_ARCHIVE).sourceLists(covers, labels)
        assertEquals(emptyList<String>(), lists.used.map { it.name })
        assertEquals(true, settings().sourceLists(CustomProviderCategory.LYRICS, labels).isEmpty)
    }

    @Test
    fun `added sources alone have no order to change`() {
        val lists = settings(added = listOf(source("a"), source("b"))).sourceLists(covers, labels)
        assertEquals(listOf("a", "b"), lists.used.map { it.name })
        assertEquals(0, lists.movable)
    }

    @Test
    fun `added sources move together`() {
        val settings = settings(
            MetadataEnricherOption.COVERS_ITUNES,
            MetadataEnricherOption.COVERS_DEEZER,
            added = listOf(source("a"), source("b")),
            order = listOf(CoverSource.CUSTOM, CoverSource.ITUNES, CoverSource.DEEZER),
        )
        fun after(from: Int, to: Int): List<String> {
            val movable = settings.sourceLists(covers, labels).used
            val behavior = settings.enricherBehavior.withMoved(covers, movable, from, to)
            return settings.copy(enricherBehavior = behavior).sourceLists(covers, labels).used.map { it.name }
        }
        assertEquals(listOf("a", "b", "iTunes", "Deezer"), settings.sourceLists(covers, labels).used.map { it.name })
        assertEquals("down past the last one", listOf("iTunes", "Deezer", "a", "b"), after(0, 3))
        assertEquals("up between the added ones", listOf("iTunes", "a", "b", "Deezer"), after(2, 1))
        assertEquals("within the added ones", listOf("a", "b", "iTunes", "Deezer"), after(0, 1))
        assertEquals(listOf("a", "b", "Deezer", "iTunes"), after(2, 3))
    }

    @Test
    fun `a summary names a few sources and counts the rest`() {
        val all = settings(*labels.keys.toTypedArray())
        assertEquals("iTunes, Deezer, Bandcamp", all.sourceSummary(covers, labels))
        assertEquals("iTunes, Deezer, +2", all.copy(customMetadataProviders = listOf(source("mine"))).sourceSummary(covers, labels))
        assertEquals("Off", settings().sourceSummary(covers, labels))
    }

    @Test
    fun `moments are named after the closest choice only when they match it`() {
        fun level(contexts: Set<EnrichmentContext>, automatic: Boolean = false) =
            AppSettings(enricherBehavior = EnricherBehavior(contexts = contexts), autoEnrichEnabled = automatic).lookupLevel()
        assertEquals(LookupLevel.PLAYING, level(EnrichmentContext.entries.toSet(), automatic = true))
        assertEquals(LookupLevel.ADDED, level(setOf(EnrichmentContext.DOWNLOADS, EnrichmentContext.PLAYLISTS)))
        assertEquals(LookupLevel.ASKED, level(emptySet()))
        assertNull("new songs still start by themselves", level(emptySet(), automatic = true))
        assertNull(level(setOf(EnrichmentContext.STREAMING)))
    }
}
