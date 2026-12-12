package com.tanos.inami.provider.youtube.data.internal

import com.tanos.inami.data.internal.SoulseekMatching
import com.tanos.inami.data.internal.SoulseekTrackInfo
import com.tanos.inami.data.metadata.CoverMatch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TrackNamerAcceptanceTest {

    private val labelUpload = SoulseekTrackInfo(artist = "HYBE LABELS", title = "LE SSERAFIM (르세라핌) 'CRAZY' OFFICIAL MV", album = null)

    @Test
    fun `the performing group renames a label upload`() {
        assertTrue(TrackNamer.accepts(labelUpload, 170, match("CRAZY", "LE SSERAFIM", 164_554)))
    }

    @Test
    fun `a music video may run longer than the song but not shorter`() {
        assertTrue(TrackNamer.accepts(labelUpload, 232, match("CRAZY", "LE SSERAFIM", 164_554)))
        assertFalse(TrackNamer.accepts(labelUpload, 120, match("CRAZY", "LE SSERAFIM", 164_554)))
    }

    @Test
    fun `a trimmed re-upload with a lowercase credit is renamed by the catalog`() {
        val upload = SoulseekTrackInfo(artist = "le sserafim illit katseye", title = "iconic by mistake", album = null)
        assertTrue(TrackNamer.accepts(upload, 166, match("ICONIC BY MISTAKE", "LE SSERAFIM, ILLIT, KATSEYE", 177_982)))
    }

    @Test
    fun `other versions and other artists never rename`() {
        assertFalse(TrackNamer.accepts(labelUpload, 170, match("CRAZY (Japanese ver.)", "LE SSERAFIM", 168_000)))
        assertFalse(TrackNamer.accepts(labelUpload, 170, match("Crazy", "Gnarls Barkley", 178_000)))
        assertFalse(TrackNamer.accepts(labelUpload, 170, match("CRAZY IN LOVE", "LE SSERAFIM", 168_000)))
    }

    @Test
    fun `featured credits from the catalog are kept`() {
        val upload = SoulseekTrackInfo(artist = "LE SSERAFIM", title = "CRAZY", album = null)
        assertTrue(TrackNamer.accepts(upload, 168, match("CRAZY", "LE SSERAFIM & PinkPantheress", 168_000)))
    }

    @Test
    fun `spotify dash versions are bracketed so a later split keeps the artist`() {
        assertEquals("Decaying Silo (V3)", bracketVersionSuffix("Decaying Silo - V3"))
        assertEquals("Yesterday (Remastered 2009)", bracketVersionSuffix("Yesterday - Remastered 2009"))
        assertEquals("ICONIC BY MISTAKE", bracketVersionSuffix("ICONIC BY MISTAKE"))
        assertEquals("advelux", SoulseekMatching.normalizeArtistTitle("advelux", "Decaying Silo (V3)").first)
    }

    @Test
    fun `versioned names show the dash spelling last fm counts`() {
        assertEquals("Cupid - Twin Version", lastFmDashed("Cupid (Twin Version)"))
        assertEquals("Starry Night - Orchestra Version", lastFmDashed("Starry Night (Orchestra Version)"))
        assertEquals(null, lastFmDashed("CRAZY (feat. PinkPantheress)"))
        assertEquals(null, lastFmDashed("shadowgraph (From \"Boogiepop and Others\")"))
        assertEquals(null, lastFmDashed("Cupid (Twin Version) (Sped up)"))
        assertEquals(null, lastFmDashed("Cupid"))
    }

    @Test
    fun `a bracketed version gets its own catalog answer`() {
        fun key(title: String) = SearchNaming.keyOf(SoulseekTrackInfo(artist = "FIFTY FIFTY", title = title, album = null))
        assertFalse(key("Cupid") == key("Cupid (Twin Version)"))
        assertEquals(key("Cupid"), key("Cupid [Official MV]"))
        assertFalse(key("サマースクール") == key("素描"))
    }

    @Test
    fun `a label upload takes the catalog act when title and length agree`() {
        val upload = SoulseekTrackInfo(artist = "Milan Records USA", title = "KOMM, SUSSER TOD M-10 Director's Edit Version", album = null)
        val spotify = match(bracketVersionSuffix("KOMM, SUSSER TOD - M-10 Director's Edit Version"), "ARIANNE", 467_000)
        assertTrue(TrackNamer.accepts(upload, 473, spotify))
        assertFalse(TrackNamer.accepts(upload, 300, spotify))
        val fan = SoulseekTrackInfo(artist = "Some Fan", title = "KOMM, SUSSER TOD M-10 Director's Edit Version", album = null)
        assertFalse(TrackNamer.accepts(fan, 473, spotify))
    }

    @Test
    fun `a misspelt upload takes the catalog spelling but never a shorter song or act`() {
        val upload = SoulseekTrackInfo(artist = "Sidney Gish", title = "Imposter Syndrome", album = null)
        assertTrue(TrackNamer.accepts(upload, 294, match("Impostor Syndrome", "Sidney Gish", 294_260)))
        assertFalse(TrackNamer.accepts(upload, 294, match("Imposter", "Sidney", 219_200)))
        assertFalse(TrackNamer.accepts(upload, 294, match("Imposter", "Sidney Gish", 290_000)))
    }

    @Test
    fun `packaging words in a label title do not block the rename`() {
        val upload = SoulseekTrackInfo(artist = "HYBE LABELS", title = "LE SSERAFIM 'ICONIC BY MISTAKE' Dance Practice MIRRORED", album = null)
        assertTrue(TrackNamer.accepts(upload, 180, match("ICONIC BY MISTAKE", "LE SSERAFIM, ILLIT, KATSEYE", 177_982)))
    }

    private fun match(title: String, artist: String, durationMs: Long) =
        CoverMatch(artist = artist, title = title, album = null, artworkUrl = null, durationMs = durationMs)
}
