package com.tanos.inami.data.metadata.translation

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class RomanizationTest {
    private fun line(text: String, song: String = foreignScriptLanguage(text) ?: "und") = romanizeLine(text, song, ::romanizeOnDevice)

    @Test
    fun koreanFollowsItsSounds() {
        val expected = mapOf(
            "사랑해" to "saranghae", "있어" to "isseo", "없어" to "eopseo", "신라" to "silla", "같이" to "gachi", "좋아" to "joa",
            "독립" to "dongnip", "합니다" to "hamnida", "별빛" to "byeolbit", "축하" to "chuka", "읽어" to "ilgeo", "않고" to "anko",
            "못해" to "motae", "좋다" to "jota", "종로" to "jongno", "설날" to "seollal", "강아지" to "gangaji", "한국말" to "hangungmal",
        )
        assertEquals(expected, expected.mapValues { romanizeKorean(it.key) })
    }

    @Test
    fun alphabetsKeepTheirCapitals() {
        assertEquals("Ya lyublyu tebya, novy MIR", romanizeCyrillic("Я люблю тебя, новый МИР"))
        assertEquals("MOYA", romanizeCyrillic("МОЯ"))
        assertEquals("S'agapo, efcharisto, avrio, bala", romanizeGreek("Σ'αγαπώ, ευχαριστώ, αύριο, μπάλα"))
        assertEquals("ouranos angelos", romanizeGreek("ουρανός άγγελος"))
    }

    @Test
    fun kanaIsReadAndKanjiIsNot() {
        assertEquals("zutto", romanizeKana("ずっと"))
        assertEquals("matcha", romanizeKana("まっちゃ"))
        assertEquals("kon'ya", romanizeKana("こんや"))
        assertEquals("pātī", romanizeKana("パーティー"))
        assertNull(romanizeKana("夜だ"))
    }

    @Test
    fun latinWordsInALineStayAsTheyAre() {
        assertEquals("Zutto Baby sobaniite!", line("ずっとBaby そばにいて！"))
        assertEquals("Baby neoreul", line("baby 너를"))
        assertEquals("Hello", line("Hello", "ja"))
        assertEquals("夜 Baby", line("夜 Baby", "ja"))
    }

    @Test
    fun runsSayWhichLanguageTheyAreIn() {
        assertEquals(
            listOf(ForeignRun("夜空", "ja"), ForeignRun("사랑", "ko")),
            foreignRuns("夜空 love 사랑", "ja"),
        )
        assertEquals("zh", foreignRuns("夜空", "zh").single().language)
        assertNull(foreignScriptLanguage("Just English with one 愛"))
        assertEquals("ko", foreignScriptLanguage("Dance all night, dance all night with me tonight 사랑해요"))
    }

    @Test
    fun googleReadingsComeOutOfTheReply() {
        assertEquals("Yozora | kimi", parseGtxRomanization("""[[["x","y"],[null,null,null,"Yozora | kimi"]],null,"ja"]"""))
        assertNull(parseGtxRomanization("""[[["x","y"]]]"""))
    }
}
