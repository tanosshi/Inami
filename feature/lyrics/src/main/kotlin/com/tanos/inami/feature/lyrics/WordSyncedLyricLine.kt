package com.tanos.inami.feature.lyrics

import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.style.ResolvedTextDirection
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tanos.inami.designsystem.component.rememberLivePlaybackPositionMs
import com.tanos.inami.model.LyricLine
import com.tanos.inami.model.PlaybackPositionState

/** Position samples and play state the lyric views need to light words up between controller ticks. */
@Stable
class LyricsPlaybackClock(
    val position: State<PlaybackPositionState>,
    val advancing: State<Boolean>,
)

@Composable
fun rememberLyricsPlaybackClock(viewModel: LyricsViewModel): LyricsPlaybackClock {
    val position = viewModel.livePosition.collectAsStateWithLifecycle()
    val advancing = viewModel.isAdvancing.collectAsStateWithLifecycle()
    return remember(position, advancing) { LyricsPlaybackClock(position, advancing) }
}

/**
 * Frame-accurate position for word-timed lyrics, falling back to the coarse [positionMs] without a clock.
 * The frame loop only runs while word-timed lyrics are playing.
 */
@Composable
internal fun rememberWordPosition(
    clock: LyricsPlaybackClock?,
    hasWordTiming: Boolean,
    positionMs: Long,
): () -> Long {
    if (clock == null || !hasWordTiming) return { positionMs }
    val live = rememberLivePlaybackPositionMs(clock.position, advancing = clock.advancing.value)
    return remember(live) { { live.longValue } }
}

/** Active line index that follows the frame clock, recomposing only when the line actually changes. */
@Composable
internal fun rememberActiveLineIndex(lines: List<LyricLine>, positionMs: () -> Long): Int {
    val currentPosition by rememberUpdatedState(positionMs)
    val index by remember(lines) { derivedStateOf { activeLineIndex(lines, currentPosition()) } }
    return index
}

/**
 * The active line of word-timed lyrics: unsung words in [unsungColor], sung words in [sungColor], and a soft edge
 * sweeping through the words in reading order. Everything after layout happens in the draw phase, so the
 * per-frame [positionMs] reads never recompose.
 */
@Composable
internal fun WordSyncedLyricLine(
    line: LyricLine,
    positionMs: () -> Long,
    style: TextStyle,
    sungColor: Color,
    unsungColor: Color,
    modifier: Modifier = Modifier,
) {
    var geometry by remember(line) { mutableStateOf<WordGeometry?>(null) }
    BasicText(
        text = line.text,
        style = style.copy(color = sungColor),
        onTextLayout = { layout -> geometry = WordGeometry(line, layout) },
        modifier = modifier.drawWithContent {
            val current = geometry
            if (current == null) drawContent() else current.draw(this, positionMs(), sungColor, unsungColor)
        },
    )
}

/**
 * One soft edge sweeps each visual row continuously from word to word. Every word owns the stretch from its own
 * leading edge to the next word's (its trailing space included), and the row's sweep is stretched by the feather so
 * the edge starts fully outside the row and ends fully past it. Restarting the gradient per word made the edge jump
 * back a feather at every boundary, which read as the fill stalling at each word end.
 */
private class WordGeometry(line: LyricLine, private val layout: TextLayoutResult) {
    private val words = line.words
    private val featherPx = (if (line.wordsEstimated) ESTIMATED_FEATHER else FEATHER).value * layout.layoutInput.density.density
    private val rowCount = layout.lineCount
    private val rowTops = FloatArray(rowCount) { layout.getLineTop(it) }
    private val rowBottoms = FloatArray(rowCount) { layout.getLineBottom(it) }
    private val rowRtl = BooleanArray(rowCount)
    private val rowOrigins = FloatArray(rowCount) { Float.NaN }
    private val wordRows = IntArray(words.size)
    private val sweepStarts = FloatArray(words.size)
    private val sweepEnds = FloatArray(words.size)

