package com.tanos.inami.data.impl

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TrueSongMatcherTest {
    @Test
    fun `duration accepts a five percent source difference`() {
        assertTrue(TrueSongMatcher.durationsMatch(180_000L, 188_000L))
    }

    @Test
    fun `duration rejects a shortened or extended file`() {
        assertFalse(TrueSongMatcher.durationsMatch(150_000L, 180_000L))
        assertFalse(TrueSongMatcher.durationsMatch(220_000L, 180_000L))
    }

    @Test
    fun `invalid durations cannot verify a song`() {
        assertFalse(TrueSongMatcher.durationsMatch(0L, 180_000L))
    }
}
