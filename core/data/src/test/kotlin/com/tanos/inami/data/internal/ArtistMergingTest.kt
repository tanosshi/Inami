package com.tanos.inami.data.internal

import com.tanos.inami.model.Artist
import org.junit.Assert.assertEquals
import org.junit.Test

class ArtistMergingTest {

    @Test
    fun `case variants merge into the artist with the most songs`() {
        val merged = ArtistMerging.merge(listOf(Artist(1, "abc", trackCount = 2), Artist(2, "ABC", trackCount = 9)))

        assertEquals(1, merged.size)
        assertEquals(2L, merged.single().id)
        assertEquals(11, merged.single().trackCount)
        assertEquals(setOf(1L, 2L), merged.single().mergedIds.toSet())
    }

    @Test
    fun `featured and collaboration spellings fold into the lead artist`() {
        val merged = ArtistMerging.merge(
            listOf(
                Artist(1, "Artist Name", trackCount = 10),
                Artist(2, "Artist Name (feat. Other)", trackCount = 1),
                Artist(3, "artist name as x", trackCount = 1),
                Artist(4, "artist name, x", trackCount = 1),
            ),
        )

        assertEquals(listOf(1L), merged.map(Artist::id))
        assertEquals(listOf(1L, 2L, 3L, 4L), ArtistMerging.memberIds(3L, merged).sorted())
    }

    @Test
    fun `unrelated artists stay apart`() {
        val artists = listOf(Artist(1, "Adele"), Artist(2, "Adelaide"))

        assertEquals(artists, ArtistMerging.merge(artists))
    }
}
