package com.tanos.inami.common

import com.tanos.inami.model.StreamSource
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OwnLibraryRowsTest {
    @Test
    fun `a big server gets an id of its own for every song`() {
        val ids = (1..100_000).map { LibraryStreams.ownIdOf(MusicServerUris.song("srv", "song-$it")) }
        assertEquals(ids.size, ids.toSet().size)
        assertTrue(ids.all(LibraryStreams::isLibraryId))
        assertFalse(LibraryStreams.idOf("artist|title") in ids)
    }

    @Test
    fun `the range of one server holds its rows and nobody else's`() {
        val (low, high) = LibraryStreams.ownRange(MusicServerUris.song("srv", ""))
        fun holds(uri: String) = uri >= low && uri < high
        fun row(address: String) = LibraryStreams.uriOf(StreamSource.SERVER, address)
        assertTrue(holds(row(MusicServerUris.song("srv", "zz~/ü"))))
        assertFalse(holds(row(MusicServerUris.song("srv2", "1"))))
        assertFalse(holds(row("http://100.100.100.100:8080/tailnet/pc/music/a.mp3")))
        assertFalse(LibraryStreams.isOwn(LibraryStreams.uriOf(StreamSource.NEWPIPE, "https://youtu.be/x")))
    }
}
