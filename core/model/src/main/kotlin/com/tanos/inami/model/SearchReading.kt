package com.tanos.inami.model

import java.text.Normalizer

/**
 * How a title is typed on a Latin keyboard: "ケロ⑨destiny" reads "kero 9 destiny". Only runs of pure kana and circled
 * numbers change; a run holding kanji has no reading without a dictionary and stays as written.
 */
fun searchReading(text: String): String {
    if (text.none { it.isKana() || it.isCircledNumber() }) return text
    val out = StringBuilder(text.length + 8)
    var index = 0
    while (index < text.length) {
        val start = index
        when {
            text[index].isCircledNumber() -> {
                out.appendApart(Normalizer.normalize(text[index++].toString(), Normalizer.Form.NFKC))
            }
            text[index].isJapanese() -> {
                while (index < text.length && text[index].isJapanese()) index++
                val run = text.substring(start, index)
                if (run.none { it.isKana() } || run.any { it.isKanji() }) out.append(run) else out.appendApart(romaji(run))
            }
            else -> {
                // Text right after a converted run is a new word: "ケロ⑨destiny", not "kero 9destiny".
                if (out.endsWith(WORD_BREAK)) {
                    if (text[start].isLetterOrDigit()) out.setCharAt(out.length - 1, ' ') else out.setLength(out.length - 1)
                }
                out.append(text[index++])
            }
        }
    }
    return out.toString().replace(WORD_BREAK, ' ').trim()
}

private fun StringBuilder.appendApart(word: String) {
    if (isNotEmpty() && last().isLetterOrDigit()) append(WORD_BREAK)
    append(word).append(WORD_BREAK)
}

private fun romaji(run: String): String {
    val kana = Normalizer.normalize(run, Normalizer.Form.NFKC).map { if (it in 'ァ'..'ヶ') it - KATAKANA_OFFSET else it }
    val out = StringBuilder(kana.size * 2)
    var doubled = false
    kana.forEach { letter ->
        if (letter == 'っ') {
            doubled = true
            return@forEach
        }
        val small = SMALL_VOWELS[letter]
        if (small != null && out.isNotEmpty()) {
            // きゃ is "kya", しゃ is "sha", ファ is "fa".
            if (out.last() in "aiueo") out.setLength(out.length - 1)
            val glide = small.length > 1 && !out.endsWith("sh") && !out.endsWith("ch") && !out.endsWith("j")
            out.append(if (glide) small else small.takeLast(1))
            return@forEach
        }
        val sound = small ?: SOUNDS[letter] ?: if (letter == 'ー') "" else " "
        if (doubled && sound.isNotEmpty() && sound[0].isLetter()) out.append(if (sound.startsWith("ch")) 't' else sound[0])
        doubled = false
        out.append(sound)
    }
    return out.toString().trim()
}

private fun Char.isKana() = this in 'ぁ'..'ゖ' || this in 'ァ'..'ヺ' || this in 'ｦ'..'ﾟ'
private fun Char.isKanji() = Character.UnicodeScript.of(code) == Character.UnicodeScript.HAN
private fun Char.isJapanese() = isKana() || this == 'ー' || this == '・' || isKanji()
private fun Char.isCircledNumber() = this in '①'..'⑳' || this == '⓪'

private const val WORD_BREAK = '\u0000'
private const val KATAKANA_OFFSET = 0x60

private val SMALL_VOWELS = mapOf(
    'ゃ' to "ya", 'ゅ' to "yu", 'ょ' to "yo", 'ぁ' to "a", 'ぃ' to "i", 'ぅ' to "u", 'ぇ' to "e", 'ぉ' to "o",
)

private val SOUNDS: Map<Char, String> = buildMap {
    fun row(kana: String, vararg sounds: String) = kana.forEachIndexed { index, letter -> put(letter, sounds[index]) }
    row("あいうえお", "a", "i", "u", "e", "o")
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
    row("やゆよ", "ya", "yu", "yo")
    row("らりるれろ", "ra", "ri", "ru", "re", "ro")
    row("わゐゑをん", "wa", "i", "e", "o", "n")
    row("ゔゎゕゖ", "vu", "wa", "ka", "ke")
}
