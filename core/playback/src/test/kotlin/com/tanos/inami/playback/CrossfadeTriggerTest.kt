package com.tanos.inami.playback

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CrossfadeTriggerTest {
    private val fadeDurationMs = 6_000L

    @Test
    fun `preloads before fade window and stops outside preload window`() {
        assertTrue(CrossfadeTrigger.shouldPreload(11_000L, fadeDurationMs))
        assertTrue(CrossfadeTrigger.shouldPreload(6_001L, fadeDurationMs))
        assertFalse(CrossfadeTrigger.shouldPreload(11_001L, fadeDurationMs))
    }

    @Test
    fun `does not start before fade window or before overlap is ready`() {
        assertFalse(canStart(remainingMs = 6_001L, ready = true))
        assertFalse(canStart(remainingMs = 6_000L, ready = false))
    }

    @Test
    fun `starts as soon as overlap player is ready`() {
        assertTrue(canStart(remainingMs = 6_000L, ready = true))
    }

    @Test
    fun `allows ready short track inside fade window`() {
        assertTrue(canStart(remainingMs = 400L, ready = true))
    }

    @Test
    fun `never starts after current track has ended`() {
        assertFalse(canStart(remainingMs = 0L, ready = true))
    }

    @Test
    fun `fade completes exactly at configured duration`() {
        assertTrue(CrossfadeTrigger.progress(5_999L, fadeDurationMs) < 1f)
        assertTrue(CrossfadeTrigger.progress(6_000L, fadeDurationMs) == 1f)
        assertTrue(CrossfadeTrigger.progress(7_000L, fadeDurationMs) == 1f)
    }

    private fun canStart(remainingMs: Long, ready: Boolean): Boolean =
        CrossfadeTrigger.canStart(
            remainingMs = remainingMs,
            fadeDurationMs = fadeDurationMs,
            overlapReady = ready,
        )
}
