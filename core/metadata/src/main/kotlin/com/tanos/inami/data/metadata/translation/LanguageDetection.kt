package com.tanos.inami.data.metadata.translation

/**
 * Zero-dependency Unicode-script heuristic for lyric text. Returns an ISO-639-1 code, or null
 * for Latin/undetermined text (an English-targeting user doesn't need those translated, and
 * online translators handle `sl=auto` when they do).
 *
 * Rules: any kana → Japanese; Hangul → Korean; CJK ideographs without kana → Chinese;
 * otherwise the majority non-Latin script wins. Digits/punctuation/whitespace are ignored.
 */
fun detectLyricsLanguage(text: String): String? {
    if (text.isBlank()) return null
    var kana = 0
    var han = 0
    var hangul = 0
    var cyrillic = 0
    var greek = 0
    var thai = 0
    var hebrew = 0
    var arabic = 0
    var devanagari = 0
    var latin = 0

    for (ch in text) {
        val code = ch.code
        when {
            code in 0x3040..0x309F || code in 0x30A0..0x30FF -> kana++
            code in 0x4E00..0x9FFF || code in 0x3400..0x4DBF -> han++
            code in 0xAC00..0xD7AF || code in 0x1100..0x11FF || code in 0x3130..0x318F -> hangul++
            code in 0x0400..0x04FF -> cyrillic++
            code in 0x0370..0x03FF -> greek++
            code in 0x0E00..0x0E7F -> thai++
            code in 0x0590..0x05FF -> hebrew++
            code in 0x0600..0x06FF || code in 0x0750..0x077F -> arabic++
            code in 0x0900..0x097F -> devanagari++
            ch.isLetter() -> latin++
        }
    }

    // Kana anywhere means Japanese, even with heavy kanji usage.
    if (kana > 0 && kana + han >= hangul) return "ja"

    val scripts = listOf(
        "zh" to han,
        "ko" to hangul,
        "ru" to cyrillic,
        "el" to greek,
        "th" to thai,
        "he" to hebrew,
        "ar" to arabic,
        "hi" to devanagari,
    )
    val (language, count) = scripts.maxByOrNull { it.second } ?: return null
    if (count == 0) return null
    // Majority rule: the winning script must outweigh Latin content.
    return language.takeIf { count >= latin }
}
