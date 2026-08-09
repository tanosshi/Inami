package com.tanos.inami.playback

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RecycledQueueTransitionTest {
    @Test
    fun `recycled current song advances to next traversal item`() {
        val result = planRecycledQueueTransition(
            queueLocalSongIds = listOf(1L, 2L, 3L),
            currentIndex = 1,
            forwardTraversal = listOf(2),
            recycledSongIds = setOf(2L),
        )

        assertEquals(2, result.nextIndex)
        assertEquals(listOf(1), result.removalIndicesDescending)
        assertFalse(result.clearPlayback)
    }

    @Test
    fun `recycled traversal items are skipped when choosing next`() {
        val result = planRecycledQueueTransition(
            queueLocalSongIds = listOf(1L, 2L, 3L, 4L),
            currentIndex = 1,
            forwardTraversal = listOf(2, 3),
            recycledSongIds = setOf(2L, 3L),
        )

        assertEquals(3, result.nextIndex)
        assertEquals(listOf(2, 1), result.removalIndicesDescending)
        assertFalse(result.clearPlayback)
    }

    @Test
    fun `recycled final song clears playback instead of returning to previous`() {
        val result = planRecycledQueueTransition(
            queueLocalSongIds = listOf(1L, 2L),
            currentIndex = 1,
            forwardTraversal = emptyList(),
            recycledSongIds = setOf(2L),
        )

        assertNull(result.nextIndex)
        assertTrue(result.clearPlayback)
    }

    @Test
    fun `recycling inactive queue songs only removes those items`() {
        val result = planRecycledQueueTransition(
            queueLocalSongIds = listOf(1L, 2L, 3L),
            currentIndex = 0,
            forwardTraversal = listOf(1, 2),
            recycledSongIds = setOf(3L),
        )

        assertNull(result.nextIndex)
        assertEquals(listOf(2), result.removalIndicesDescending)
        assertFalse(result.clearPlayback)
    }
}
