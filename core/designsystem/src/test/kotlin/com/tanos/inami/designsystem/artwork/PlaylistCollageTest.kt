package com.tanos.inami.designsystem.artwork

import org.junit.Assert.assertEquals
import org.junit.Test

class PlaylistCollageTest {
    private val covers = listOf(
        "https://img.test/a.jpg?x=1&y=2",
        "content://media/external/audio/albumart/7",
        "https://img.test/c.jpg",
        "https://img.test/d.jpg",
    )

    @Test
    fun `four distinct covers make a grid that round-trips its tiles`() {
        val model = PlaylistCollage.model(null, covers + covers.first())
        assertEquals(covers, PlaylistCollage.decode(model!!))
    }

    @Test
    fun `fewer than four distinct covers fall back to the first`() {
        assertEquals(covers[0], PlaylistCollage.model(null, listOf(covers[0], covers[0], covers[1], null)))
    }

    @Test
    fun `a cover of its own always wins`() {
        assertEquals("content://picked", PlaylistCollage.model("content://picked", covers))
    }

    @Test
    fun `plain urls are not collages`() {
        assertEquals(null, PlaylistCollage.decode("https://img.test/a.jpg"))
    }
}
