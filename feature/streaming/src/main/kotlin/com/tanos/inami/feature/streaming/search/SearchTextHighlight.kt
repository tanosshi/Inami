package com.tanos.inami.feature.streaming.search

import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import com.tanos.inami.model.searchPhrasesMatch

internal fun highlightSearchMatch(
    text: String,
    query: String,
    matchStyle: SpanStyle = SpanStyle(fontWeight = FontWeight.Bold),
): AnnotatedString {
    val normalizedQuery = query.trim()
    if (normalizedQuery.isBlank()) return AnnotatedString(text)

    val normalizedText = text.lowercase()
    val needle = normalizedQuery.lowercase()
    if (!normalizedText.contains(needle)) fuzzyMatchRange(text, needle)?.let { range -> return styledRange(text, range, matchStyle) }

    return buildAnnotatedString {
        var currentIndex = 0
        var matchIndex = normalizedText.indexOf(needle, currentIndex)

        while (matchIndex != -1) {
            append(text.substring(currentIndex, matchIndex))
            withStyle(matchStyle) {
                append(text.substring(matchIndex, matchIndex + needle.length))
            }
            currentIndex = matchIndex + needle.length
            matchIndex = normalizedText.indexOf(needle, currentIndex)
        }

        if (currentIndex < text.length) append(text.substring(currentIndex))
    }
}

private val HIGHLIGHT_WORD = Regex("[\\p{L}\\p{N}]+")

private fun fuzzyMatchRange(text: String, needle: String): IntRange? {
    val typed = HIGHLIGHT_WORD.findAll(needle).map { it.value }.toList()
    if (typed.isEmpty()) return null
    val words = HIGHLIGHT_WORD.findAll(text).toList()
    return words.windowed(typed.size).firstOrNull { window ->
        searchPhrasesMatch(typed, window.map { it.value.lowercase() })
    }?.let { window -> window.first().range.first..window.last().range.last }
}

private fun styledRange(text: String, range: IntRange, style: SpanStyle): AnnotatedString = buildAnnotatedString {
    append(text.substring(0, range.first))
    withStyle(style) { append(text.substring(range.first, range.last + 1)) }
    append(text.substring(range.last + 1))
}
