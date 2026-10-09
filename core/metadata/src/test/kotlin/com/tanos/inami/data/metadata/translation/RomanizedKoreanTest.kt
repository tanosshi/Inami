package com.tanos.inami.data.metadata.translation

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RomanizedKoreanTest {

    private val romanized = """
        naega neoreul saranghae
        jigeum i sungan geurae baby
        uri hamkke haneul arae
        neoui maeum sogeuro
    """.trimIndent()

    @Test
    fun `romanized korean lyrics detect as korean`() {
        assertTrue(isLikelyRomanizedKorean(romanized))
        assertEquals("ko", detectLyricsSourceLanguage(romanized))
    }

    @Test
    fun `english and romaji lyrics are not romanized korean`() {
        val english = "I just want to hold you tonight\nbaby you know that I love you more than ever"
        val romaji = "kimi no kokoro ni todoke\nwatashi wa mada anata wo matteru dakara"
        assertFalse(isLikelyRomanizedKorean(english))
        assertFalse(isLikelyRomanizedKorean(romaji))
        assertNull(detectLyricsSourceLanguage(english))
    }

    @Test
    fun `romanized words become hangul while english stays`() {
        assertEquals("내가 너를 사랑해", romanizedKoreanToHangul("naega neoreul saranghae"))
        assertEquals("지금 그래 baby", romanizedKoreanToHangul("jigeum geurae baby"))
        assertEquals("우리 함께 하늘", romanizedKoreanToHangul("Uri hamkke haneul"))
    }
}
