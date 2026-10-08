package com.tanos.inami.data.impl

import com.tanos.inami.database.CrossSyncRemoteItemEntity
import com.tanos.inami.database.PlaylistEntity
import com.tanos.inami.model.Song
import org.junit.Assert.assertEquals
import org.junit.Test

class PlaylistSummaryTest {
    @Test
    fun `linked online tracks contribute count and artwork`() {
        val playlist = playlistSummary(
            entity = PlaylistEntity(id = 7, name = "Online", createdAtSec = 1),
            localTracks = emptyList(),
            onlineTracks = listOf(
                onlineTrack("one", "https://images.test/cover-one.jpg"),
                onlineTrack("two", "https://images.test/cover-two.jpg"),
            ),
        )

        assertEquals(2, playlist.trackCount)
        assertEquals(
            listOf("https://images.test/cover-one.jpg", "https://images.test/cover-two.jpg"),
            playlist.artworkUris,
        )
    }

    @Test
    fun `resolved and pending rows count alongside local songs`() {
        val playlist = playlistSummary(
            entity = PlaylistEntity(id = 7, name = "Imported", createdAtSec = 1),
            localTracks = List(3) { song(it.toLong()) },
            onlineTracks = emptyList(),
            resolvedCount = 3,
            pendingCount = 1,
        )

        assertEquals(7, playlist.trackCount)
    }

    @Test
    fun `hidden linked online rows are not counted`() {
        val playlist = playlistSummary(
            entity = PlaylistEntity(id = 7, name = "Linked", createdAtSec = 1),
            localTracks = listOf(song(1)),
            onlineTracks = listOf(onlineTrack("one", "https://images.test/cover-one.jpg")),
            onlineVisible = false,
        )

        assertEquals(1, playlist.trackCount)
    }

    private fun song(id: Long) = Song(id = id, title = "Song $id", artist = "Artist", album = "", durationMs = 1_000, sourceUri = "content://media/$id")

    private fun onlineTrack(id: String, thumbnailUrl: String) = CrossSyncRemoteItemEntity(
        provider = "YOUTUBE_MUSIC",
        remotePlaylistId = "playlist",
        remoteTrackId = id,
        position = 0,
        addedAtSec = 1,
        sourceUrl = "https://music.youtube.com/watch?v=$id",
        title = id,
        artist = "Artist",
        durationMs = 1_000,
        thumbnailUrl = thumbnailUrl,
    )
}
