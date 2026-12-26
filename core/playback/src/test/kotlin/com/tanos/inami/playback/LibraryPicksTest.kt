package com.tanos.inami.playback

import com.tanos.inami.model.Song
import com.tanos.inami.playback.controller.pickLibrarySongs
import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LibraryPicksTest {
    private fun song(id: Long, artist: String) = Song(id, "Song $id", artist, "Album", 200_000, sourceUri = "content://$id")

    @Test
    fun `never repeats what was heard and mixes artists`() {
        val library = (1L..20L).map { song(it, if (it <= 10) "One" else "Artist $it") }

        val picks = pickLibrarySongs(library, heard = library.take(3), limit = 8, random = Random(1))

        assertEquals(8, picks.map(Song::id).toSet().size)
        assertTrue(picks.none { it.id <= 3 })
        assertTrue(picks.count { it.artist == "One" } <= 2)
    }

    @Test
    fun `a library with one artist still fills up`() {
        val library = (1L..6L).map { song(it, "One") }

        assertEquals(5, pickLibrarySongs(library, heard = library.take(1), limit = 10).size)
        assertTrue(pickLibrarySongs(emptyList(), library, limit = 10).isEmpty())
    }
}
