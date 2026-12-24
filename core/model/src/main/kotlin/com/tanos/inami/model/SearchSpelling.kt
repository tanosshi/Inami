package com.tanos.inami.model

import java.text.Normalizer
import kotlin.math.abs

private const val FUZZY_MIN_LENGTH = 6

/** Folds accents and English contractions: "Angel's" is typed "angels", "Don't" is typed "dont". */
fun searchFold(text: String): String = foldedAccents(if ('\'' in text || '’' in text) CONTRACTION.replace(text, "") else text)

private fun foldedAccents(text: String): String {
    if (text.all { it.code < ASCII_LIMIT }) return text
    val decomposed = Normalizer.normalize(text, Normalizer.Form.NFD)
    return Normalizer.normalize(LATIN_MARKS.replace(decomposed, ""), Normalizer.Form.NFC)
}

fun searchWordsMatch(typed: String, word: String): Boolean {
    if (typed == word) return true
    if (minOf(typed.length, word.length) >= PLURAL_MIN_LENGTH && (typed == word + "s" || word == typed + "s")) return true
    if (typed.length < FUZZY_MIN_LENGTH || word.length < FUZZY_MIN_LENGTH) return false
    if (abs(typed.length - word.length) > 1 || typed[0] != word[0]) return false
    return withinOneEdit(typed, word)
}

private fun withinOneEdit(a: String, b: String): Boolean {
    val (short, long) = if (a.length <= b.length) a to b else b to a
    var i = 0
    var j = 0
    var edits = 0
    while (i < short.length && j < long.length) {
        if (short[i] == long[j]) {
            i++
            j++
            continue
        }
        if (++edits > 1) return false
        if (short.length == long.length) i++
        j++
    }
    return edits + (long.length - j) + (short.length - i) <= 1
}

fun searchPhrasesMatch(typed: List<String>, words: List<String>): Boolean =
    typed.isNotEmpty() && typed.size == words.size && typed.indices.all { searchWordsMatch(typed[it], words[it]) }

private const val PLURAL_MIN_LENGTH = 3
private val CONTRACTION = Regex("(?<=\\p{L})['’](?=(?:s|t|re|ve|ll|d|m)(?![\\p{L}\\p{N}]))", RegexOption.IGNORE_CASE)
private const val ASCII_LIMIT = 128
// Latin marks only: NFD splits kana dakuten too, and プ must stay プ, not フ.
private val LATIN_MARKS = Regex("[\u0300-\u036F]+")
