package com.tanos.inami.feature.lyrics

import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.text.TextLayoutResult
import com.tanos.inami.model.LyricLine
import java.text.BreakIterator

/**
 * The letters of a word-timed line with their place and the moment the voice reaches them. A word's time is shared
 * out by letter width, which keeps each letter in step with the sweep's edge. Scripts whose letters join up are kept
 * as whole words, because cutting between joined letters shows.
 */
internal class LyricLetters(line: LyricLine, wrapped: WrappedLyric, private val layout: TextLayoutResult) {
    var count = 0
        private set
    val lefts = FloatArray(line.text.length)
    val rights = FloatArray(line.text.length)
    val widths = FloatArray(line.text.length)
    val rows = IntArray(line.text.length)
    val words = IntArray(line.text.length)
    val starts = LongArray(line.text.length)
    val wordWidths = FloatArray(line.words.size)

    init {
        val text = line.text
        val clusters = BreakIterator.getCharacterInstance().apply { setText(text) }
        val overhang = with(layout.layoutInput.density) { layout.layoutInput.style.fontSize.toPx() } * OVERHANG_EM
        var end = 0
        var latest = Long.MIN_VALUE
        line.words.forEachIndexed { index, word ->
            val start = end
            end = (end + word.text.length).coerceAtMost(text.length)
            val firstLetter = count
            var from = start
            while (from < end && text[from].isWhitespace()) from++
            var last = end
            while (last > from && text[last - 1].isWhitespace()) last--
            val separable = (from until last).all { separable(text[it]) }
            while (from < last) {
                val to = if (separable) clusters.following(from).takeIf { it in from + 1..last } ?: last else last
                add(wrapped, from, to, index)
                from = to
            }
            if (count == firstLetter) return@forEachIndexed
            for (letter in firstLetter until count) wordWidths[index] += widths[letter]
            val duration = (word.endMs - word.startMs).coerceAtLeast(0L)
            var passed = 0f
            for (letter in firstLetter until count) {
                latest = maxOf(latest, word.startMs + (duration * (passed / wordWidths[index])).toLong())
                starts[letter] = latest
                passed += widths[letter]
            }
            lefts[firstLetter] -= overhang
            rights[count - 1] += overhang
        }
    }

    private fun add(wrapped: WrappedLyric, from: Int, to: Int, word: Int) {
        val first = wrapped.offsetOf(from)
        val row = layout.getLineForOffset(first)
        var last = wrapped.offsetOf(to - 1)
        while (last > first && layout.getLineForOffset(last) != row) last--
        val firstBox = layout.getBoundingBox(first)
        val lastBox = layout.getBoundingBox(last)
        val left = minOf(firstBox.left, lastBox.left)
        val right = maxOf(firstBox.right, lastBox.right)
        if (right <= left) return
        lefts[count] = left
        rights[count] = right
        widths[count] = right - left
        rows[count] = row
        words[count] = word
        count++
    }

    fun bounds(letter: Int): Rect =
        Rect(lefts[letter], layout.getLineTop(rows[letter]), rights[letter], layout.getLineBottom(rows[letter]))

    /** How many letters the voice has reached at [positionMs]. */
    fun startedBy(positionMs: Long): Int {
        var low = 0
        var high = count
        while (low < high) {
            val middle = (low + high) ushr 1
            if (starts[middle] <= positionMs) low = middle + 1 else high = middle
        }
        return low
    }

    private companion object {
        const val OVERHANG_EM = 0.08f

        fun separable(char: Char): Boolean = char.isSurrogate() || when (Character.UnicodeScript.of(char.code)) {
            Character.UnicodeScript.LATIN,
            Character.UnicodeScript.GREEK,
            Character.UnicodeScript.CYRILLIC,
            Character.UnicodeScript.HAN,
            Character.UnicodeScript.HIRAGANA,
            Character.UnicodeScript.KATAKANA,
            Character.UnicodeScript.HANGUL,
            Character.UnicodeScript.COMMON,
            Character.UnicodeScript.INHERITED,
            -> true
            else -> false
        }
    }
}
