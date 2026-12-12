package com.tanos.inami.model

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SearchSpellingTest {

    @Test
    fun `one-letter slips in long words match`() {
        assertTrue(searchWordsMatch("imposter", "impostor"))
        assertTrue(searchWordsMatch("syndrom", "syndrome"))
        assertTrue(searchWordsMatch("brightside", "brightsides"))
        assertTrue(searchPhrasesMatch(listOf("imposter", "syndrome"), listOf("impostor", "syndrome")))
    }

    @Test
    fun `short words and different words do not`() {
        assertFalse(searchWordsMatch("lover", "loser"))
        assertFalse(searchWordsMatch("imposter", "impostors2"))
        assertFalse(searchWordsMatch("kingdom", "wingdom"))
        assertFalse(searchWordsMatch("syndrome", "palindrome"))
        assertFalse(searchPhrasesMatch(listOf("imposter", "syndrome"), listOf("impostor")))
    }
}
