package com.tanos.inami.provider.soulseek.chat

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SoulseekCheckDetectorTest {

    @Test
    fun `finds the word an uploader asks for`() {
        assertEquals("banana", SoulseekCheckDetector.findWord("Hi! Please type banana to get access to my shares", transferPending = true))
        assertEquals("purple", SoulseekCheckDetector.findWord("reply with the word: purple", transferPending = true))
        assertEquals("ok123", SoulseekCheckDetector.findWord("Send \"ok123\" and I'll whitelist you", transferPending = true))
        assertEquals("hello", SoulseekCheckDetector.findWord("\"hello\" to unlock downloads", transferPending = true))
        assertEquals("human", SoulseekCheckDetector.findWord("human", transferPending = true))
    }

    @Test
    fun `ignores messages without a recent transfer`() {
        assertNull(SoulseekCheckDetector.findWord("Please type banana", transferPending = false))
    }

    @Test
    fun `never treats money, links or credentials as a check`() {
        assertNull(SoulseekCheckDetector.findWord("send your password to continue", transferPending = true))
        assertNull(SoulseekCheckDetector.findWord("type yes and pay $5 via paypal", transferPending = true))
        assertNull(SoulseekCheckDetector.findWord("reply ok then visit https://example.com", transferPending = true))
    }

    @Test
    fun `ordinary conversation is not a check`() {
        assertNull(SoulseekCheckDetector.findWord("thanks for sharing, great collection of jazz records", transferPending = true))
    }

    @Test
    fun `reads the verdict after an answer`() {
        assertEquals(CheckState.PASSED, SoulseekCheckDetector.outcome("You're whitelisted, enjoy"))
        assertEquals(CheckState.FAILED, SoulseekCheckDetector.outcome("Wrong word, try again"))
        assertNull(SoulseekCheckDetector.outcome("brb"))
    }
}
