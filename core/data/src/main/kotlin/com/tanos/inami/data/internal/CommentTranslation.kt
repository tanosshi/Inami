package com.tanos.inami.data.internal

import com.tanos.inami.data.EnrichedComment

/**
 * One translation line per non-blank comment line. A comment with line breaks sent as one line never matched the
 * translated line count, which made the translator fall back to one request per line for the whole batch. Blank lines
 * stay out because translators drop them, and are put back by [applyCommentTranslations].
 */
internal fun commentTranslationLines(comments: List<EnrichedComment>): List<String> =
    comments.flatMap { comment -> comment.text.split('\n').filter(String::isNotBlank) }

internal fun applyCommentTranslations(
    comments: List<EnrichedComment>,
    translatedLines: List<String>?,
): List<EnrichedComment> {
    if (translatedLines == null) return comments
    val split = comments.map { it.text.split('\n') }
    if (translatedLines.size != split.sumOf { lines -> lines.count(String::isNotBlank) }) return comments
    var next = 0
    return comments.mapIndexed { index, comment ->
        val translated = split[index]
            .joinToString("\n") { line -> if (line.isBlank()) "" else translatedLines[next++].trim() }
            .trim()
        if (translated.isBlank() || translated == comment.text.trim()) comment else comment.copy(text = translated)
    }
}
