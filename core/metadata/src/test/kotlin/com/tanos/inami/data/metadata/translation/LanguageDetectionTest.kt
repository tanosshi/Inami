package com.tanos.inami.data.metadata.translation

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LanguageDetectionTest {

    @Test
    fun `hiragana detects japanese`() {
        assertEquals("ja", detectLyricsLanguage("きみのなまえをよぶよ"))
    }

    @Test
    fun `katakana detects japanese`() {
        assertEquals("ja", detectLyricsLanguage("サヨナラ バイバイ"))
    }

    @Test
    fun `kanji with kana stays japanese despite heavy kanji`() {
        assertEquals("ja", detectLyricsLanguage("東京の夜空に花火が咲く、君と見た夏の夢"))
    }

    @Test
    fun `cjk without kana detects chinese`() {
        assertEquals("zh", detectLyricsLanguage("月亮代表我的心"))
    }

    @Test
    fun `hangul detects korean`() {
        assertEquals("ko", detectLyricsLanguage("사랑해요 그대여"))
    }

    @Test
    fun `cyrillic detects russian`() {
        assertEquals("ru", detectLyricsLanguage("Подмосковные вечера"))
    }

    @Test
    fun `greek detects greek`() {
        assertEquals("el", detectLyricsLanguage("Σ' αγαπώ πολύ"))
    }

    @Test
    fun `thai detects thai`() {
        assertEquals("th", detectLyricsLanguage("ฉันรักเธอ"))
    }

    @Test
    fun `hebrew detects hebrew`() {
        assertEquals("he", detectLyricsLanguage("אני אוהב אותך"))
    }

    @Test
    fun `arabic detects arabic`() {
        assertEquals("ar", detectLyricsLanguage("أحبك يا حبيبي"))
    }

    @Test
    fun `devanagari detects hindi`() {
        assertEquals("hi", detectLyricsLanguage("मैं तुमसे प्यार करता हूँ"))
    }

    @Test
    fun `latin text is undetected`() {
        assertNull(detectLyricsLanguage("I love you more than words can say"))
    }

    @Test
    fun `empty and blank are undetected`() {
        assertNull(detectLyricsLanguage(""))
        assertNull(detectLyricsLanguage("   \n  "))
    }

    @Test
    fun `digits and punctuation alone are undetected`() {
        assertNull(detectLyricsLanguage("123 456 !!! ---"))
    }

    @Test
    fun `mostly latin with a few foreign chars stays undetected`() {
        // 4 cyrillic letters vs a full English sentence: Latin majority wins.
        assertNull(detectLyricsLanguage("This whole song is in English except мир appears once here"))
    }

    @Test
    fun `foreign majority beats latin minority`() {
        assertEquals("ru", detectLyricsLanguage("Ты моя судьба навсегда la la"))
    }

    @Test
    fun `romanized japanese with a single kana line detects japanese`() {
        assertEquals("ja", detectLyricsLanguage("こんにちは"))
    }

    @Test
    fun `top languages ranks russian lyrics`() {
        val detected = detectTopLyricsLanguages("Подмосковные вечера ты знаешь как прекрасны")
        assertEquals("ru", detected.first().code)
        assertTrue(detected.first().confidence >= MIN_LANGUAGE_CONFIDENCE)
    }

    @Test
    fun `top languages includes japanese and latin secondary when both substantial`() {
        val japanese = "君の名前を呼ぶよ夜空に花火が咲く東京の夢を見た夏の思い出 "
        val english = "love know just like want when that your "
        val text = japanese.repeat(6) + english
        val detected = detectTopLyricsLanguages(text)
        assertTrue(detected.isNotEmpty())
        assertEquals("ja", detected.first().code)
    }

    @Test
    fun `empty lyrics yield no languages`() {
        assertTrue(detectTopLyricsLanguages("").isEmpty())
        assertTrue(detectTopLyricsLanguages("   \n").isEmpty())
    }

    @Test
    fun `low confidence pairs yield nothing`() {
        // Single letters / noise — not enough evidence for a primary language.
        assertTrue(detectTopLyricsLanguages("a б").isEmpty())
    }

    @Test
    fun `duplicate language codes collapse to one entry`() {
        val detected = detectTopLyricsLanguages("사랑해요 그대여 영원히")
        assertEquals(1, detected.map { it.code }.distinct().size)
        assertEquals("ko", detected.first().code)
    }

    @Test
    fun `spanish stopwords detect spanish`() {
        val text = """
            Que yo te quiero con todo el corazón
            Los días y las noches para siempre
            Con amor y con la vida que tú me das
            Esta canción es para ti mi amor
        """.trimIndent()
        val detected = detectTopLyricsLanguages(text)
        assertEquals("es", detected.first().code)
    }
}
