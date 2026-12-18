package com.tanos.inami.data.internal

import com.tanos.inami.model.Lyrics

/**
 * Lyrics search matcher. Every query word must appear on the line as a whole word; only the word
 * still being typed (the last one, 3+ chars) may match as a prefix, and only long words (5+ chars)
 * tolerate a single typo. Lines that contain the query as a consecutive phrase rank above lines
 * that merely contain all the words.
 */
object LyricsSearchUtils {

    private val WORD_SPLIT = Regex("\\s+")
    private val NON_WORD = Regex("[^\\p{L}\\p{N}']")

    private const val MIN_PREFIX_LENGTH = 3
    private const val MIN_TYPO_LENGTH = 5
    private const val LONG_WORD_LENGTH = 8

    enum class MatchQuality { TYPO, ALL_WORDS, PHRASE }

    data class LineMatch(val line: String, val quality: MatchQuality)

    private fun normalizeWord(raw: String): String =
        raw.replace('\u2019', '\'').replace(NON_WORD, "").trim('\'')

    private fun words(text: String): List<String> =
        text.lowercase().split(WORD_SPLIT).map(::normalizeWord).filter { it.isNotEmpty() }

    /** Ordered query terms, duplicates kept so phrase order survives. */
    fun queryTerms(query: String): List<String> = words(query.trim())

    fun tokenizeLine(line: String): List<String> =
        words(line).filter { it.length >= 2 }.distinct()

    fun findMatchingLines(lyrics: Lyrics, query: String): List<String> =
        rankLines(lyricLines(lyrics), queryTerms(query)).map(LineMatch::line)

    fun lyricLines(lyrics: Lyrics): List<String> = when (lyrics) {
        is Lyrics.Synced -> lyrics.lines.map { it.text }
        is Lyrics.Plain -> lyrics.text.lines()
        else -> emptyList()
    }.filter(String::isNotBlank)

    /**
     * Matches [lines] against [terms], best matches first. A phrase that wraps onto the next line
     * still counts as a phrase match on the line it starts on.
     */
    fun rankLines(lines: List<String>, terms: List<String>): List<LineMatch> {
        if (terms.isEmpty() || lines.isEmpty()) return emptyList()
        val tokenized = lines.map(::words)
        val matches = ArrayList<LineMatch>()
        val seen = HashSet<String>()
        tokenized.forEachIndexed { index, tokens ->
            val wrapped = if (terms.size > 1) tokenized.getOrNull(index + 1) else null
            val quality = matchLine(tokens, wrapped, terms) ?: return@forEachIndexed
            val line = lines[index].trim()
            if (seen.add(line)) matches += LineMatch(line, quality)
        }
        return matches.sortedByDescending(LineMatch::quality)
    }

    private fun matchLine(tokens: List<String>, next: List<String>?, terms: List<String>): MatchQuality? {
        if (tokens.isEmpty()) return null
        if (containsPhrase(tokens, terms)) return MatchQuality.PHRASE
        if (next != null && containsPhrase(tokens + next, terms, mustCross = tokens.size)) return MatchQuality.PHRASE
        var typos = 0
        terms.forEachIndexed { index, term ->
            val isLast = index == terms.lastIndex
            when {
                tokens.any { termMatches(it, term, isLast) } -> Unit
                term.length >= MIN_TYPO_LENGTH && tokens.any { isTypoOf(it, term) } -> typos++
                else -> return null
            }
        }
        return when {
            typos == 0 -> MatchQuality.ALL_WORDS
            typos == 1 -> MatchQuality.TYPO
            else -> null
        }
    }

    /** [mustCross] forces the phrase to start before and end at or after that token index. */
    private fun containsPhrase(tokens: List<String>, terms: List<String>, mustCross: Int = -1): Boolean {
        if (tokens.size < terms.size) return false
        for (start in 0..tokens.size - terms.size) {
            if (mustCross >= 0 && (start >= mustCross || start + terms.size <= mustCross)) continue
            val hit = terms.indices.all { offset ->
                termMatches(tokens[start + offset], terms[offset], offset == terms.lastIndex)
            }
            if (hit) return true
        }
        return false
    }

    private fun termMatches(word: String, term: String, allowPrefix: Boolean): Boolean =
        word == term || (allowPrefix && term.length >= MIN_PREFIX_LENGTH && word.startsWith(term))

    private fun isTypoOf(word: String, term: String): Boolean {
        if (word.firstOrNull() != term.firstOrNull()) return false
        val maxEdits = if (term.length >= LONG_WORD_LENGTH) 2 else 1
        if (kotlin.math.abs(word.length - term.length) > maxEdits) return false
        return levenshteinDistance(word, term, maxEdits) <= maxEdits
    }

    /** Two-row Levenshtein with early exit once every cell in a row exceeds [limit]. */
    private fun levenshteinDistance(s1: String, s2: String, limit: Int): Int {
        var previous = IntArray(s2.length + 1) { it }
        var current = IntArray(s2.length + 1)
        for (i in 1..s1.length) {
            current[0] = i
            var rowMin = i
            for (j in 1..s2.length) {
                val cost = if (s1[i - 1] == s2[j - 1]) 0 else 1
                current[j] = minOf(previous[j] + 1, current[j - 1] + 1, previous[j - 1] + cost)
                if (current[j] < rowMin) rowMin = current[j]
            }
            if (rowMin > limit) return limit + 1
            val swap = previous
            previous = current
            current = swap
        }
        return previous[s2.length]
    }
}
