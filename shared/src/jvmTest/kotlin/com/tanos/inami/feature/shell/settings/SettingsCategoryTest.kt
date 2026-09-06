package com.tanos.inami.feature.shell.settings

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SettingsCategoryTest {

    @Test
    fun `directory keeps all audited categories in order`() {
        assertEquals(
            listOf(
                "Theme",
                "Personalization",
                "Playback",
                "External Audio",
                "Player",
                "Library",
                "Metadata",
                "Search",
                "Translation",
                "Playlists",
                "Providers",
                "Networking",
                "Cross-syncing",
                "Downloads",
                "YouTube Music",
                "Last.fm",
                "Backup & sync",
                "Recycling bin",
                "Enrichment progress",
                "Advanced",
                "Diagnostics",
            ),
            SettingsCategory.entries.map(SettingsCategory::title),
        )
    }

    @Test
    fun `every search result has a dedicated category destination`() {
        assertTrue(settingsSearchEntries.isNotEmpty())
        settingsSearchEntries.forEach { entry ->
            assertEquals(entry.section, entry.category.title)
        }
    }

    @Test
    fun `descriptions are specific and final`() {
        SettingsCategory.entries.forEach { category ->
            assertTrue(category.description.length >= 24)
            assertFalse(category.description.contains("manage settings", ignoreCase = true))
            assertFalse(category.description.contains("know what you're doing", ignoreCase = true))
        }
    }

    @Test
    fun `plain language search resolves the expected destinations`() {
        val cases = mapOf(
            "make songs blend together" to SettingsCategory.PLAYBACK,
            "use less mobile data" to SettingsCategory.DOWNLOADS,
            "change player buttons" to SettingsCategory.PLAYER,
            "hide duplicate songs" to SettingsCategory.LIBRARY,
            "translate lyrics automatically" to SettingsCategory.TRANSLATION,
        )

        cases.forEach { (query, category) ->
            assertEquals(category, searchSettings(query).first().category)
        }
    }
}
