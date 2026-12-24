package com.tanos.inami.feature.lyrics

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Constraints
import com.tanos.inami.model.LyricLine

/** A lyric with its row breaks written into the text. [breaks] are the original offsets a break was added before. */
@Immutable
internal class WrappedLyric(val text: String, private val breaks: IntArray = IntArray(0)) {
    /** Position in [text] of the character at [original] in the unwrapped lyric. */
    fun offsetOf(original: Int): Int = original + breaks.count { it <= original }
}

/** Breaks [text] before each of [rowStarts]. The space at a break becomes the break, so most lyrics keep their length. */
internal fun wrapLyric(text: String, rowStarts: List<Int>): WrappedLyric {
    val wrapped = StringBuilder(text.length + rowStarts.size)
    val inserted = ArrayList<Int>()
    var from = 0
    for (start in rowStarts) {
        if (start !in 1 until text.length) continue
        wrapped.append(text, from, start)
        from = start
        when (text[start - 1]) {
            '\n' -> Unit
            ' ' -> wrapped[wrapped.lastIndex] = '\n'
            else -> {
                wrapped.append('\n')
                inserted += start
            }
        }
    }
    wrapped.append(text, from, text.length)
    return WrappedLyric(wrapped.toString(), inserted.toIntArray())
}

/**
 * Rows of every lyric as the heavier of the two weights breaks them. The current line is bolder and so wider than the
 * others; left to wrap by itself, words jump to another row the moment a line lights up.
 */
internal class LyricWraps(
    private val lines: List<LyricLine>,
    private val measurer: TextMeasurer?,
    private val style: TextStyle,
    private val widthPx: Int,
) {
    private val cache = arrayOfNulls<WrappedLyric>(lines.size)

    operator fun get(index: Int): WrappedLyric = cache[index] ?: wrap(lines[index].text.ifBlank { "♪" }).also { cache[index] = it }

    private fun wrap(text: String): WrappedLyric {
        if (measurer == null || widthPx <= 0) return WrappedLyric(text)
        val layout = measurer.measure(text, style, constraints = Constraints(maxWidth = widthPx))
        if (layout.lineCount < 2) return WrappedLyric(text)
        return wrapLyric(text, (1 until layout.lineCount).map(layout::getLineStart))
    }
}

@Composable
internal fun rememberLyricWraps(lines: List<LyricLine>, active: TextStyle, inactive: TextStyle, widthPx: Int): LyricWraps {
    val measurer = rememberTextMeasurer(cacheSize = 0)
    return remember(lines, active, inactive, widthPx, measurer) {
        val heavier = if (active.weight >= inactive.weight) active else inactive
        LyricWraps(lines, measurer.takeIf { active != inactive }, heavier, widthPx)
    }
}

private val TextStyle.weight: Int get() = (fontWeight ?: FontWeight.Normal).weight
