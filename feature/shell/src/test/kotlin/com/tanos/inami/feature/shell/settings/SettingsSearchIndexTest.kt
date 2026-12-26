package com.tanos.inami.feature.shell.settings

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SettingsSearchIndexTest {

    @Test
    fun `an empty search suggests what most people look for`() {
        assertEquals(listOf("Look & feel", "Sleep timer", "Music folders", "Lyrics"), searchSettings("").map { it.title })
    }

    @Test
    fun `plain words find the page or row with that name first`() {
        mapOf(
            "enrichment progress" to "Song info",
            "redo metadata" to "Song info",
            "metadata inspector" to "Look inside a song's info",
            "apply metadata" to "Write info into your music files",
            "custom provider" to "Your own sources",
            "comments" to "Comments",
            "restore backup" to "Restore a backup",
            "reduce motion" to "Reduce motion",
            "airpods" to "Audio output",
            "desktop" to "Remote",
            "plugins" to "Plugins",
            "Spotify" to "Spotify",
            "backup" to "Backup & import",
            "music sources" to "Accounts & sources",
            "report a bug" to "Report a problem",
            "import from spotify" to "Import from another app",
            "newpipe resolve amount" to "Songs prepared ahead",
            "activity indicator" to "Show running tasks",
            "mini player" to "Player",
            "yt-dlp" to "Custom yt-dlp flags",
            "font" to "Font",
            "music folders" to "Music folders",
            "sleep timer" to "Sleep timer",
            "playback speed" to "Speed and pitch",
            "speed" to "Speed and pitch",
            "explicit" to "Hide explicit songs",
            "sponsorblock" to "Skip non-music parts",
            "recycling bin" to "Recycling bin",
            "app icon" to "App icon & name",
            "logs" to "View logs",
        ).assertFinds { query, title -> searchSettings(query).firstOrNull().let { (it?.title == title) to it?.key } }
        assertTrue(searchSettings("export").take(3).any { it.category == SettingsCategory.BACKUP_SYNC })
    }

    @Test
    fun `features Inami doesn't have are named instead of guessed`() {
        assertEquals("Chromecast", settingsFeatureNotAvailableYet(" google  cast "))
        assertEquals(null, settingsFeatureNotAvailableYet("Playback speed"))
        assertEquals(null, settingsFeatureNotAvailableYet("sleep timer"))
    }

    @Test
    fun `every page can be found by its title`() {
        SettingsCategory.entries.forEach { page ->
            assertEquals(page.title, page, searchSettings(page.title).first().category)
        }
    }

    @Test
    fun `hidden results never take the place of visible ones`() {
        val all = searchSettings("soulseek", maxResults = 5)
        val visible = searchSettings("soulseek", maxResults = 5) { it.category != SettingsCategory.SOULSEEK }
        assertTrue(all.any { it.category == SettingsCategory.SOULSEEK })
        assertTrue(visible.none { it.category == SettingsCategory.SOULSEEK })
        assertEquals(5, visible.size)
    }

    @Test
    fun `entry keys are unique`() {
        assertEquals(settingsSearchEntries.size, settingsSearchEntries.map { it.key }.toSet().size)
    }

    @Test
    fun `typo finds youtube engine`() {
        assertTrue(searchSettings("youtbe").take(2).any { it.id == SettingsSearchId.YOUTUBE_ENGINE })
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
            "load comments" to SettingsSearchId.AUTOMATIC_COMMENT_FETCH,
            "hide comments button" to SettingsSearchId.PLAYER_LOOK,
            "shuffle and repeat controls" to SettingsSearchId.PLAYER_LOOK,
            "sleep timer button" to SettingsSearchId.PLAYER_LOOK,
            "wallpaper based theming" to SettingsSearchId.DYNAMIC_COLOR,
            "concert no silence between tracks" to SettingsSearchId.GAPLESS_PLAYBACK,
            "skip silence" to SettingsSearchId.SKIP_SILENCE,
            "hidden track silence" to SettingsSearchId.SKIP_SILENCE,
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

        queries.assertFinds { query, id -> searchSettings(query).first().let { (it.id == id) to it.key } }
    }

    @Test
    fun `missing album check is listed under data and offline`() {
        val result = searchSettings("disable checking for missing album songs").first()

        assertEquals(SettingsSearchId.FIND_MISSING_ALBUM_SONGS, result.id)
        assertEquals(SettingsCategory.NETWORKING, result.category)
    }

    @Test
    fun `every searchable setting has aliases`() {
        assertEquals(
            SettingsSearchId.entries.toSet(),
            settingsSearchEntries.mapNotNull { it.id }.toSet(),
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

    private fun <T> Map<String, T>.assertFinds(find: (String, T) -> Pair<Boolean, String?>) {
        val wrong = mapNotNull { (query, expected) ->
            val (found, first) = find(query, expected)
            if (found) null else "$query: expected $expected, found $first"
        }
        assertEquals(emptyList<String>(), wrong)
    }

    private companion object {
        const val MINIMUM_ALIAS_COUNT = 8
    }

    @Test
    fun `results that can run something say so`() {
        mapOf(
            "enrich songs" to SettingsSearchAction.ENRICH,
            "back up now" to SettingsSearchAction.BACK_UP,
            "create a backup" to SettingsSearchAction.BACK_UP,
        ).assertFinds { query, action ->
            val found = searchSettings(query).take(3)
            found.any { it.action == action } to found.joinToString { it.key }
        }
        assertEquals(2, settingsSearchEntries.count { it.action != null })
    }

    @Test
    fun `stopping notifications leads to the notification kinds`() {
        listOf("turn off notifications", "download notification", "mute notifications").forEach { query ->
            assertEquals(query, SettingsCategory.NOTIFICATIONS, searchSettings(query).first().category)
        }
    }
}
