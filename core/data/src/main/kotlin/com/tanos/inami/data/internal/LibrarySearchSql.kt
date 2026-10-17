package com.tanos.inami.data.internal

import java.lang.Character.UnicodeScript

data class LibrarySearchSql(val sql: String, val args: List<Any?>)

private val TOKEN_SEPARATOR = Regex("[^\\p{L}\\p{N}\\p{M}]+")
private val WHITESPACE = Regex("\\s+")

/**
 * Scripts written without spaces between words. FTS tokenizes a whole run of them as one token,
 * so a prefix match can't find a word in the middle of a title; those terms fall back to LIKE.
 */
private val UNSEGMENTED_SCRIPTS = setOf(
    UnicodeScript.HAN,
    UnicodeScript.HIRAGANA,
    UnicodeScript.KATAKANA,
    UnicodeScript.HANGUL,
    UnicodeScript.THAI,
    UnicodeScript.LAO,
    UnicodeScript.KHMER,
    UnicodeScript.MYANMAR,
)

private const val SEARCHABLE_TEXT = "(s.title || ' ' || s.artist || ' ' || s.album)"

fun buildLibrarySearchSql(query: ParsedSearchQuery): LibrarySearchSql? {
    val matchTerms = mutableListOf<String>()
    val clauses = mutableListOf<String>()
    val args = mutableListOf<Any?>()

    fun addTerm(term: String, column: String?) {
        val tokens = term.split(TOKEN_SEPARATOR).filter(String::isNotEmpty)
        if (tokens.isEmpty()) return
        if (tokens.any(::isUnsegmented)) {
            clauses += "${column?.let { "s.$it" } ?: SEARCHABLE_TEXT} LIKE ? ESCAPE '\\'"
            args += "%${term.escapeLike()}%"
        } else {
            val prefix = column?.let { "$it:" }.orEmpty()
            tokens.mapTo(matchTerms) { token -> "$prefix\"$token*\"" }
        }
    }

    query.text.split(WHITESPACE).forEach { addTerm(it, column = null) }
    query.filters.forEach { (field, value) ->
        when (field) {
            SearchField.TITLE -> addTerm(value, "title")
            SearchField.ARTIST -> addTerm(value, "artist")
            SearchField.ALBUM -> addTerm(value, "album")
            SearchField.YEAR -> {
                clauses += "s.year IS NOT NULL AND CAST(s.year AS TEXT) LIKE ? ESCAPE '\\'"
                args += "${value.trim().escapeLike()}%"
            }
            SearchField.GENRE -> {
                clauses += "EXISTS (SELECT 1 FROM song_genres sg JOIN genres g ON g.id = sg.genreId " +
                    "WHERE sg.songId = s.id AND g.name LIKE ? ESCAPE '\\')"
                args += "%${value.trim().escapeLike()}%"
            }
            SearchField.LANGUAGE -> {
                clauses += "EXISTS (SELECT 1 FROM lyrics_index_state l WHERE l.songId = s.id " +
                    "AND (l.primaryLanguage = ? OR l.secondaryLanguage = ?))"
                args += value
                args += value
            }
        }
    }

    if (matchTerms.isEmpty() && clauses.isEmpty()) return null
    if (matchTerms.isNotEmpty()) {
        clauses.add(0, "s.id IN (SELECT docid FROM songs_fts WHERE songs_fts MATCH ?)")
        args.add(0, matchTerms.joinToString(" "))
    }
    val sql = buildString {
        append("SELECT s.* FROM songs s WHERE s.isDeleted = 0 AND s.isUnavailable = 0")
        clauses.forEach { append(" AND (").append(it).append(')') }
        append(" ORDER BY s.sortTitle ASC, s.id ASC")
    }
    return LibrarySearchSql(sql, args)
}

private fun isUnsegmented(token: String): Boolean {
    var index = 0
    while (index < token.length) {
        val codePoint = token.codePointAt(index)
        if (UnicodeScript.of(codePoint) in UNSEGMENTED_SCRIPTS) return true
        index += Character.charCount(codePoint)
    }
    return false
}

private fun String.escapeLike(): String =
    replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_")
