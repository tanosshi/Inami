package com.tanos.inami.model

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LastFmKeyCheckTest {
    @Test
    fun `only an answer about the key counts as a refusal`() {
        assertTrue(LastFmKeyCheck.InvalidKey.refusesKey)
        assertTrue(LastFmKeyCheck.Suspended.refusesKey)
        listOf(9, 11, 28).forEach { code -> assertTrue("$code", LastFmKeyCheck.Failed("", apiCode = code).refusesKey) }
        assertTrue(LastFmKeyCheck.Failed("", httpCode = 403).refusesKey)
        listOf(8, 16, 29).forEach { code -> assertFalse("$code", LastFmKeyCheck.Failed("", apiCode = code).refusesKey) }
        assertFalse(LastFmKeyCheck.Failed("", httpCode = 503).refusesKey)
        assertFalse(LastFmKeyCheck.Unreachable.refusesKey)
        listOf(true, false).forEach { assertFalse(LastFmKeyCheck.Saved(scrobblesOnly = it).refusesKey) }
    }
}
