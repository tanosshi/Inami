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
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipPath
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
 * The active line of word-timed lyrics: unsung words in [unsungColor], sung words in [sungColor], and the word
 * being sung filling left to right with a soft edge. Everything after layout happens in the draw phase, so the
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

private class WordGeometry(line: LyricLine, private val layout: TextLayoutResult) {
    private val words = line.words
    private val textLength = layout.layoutInput.text.length
    private val wordEnds = IntArray(words.size).also { ends ->
        var offset = 0
        words.forEachIndexed { index, word ->
            offset = (offset + word.text.length).coerceAtMost(textLength)
            ends[index] = offset
        }
    }
    private val sungPaths = arrayOfNulls<Path>(words.size)
    private val wordBounds = arrayOfNulls<Rect>(words.size)
    private val wrapsLines = BooleanArray(words.size) { index ->
        val start = wordStart(index)
        val end = wordEnds[index]
        end > start && layout.getLineForOffset(start) != layout.getLineForOffset(end - 1)
    }
    private val featherPx = (if (line.wordsEstimated) ESTIMATED_FEATHER else FEATHER).value * layout.layoutInput.density.density

    fun draw(scope: DrawScope, positionMs: Long, sungColor: Color, unsungColor: Color) = with(scope) {
        drawText(layout, color = unsungColor)
        val current = words.indexOfLast { it.startMs <= positionMs }
        if (current < 0) return@with
        val word = words[current]
        val inProgress = positionMs < word.endMs && word.endMs > word.startMs && !wrapsLines[current]
        val completed = if (inProgress) current - 1 else current
        if (completed >= 0) {
            clipPath(sungPath(completed)) { drawText(layout, color = sungColor) }
        }
        if (inProgress) {
            val bounds = bounds(current)
            val fraction = ((positionMs - word.startMs).toFloat() / (word.endMs - word.startMs)).coerceIn(0f, 1f)
            val rtl = layout.getBidiRunDirection(wordStart(current)) == ResolvedTextDirection.Rtl
            val edge = if (rtl) bounds.right - bounds.width * fraction else bounds.left + bounds.width * fraction
            val brush = if (rtl) {
                Brush.horizontalGradient(listOf(unsungColor, sungColor), startX = edge, endX = edge + featherPx)
            } else {
                Brush.horizontalGradient(listOf(sungColor, unsungColor), startX = edge - featherPx, endX = edge)
            }
            clipRect(bounds.left, bounds.top, bounds.right, bounds.bottom) { drawText(layout, brush = brush) }
        }
    }

    private fun wordStart(index: Int): Int = if (index == 0) 0 else wordEnds[index - 1]

    private fun sungPath(index: Int): Path =
        sungPaths[index] ?: layout.getPathForRange(0, wordEnds[index]).also { sungPaths[index] = it }

    private fun bounds(index: Int): Rect =
        wordBounds[index] ?: layout.getPathForRange(wordStart(index), wordEnds[index]).getBounds()
            .also { wordBounds[index] = it }

    private companion object {
        val FEATHER = 10.dp

        /** Predicted timing is approximate, so its edge is wider and reads as a sweep rather than exact words. */
        val ESTIMATED_FEATHER = 28.dp
    }
}
