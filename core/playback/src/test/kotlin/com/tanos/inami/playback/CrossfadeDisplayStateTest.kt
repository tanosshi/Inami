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

    @Test
    fun `incoming song keeps its clock while the overlap player plays it`() {
        val target = target("incoming")
        assertEquals(
            target,
            resolveDisplayedCrossfadeTarget(target, currentIndex = 0, currentMediaId = "outgoing", mediaIds = mediaIds),
        )
    }

    @Test
    fun `incoming song keeps its clock after the primary adopts it`() {
        val target = target("incoming")
        assertEquals(
            target,
            resolveDisplayedCrossfadeTarget(target, currentIndex = 1, currentMediaId = "incoming", mediaIds = mediaIds),
        )
    }

    @Test
    fun `fade target dropped from the queue falls back to the player clock`() {
        val target = target("incoming")
        val remaining = listOf("outgoing", "later")
        assertEquals(
            null,
            resolveDisplayedCrossfadeTarget(target, currentIndex = 0, currentMediaId = "outgoing", mediaIds = remaining),
        )
    }

    @Test
    fun `no fade target uses the player clock`() {
        assertEquals(
            null,
            resolveDisplayedCrossfadeTarget(null, currentIndex = 1, currentMediaId = "incoming", mediaIds = mediaIds),
        )
    }

    private fun target(mediaId: String) = CrossfadeTarget(
        mediaId = mediaId,
        positionMs = 2_000L,
        sampledAtElapsedRealtimeMs = 1_000L,
        durationMs = 200_000L,
    )
}
