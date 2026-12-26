package com.tanos.inami.feature.lyrics

import com.tanos.inami.model.LyricLine
import com.tanos.inami.model.Lyrics
import com.tanos.inami.model.WordTiming

/** The same lyrics with other words in each line, keeping their timing. */
internal fun Lyrics.withLineTexts(texts: List<String>): Lyrics = when (this) {
    is Lyrics.Synced -> withLineTexts(texts)
    is Lyrics.Plain -> copy(text = texts.joinToString("\n"))
    else -> this
}

internal fun Lyrics.Synced.withLineTexts(texts: List<String>): Lyrics.Synced =
    copy(lines = lines.mapIndexed { index, line -> texts.getOrNull(index)?.let(line::withText) ?: line })

/**
 * New words sit where the old ones did: one for one when there are as many, otherwise as far into the line as their
 * letters are.
 */
internal fun LyricLine.withText(new: String): LyricLine {
    if (new == text) return this
    val tokens = WordToken.findAll(new).map { it.value }.toList()
    if (words.isEmpty() || tokens.isEmpty()) return copy(text = new, words = emptyList())
    val sung = words.filter { it.text.isNotBlank() }
    if (sung.size == tokens.size) return copy(text = new, words = tokens.mapIndexed { i, token -> sung[i].copy(text = token) })

    val lengths = words.map(WordTiming::letterCount)
    val total = lengths.sum().toFloat()
    val newLengths = tokens.map { token -> token.count { !it.isWhitespace() } }
    val newTotal = newLengths.sum().toFloat()
    fun timeAt(share: Float): Long {
        var left = share * total
        words.forEachIndexed { index, word ->
            if (left <= lengths[index] && lengths[index] > 0) {
                return word.startMs + ((word.endMs - word.startMs) * (left / lengths[index])).toLong()
            }
            left -= lengths[index]
        }
        return words.last().endMs
    }
    var before = 0
    var start = words.first().startMs
    val timed = tokens.mapIndexed { index, token ->
        before += newLengths[index]
        val end = (if (index == tokens.lastIndex) words.last().endMs else timeAt(before / newTotal)).coerceAtLeast(start)
        WordTiming(start, end, token).also { start = end }
    }
    return copy(text = new, words = timed)
}

private fun WordTiming.letterCount(): Int = text.count { !it.isWhitespace() }
