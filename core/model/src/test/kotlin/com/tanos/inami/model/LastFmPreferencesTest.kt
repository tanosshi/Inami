package com.tanos.inami.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LastFmPreferencesTest {
    private val fourMinutes = 4 * 60_000L

    @Test
    fun defaultRuleIsHalfOrFourMinutesWhicheverFirst() {
        val preferences = LastFmPreferences()
        assertEquals(90_000L, preferences.scrobbleTargetMs(180_000L))
        assertEquals(fourMinutes, preferences.scrobbleTargetMs(600_000L))
    }

    @Test
    fun longerRuleWaitsForBoth() {
        val preferences = LastFmPreferences(scrobbleRule = ScrobbleRule.WHICHEVER_LONGER)
        assertEquals(fourMinutes, preferences.scrobbleTargetMs(300_000L))
        assertEquals(300_000L, preferences.scrobbleTargetMs(600_000L))
    }

    @Test
    fun shortTracksNeverScrobbleAndTargetsNeverExceedTheSong() {
        val preferences = LastFmPreferences(minTrackSeconds = 90, scrobbleRule = ScrobbleRule.TIME_ONLY, scrobbleAfterSeconds = 600)
        assertNull(preferences.scrobbleTargetMs(60_000L))
        assertEquals(120_000L, preferences.scrobbleTargetMs(120_000L))
    }

    @Test
    fun homeLayoutKeepsNewSectionsAfterUpdates() {
        val saved = HomeLayout(sections = listOf(HomeSectionSetting(HomeSection.LAST_FM, visible = false)))
        assertEquals(HomeSection.LAST_FM, saved.ordered.first().section)
        assertEquals(HomeSection.entries.size, saved.ordered.size)
        assertTrue(saved.isVisible(HomeSection.SPEED_DIAL))
    }

    @Test
    fun playbackErrorsReadAsPlainLanguage() {
        assertEquals("The stream was refused", PlaybackErrorSummary.from("ERROR_CODE_IO_BAD_HTTP_STATUS: HTTP 403").title)
        assertEquals("Connection problem", PlaybackErrorSummary.from("ERROR_CODE_IO_NETWORK_CONNECTION_FAILED").title)
        assertEquals(
            "Connection problem",
            PlaybackErrorSummary.from("Stream URL refresh failed: Unable to resolve host \"youtube.com\"").title,
        )
        assertEquals(
            "Couldn't load this song",
            PlaybackErrorSummary.from("Stream URL refresh failed: ExtractionException: sig function not found").title,
        )
        val remoteCode = PlaybackErrorSummary.from("ERROR_CODE_REMOTE_ERROR: extractor said no")
        assertEquals("Couldn't play this song", remoteCode.title)
        assertEquals(false, "extractor" in remoteCode.message)
    }

    @Test
    fun standardRulesResetOnlyTheRules() {
        val custom = LastFmPreferences(
            minTrackSeconds = 90,
            scrobblePercent = 80,
            scrobbleRule = ScrobbleRule.PERCENT_ONLY,
            hiddenSurfaces = setOf(LastFmSurface.TOP_ARTISTS),
        )

        assertEquals(false, custom.hasStandardRules)
        val standard = custom.withStandardRules()
        assertTrue(standard.hasStandardRules)
        assertEquals(custom.hiddenSurfaces, standard.hiddenSurfaces)
        assertTrue(LastFmPreferences(hiddenSurfaces = custom.hiddenSurfaces).hasStandardRules)
    }
}
