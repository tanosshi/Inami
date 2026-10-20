package com.tanos.inami.data.internal

import org.junit.Assert.assertEquals
import org.junit.Test

class ArtistSpreadTest {

    private fun spread(vararg songs: Pair<String, String?>, max: Int = 2, limit: Int = 10) =
        spreadByArtist(songs.toList(), { it.second }, max, limit).map { it.first }

    @Test
    fun `one artist never takes over the list`() {
        val ranked = arrayOf("a1" to "A", "a2" to "A", "a3" to "A", "a4" to "A", "b1" to "B", "c1" to "C")
        assertEquals(listOf("a1", "b1", "a2", "c1"), spread(*ranked))
    }

    @Test
    fun `neighbours from the same artist are pulled apart when another can go between`() {
        val ranked = arrayOf("a1" to "A", "a2" to "A", "b1" to "B", "b2" to "B")
        assertEquals(listOf("a1", "b1", "a2", "b2"), spread(*ranked))
    }

    @Test
    fun `unknown artists are not capped and the limit applies after the cap`() {
        val ranked = arrayOf("x1" to null, "x2" to null, "x3" to null, "a1" to "A", "a2" to "A", "a3" to "A")
        assertEquals(listOf("x1", "x2", "x3", "a1"), spread(*ranked, limit = 4))
    }
}
