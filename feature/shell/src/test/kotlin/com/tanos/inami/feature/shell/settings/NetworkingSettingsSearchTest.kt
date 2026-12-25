package com.tanos.inami.feature.shell.settings

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class NetworkingSettingsSearchTest {

    @Test
    fun `networking controls have searchable category destinations`() {
        val expectedIds = setOf(
            SettingsSearchId.OFFLINE_MODE,
            SettingsSearchId.DATA_SAVER,
            SettingsSearchId.FIND_MISSING_ALBUM_SONGS,
            SettingsSearchId.AUTOMATIC_COMMENT_FETCH,
            SettingsSearchId.COMMENT_PROFILE_PICTURES,
            SettingsSearchId.ONLINE_SONG_PRELOADING,
        )
        val entries = settingsSearchEntries.filter { it.category == SettingsCategory.NETWORKING }

        assertEquals(expectedIds, entries.mapNotNull { it.id }.toSet())
        assertTrue(entries.all { it.category == SettingsCategory.NETWORKING })
        assertTrue(entries.all { it.aliases.isNotEmpty() || settingsSearchAliases[it.id].orEmpty().isNotEmpty() })
    }

    @Test
    fun `networking intents resolve to their controls`() {
        val cases = mapOf(
            "airplane mode local only" to SettingsSearchId.OFFLINE_MODE,
            "data saver" to SettingsSearchId.DATA_SAVER,
            "use less mobile data" to SettingsSearchId.DATA_SAVER,
            "disable missing album checks" to SettingsSearchId.FIND_MISSING_ALBUM_SONGS,
            "stop delayed comment preload" to SettingsSearchId.AUTOMATIC_COMMENT_FETCH,
            "hide comment avatars" to SettingsSearchId.COMMENT_PROFILE_PICTURES,
            "one translator provider" to SettingsSearchId.SINGLE_TRANSLATION_ENGINE,
            "disable stream prefetch" to SettingsSearchId.ONLINE_SONG_PRELOADING,
        )

        cases.forEach { (query, expected) ->
            assertEquals(query, expected, searchSettings(query).first().id)
        }
    }
}
