package com.tanos.inami.feature.streaming.search

import com.tanos.inami.model.RemoteArtist
import com.tanos.inami.model.RemoteTrack
import com.tanos.inami.model.StreamSource
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SearchTopResultTest {

    @Test
    fun `tiny namesake artist loses the slot to the songs`() {
        val namesake = artist("Fallen Kingdom", fans = 47)
        val songs = listOf(song("Fallen Kingdom", "CaptainSparklez"))

        assertNull(topResultArtist("fallen kingdom", listOf(namesake), songs))
    }

    @Test
    fun `small namesake of a hit song loses even with a following`() {
        val namesake = artist("Blinding Lights", fans = 1_446)
        val songs = listOf(song("Blinding Lights", "The Weeknd"))

        assertNull(topResultArtist("blinding lights", listOf(namesake), songs))
    }

    @Test
    fun `a real artist keeps the slot for its name and while typing it`() {
        val radiohead = artist("Radiohead", fans = 4_140_878)
        val kanye = artist("Kanye West", fans = 4_575_591)
        val gustixa = artist("Gustixa", fans = 1_324)

        assertEquals(radiohead, topResultArtist("Radiohead", listOf(radiohead), listOf(song("Creep", "Radiohead"))))
        assertEquals(kanye, topResultArtist("kanye", listOf(kanye), emptyList()))
        assertEquals(gustixa, topResultArtist("gustixa", listOf(gustixa), listOf(song("Fallen Kingdom", "Gustixa"))))
    }

    @Test
    fun `an artist whose name the query does not lead with is not a top result`() {
        val coldplay = artist("Coldplay", fans = 18_504_736)

        assertNull(topResultArtist("viva la vida", listOf(coldplay), listOf(song("Viva La Vida", "Coldplay"))))
        assertNull(topResultArtist("coldplay viva la vida", listOf(coldplay), emptyList()))
    }

    @Test
    fun `library artists have no follower count and qualify on the name alone`() {
        val local = RemoteArtist(sourceId = "local:1", name = "Takiri")

        assertEquals(local, topResultArtist("takiri", listOf(local), emptyList()))
    }

    @Test
    fun `an artist Deezer barely knows qualifies when the songs credit it`() {
        val songs = listOf(song("WHAT A DAY", "7DASAI"), song("Instructional", "7DASAI"), song("IT HURTS", "7DASAI"))
        assertEquals("7DASAI", topResultArtist("7dasai", listOf(artist("7DASAI", 16)), songs)?.name)
        assertNull(topResultArtist("7das", listOf(artist("7DASAI", 16)), songs))
    }

    private fun artist(name: String, fans: Int) = RemoteArtist(sourceId = "deezer:$name", name = name, fans = fans)

    private fun song(title: String, artist: String) = RemoteTrack(
        sourceId = title,
        sourceUrl = "https://example.test/$title",
        title = title,
        artist = artist,
        backend = StreamSource.NEWPIPE,
    )
}
