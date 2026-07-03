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
    fun `later replace surfaces songs dropped from the remote playlist`() {
        val removed = removedLinkedMembers(
            existing = listOf(1L, 2L, 3L),
            matchedSongIds = listOf(1L, 3L),
            replaceExisting = true,
            firstSync = false,
        )

        assertEquals(listOf(2L), removed)
    }

    @Test
    fun `first sync and non-replacing sync never surface removals`() {
        assertEquals(
            emptyList<Long>(),
            removedLinkedMembers(listOf(1L, 2L), listOf(1L), replaceExisting = true, firstSync = true),
        )
        assertEquals(
            emptyList<Long>(),
            removedLinkedMembers(listOf(1L, 2L), listOf(1L), replaceExisting = false, firstSync = false),
        )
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
