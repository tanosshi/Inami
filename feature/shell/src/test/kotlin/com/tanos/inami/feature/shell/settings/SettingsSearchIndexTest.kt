package com.tanos.inami.feature.shell.settings

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SettingsSearchIndexTest {

    @Test
    fun `blank query returns requested defaults in order`() {
        assertEquals(
            listOf(
                SettingsSearchId.CUSTOMIZE_ENRICHER,
                SettingsSearchId.YOUTUBE_ENGINE,
                SettingsSearchId.STREAMING_ENGINE,
                SettingsSearchId.DOWNLOAD_SOURCE,
            ),
            searchSettings("").map { it.id },
        )
    }

    @Test
    fun `typo finds youtube engine`() {
        assertEquals(
            SettingsSearchId.YOUTUBE_ENGINE,
            searchSettings("youtbe").first().id,
        )
    }

    @Test
    fun `hidden intent phrase finds download folder`() {
        assertEquals(
            SettingsSearchId.DOWNLOAD_FOLDER,
            searchSettings("save location").first().id,
        )
    }

    @Test
    fun `lyrics intent finds lyric search`() {
        assertEquals(
            SettingsSearchId.SEARCH_BY_LYRICS,
            searchSettings("forgot song title").first().id,
        )
    }

    @Test
    fun `direct result includes relevant settings from same section`() {
        val results = searchSettings("crossfade")
        assertEquals(SettingsSearchId.CROSSFADE, results.first().id)
        assertTrue(results.any { it.id == SettingsSearchId.GAPLESS_PLAYBACK })
        assertTrue(results.any { it.id == SettingsSearchId.VOLUME_NORMALIZING })
    }

    @Test
    fun `unrelated query returns empty results`() {
        assertTrue(searchSettings("quantum refrigerator").isEmpty())
    }
}
