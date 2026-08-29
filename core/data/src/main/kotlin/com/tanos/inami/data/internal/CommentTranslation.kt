package com.tanos.inami.data.internal

import com.tanos.inami.data.EnrichedComment

internal fun applyCommentTranslations(
    comments: List<EnrichedComment>,
    translatedLines: List<String>?,
): List<EnrichedComment> {
    if (translatedLines == null || translatedLines.size != comments.size) return comments
    return comments.mapIndexed { index, comment ->
        val translated = translatedLines[index].trim()
        if (translated.isBlank() || translated == comment.text.trim()) {
            comment
        } else {
            comment.copy(text = translated)
        }
    }
}
