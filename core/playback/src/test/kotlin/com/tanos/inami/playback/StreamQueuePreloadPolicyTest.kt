package com.tanos.inami.playback

import org.junit.Assert.assertEquals
import org.junit.Test

class StreamQueuePreloadPolicyTest {
    @Test
    fun `preloads next two consecutive online items`() {
        assertEquals(
            listOf(2, 3),
            streamPreloadIndices(
                currentIndex = 1,
                streamItems = listOf(false, true, true, true, true),
            ),
        )
    }

    @Test
    fun `stops before local queue item`() {
        assertEquals(
            listOf(1),
            streamPreloadIndices(
                currentIndex = 0,
                streamItems = listOf(true, true, false, true),
            ),
        )
    }

    @Test
    fun `does not preload when next item is local`() {
        assertEquals(
            emptyList<Int>(),
            streamPreloadIndices(
                currentIndex = 0,
                streamItems = listOf(true, false, true),
            ),
        )
    }
}
