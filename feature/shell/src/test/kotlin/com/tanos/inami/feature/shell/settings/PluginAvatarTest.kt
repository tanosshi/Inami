package com.tanos.inami.feature.shell.settings

import com.tanos.inami.model.PluginIndexEntry
import com.tanos.inami.model.PluginType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PluginAvatarTest {

    @Test
    fun `initials split on spaces, punctuation and camel case`() {
        assertEquals("CA", pluginInitials("Cover Art Archive"))
        assertEquals("L", pluginInitials("LRCLIB"))
        assertEquals("LT", pluginInitials("Last.fm tags"))
        assertEquals("MB", pluginInitials("MusicBrainz"))
        assertEquals("MM", pluginInitials("MyMemory"))
        assertEquals("GC", pluginInitials("Google (Chrome)"))
        assertEquals("IT", pluginInitials("iTunes"))
        assertEquals("LR", pluginInitials("lrc.red"))
        assertEquals("?", pluginInitials("  "))
    }

    @Test
    fun `groups follow the first tag, themes always last`() {
        fun entry(type: PluginType, tags: List<String> = emptyList()) =
            PluginIndexEntry(id = "x", type = type, name = "X", version = 1, sha256 = "", path = "", tags = tags)

        assertEquals("Covers", pluginGroup(entry(PluginType.SOURCE, listOf("Covers", "Artist photos"))))
        assertEquals("Sources", pluginGroup(entry(PluginType.SOURCE)))
        assertEquals("Custom sources", pluginGroup(entry(PluginType.METADATA)))
        assertEquals("Themes", pluginGroup(entry(PluginType.THEME, listOf("Lyrics"))))
        assertTrue(pluginGroupRank("Lyrics") < pluginGroupRank("Covers"))
        assertTrue(pluginGroupRank("Made up") < pluginGroupRank("Themes"))
    }

    @Test
    fun `dates format only when well formed`() {
        assertEquals(null, formatPluginDate(""))
        assertEquals(null, formatPluginDate("2026-13-40"))
        assertTrue(formatPluginDate("2026-12-11")!!.contains("2026"))
    }
}
