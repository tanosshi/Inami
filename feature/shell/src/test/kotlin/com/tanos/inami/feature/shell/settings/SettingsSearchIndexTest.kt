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
    fun `natural language aliases find intended settings`() {
        val queries = linkedMapOf(
            "live albums without gaps" to SettingsSearchId.GAPLESS_PLAYBACK,
            "songs get louder between tracks" to SettingsSearchId.VOLUME_NORMALIZING,
            "where are downloaded songs stored" to SettingsSearchId.DOWNLOAD_FOLDER,
            "remove normal youtube videos" to SettingsSearchId.ENSURE_MUSIC_RESULTS,
            "blackout interface for oled" to SettingsSearchId.AMOLED_DARK,
            "rare tracks from peer network" to SettingsSearchId.SOULSEEK,
            "comments" to SettingsSearchId.PLAYER_LOOK,
            "hide comments button" to SettingsSearchId.PLAYER_LOOK,
            "shuffle and repeat controls" to SettingsSearchId.PLAYER_LOOK,
            "sleep timer button" to SettingsSearchId.PLAYER_LOOK,
            "wallpaper based theming" to SettingsSearchId.DYNAMIC_COLOR,
            "concert no silence between tracks" to SettingsSearchId.GAPLESS_PLAYBACK,
            "youtube extractor outdated" to SettingsSearchId.STREAMING_ENGINE,
            "unknown album missing title" to SettingsSearchId.CUSTOMIZE_ENRICHER,
            "hide podcasts and interviews" to SettingsSearchId.ENSURE_MUSIC_RESULTS,
            "replace streaming entry with local file" to SettingsSearchId.DOWNLOAD_RESOLVED_SONGS,
            "disable activity logging" to SettingsSearchId.TELEMETRY,
            "vibrate when pressing buttons" to SettingsSearchId.EXPRESSIVE_VIBRATIONS,
            "change player button positions" to SettingsSearchId.PLAYER_LOOK,
        )

        queries.forEach { (query, expected) ->
            assertEquals(query, expected, searchSettings(query).first().id)
        }
    }

    @Test
    fun `unrelated query returns empty results`() {
        assertTrue(searchSettings("quantum refrigerator").isEmpty())
    }
}
