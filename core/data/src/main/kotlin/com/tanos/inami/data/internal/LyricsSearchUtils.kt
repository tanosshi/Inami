package com.tanos.inami.data.internal

import com.tanos.inami.database.LyricsSearchIndexEntity
import com.tanos.inami.model.Lyrics

/**
 * Utility functions for fuzzy search on lyrics with typo tolerance and partial matching.
 */
object LyricsSearchUtils {

    private val WORD_SPLIT = Regex("\\s+")
    private val PUNCTUATION = Regex("[^a-z0-9']")

    fun tokenizeQuery(query: String): List<String> =
        query.trim().lowercase()
            .split(WORD_SPLIT)
            .map { it.replace(PUNCTUATION, "") }
            .filter { it.length >= 2 }
            .distinct()

    fun tokenizeLine(line: String): List<String> =
        line.lowercase()
            .split(WORD_SPLIT)
            .map { it.replace(PUNCTUATION, "") }
            .filter { it.length >= 2 }
            .distinct()

    fun collectIndexedLineMatches(
        entries: List<LyricsSearchIndexEntity>,
        queryWords: List<String>,
    ): List<String> {
        if (entries.isEmpty() || queryWords.isEmpty()) return emptyList()
        return entries
            .groupBy { it.lineNumber }
            .values
            .mapNotNull { lineEntries ->
                val wordsInLine = lineEntries.map { it.word }.toSet()
                if (queryWords.all(wordsInLine::contains)) {
                    lineEntries.first().lineText
                } else {
                    null
                }
            }
            .distinct()
    }

    fun matchesIndexedLine(wordsInLine: Collection<String>, queryWords: Collection<String>): Boolean =
        queryWords.isNotEmpty() && queryWords.all(wordsInLine::contains)

    /**
     * Finds all lines in lyrics that match the query using fuzzy matching.
     * Supports typos (Levenshtein distance) and partial word matches.
     *
     * @param lyrics The lyrics to search through
     * @param query The search query
     * @param maxEdits Maximum Levenshtein distance for typo tolerance (default: 2)
     * @return List of matching lyric lines
     */
    fun findMatchingLines(lyrics: Lyrics, query: String, maxEdits: Int = 2): List<String> {
        if (query.isBlank()) return emptyList()
        val normalizedQuery = query.trim().lowercase()
        
        return when (lyrics) {
            is Lyrics.Synced -> lyrics.lines
                .map { it.text }
                .filter { line -> lineMatchesQuery(line, normalizedQuery, maxEdits) }
            is Lyrics.Plain -> lyrics.text
                .lines()
                .filter { line -> lineMatchesQuery(line, normalizedQuery, maxEdits) }
            else -> emptyList()
        }
    }

    /**
     * Checks if a line matches the query using fuzzy matching.
     * Supports exact matches, partial word matches, and typo-tolerant matches.
     */
    private fun lineMatchesQuery(line: String, query: String, maxEdits: Int): Boolean {
        val normalizedLine = line.lowercase()
        val words = tokenizeLine(normalizedLine)
        val queryWords = tokenizeQuery(query)

        if (queryWords.isEmpty()) return false
        
        fun tokenMatches(word: String, term: String): Boolean =
            word == term || word.startsWith(term) ||
                (term.length >= 3 && word.firstOrNull() == term.firstOrNull() &&
                    levenshteinDistance(word, term) <= maxEdits)

        if (queryWords.size > 1 && normalizedLine.contains(query.trim().lowercase())) return true

        return if (queryWords.size == 1) {
            val term = queryWords.single()
            words.any { word -> tokenMatches(word, term) }
        } else {
            queryWords.all { term -> words.any { word -> tokenMatches(word, term) } }
        }
    }

    /**
     * Calculates Levenshtein distance between two strings.
     * Used for typo-tolerant matching.
     */
    private fun levenshteinDistance(s1: String, s2: String): Int {
        val len1 = s1.length
        val len2 = s2.length
        
        if (len1 == 0) return len2
        if (len2 == 0) return len1
        
        val dp = Array(len1 + 1) { IntArray(len2 + 1) }
        
        for (i in 0..len1) dp[i][0] = i
        for (j in 0..len2) dp[0][j] = j
        
        for (i in 1..len1) {
            for (j in 1..len2) {
                val cost = if (s1[i - 1] == s2[j - 1]) 0 else 1
                dp[i][j] = minOf(
                    dp[i - 1][j] + 1,      // deletion
                    dp[i][j - 1] + 1,      // insertion
                    dp[i - 1][j - 1] + cost // substitution
                )
            }
        }
        
        return dp[len1][len2]
    }
}
