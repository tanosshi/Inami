package com.tanos.inami.data.impl

import org.junit.Assert.assertEquals
import org.junit.Test

class RecyclingBinCutoffTest {

    @Test
    fun `cutoff subtracts the retention window in seconds`() {
        val now = 1_000_000L
        assertEquals(now - 3 * 86_400L, recyclingCutoffSec(now, 3))
        assertEquals(now - 86_400L, recyclingCutoffSec(now, 1))
        assertEquals(now - 7 * 86_400L, recyclingCutoffSec(now, 7))
    }

    @Test
    fun `zero retention expires everything up to now`() {
        val now = 5_000_000L
        assertEquals(now, recyclingCutoffSec(now, 0))
    }

    @Test
    fun `negative retention is clamped to zero`() {
        val now = 7_000_000L
        assertEquals(now, recyclingCutoffSec(now, -5))
    }
}
