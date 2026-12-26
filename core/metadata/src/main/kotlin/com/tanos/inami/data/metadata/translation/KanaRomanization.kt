package com.tanos.inami.data.metadata.translation

private val KANA: Map<String, String> = buildMap {
    fun row(kana: String, vararg latin: String) = kana.forEachIndexed { index, char -> put(char.toString(), latin[index]) }
    row("あいうえお", "a", "i", "u", "e", "o")
    row("ぁぃぅぇぉ", "a", "i", "u", "e", "o")
    row("かきくけこ", "ka", "ki", "ku", "ke", "ko")
    row("がぎぐげご", "ga", "gi", "gu", "ge", "go")
    row("さしすせそ", "sa", "shi", "su", "se", "so")
    row("ざじずぜぞ", "za", "ji", "zu", "ze", "zo")
    row("たちつてと", "ta", "chi", "tsu", "te", "to")
    row("だぢづでど", "da", "ji", "zu", "de", "do")
    row("なにぬねの", "na", "ni", "nu", "ne", "no")
    row("はひふへほ", "ha", "hi", "fu", "he", "ho")
    row("ばびぶべぼ", "ba", "bi", "bu", "be", "bo")
    row("ぱぴぷぺぽ", "pa", "pi", "pu", "pe", "po")
    row("まみむめも", "ma", "mi", "mu", "me", "mo")
    row("やゆよゃゅょ", "ya", "yu", "yo", "ya", "yu", "yo")
    row("らりるれろ", "ra", "ri", "ru", "re", "ro")
    row("わゎゐゑゔ", "wa", "wa", "i", "e", "vu")
    for ((kana, stem) in listOf(
        "き" to "ky", "ぎ" to "gy", "し" to "sh", "じ" to "j", "ち" to "ch", "ぢ" to "j", "に" to "ny", "ひ" to "hy", "び" to "by",
        "ぴ" to "py", "み" to "my", "り" to "ry",
    )) {
        put(kana + "ゃ", stem + "a")
        put(kana + "ゅ", stem + "u")
        put(kana + "ょ", stem + "o")
    }
    for ((kana, stem) in listOf("ふ" to "f", "ゔ" to "v", "う" to "w", "つ" to "ts")) {
        put(kana + "ぁ", stem + "a")
        put(kana + "ぃ", stem + "i")
        put(kana + "ぇ", stem + "e")
        put(kana + "ぉ", stem + "o")
    }
    put("しぇ", "she")
    put("じぇ", "je")
    put("ちぇ", "che")
    put("てぃ", "ti")
    put("でぃ", "di")
    put("とぅ", "tu")
    put("どぅ", "du")
}

private val LONG_VOWELS = mapOf('a' to 'ā', 'i' to 'ī', 'u' to 'ū', 'e' to 'ē', 'o' to 'ō')
private const val KATAKANA_OFFSET = 0x60

/** Hepburn. Null as soon as there is a kanji, whose reading depends on the words around it. */
internal fun romanizeKana(text: String): String? {
    val hiragana = text.map { if (it in '\u30A1'..'\u30F4') it - KATAKANA_OFFSET else it }.joinToString("")
    val out = StringBuilder(text.length * 2)
    var doubled = false
    var i = 0
    while (i < hiragana.length) {
        val char = hiragana[i]
        // Kana come without spaces, but katakana starts a new word more often than not.
        if (i > 0 && isKatakana(text[i]) != isKatakana(text[i - 1]) && text[i].isLetter() && text[i - 1].isLetter() && !doubled) out.append(' ')
        when {
            char == 'っ' -> doubled = true
            char == 'ー' -> out.lastOrNull()?.let { LONG_VOWELS[it] }?.let { out.setCharAt(out.lastIndex, it) }
            char == 'を' -> out.append(" o ")
            char == 'ん' -> {
                out.append('n')
                val next = hiragana.getOrNull(i + 1)?.let { KANA[it.toString()] }
                if (next != null && next.first() in "aiueoy") out.append('\'')
            }
            else -> {
                val pair = KANA[hiragana.substring(i, minOf(i + 2, hiragana.length))].takeIf { i + 1 < hiragana.length }
                val latin = pair ?: KANA[char.toString()]
                when {
                    latin != null -> {
                        if (doubled) out.append(if (latin.startsWith("ch")) 't' else latin.first())
                        out.append(latin)
                    }
                    char.isLetter() -> return null
                    else -> out.append(char)
                }
                doubled = false
                if (pair != null) i++
            }
        }
        i++
    }
    return out.toString().replace(SPACES, " ").trim()
}

private fun isKatakana(char: Char): Boolean = char in '\u30A1'..'\u30FC'

private val SPACES = Regex(" {2,}")
