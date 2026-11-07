package com.tanos.inami.feature.shell

import com.tanos.inami.model.Song
import org.junit.Assert.assertEquals
import org.junit.Test

class CollectionPageSongsTest {

    private fun song(id: Long, artist: String, album: String = "Album") =
        Song(id = id, title = "Song $id", artist = artist, album = album, durationMs = 180_000, sourceUri = "content://$id")

    @Test
    fun multiArtistCreditOpensItsLeadArtistsSongs() {
        val tracks = listOf(song(1, "Name, name"), song(2, "Name"))
        assertEquals(tracks, artistPageSongs(tracks, "Name, name", grouped = false))
        assertEquals(tracks, artistPageSongs(tracks, "Name", grouped = false))
    }

    @Test
    fun strayTracksAreNarrowedButAPageIsNeverEmptied() {
        val tracks = listOf(song(1, "Name"), song(2, "Someone else"))
        assertEquals(listOf(tracks[0]), artistPageSongs(tracks, "Name", grouped = false))
        assertEquals(tracks, artistPageSongs(tracks, "Different spelling", grouped = false))
        assertEquals(tracks, artistPageSongs(tracks, null, grouped = false))
    }

    @Test
    fun albumNamesCompareWithoutReleaseSuffixes() {
        val tracks = listOf(song(1, "A", album = "Night - EP"), song(2, "A", album = "night"))
        assertEquals(tracks, albumPageSongs(tracks, "Night"))
        assertEquals(tracks, albumPageSongs(tracks, "Night - EP"))
    }

    @Test
    fun albumPageKeepsItsTracksWhenTheNameIsUnknownOrDiffers() {
        val tracks = listOf(song(1, "A", album = "Night"))
        assertEquals(tracks, albumPageSongs(tracks, null))
        assertEquals(tracks, albumPageSongs(tracks, "Day"))
    }
}
