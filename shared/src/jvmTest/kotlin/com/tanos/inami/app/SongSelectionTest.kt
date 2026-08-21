package com.tanos.inami.app

import com.tanos.inami.model.Song
import org.junit.Assert.assertEquals
import org.junit.Test

class SongSelectionTest {
    private val songs = (1L..5L).map { id ->
        Song(id, "Song $id", "Artist", "Album", 1_000, sourceUri = "file:///$id")
    }

    @Test
    fun `shift selection includes both endpoints in either direction`() {
        assertEquals(setOf(2L, 3L, 4L), selectionRangeIds(songs, 2L, 4L))
        assertEquals(setOf(2L, 3L, 4L), selectionRangeIds(songs, 4L, 2L))
    }

    @Test
    fun `missing anchor selects target only`() {
        assertEquals(setOf(3L), selectionRangeIds(songs, null, 3L))
    }
}
