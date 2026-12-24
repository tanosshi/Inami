package com.tanos.inami.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test

class SearchReadingTest {

    @Test
    fun `kana and circled numbers read as typed`() {
        assertEquals("kero 9 destiny", searchReading("ケロ⑨destiny"))
        assertEquals("kero 9 destiny", searchReading("ケロ⑨ destiny"))
        assertEquals("Kero 9 Destiny", searchReading("Kero ⑨ Destiny"))
        assertEquals("nekokotamatsuri", searchReading("ネココタマツリ"))
        assertEquals("shuwa kyatto matcha fanta", searchReading("シュワ・キャット・マッチャ・ファンタ"))
        assertEquals("kero (9) x", searchReading("ｹﾛ (⑨) x"))
    }

    @Test
    fun `runs with kanji and plain text stay`() {
        assertEquals("夕方のピアノ", searchReading("夕方のピアノ"))
        val latin = "Bad Apple!! (feat. nomico)"
        assertSame(latin, searchReading(latin))
    }
}
