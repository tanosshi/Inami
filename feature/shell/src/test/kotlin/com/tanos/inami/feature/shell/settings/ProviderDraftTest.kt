package com.tanos.inami.feature.shell.settings

import com.tanos.inami.model.CustomProviderCategory
import com.tanos.inami.model.CustomProviderFields
import com.tanos.inami.model.CustomProviderResponseFormat
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class ProviderDraftTest {
    private val json = ProviderDraft(
        name = "Mine",
        url = "https://example.com?song={song}",
        mappings = mapOf(CustomProviderFields.VALUE to "lyrics"),
    )

    @Test
    fun `a complete draft has no problem`() = assertNull(json.problem())

    @Test
    fun `plain text needs no path, because the whole answer is the value`() {
        val text = json.withFormat(CustomProviderResponseFormat.TEXT)
        assertNull(text.problem())
        assertNotNull(text.withCategory(CustomProviderCategory.COMMENTS).problem())
    }

    @Test
    fun `address and paths are checked`() {
        assertNotNull(json.copy(url = "http://example.com?song={song}").problem())
        assertNotNull(json.copy(url = "https://example.com").problem())
        assertNotNull(json.copy(mappings = mapOf(CustomProviderFields.VALUE to " ")).problem())
        assertNotNull(json.withFormat(CustomProviderResponseFormat.HTML).problem())
    }

    @Test
    fun `every template can be tested as it is`() {
        (providerPresets + playProviderPresets).forEach { assertNull(it.name, ProviderDraft().filledFrom(it).problem()) }
    }

    @Test
    fun `placeholders keep the address valid`() {
        assertEquals("https://a.com?song={song}", "https://a.com".withPlaceholder("song"))
        assertEquals("https://a.com?song={song}&artist={artist}", "https://a.com?song={song}".withPlaceholder("artist"))
        assertEquals("https://a.com?q={song}", "https://a.com?q=".withPlaceholder("song"))
        assertEquals("https://a.com/{artist}", "https://a.com/".withPlaceholder("artist"))
    }
}
