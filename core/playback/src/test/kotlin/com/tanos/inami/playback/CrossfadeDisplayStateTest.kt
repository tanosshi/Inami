package com.tanos.inami.playback

import org.junit.Assert.assertEquals
import org.junit.Test

class CrossfadeDisplayStateTest {
    private val mediaIds = listOf("outgoing", "incoming", "later")

    @Test
    fun `incoming song is displayed while crossfading`() {
        assertEquals(1, resolveDisplayedMediaItemIndex(0, mediaIds, "incoming"))
    }

    @Test
    fun `current song remains displayed outside a crossfade`() {
        assertEquals(0, resolveDisplayedMediaItemIndex(0, mediaIds, null))
    }

    @Test
    fun `unknown crossfade target falls back to current song`() {
        assertEquals(0, resolveDisplayedMediaItemIndex(0, mediaIds, "missing"))
    }
}
