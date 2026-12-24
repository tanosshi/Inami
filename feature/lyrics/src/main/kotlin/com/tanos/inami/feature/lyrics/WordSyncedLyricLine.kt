package com.tanos.inami.feature.lyrics

import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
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
import com.tanos.inami.designsystem.component.LocalPlaybackScrub
import com.tanos.inami.designsystem.component.rememberLivePlaybackPositionMs
import com.tanos.inami.model.LyricLine
import com.tanos.inami.model.PlaybackPositionState
import com.tanos.inami.model.LyricsWordStyle
import com.tanos.inami.designsystem.InamiMotion
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.clipPath
import com.tanos.inami.designsystem.LyricWordMotion
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import kotlin.math.abs
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull

/** Position samples and play state the lyric views need to light words up between controller ticks. */
@Stable
class LyricsPlaybackClock(
    val position: State<PlaybackPositionState>,
    val advancing: State<Boolean>,
    /** Lyrics time under a finger on the seek bar, which the lyrics follow instead of playback. */
    val scrub: State<Long?> = mutableStateOf(null),
)

@Composable
fun rememberLyricsPlaybackClock(viewModel: LyricsViewModel): LyricsPlaybackClock {
    val position = viewModel.livePosition.collectAsStateWithLifecycle()
    val advancing = viewModel.isAdvancing.collectAsStateWithLifecycle()
    val bar = LocalPlaybackScrub.current
    val scrub = remember(viewModel) { mutableStateOf<Long?>(null) }
    LaunchedEffect(viewModel, bar) {
        snapshotFlow { bar.fraction }.collectLatest { fraction ->
            if (fraction != null) {
                scrub.value = viewModel.lyricsTimeAtFraction(fraction)
                return@collectLatest
            }
            val released = scrub.value ?: return@collectLatest
            // Playback reports the seek a little after the finger lifts; letting go sooner would flick back to the old line.
            withTimeoutOrNull(SCRUB_SETTLE_MS) {
                snapshotFlow { position.value.positionMs }.first { abs(it - released) <= SCRUB_SETTLED_WITHIN_MS }
                repeat(2) { withFrameNanos { } }
            }
            scrub.value = null
        }
    }
    return remember(position, advancing, scrub) { LyricsPlaybackClock(position, advancing, scrub) }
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
    if (clock == null) return { positionMs }
    if (!hasWordTiming) return { clock.scrub.value ?: positionMs }
    val live = rememberLivePlaybackPositionMs(clock.position, advancing = clock.advancing.value)
    return remember(live, clock) { { clock.scrub.value ?: live.longValue } }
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
    wrapped: WrappedLyric = remember(line.text) { WrappedLyric(line.text) },
) {
    var geometry by remember(line, wrapped) { mutableStateOf<WordGeometry?>(null) }
    // Moving words is decoration: with reduced motion they light up in place.
    val effect = if (wordStyle.moves && !InamiMotion.current.decorative) LyricsWordStyle.FADE else wordStyle
    BasicText(
        text = wrapped.text,
        style = style.copy(color = sungColor),
        onTextLayout = { layout -> geometry = WordGeometry(line, wrapped, layout) },
        modifier = modifier.drawWithContent {
            geometry?.draw(this, positionMs(), sungColor, unsungColor, effect) ?: drawContent()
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
private class WordGeometry(private val line: LyricLine, private val wrapped: WrappedLyric, private val layout: TextLayoutResult) {
    private val words = line.words
    private val featherPx = (if (line.wordsEstimated) ESTIMATED_FEATHER else FEATHER).value * layout.layoutInput.density.density
    private val rowCount = layout.lineCount
    private val rowTops = FloatArray(rowCount) { layout.getLineTop(it) }
    private val rowBottoms = FloatArray(rowCount) { layout.getLineBottom(it) }
    private val rowRtl = BooleanArray(rowCount)
    private val rowOrigins = FloatArray(rowCount) { Float.NaN }
    private val wordRows = IntArray(words.size)
    private val emPx = with(layout.layoutInput.density) { layout.layoutInput.style.fontSize.toPx() }
    private val hopPx = HOP_HEIGHT.value * layout.layoutInput.density.density
    private val cutout = Path()
    private val letters by lazy(LazyThreadSafetyMode.NONE) { LyricLetters(line, wrapped, layout) }
    private val amounts by lazy(LazyThreadSafetyMode.NONE) { FloatArray(letters.count) }
    private val sweepStarts = FloatArray(words.size)
    private val sweepEnds = FloatArray(words.size)

    init {
        val text = line.text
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
                val from = wrapped.offsetOf(first)
                row = layout.getLineForOffset(from)
                var last = end - 1
                while (last > first && (text[last].isWhitespace() || layout.getLineForOffset(wrapped.offsetOf(last)) != row)) last--
                val rtl = layout.getParagraphDirection(from) == ResolvedTextDirection.Rtl
                val firstBox = layout.getBoundingBox(from)
                val lastBox = layout.getBoundingBox(wrapped.offsetOf(last))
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

    fun draw(scope: DrawScope, positionMs: Long, sungColor: Color, unsungColor: Color, effect: LyricsWordStyle) = with(scope) {
        val current = words.indexOfLast { it.startMs <= positionMs }
        when {
            current < 0 -> drawText(layout, color = unsungColor)
            effect == LyricsWordStyle.SWEEP || letters.count == 0 ->
                drawSweep(wordRows[current], sweepBrush(current, positionMs, sungColor, unsungColor), sungColor, unsungColor)
            effect == LyricsWordStyle.FADE -> drawFade(positionMs, sungColor, unsungColor)
            else -> drawMoving(current, positionMs, sungColor, unsungColor, effect)
        }
    }

    private fun sweepBrush(current: Int, positionMs: Long, sungColor: Color, unsungColor: Color): Brush {
        val word = words[current]
        val row = wordRows[current]
        val fraction = if (word.endMs > word.startMs) {
            ((positionMs - word.startMs).toFloat() / (word.endMs - word.startMs)).coerceIn(0f, 1f)
        } else {
            1f
        }
        val sweep = sweepStarts[current] + (sweepEnds[current] - sweepStarts[current]) * fraction
        val origin = rowOrigins[row].takeUnless(Float::isNaN) ?: 0f
        return if (rowRtl[row]) {
            val edge = origin - sweep
            Brush.horizontalGradient(listOf(unsungColor, sungColor), startX = edge, endX = edge + featherPx)
        } else {
            val edge = origin + sweep
            Brush.horizontalGradient(listOf(sungColor, unsungColor), startX = edge - featherPx, endX = edge)
        }
    }

    private fun DrawScope.drawSweep(row: Int, brush: Brush, sungColor: Color, unsungColor: Color) = drawRows(
        row = row,
        above = { drawText(layout, color = sungColor) },
        within = { drawText(layout, brush = brush) },
        below = { drawText(layout, color = unsungColor) },
    )

    private inline fun DrawScope.drawRows(
        row: Int,
        above: DrawScope.() -> Unit,
        within: DrawScope.() -> Unit,
        below: DrawScope.() -> Unit,
    ) {
        val left = -size.width
        val right = size.width * 2f
        val top = if (row == 0) -size.height else rowTops[row]
        val bottom = if (row == rowCount - 1) size.height * 2f else rowBottoms[row]
        if (row > 0) clipRect(left, -size.height, right, top) { above() }
        clipRect(left, top, right, bottom) { within() }
        if (row < rowCount - 1) clipRect(left, bottom, right, size.height * 2f) { below() }
    }

    /** Every letter eases from one colour to the other by itself, a few of them at a time. */
    private fun DrawScope.drawFade(positionMs: Long, sungColor: Color, unsungColor: Color) {
        val lit = letters.startedBy(positionMs - LyricWordMotion.FADE_MS)
        val started = letters.startedBy(positionMs)
        cutout.reset()
        for (index in lit until started) cutout.addRect(letters.bounds(index))
        clipPath(cutout, clipOp = ClipOp.Difference) {
            if (lit == 0) {
                drawText(layout, color = unsungColor)
            } else {
                val row = letters.rows[lit - 1]
                val edge = if (rowRtl[row]) letters.lefts[lit - 1] else letters.rights[lit - 1]
                val (left, right) = if (rowRtl[row]) unsungColor to sungColor else sungColor to unsungColor
                drawRows(
                    row = row,
                    above = { drawText(layout, color = sungColor) },
                    within = {
                        clipRect(left = -size.width, top = -size.height, right = edge, bottom = size.height * 2f) { drawText(layout, color = left) }
                        clipRect(left = edge, top = -size.height, right = size.width * 2f, bottom = size.height * 2f) { drawText(layout, color = right) }
                    },
                    below = { drawText(layout, color = unsungColor) },
                )
            }
        }
        for (index in lit until started) {
            val color = lerp(unsungColor, sungColor, LyricWordMotion.fade(positionMs - letters.starts[index]))
            letters.bounds(index).let { clipRect(it.left, it.top, it.right, it.bottom) { drawText(layout, color = color) } }
        }
    }

    /**
     * The sweep, with the letters it has just passed lifted out of the text and drawn on their own. They are cut out
     * of the resting text first, so a moving letter leaves no ghost.
     */
    private fun DrawScope.drawMoving(current: Int, positionMs: Long, sungColor: Color, unsungColor: Color, effect: LyricsWordStyle) {
        val swells = effect == LyricsWordStyle.POP
        var to = letters.startedBy(positionMs)
        var from = to
        while (from > 0 && positionMs < settledAt(from - 1, swells)) from--
        if (swells && to > from) {
            // A swelling letter pushes the rest of its word aside, so words move as a whole.
            while (from > 0 && letters.words[from - 1] == letters.words[from]) from--
            while (to < letters.count && letters.words[to] == letters.words[to - 1]) to++
        }
        cutout.reset()
        for (index in from until to) {
            val elapsed = positionMs - letters.starts[index]
            amounts[index] = if (swells) {
                val word = words[letters.words[index]]
                LyricWordMotion.swell(elapsed, word.endMs - letters.starts[index]) * swellOf(letters.words[index])
            } else {
                LyricWordMotion.hop(elapsed)
            }
            cutout.addRect(letters.bounds(index))
        }
        val row = wordRows[current]
        val brush = sweepBrush(current, positionMs, sungColor, unsungColor)
        clipPath(cutout, clipOp = ClipOp.Difference) { drawSweep(row, brush, sungColor, unsungColor) }

        fun DrawScope.letter(index: Int) = letters.bounds(index).let { box ->
            // The clip sits inside the transform, so it travels with the letter and never takes in a neighbour.
            clipRect(box.left, box.top, box.right, box.bottom) {
                when {
                    letters.rows[index] < row -> drawText(layout, color = sungColor)
                    letters.rows[index] > row -> drawText(layout, color = unsungColor)
                    else -> drawText(layout, brush = brush)
                }
            }
        }
        if (!swells) {
            for (index in from until to) translate(top = -hopPx * amounts[index]) { letter(index) }
            return
        }
        var runStart = from
        while (runStart < to) {
            var runEnd = runStart
            var growth = 0f
            while (runEnd < to && letters.words[runEnd] == letters.words[runStart] && letters.rows[runEnd] == letters.rows[runStart]) {
                growth += letters.widths[runEnd] * amounts[runEnd]
                runEnd++
            }
            var shift = -growth / 2f
            for (index in runStart until runEnd) {
                val grown = letters.widths[index] * amounts[index]
                val pivot = Offset((letters.lefts[index] + letters.rights[index]) / 2f, layout.getLineBaseline(letters.rows[index]))
                translate(left = shift + grown / 2f) { scale(1f + amounts[index], pivot) { letter(index) } }
                shift += grown
            }
            runStart = runEnd
        }
    }

    private fun settledAt(letter: Int, swells: Boolean): Long =
        if (swells) {
            maxOf(words[letters.words[letter]].endMs, letters.starts[letter]) + LyricWordMotion.RELEASE_MS + SWELL_GRACE_MS
        } else {
            letters.starts[letter] + LyricWordMotion.HOP_MS
        }

    /** Held notes swell further than quick ones, and a word never grows by more than the spaces around it can take. */
    private fun swellOf(word: Int): Float {
        val held = ((words[word].endMs - words[word].startMs - 150L) / 500f).coerceIn(0f, 1f)
        val room = MAX_SWELL_EM * emPx / letters.wordWidths[word].coerceAtLeast(1f)
        return minOf(MAX_SWELL, room) * (0.6f + 0.4f * held)
    }

    private fun distance(row: Int, x: Float): Float = if (rowRtl[row]) rowOrigins[row] - x else x - rowOrigins[row]

    private fun stretch(distance: Float, rowLength: Float): Float =
        if (rowLength > 0f) distance * (rowLength + featherPx) / rowLength else featherPx

    private companion object {
        val FEATHER = 10.dp

        /** Predicted timing is approximate, so its edge is wider and reads as a sweep rather than exact words. */
        val ESTIMATED_FEATHER = 28.dp

        /** Stays inside the row's own padding, which is all the space a fading row's layer has. */
        val HOP_HEIGHT = 5.dp
        const val MAX_SWELL = 0.1f
        const val MAX_SWELL_EM = 0.24f
        const val SWELL_GRACE_MS = 140L
    }
}

private const val SCRUB_SETTLE_MS = 900L
private const val SCRUB_SETTLED_WITHIN_MS = 600L
