package com.tanos.inami.data.history

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

class LastFmTrackIdentityTest {

    @Test
    fun normalizationHandlesUnicodeHtmlWhitespaceAndSeparators() {
        assertEquals(
            "björk & röyksopp / live",
            LastFmTrackIdentity.normalize("  Björk &amp;  Röyksopp/Live  "),
        )
    }

    @Test
    fun textIdentityPreservesMeaningfulVersionMarkers() {
        assertNotEquals(
            LastFmTrackIdentity.trackKey(null, "Artist", "Song"),
            LastFmTrackIdentity.trackKey(null, "Artist", "Song (Live)"),
        )
        assertNotEquals(
            LastFmTrackIdentity.trackKey(null, "Artist", "Song (Remix)"),
            LastFmTrackIdentity.trackKey(null, "Artist", "Song (Acoustic)"),
        )
    }

    @Test
    fun trustworthyMbidWinsOverText() {
        val mbid = "12345678-1234-1234-1234-123456789abc"
        assertEquals(
            LastFmTrackIdentity.trackKey(mbid, "One", "Track"),
            LastFmTrackIdentity.trackKey(mbid.uppercase(), "Other", "Title"),
        )
    }
}
