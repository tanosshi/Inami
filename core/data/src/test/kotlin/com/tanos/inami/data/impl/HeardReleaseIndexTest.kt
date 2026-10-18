package com.tanos.inami.data.impl

import com.tanos.inami.model.NewRelease
import com.tanos.inami.model.ReleaseType
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HeardReleaseIndexTest {

    @Test
    fun `a single counts as heard once its song was played under any credit`() {
        val index = HeardReleaseIndex().apply { add("Artist feat. Guest", "New Song (Radio Edit)", null) }

        assertTrue(index.covers(release("New Song", ReleaseType.SINGLE)))
        assertFalse(index.covers(release("Other Song", ReleaseType.SINGLE)))
    }

    @Test
    fun `an album needs two of its songs heard, so a pre-release single alone keeps it new`() {
        val index = HeardReleaseIndex().apply { add("Artist", "Lead Single", "The Album") }
        val album = release("The Album", ReleaseType.ALBUM)

        assertFalse(index.covers(album))

        index.add("Artist", "Deep Cut", "The Album")
        assertTrue(index.covers(album))
    }

    @Test
    fun `a single scrobbled with itself as the album counts as heard`() {
        val index = HeardReleaseIndex().apply { add("Artist", "Single Title - Remastered", "Single Title") }

        assertTrue(index.covers(release("Single Title", ReleaseType.SINGLE)))
    }

    private fun release(title: String, type: ReleaseType) =
        NewRelease(artistName = "Artist", title = title, releaseDate = "2026-10-01", type = type, catalogId = 1L)
}
