package com.tanos.inami.feature.streaming.search

import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle

internal fun highlightSearchMatch(
    text: String,
    query: String,
    matchStyle: SpanStyle = SpanStyle(fontWeight = FontWeight.Bold),
): AnnotatedString {
    val normalizedQuery = query.trim()
    if (normalizedQuery.isBlank()) return AnnotatedString(text)

    val normalizedText = text.lowercase()
    val needle = normalizedQuery.lowercase()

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
