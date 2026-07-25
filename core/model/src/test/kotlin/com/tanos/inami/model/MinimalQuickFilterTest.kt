package com.tanos.inami.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class MinimalQuickFilterTest {

    @Test
    fun `release suffix filtering is case insensitive and reversible`() {
        val song = Song(
            id = 1,
            title = "Bloom - Single",
            artist = "Ichiko Aoba",
            album = "Bloom - EP",
            durationMs = 1,
            sourceUri = "file:///bloom",
        )

        assertEquals("Bloom", song.applyMinimalQuickFilter(true)?.title)
        assertEquals("Bloom", song.applyMinimalQuickFilter(true)?.album)
        assertEquals("Bloom - Single", song.applyMinimalQuickFilter(false)?.title)
    }

    @Test
    fun `unknown artist entries are hidden only while enabled`() {
        val artist = Artist(id = 4, name = "<UNKNOWN>")

        assertNull(artist.applyMinimalQuickFilter(true))
        assertEquals(artist, artist.applyMinimalQuickFilter(false))
    }

    @Test
    fun `non release hyphenated names remain unchanged`() {
        assertEquals("A-B", "A-B".withoutReleaseSuffix())
        assertEquals("Live - Berlin", "Live - Berlin".withoutReleaseSuffix())
    }
}