    init {
        val text = layout.layoutInput.text.text
        val leads = FloatArray(words.size) { Float.NaN }
        val trails = FloatArray(words.size) { Float.NaN }
        var end = 0
        var row = 0
        words.forEachIndexed { index, word ->
            val start = end
            end = (end + word.text.length).coerceAtMost(text.length)
            var first = start
            while (first < end && text[first].isWhitespace()) first++
            if (first < end) {
                row = layout.getLineForOffset(first)
                var last = minOf(end, layout.getLineEnd(row, visibleEnd = true)) - 1
                while (last > first && text[last].isWhitespace()) last--
                val rtl = layout.getParagraphDirection(first) == ResolvedTextDirection.Rtl
                val firstBox = layout.getBoundingBox(first)
                val lastBox = layout.getBoundingBox(last)
                if (rowOrigins[row].isNaN()) {
                    rowRtl[row] = rtl
                    rowOrigins[row] = if (rtl) firstBox.right else firstBox.left
                }
                leads[index] = distance(row, if (rtl) firstBox.right else firstBox.left)
                trails[index] = distance(row, if (rtl) lastBox.left else lastBox.right)
            }
            wordRows[index] = row
        }
        val rowLengths = FloatArray(rowCount)
        words.indices.forEach { index ->
            if (!trails[index].isNaN()) rowLengths[wordRows[index]] = maxOf(rowLengths[wordRows[index]], trails[index])
        }
        var nextLead = Float.NaN
        var nextRow = -1
        for (index in words.indices.reversed()) {
            val wordRow = wordRows[index]
            val length = rowLengths[wordRow]
            val stop = if (nextRow == wordRow && !nextLead.isNaN()) nextLead else length
            val lead = leads[index].takeUnless(Float::isNaN) ?: stop
            sweepStarts[index] = stretch(lead.coerceIn(0f, stop), length)
            sweepEnds[index] = stretch(stop, length)
            if (!leads[index].isNaN()) {
                nextLead = leads[index]
                nextRow = wordRow
            }
        }
    }

    fun draw(scope: DrawScope, positionMs: Long, sungColor: Color, unsungColor: Color) = with(scope) {
        val current = words.indexOfLast { it.startMs <= positionMs }
        if (current < 0) {
            drawText(layout, color = unsungColor)
            return@with
        }
        val word = words[current]
        val row = wordRows[current]
        val fraction = if (word.endMs > word.startMs) {
            ((positionMs - word.startMs).toFloat() / (word.endMs - word.startMs)).coerceIn(0f, 1f)
        } else {
            1f
        }
        val sweep = sweepStarts[current] + (sweepEnds[current] - sweepStarts[current]) * fraction
        val origin = rowOrigins[row].takeUnless(Float::isNaN) ?: 0f
        val brush = if (rowRtl[row]) {
            val edge = origin - sweep
            Brush.horizontalGradient(listOf(unsungColor, sungColor), startX = edge, endX = edge + featherPx)
        } else {
            val edge = origin + sweep
            Brush.horizontalGradient(listOf(sungColor, unsungColor), startX = edge - featherPx, endX = edge)
        }
        val left = -size.width
        val right = size.width * 2f
        val top = rowTops[row]
        val bottom = rowBottoms[row]
        if (row > 0) clipRect(left, -size.height, right, top) { drawText(layout, color = sungColor) }
        clipRect(left, if (row == 0) -size.height else top, right, if (row == rowCount - 1) size.height * 2f else bottom) {
            drawText(layout, brush = brush)
        }
        if (row < rowCount - 1) clipRect(left, bottom, right, size.height * 2f) { drawText(layout, color = unsungColor) }
    }

    private fun distance(row: Int, x: Float): Float = if (rowRtl[row]) rowOrigins[row] - x else x - rowOrigins[row]

    private fun stretch(distance: Float, rowLength: Float): Float =
        if (rowLength > 0f) distance * (rowLength + featherPx) / rowLength else featherPx

    private companion object {
        val FEATHER = 10.dp

        /** Predicted timing is approximate, so its edge is wider and reads as a sweep rather than exact words. */
        val ESTIMATED_FEATHER = 28.dp
    }
}
