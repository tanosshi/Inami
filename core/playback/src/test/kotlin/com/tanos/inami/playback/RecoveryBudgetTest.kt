package com.tanos.inami.playback

import com.tanos.inami.playback.controller.RecoveryBudget
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RecoveryBudgetTest {
    private val budget = RecoveryBudget()

    private fun take(id: String = "a", limit: Int = 3, played: Long = 0L, now: Long) = budget.take(id, limit, played, now)

    @Test
    fun `a new address refused a moment later still leaves a try`() {
        assertTrue(take(now = 10_000))
        assertTrue(take(now = 11_400))
        assertTrue(take(now = 12_000))
        assertFalse(take(now = 60_000))
    }

    @Test
    fun `playing well for a while refills the budget`() {
        repeat(3) { take(now = 10_000) }
        assertFalse(take(played = 29_000, now = 50_000))
        assertTrue(take(played = 30_000, now = 51_000))
    }

    @Test
    fun `each song has its own budget`() {
        repeat(3) { take(now = 10_000) }
        assertTrue(take(id = "b", now = 10_100))
    }

    @Test
    fun `many tries in a row are spaced out`() {
        repeat(3) { assertTrue(take(limit = 12, now = 10_000)) }
        assertFalse(take(limit = 12, now = 11_000))
        assertTrue(take(limit = 12, now = 12_000))
    }
}
