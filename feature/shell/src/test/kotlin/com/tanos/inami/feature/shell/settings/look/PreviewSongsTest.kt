package com.tanos.inami.feature.shell.settings.look

import com.tanos.inami.model.Song
import org.junit.Assert.assertEquals
import org.junit.Test

class PreviewSongsTest {
    private fun song(id: Long, cover: String?) =
        Song(id = id, title = "$id", artist = "", album = "", durationMs = 1L, artworkUri = cover, sourceUri = "")

    @Test
    fun `the preview shows three different covers, the playing song first`() {
        val recent = listOf(song(1, "a"), song(2, "a"), song(3, null), song(4, "b"), song(5, "c"), song(6, "d"))
        assertEquals(listOf(9L, 1L, 4L), previewSongs(song(9, "z"), recent).map { it.id })
        assertEquals(listOf(4L, 1L, 5L), previewSongs(song(4, "b"), recent).map { it.id })
        assertEquals(listOf(1L, 4L, 5L), previewSongs(null, recent).map { it.id })
    }

    @Test
    fun `songs without covers leave the preview to its placeholders`() {
        assertEquals(emptyList<Long>(), previewSongs(null, listOf(song(1, null))).map { it.id })
        assertEquals(listOf(7L), previewSongs(song(7, null), listOf(song(1, null))).map { it.id })
    }
}
