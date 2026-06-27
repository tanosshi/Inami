package com.tanos.inami.data.impl

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MusicSearchTest {
    @Test
    fun `query terms can match across artist and title`() {
        assertTrue(matchesSongQuery("Hello", "Ichiko", "Boom", "Ichiko hello"))
    }

    @Test
    fun `query terms can be in any order and use extra whitespace`() {
        assertTrue(matchesSongQuery("Hello", "Ichiko", "Boom", "  boom   HELLO ichiko "))
    }

    @Test
    fun `every query term must match`() {
        assertFalse(matchesSongQuery("Hello", "Ichiko", "Boom", "Ichiko goodbye"))
    }
}
