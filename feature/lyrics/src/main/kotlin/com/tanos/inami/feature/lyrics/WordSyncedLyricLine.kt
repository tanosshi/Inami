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
import com.tanos.inami.model.LyricsWordStyle
import com.tanos.inami.designsystem.InamiMotion
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.clipPath
import com.tanos.inami.designsystem.LyricWordMotion
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import kotlin.math.min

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
    wordStyle: LyricsWordStyle = LyricsWordStyle.SWEEP,
) {
    var geometry by remember(line) { mutableStateOf<WordGeometry?>(null) }
    // Moving words is decoration: with reduced motion they light up in place.
    val effect = if (wordStyle.moves && !InamiMotion.current.decorative) LyricsWordStyle.FADE else wordStyle
    BasicText(
        text = line.text,
        style = style.copy(color = sungColor),
        onTextLayout = { layout -> geometry = WordGeometry(line, layout) },
        modifier = modifier.drawWithContent {
            val current = geometry
            when {
                current == null -> drawContent()
                effect == LyricsWordStyle.SWEEP -> current.draw(this, positionMs(), sungColor, unsungColor)
                else -> current.drawWordEffect(this, positionMs(), sungColor, unsungColor, effect)
            }
        },
    )
}

private val LyricsWordStyle.moves: Boolean get() = this == LyricsWordStyle.BOUNCE || this == LyricsWordStyle.POP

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
    private val wordLefts = FloatArray(words.size) { Float.NaN }
    private val wordRights = FloatArray(words.size) { Float.NaN }
    private val liftPx = WORD_LIFT.value * layout.layoutInput.density.density
    private val settlingWords = IntArray(MAX_SETTLING_WORDS + 1)
    private val cutout = Path()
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
                wordLefts[index] = minOf(firstBox.left, lastBox.left)
                wordRights[index] = maxOf(firstBox.right, lastBox.right)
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

    /**
     * Words already sung in [sungColor], those to come in [unsungColor], and the word being sung animated by
     * [effect]. Moving effects keep animating the last few words while they settle, so each word is cut out of the
     * plain text first and a moving word leaves no ghost.
     */
    fun drawWordEffect(scope: DrawScope, positionMs: Long, sungColor: Color, unsungColor: Color, effect: LyricsWordStyle) = with(scope) {
        val current = words.indexOfLast { it.startMs <= positionMs }
        if (current < 0) {
            drawText(layout, color = unsungColor)
            return@with
        }
        val left = wordLefts[current]
        val right = wordRights[current]
        if (left.isNaN() || right.isNaN()) {
            draw(this, positionMs, sungColor, unsungColor)
            return@with
        }
        var count = 0
        settlingWords[count++] = current
        if (effect != LyricsWordStyle.FADE) {
            for (index in current - 1 downTo maxOf(0, current - MAX_SETTLING_WORDS)) {
                val word = words[index]
                if (wordLefts[index].isNaN()) continue
                if (LyricWordMotion.isSettling(positionMs - word.startMs, word.endMs - word.startMs)) settlingWords[count++] = index
            }
        }
        cutout.reset()
        for (slot in 0 until count) {
            val index = settlingWords[slot]
            val wordRow = wordRows[index]
            cutout.addRect(Rect(wordLefts[index], rowTops[wordRow], wordRights[index], rowBottoms[wordRow]))
        }
        val row = wordRows[current]
        val top = rowTops[row]
        val bottom = rowBottoms[row]
        val far = size.width * 2f
        clipPath(cutout, clipOp = ClipOp.Difference) {
            drawText(layout, color = unsungColor)
            if (row > 0) clipRect(-far, -size.height, far, top) { drawText(layout, color = sungColor) }
            if (rowRtl[row]) {
                clipRect(right, top, far, bottom) { drawText(layout, color = sungColor) }
            } else {
                clipRect(-far, top, left, bottom) { drawText(layout, color = sungColor) }
            }
        }
        for (slot in count - 1 downTo 0) drawAnimatedWord(this, settlingWords[slot], positionMs, sungColor, unsungColor, effect)
    }

    private fun drawAnimatedWord(
        scope: DrawScope,
        index: Int,
        positionMs: Long,
        sungColor: Color,
        unsungColor: Color,
        effect: LyricsWordStyle,
    ) = with(scope) {
        val word = words[index]
        val duration = word.endMs - word.startMs
        val elapsed = positionMs - word.startMs
        val fraction = if (duration > 0) (elapsed.toFloat() / duration).coerceIn(0f, 1f) else 1f
        val row = wordRows[index]
        val left = wordLefts[index]
        val right = wordRights[index]
        val top = rowTops[row]
        val bottom = rowBottoms[row]
        // The clip sits inside the transform, so it travels with the word and never takes in a neighbour's letters.
        val drawWord: DrawScope.() -> Unit = {
            clipRect(left, top, right, bottom) {
                when {
                    effect == LyricsWordStyle.FADE ->
                        drawText(layout, color = lerp(unsungColor, sungColor, min(1f, fraction * COLOR_SPEED)))
                    fraction >= 1f -> drawText(layout, color = sungColor)
                    else -> drawText(layout, brush = wordFill(left, right, fraction, rowRtl[row], sungColor, unsungColor))
                }
            }
        }
        val lift = LyricWordMotion.lift(elapsed, duration)
        when (effect) {
            LyricsWordStyle.BOUNCE -> translate(top = -liftPx * lift) { drawWord() }
            // Grows from the baseline so a swelling word rises into its own space instead of spilling onto the row below.
            LyricsWordStyle.POP -> scale(1f + POP_SCALE * lift, pivot = Offset((left + right) / 2f, bottom)) { drawWord() }
            else -> drawWord()
        }
    }

    private fun wordFill(left: Float, right: Float, fraction: Float, rtl: Boolean, sungColor: Color, unsungColor: Color): Brush {
        val travel = (right - left + featherPx) * fraction
        return if (rtl) {
            val edge = right - travel
            Brush.horizontalGradient(listOf(unsungColor, sungColor), startX = edge, endX = edge + featherPx)
        } else {
            val edge = left + travel
            Brush.horizontalGradient(listOf(sungColor, unsungColor), startX = edge - featherPx, endX = edge)
        }
    }

    private fun distance(row: Int, x: Float): Float = if (rowRtl[row]) rowOrigins[row] - x else x - rowOrigins[row]

    private fun stretch(distance: Float, rowLength: Float): Float =
        if (rowLength > 0f) distance * (rowLength + featherPx) / rowLength else featherPx

    private companion object {
        val FEATHER = 10.dp

        /** Predicted timing is approximate, so its edge is wider and reads as a sweep rather than exact words. */
        val ESTIMATED_FEATHER = 28.dp

        val WORD_LIFT = 4.dp
        const val POP_SCALE = 0.07f
        const val COLOR_SPEED = 2.5f

        /** Earlier words that may still be settling behind the one being sung. */
        const val MAX_SETTLING_WORDS = 3
    }
}
