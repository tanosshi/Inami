package com.tanos.inami.feature.shell.settings.home

import com.tanos.inami.feature.shell.settings.SettingsCategory
import com.tanos.inami.feature.shell.settings.settingsSearchEntries
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class HomePartTest {
    private val found = settingsSearchEntries
        .filter { it.category == SettingsCategory.HOME && it.title != SettingsCategory.HOME.title }
        .map { it.title }

    @Test
    fun `every search result on the page leads to one part`() {
        val titles = HomePart.entries.flatMap { it.searchTitles }
        assertEquals(titles.size, titles.toSet().size)
        assertEquals(found.toSet(), titles.toSet())
    }

    @Test
    fun `without a search result no part is forced open`() {
        assertNull(HomePart.holding(null))
        assertEquals(HomePart.LISTS, HomePart.holding("Playlist page"))
    }
}
