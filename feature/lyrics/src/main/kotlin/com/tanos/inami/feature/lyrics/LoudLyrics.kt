package com.tanos.inami.feature.lyrics

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.model.LyricLine
import com.tanos.inami.model.Lyrics
import com.tanos.inami.model.LyricsAlignment
import com.tanos.inami.model.LyricsWordStyle

/**
 * Only the line being sung, as large as it fits, with its neighbours small above and below. Songs without timed lyrics
 * show [fallback] instead.
 */
@Composable
fun LoudLyrics(
    ink: Color,
    accent: Color,
    scale: Float,
    modifier: Modifier = Modifier,
    viewModel: LyricsViewModel = hiltViewModel(),
    fallback: @Composable () -> Unit,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val positionMs by viewModel.positionMs.collectAsStateWithLifecycle()
    val style by viewModel.lyricsStyle.collectAsStateWithLifecycle()
    val clock = rememberLyricsPlaybackClock(viewModel)
    val lines = (state.displayedLyrics as? Lyrics.Synced)?.lines.orEmpty()
    if (lines.none { it.text.isNotBlank() }) {
        Column(modifier) {
            if (state.isLoading) {
                Text("Looking for lyrics", style = MaterialTheme.typography.labelLarge, color = ink.copy(alpha = QuietInk))
            }
            Box(Modifier.weight(1f)) { fallback() }
        }
        return
    }
    val live = rememberWordPosition(clock, hasWordTiming = true, positionMs = positionMs)
    LoudLines(
        lines = lines,
        notes = { state.notes?.get(it).orEmpty() },
        positionMs = live,
        ink = ink,
        accent = accent,
        scale = scale,
        wordStyle = style.wordStyle,
        align = when (style.alignment) {
            LyricsAlignment.CENTER -> TextAlign.Center
            LyricsAlignment.END -> TextAlign.End
            else -> TextAlign.Start
        },
        onSeek = viewModel::onSeek,
        modifier = modifier,
    )
}

/** [LoudLyrics] with its lines handed in, for previews that have no song. */
@Composable
fun LoudLines(
    lines: List<LyricLine>,
    positionMs: () -> Long,
    ink: Color,
    accent: Color,
    scale: Float,
    modifier: Modifier = Modifier,
    notes: (Int) -> List<String> = { emptyList() },
    wordStyle: LyricsWordStyle = LyricsWordStyle.SWEEP,
    align: TextAlign = TextAlign.Start,
    onSeek: (Long) -> Unit = {},
) {
    val index = rememberActiveLineIndex(lines, positionMs)
    val motion = InamiMotion.current
    val measurer = rememberTextMeasurer(cacheSize = 0)
    val huge = MaterialTheme.typography.displayLargeEmphasized.copy(textAlign = align)
    AnimatedContent(
        targetState = index,
        transitionSpec = {
            val forward = targetState >= initialState
            val enter = slideInVertically(motion.spatial()) { if (forward) it / 5 else -it / 5 } + fadeIn(motion.effects())
            enter togetherWith (slideOutVertically(motion.spatial()) { if (forward) -it / 5 else it / 5 } + fadeOut(motion.fastEffects()))
        },
        modifier = modifier,
        label = "loudLine",
    ) { shown ->
        // During the change to another song the old number can point past the new lines.
        val line = lines.getOrNull(shown) ?: return@AnimatedContent
        val timed = remember(line, lines) { if (line.words.isNotEmpty()) line else line.withEvenWordTiming(lineEndMs(lines, shown)) }
        Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically)) {
            Neighbour(lines.getOrNull(shown - 1), ink, align, onSeek)
            notes(shown).forEach { note ->
                Text(note, style = MaterialTheme.typography.titleMediumEmphasized, color = accent, textAlign = align, modifier = Modifier.fillMaxWidth())
            }
            BoxWithConstraints(Modifier.fillMaxWidth().weight(1f, fill = false)) {
                val text = line.text.ifBlank { "\u266A" }
                val style = remember(text, huge, scale, constraints) { measurer.loudStyle(text, huge, scale, constraints) }
                if (timed.words.isEmpty()) {
                    Text(text, style = style, color = ink, overflow = TextOverflow.Ellipsis, modifier = Modifier.fillMaxWidth())
                } else {
                    WordSyncedLyricLine(
                        line = timed,
                        positionMs = positionMs,
                        style = style,
                        sungColor = ink,
                        unsungColor = ink.copy(alpha = UnsungInk),
                        wordStyle = wordStyle,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
            Neighbour(lines.getOrNull(shown + 1), ink, align, onSeek)
        }
    }
}

@Composable
private fun Neighbour(line: LyricLine?, ink: Color, align: TextAlign, onSeek: (Long) -> Unit) {
    // Keeps its line while empty, so the big one doesn't jump at the first and last line of a song.
    Text(
        text = line?.text?.ifBlank { null } ?: " ",
        style = MaterialTheme.typography.titleLarge,
        color = ink.copy(alpha = NeighbourInk),
        textAlign = align,
        maxLines = 2,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier.fillMaxWidth().clickable(
            interactionSource = null,
            indication = null,
            enabled = line != null && line.text.isNotBlank(),
            onClickLabel = "Go to this line",
        ) { line?.let { onSeek(it.startMs) } },
    )
}

/** The largest step that fits the height without breaking a word. */
private fun TextMeasurer.loudStyle(text: String, base: TextStyle, scale: Float, constraints: Constraints): TextStyle {
    val longestWord = text.split(' ').maxByOrNull(String::length).orEmpty()
    var smallest = base
    for (step in LoudSteps) {
        val size = (step * scale).coerceAtLeast(SmallestLoud)
        val style = base.copy(fontSize = size.sp, lineHeight = (size * LoudLineHeight).sp)
        smallest = style
        if (measure(longestWord, style, softWrap = false, maxLines = 1).size.width > constraints.maxWidth) continue
        if (measure(text, style, constraints = Constraints(maxWidth = constraints.maxWidth)).size.height <= constraints.maxHeight) return style
    }
    return smallest
}

private val LoudSteps = floatArrayOf(72f, 62f, 54f, 46f, 38f, 32f, 26f)
private const val SmallestLoud = 20f
private const val LoudLineHeight = 1.06f
private const val UnsungInk = 0.38f
private const val NeighbourInk = 0.6f
private const val QuietInk = 0.78f
