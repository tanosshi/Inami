package com.tanos.inami.provider.soulseek.share

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SoulseekUploadGuardTest {
    @Test
    fun `reported bot names are caught`() {
        listOf(
            "lumenMeadow2468", "cobaltBrooks5472", "willowember3727".replaceFirst("e", "E"), "slateWren5874",
            "fernQuill7206", "oakRiver4318", "TheCookFeelsBraveNearby", "3fa9c0d17be24e6a",
        ).forEach { assertTrue(it, SoulseekBotNames.looksLikeBot(it)) }
    }

    @Test
    fun `ordinary names pass`() {
        listOf(
            "tanos", "DJ_Shadow", "JohnSmith", "MusicLover99", "vinylhead", "aphex", "BigBlackCat", "deadbeefcafe",
            "abcdefabcdefabcd", "Nicotine+User", "oakRiver", "x",
        ).forEach { assertFalse(it, SoulseekBotNames.looksLikeBot(it)) }
    }

    @Test
    fun `same file more than ten times an hour is refused until it ages out`() {
        var now = 0L
        val limiter = RepeatRequestLimiter(clock = { now })
        repeat(10) { assertTrue(limiter.allow("Peer", "a\\b.flac")) }
        assertFalse(limiter.allow("peer", "A\\B.FLAC"))
        assertTrue(limiter.allow("peer", "a\\other.flac"))
        assertTrue(limiter.allow("someone", "a\\b.flac"))
        now = RepeatRequestLimiter.WINDOW_MS
        assertTrue(limiter.allow("peer", "a\\b.flac"))
    }
}
