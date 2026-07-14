package com.tanos.inami.data.impl

import com.tanos.inami.database.CrossSyncRemoteItemEntity
import com.tanos.inami.database.PlaylistEntity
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
