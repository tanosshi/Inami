package com.tanos.inami.model

import kotlin.math.abs

private const val FUZZY_MIN_LENGTH = 6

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
