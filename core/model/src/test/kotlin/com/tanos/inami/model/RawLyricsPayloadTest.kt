package com.tanos.inami.model

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RawLyricsPayloadTest {
    @Test
    fun timedLyricsJsonIsNotLyrics() {
        assertTrue(isRawLyricsPayload("""{"t":-1,"c":[{"tx":"hello"}]}"""))
        assertTrue(isRawLyricsPayload("  \n﻿{\"t\":120}"))
    }

    @Test
    fun realLyricsStayLyrics() {
        assertFalse(isRawLyricsPayload("[00:01.00]{\"t\" is a lyric"))
        assertFalse(isRawLyricsPayload("Hello\nIt's me"))
        assertFalse(isRawLyricsPayload(null))
    }
}
