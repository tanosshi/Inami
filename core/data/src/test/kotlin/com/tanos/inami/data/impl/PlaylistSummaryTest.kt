package com.tanos.inami.data.impl

import com.tanos.inami.database.CrossSyncRemoteItemEntity
import com.tanos.inami.database.PlaylistEntity
import com.tanos.inami.database.PlaylistMemberArtworkRow
import com.tanos.inami.model.artistSummary
import org.junit.Assert.assertEquals
import org.junit.Test

class PlaylistSummaryTest {
    @Test
    fun `linked online tracks contribute count and artwork`() {
        val playlist = playlistSummary(
            entity = PlaylistEntity(id = 7, name = "Online", createdAtSec = 1),
            localMembers = LocalPlaylistMembers.EMPTY,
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
            localMembers = LocalPlaylistMembers(count = 3, artworkUris = emptyList()),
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
            localMembers = LocalPlaylistMembers(count = 1, artworkUris = emptyList()),
            onlineTracks = listOf(onlineTrack("one", "https://images.test/cover-one.jpg")),
            onlineVisible = false,
        )

        assertEquals(1, playlist.trackCount)
    }

    @Test
    fun `member rows group into counts and the first distinct covers`() {
        val members = localPlaylistMembers(
            listOf(
                PlaylistMemberArtworkRow(1, "a"),
                PlaylistMemberArtworkRow(1, null),
                PlaylistMemberArtworkRow(1, "a"),
                PlaylistMemberArtworkRow(1, "b"),
                PlaylistMemberArtworkRow(1, "c"),
                PlaylistMemberArtworkRow(1, "d"),
                PlaylistMemberArtworkRow(1, "e"),
                PlaylistMemberArtworkRow(2, null),
            ),
        )

        assertEquals(LocalPlaylistMembers(7, listOf("a", "b", "c", "d")), members[1])
        assertEquals(LocalPlaylistMembers(1, emptyList()), members[2])
    }

    @Test
    fun `lead artists rank by frequency, keep playlist order on ties and skip featured and unknown names`() {
        val members = localPlaylistMembers(
            listOf(
                PlaylistMemberArtworkRow(1, null, "Rick Astley"),
                PlaylistMemberArtworkRow(1, null, "Ed Sheeran feat. Rick Astley"),
                PlaylistMemberArtworkRow(1, null, "Ed Sheeran"),
                PlaylistMemberArtworkRow(1, null, "Simon & Garfunkel"),
                PlaylistMemberArtworkRow(1, null, "Unknown Artist"),
                PlaylistMemberArtworkRow(1, null, "Rick Astley, Ed Sheeran"),
                PlaylistMemberArtworkRow(2, null, "Solo"),
            ),
        )

        assertEquals(listOf("Rick Astley", "Ed Sheeran"), members.getValue(1).leadArtists)
        assertEquals(3, members.getValue(1).artistCount)
        val playlist = playlistSummary(
            entity = PlaylistEntity(id = 1, name = "Mix", createdAtSec = 1),
            localMembers = members.getValue(1),
            onlineTracks = emptyList(),
        )
        assertEquals("Rick Astley, Ed Sheeran and more", playlist.artistSummary())
        assertEquals(listOf("Solo"), members.getValue(2).leadArtists)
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
