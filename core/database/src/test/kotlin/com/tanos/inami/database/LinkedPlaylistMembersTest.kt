package com.tanos.inami.database

import org.junit.Assert.assertEquals
import org.junit.Test

class LinkedPlaylistMembersTest {
    @Test
    fun `first online load stamps every playlist membership with now`() {
        val planned = planLinkedPlaylistMembers(
            playlistId = 7,
            existing = listOf(PlaylistSongEntity(7, 1, 0, addedAtSec = 10)),
            matchedSongIds = listOf(2, 3),
            replaceExisting = false,
            firstSync = true,
            syncedAtSec = 1_000,
        )

        assertEquals(listOf(1L, 2L, 3L), planned.map { it.songId })
        assertEquals(listOf(1_000L, 1_000L, 1_000L), planned.map { it.addedAtSec })
    }

    @Test
    fun `later loads preserve existing dates and stamp only new songs`() {
        val planned = planLinkedPlaylistMembers(
            playlistId = 7,
            existing = listOf(PlaylistSongEntity(7, 1, 0, addedAtSec = 10)),
            matchedSongIds = listOf(1, 2),
            replaceExisting = true,
            firstSync = false,
            syncedAtSec = 1_000,
        )

        assertEquals(listOf(10L, 1_000L), planned.map { it.addedAtSec })
    }

    @Test
    fun `remote entries all receive now on first load and preserve it later`() {
        val first = planRemotePlaylistItems(
            remotePlaylistId = "PL1",
            existing = emptyList(),
            incoming = listOf(remoteItem("a"), remoteItem("b")),
            firstLoad = true,
            loadedAtSec = 100,
        )
        val later = planRemotePlaylistItems(
            remotePlaylistId = "PL1",
            existing = first,
            incoming = listOf(remoteItem("a"), remoteItem("b"), remoteItem("c")),
            firstLoad = false,
            loadedAtSec = 200,
        )

        assertEquals(listOf(100L, 100L), first.map { it.addedAtSec })
        assertEquals(listOf(100L, 100L, 200L), later.map { it.addedAtSec })
    }

    @Test
    fun `only songs just sent survive a list that lacks them`() {
        val planned = planRemotePlaylistItems(
            remotePlaylistId = "PL1",
            existing = listOf(remoteItem("sent"), remoteItem("gone")),
            incoming = listOf(remoteItem("a"), remoteItem("dropped")),
            firstLoad = false,
            loadedAtSec = 200,
            removingIds = setOf("dropped"),
            justAddedIds = setOf("sent"),
        )

        assertEquals(listOf("a", "sent"), planned.map { it.remoteTrackId })
    }

    private fun remoteItem(id: String) = CrossSyncRemoteItemEntity(
        provider = "YOUTUBE_MUSIC",
        remotePlaylistId = "PL1",
        remoteTrackId = id,
        position = 0,
        addedAtSec = 0,
        sourceUrl = "https://music.youtube.com/watch?v=$id",
        title = id,
        artist = null,
        durationMs = 0,
        thumbnailUrl = null,
    )
}
