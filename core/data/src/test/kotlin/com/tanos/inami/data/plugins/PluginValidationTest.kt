package com.tanos.inami.data.plugins

import com.tanos.inami.model.PluginIndexEntry
import com.tanos.inami.model.PluginType
import org.junit.Assert.assertEquals
import org.junit.Test

class PluginValidationTest {

    private fun entry(icon: String = "", accent: String = "", updated: String = "", tags: List<String> = emptyList()) =
        PluginIndexEntry(
            id = "lrclib",
            type = PluginType.SOURCE,
            name = "LRCLIB",
            version = 1,
            sha256 = "00",
            path = "sources/lrclib.json",
            icon = icon,
            accent = accent,
            updated = updated,
            tags = tags,
        )

    @Test
    fun `valid listing extras are kept`() {
        val clean = PluginValidation.sanitize(
            entry(icon = " M12 2a10 10 0 1 0 0 20z ", accent = "#00897B", updated = "2026-12-11", tags = listOf("Lyrics", " Lyrics ")),
        )
        assertEquals("M12 2a10 10 0 1 0 0 20z", clean.icon)
        assertEquals("#00897B", clean.accent)
        assertEquals("2026-12-11", clean.updated)
        assertEquals(listOf("Lyrics"), clean.tags)
    }

    @Test
    fun `markup, oversized icons and malformed values are dropped, the entry stays`() {
        val clean = PluginValidation.sanitize(
            entry(
                icon = "<svg onload=x>",
                accent = "red",
                updated = "yesterday",
                tags = listOf("", "A".repeat(25), "Covers", "Tags", "Comments", "Lyrics"),
            ),
        )
        assertEquals("", clean.icon)
        assertEquals("", clean.accent)
        assertEquals("", clean.updated)
        assertEquals(listOf("Covers", "Tags", "Comments"), clean.tags)
        assertEquals("", PluginValidation.sanitize(entry(icon = "M0 0" + " L1 1".repeat(1_000))).icon)
    }
}
