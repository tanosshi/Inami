package com.tanos.inami.data.internal

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AutoPlaylistPlanTest {
    private fun ids(range: IntRange) = range.map(Int::toLong)

    private fun track(written: IntRange) = AutoPlaylistTrack(written = ids(written))

    private fun AutoPlaylistTrack.seen(current: List<Long>, inLibrary: Set<Long> = written.toSet()) =
        afterEdits(current, inLibrary, hasOnlineSongs = false)

    private fun written(plan: AutoPlaylistPlan) = plan as AutoPlaylistPlan.Write

    @Test
    fun `five songs make no playlist and six do`() {
        assertEquals(AutoPlaylistPlan.Drop, planAutoPlaylist(emptyList(), AutoPlaylistTrack(), ids(1..5), 40))
        assertEquals(ids(1..6), written(planAutoPlaylist(emptyList(), AutoPlaylistTrack(), ids(1..6), 40)).songIds)
    }

    @Test
    fun `an untouched playlist is replaced, and dropped when it gets too short`() {
        val seen = track(1..10).seen(ids(1..10))
        assertFalse(seen.edited)
        assertEquals(ids(5..12), written(planAutoPlaylist(ids(1..10), seen, ids(5..12), 40)).songIds)
        assertEquals(AutoPlaylistPlan.Drop, planAutoPlaylist(ids(1..10), seen, ids(5..9), 40))
    }

    @Test
    fun `a playlist the user cut short stays and still gets new songs`() {
        val current = ids(1..3)
        val seen = track(1..10).seen(current)
        assertTrue(seen.edited)
        assertEquals(current, written(planAutoPlaylist(current, seen, emptyList(), 40)).songIds)

        val next = written(planAutoPlaylist(current, seen, ids(1..12), 40))
        assertEquals(listOf(1L, 2L, 3L, 11L, 12L), next.songIds)
        assertTrue(next.track.seen(next.songIds).edited)
        assertEquals(ids(4..10).toSet(), next.track.removed)
    }

    @Test
    fun `songs that left the library are not an edit`() {
        val seen = track(1..10).seen(ids(1..4), inLibrary = emptySet())
        assertFalse(seen.edited)
        assertEquals(AutoPlaylistPlan.Drop, planAutoPlaylist(ids(1..4), seen, ids(1..4), 40))
    }

    @Test
    fun `the order, additions and re-added songs of the user are kept`() {
        val reordered = ids(1..8).reversed()
        assertEquals(reordered + 9L, written(planAutoPlaylist(reordered, track(1..8).seen(reordered), ids(1..9), 40)).songIds)

        val readded = AutoPlaylistTrack(ids(1..6), removed = setOf(7L), edited = true).seen(ids(1..7))
        assertTrue(readded.removed.isEmpty())
    }

    @Test
    fun `a full edited playlist makes room with old picks, never with songs the user added`() {
        val current = listOf(100L) + ids(1..9)
        val next = written(planAutoPlaylist(current, track(1..9).seen(current), ids(5..12), 10))
        assertEquals(listOf(100L) + ids(4..12), next.songIds)
    }

    @Test
    fun `left out artists leave an edited playlist but not what the user added`() {
        val current = ids(1..6) + 100L
        val next = written(planAutoPlaylist(current, track(1..6).seen(current), emptyList(), 40) { it == 2L || it == 100L })
        assertEquals(listOf(1L, 3L, 4L, 5L, 6L, 100L), next.songIds)
    }
}
