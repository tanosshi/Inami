package com.tanos.inami.feature.library.home

import com.tanos.inami.model.Playlist
import org.junit.Assert.assertEquals
import org.junit.Test

class QuickPlaylistOrderTest {

    private fun playlist(id: Long, name: String) = Playlist(id = id, name = name, createdAtSec = 0)

    @Test
    fun `most opened playlists come first, ties go to the most recently opened`() {
        val playlists = listOf(playlist(1, "A"), playlist(2, "B"), playlist(3, "C"), playlist(4, "D"))
        val opens = mapOf(3L to (5 to 100L), 2L to (5 to 200L), 4L to (1 to 50L))
        assertEquals(listOf(2L, 3L, 4L, 1L), mostOpenedFirst(playlists, opens).map { it.id })
    }

    @Test
    fun `never opened playlists keep their order`() {
        val playlists = listOf(playlist(1, "A"), playlist(2, "B"), playlist(3, "C"))
        assertEquals(listOf(1L, 2L, 3L), mostOpenedFirst(playlists, emptyMap()).map { it.id })
    }
}
