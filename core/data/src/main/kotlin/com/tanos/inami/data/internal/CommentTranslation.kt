package com.tanos.inami.data.internal

import com.tanos.inami.data.metadata.SongComment

internal fun applyCommentTranslations(
    comments: List<SongComment>,
    translatedLines: List<String>?,
): List<SongComment> {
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
