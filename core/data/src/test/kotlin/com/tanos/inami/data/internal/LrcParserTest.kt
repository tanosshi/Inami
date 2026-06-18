package com.tanos.inami.data.internal

import com.tanos.inami.model.Lyrics
import org.junit.Assert.assertEquals
import org.junit.Test

class LrcParserTest {

    @Test
    fun `duplicate timestamps keep the first lyric`() {
        val lyrics = LrcParser.parse(
            """
            [00:01.00]english
            [00:01.00]chinese
            """.trimIndent(),
        ) as Lyrics.Synced

        assertEquals(1, lyrics.lines.size)
        assertEquals("english", lyrics.lines.single().text)
    }
}
