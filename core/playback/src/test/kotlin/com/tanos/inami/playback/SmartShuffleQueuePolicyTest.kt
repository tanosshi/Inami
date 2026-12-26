package com.tanos.inami.playback

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SmartShuffleQueuePolicyTest {
    @Test
    fun `duplicate media ids receive stable occurrence ids`() {
        val snapshots = SmartShuffleQueuePolicy.snapshots(listOf("7", "7", "8"))

        assertEquals(listOf("7#0", "7#1", "8#0"), snapshots.map { it.stableId })
    }

    @Test
    fun `play next insertion is pinned but append is not`() {
        val old = SmartShuffleQueuePolicy.snapshots(listOf("a", "b", "c"))
        val updated = SmartShuffleQueuePolicy.snapshots(listOf("a", "b", "next", "c", "tail"))

        val mutation = SmartShuffleQueuePolicy.detectMutation(old, updated, "b#0")

        assertEquals(listOf("next#0"), mutation.playNextStableIds)
        assertNull(mutation.movedStableId)
        assertFalse(mutation.replacedQueue)
    }

    @Test
    fun `single manual reorder identifies moved item`() {
        val old = SmartShuffleQueuePolicy.snapshots(listOf("a", "b", "c", "d"))
        val updated = SmartShuffleQueuePolicy.snapshots(listOf("a", "d", "b", "c"))

        val mutation = SmartShuffleQueuePolicy.detectMutation(old, updated, "a#0")

        assertEquals("d#0", mutation.movedStableId)
    }

    @Test
    fun `ordinary shuffle preserves played current and pinned prefix`() {
        val first = SmartShuffleQueuePolicy.randomOrder(
            size = 8,
            playedIndices = listOf(3, 1),
            currentIndex = 5,
            pinnedIndices = listOf(7),
            seed = 42L,
        )
        val second = SmartShuffleQueuePolicy.randomOrder(8, listOf(3, 1), 5, listOf(7), 42L)

        assertEquals(listOf(3, 1, 5, 7), first.take(4))
        assertTrue(first.contentEquals(second))
        assertTrue(SmartShuffleQueuePolicy.isPermutation(first, 8))
    }

    @Test
    fun `pinned order keeps immediate next without randomizing remainder`() {
        val order = SmartShuffleQueuePolicy.pinnedOrder(6, listOf(2), 4, listOf(1), plannedOrder = null)

        assertEquals(listOf(2, 4, 1, 0, 3, 5), order.toList())
    }

    @Test
    fun `scheduling a pick keeps the planned order a permutation`() {
        val mediaIds = listOf("a", "b", "c", "d", "e")
        val order = intArrayOf(0, 3, 1, 4, 2)

        val scheduled = SmartShuffleQueuePolicy.withScheduledPicks(
            order = order,
            currentIndex = 0,
            mediaIds = mediaIds,
            anchorsByPick = mapOf("d" to "a"),
        )

        assertTrue(SmartShuffleQueuePolicy.isPermutation(scheduled, mediaIds.size))
        assertEquals(listOf(0, 3, 1, 4, 2), scheduled.toList())
    }

    @Test
    fun `scheduled picks land immediately after their anchor`() {
        val mediaIds = listOf("a", "b", "c", "d", "e")
        val order = intArrayOf(0, 3, 2, 4, 1)

        val scheduled = SmartShuffleQueuePolicy.withScheduledPicks(
            order = order,
            currentIndex = 0,
            mediaIds = mediaIds,
            anchorsByPick = linkedMapOf("d" to "a", "c" to "b"),
        )

        assertTrue(SmartShuffleQueuePolicy.isPermutation(scheduled, mediaIds.size))
        assertEquals(listOf(0, 3, 4, 1, 2), scheduled.toList())
    }

    @Test
    fun `pinned order leaves the planned queue behind the pinned song untouched`() {
        val planned = intArrayOf(0, 2, 4, 1, 5, 3)

        val order = SmartShuffleQueuePolicy.pinnedOrder(6, listOf(0), 2, listOf(3), plannedOrder = planned)

        assertEquals(listOf(0, 2, 3, 4, 1, 5), order.toList())
    }

    @Test
    fun `low overlap with replaced current starts new queue session`() {
        val old = SmartShuffleQueuePolicy.snapshots(listOf("a", "b", "c", "d"))
        val updated = SmartShuffleQueuePolicy.snapshots(listOf("x", "b", "y"))

        assertTrue(SmartShuffleQueuePolicy.detectMutation(old, updated, "a#0").replacedQueue)
    }

    @Test
    fun `disjoint replacement starts new queue session`() {
        val old = SmartShuffleQueuePolicy.snapshots(listOf("a", "b"))
        val updated = SmartShuffleQueuePolicy.snapshots(listOf("x", "y"))

        assertTrue(SmartShuffleQueuePolicy.detectMutation(old, updated, "a#0").replacedQueue)
    }

    @Test
    fun `restored traversal keeps played prefix and stable session seed`() {
        val snapshot = SmartShuffleQueuePolicy.snapshots(listOf("a", "b", "c", "d"))
        val order = intArrayOf(2, 0, 3, 1)

        assertEquals(
            listOf("c#0", "a#0"),
            SmartShuffleQueuePolicy.restoredPlayedStableIds(snapshot, order, currentQueueIndex = 3),
        )
        assertEquals(
            SmartShuffleQueuePolicy.restoredSessionSeed(snapshot, order),
            SmartShuffleQueuePolicy.restoredSessionSeed(snapshot, order.copyOf()),
        )
    }

    @Test
    fun `online picks play right behind their anchors and fall back to next when the anchor is gone`() {
        val mediaIds = listOf("a", "b", "c", "d", "pick1", "pick2", "pick3")
        // Planned: a(current) c pick2 b d pick1 pick3
        val order = intArrayOf(0, 2, 5, 1, 3, 4, 6)
        val anchors = linkedMapOf("pick1" to "c", "pick2" to "d", "pick3" to "missing")

        val scheduled = SmartShuffleQueuePolicy.withScheduledPicks(order, currentIndex = 0, mediaIds, anchors)

        assertEquals(listOf("a", "pick3", "c", "pick1", "b", "d", "pick2"), scheduled.map(mediaIds::get))
    }

    @Test
    fun `picks that already played keep their place`() {
        val mediaIds = listOf("a", "pick", "b")
        val order = intArrayOf(1, 0, 2)

        val scheduled = SmartShuffleQueuePolicy.withScheduledPicks(order, currentIndex = 0, mediaIds, mapOf("pick" to "b"))

        assertTrue(scheduled.contentEquals(order))
    }

    @Test
    fun `corrupt restored traversal is discarded`() {
        val snapshot = SmartShuffleQueuePolicy.snapshots(listOf("a", "b", "c"))

        assertTrue(
            SmartShuffleQueuePolicy.restoredPlayedStableIds(
                snapshot,
                traversalOrder = intArrayOf(0, 0, 2),
                currentQueueIndex = 2,
            ).isEmpty(),
        )
    }

    @Test
    fun `songs added while shuffling never end up behind the current one`() {
        val order = SmartShuffleQueuePolicy.withNewAhead(intArrayOf(4, 2, 0, 1, 3), currentIndex = 0) { it >= 3 }

        assertEquals(5, order.toSet().size)
        assertTrue(order.indexOf(4) > order.indexOf(0))
        assertTrue(order.indexOf(3) > order.indexOf(0))
        assertTrue(order.indexOf(2) < order.indexOf(0))
    }
}
