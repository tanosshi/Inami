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
            "comments" to SettingsSearchId.AUTOMATIC_COMMENT_FETCH,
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
            "change bass and treble" to SettingsSearchId.EQUALIZER,
            "usb c headphone dongle" to SettingsSearchId.EXTERNAL_AUDIO,
            "intelligent shuffle similar songs" to SettingsSearchId.SMART_SHUFFLE,
            "block wifi and mobile data" to SettingsSearchId.OFFLINE_MODE,
            "stop refreshing listening profile" to SettingsSearchId.LASTFM_TRACKING,
            "load comments automatically" to SettingsSearchId.AUTOMATIC_COMMENT_FETCH,
            "hide comment profile pictures" to SettingsSearchId.COMMENT_PROFILE_PICTURES,
            "disable online translations" to SettingsSearchId.ONLINE_TRANSLATIONS,
            "only first enabled translation service" to SettingsSearchId.SINGLE_TRANSLATION_ENGINE,
            "prepare youtube streams ahead" to SettingsSearchId.ONLINE_SONG_PRELOADING,
            "change player button positions" to SettingsSearchId.PLAYER_LOOK,
            "show words while using another app" to SettingsSearchId.FLOATING_LYRICS,
            "stop music automatically every night" to SettingsSearchId.AUTOMATIC_SLEEP_TIMER,
            "same song appears more than once" to SettingsSearchId.REMOVE_DUPLICATES,
            "hide verse chorus labels" to SettingsSearchId.PROCESS_LYRICS,
            "skip automatic metadata for local files" to SettingsSearchId.AUTO_ENRICH_ONLINE_ONLY,
            "scan all lyrics before searching" to SettingsSearchId.PRE_INDEX_LYRICS,
            "hide playlist row numbers" to SettingsSearchId.PLAYLIST_COVERS,
            "find artist pictures from deezer" to SettingsSearchId.DEEZER_ARTIST_SEARCH,
            "show songs not in library on album page" to SettingsSearchId.FIND_MISSING_ALBUM_SONGS,
            "continue music after queue ends" to SettingsSearchId.AUTOPLAY_ONLINE_RECOMMENDATIONS,
            "sync linked playlists offline" to SettingsSearchId.AUTO_DOWNLOAD_PLAYLISTS,
            "save liked music offline" to SettingsSearchId.AUTO_DOWNLOAD_LIKED,
            "better similar songs with last fm" to SettingsSearchId.LASTFM_RECOMMENDATIONS,
            "send played songs to last fm" to SettingsSearchId.LASTFM_SCROBBLING,
            "show account avatar instead of gear" to SettingsSearchId.REPLACE_SETTINGS_WITH_PROFILE,
            "onboarding" to SettingsSearchId.SETUP_GUIDE,
        )

        queries.forEach { (query, expected) ->
            assertEquals(query, expected, searchSettings(query).first().id)
        }
    }

    @Test
    fun `missing album check is listed under data and offline`() {
        val result = searchSettings("disable checking for missing album songs").first()

        assertEquals(SettingsSearchId.FIND_MISSING_ALBUM_SONGS, result.id)
        assertEquals("Data & offline", result.section)
    }

    @Test
    fun `every searchable setting has aliases`() {
        assertEquals(
            SettingsSearchId.entries.toSet(),
            settingsSearchEntries.map { it.id }.toSet(),
        )
        assertEquals(
            emptyMap<SettingsSearchId, Int>(),
            settingsSearchAliases.filterValues { it.size < MINIMUM_ALIAS_COUNT }.mapValues { it.value.size },
        )
    }

    @Test
    fun `unrelated query returns empty results`() {
        assertTrue(searchSettings("quantum refrigerator").isEmpty())
    }

    private companion object {
        const val MINIMUM_ALIAS_COUNT = 8
    }
}
