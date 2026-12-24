package com.tanos.inami.feature.library.playlist

import com.tanos.inami.model.PlaylistSort
import com.tanos.inami.model.PlaylistSortField
import com.tanos.inami.model.RemoteTrack
import com.tanos.inami.model.Song
import com.tanos.inami.model.StreamSource
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PlaylistOrderTest {
    private val rows = listOf(
        PlaylistDisplayRow.Local(0, Song(1, "beta", "Zed", "", 200_000, sourceUri = "")),
        PlaylistDisplayRow.Online(track("a", "Alpha", null, 100_000)),
        PlaylistDisplayRow.Local(1, Song(2, "Gamma", "amy", "Record", 0, sourceUri = "")),
        PlaylistDisplayRow.Online(track("b", "BETA", "Amy", 300_000)),
    )

    @Test
    fun `the playlist's own order is left alone`() {
        assertNull(rows.sortedForPlaylist(PlaylistSort()) { it.facts() })
        assertEquals(listOf(3, 2, 1, 0), order(PlaylistSort(descending = true)))
    }

    @Test
    fun `files and online songs sort together and ties keep their place both ways`() {
        assertEquals(listOf(1, 0, 3, 2), order(PlaylistSort(PlaylistSortField.TITLE)))
        assertEquals(listOf(2, 0, 3, 1), order(PlaylistSort(PlaylistSortField.TITLE, descending = true)))
    }

    @Test
    fun `songs without the value stay last both ways`() {
        assertEquals(listOf(2, 3, 0, 1), order(PlaylistSort(PlaylistSortField.ARTIST)))
        assertEquals(listOf(0, 2, 3, 1), order(PlaylistSort(PlaylistSortField.ARTIST, descending = true)))
        assertEquals(listOf(1, 0, 3, 2), order(PlaylistSort(PlaylistSortField.DURATION)))
        assertEquals(listOf(3, 0, 1, 2), order(PlaylistSort(PlaylistSortField.DURATION, descending = true)))
    }

    private fun order(sort: PlaylistSort): List<Int> =
        rows.sortedForPlaylist(sort) { it.facts() }.orEmpty().map(rows::indexOf)

    private fun track(id: String, title: String, artist: String?, durationMs: Long) = RemoteTrack(
        sourceId = id,
        sourceUrl = id,
        title = title,
        artist = artist,
        durationMs = durationMs,
        thumbnailUrl = null,
        backend = StreamSource.NEWPIPE,
    )
}
