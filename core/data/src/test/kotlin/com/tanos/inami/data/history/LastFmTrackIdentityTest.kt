package com.tanos.inami.data.history

import org.junit.Assert.assertEquals
import com.tanos.inami.database.LastFmTrackIdentityRow
import com.tanos.inami.database.SongIdentityRow
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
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
    fun looseKeyIgnoresFeaturesRemasterTagsAndPunctuation() {
        val plain = LastFmTrackIdentity.looseKey("Daft Punk", "Get Lucky")
        assertEquals(plain, LastFmTrackIdentity.looseKey("Daft Punk feat. Pharrell Williams", "Get Lucky (feat. Nile Rodgers)"))
        assertEquals(plain, LastFmTrackIdentity.looseKey("Daft Punk, Pharrell Williams", "Get Lucky - Radio Edit"))
        assertEquals(plain, LastFmTrackIdentity.looseKey("Daft Punk", "Get Lucky [2013 Remaster]"))
        assertEquals(
            LastFmTrackIdentity.looseKey("AC/DC", "Don’t Stop"),
            LastFmTrackIdentity.looseKey("AC / DC", "Don't Stop!"),
        )
        assertNotEquals(
            LastFmTrackIdentity.looseKey("AC/DC", "Don’t Stop"),
            LastFmTrackIdentity.looseKey("AC", "Don't Stop!"),
        )
        assertEquals(
            LastFmTrackIdentity.looseKey("COOL&CREATE", "Song"),
            LastFmTrackIdentity.looseKey("COOL & CREATE feat. Guest", "Song"),
        )
        assertEquals(LastFmTrackIdentity.primaryArtistKey("Simon & Garfunkel"), "simon")
        assertNotEquals(plain, LastFmTrackIdentity.looseKey("Daft Punk", "Get Lucky (Live)"))
        assertNull(LastFmTrackIdentity.looseKey("!!!", "..."))
    }

    @Test
    fun matcherPrefersExactSongsAndFallsBackToLooseOnes() {
        val songs = listOf(
            SongIdentityRow(1, "Get Lucky", "Daft Punk"),
            SongIdentityRow(2, "Get Lucky (feat. Pharrell Williams)", "Daft Punk"),
            SongIdentityRow(3, "Instant Crush - 2013 Remaster", "Daft Punk"),
            SongIdentityRow(4, "Unrelated", "Someone"),
        )
        val tracks = listOf(
            LastFmTrackIdentityRow("a", "Get Lucky", "Daft Punk"),
            LastFmTrackIdentityRow("b", "Instant Crush", "Daft Punk feat. Julian Casablancas"),
            LastFmTrackIdentityRow("c", "Missing", "Nobody"),
        )

        val matches = LastFmLibraryMatcher.match(songs, tracks)

        assertEquals(listOf(1L), matches["a"])
        assertEquals(listOf(3L), matches["b"])
        assertNull(matches["c"])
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
