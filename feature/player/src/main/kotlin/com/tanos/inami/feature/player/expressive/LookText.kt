package com.tanos.inami.feature.player.expressive

import androidx.compose.foundation.basicMarquee
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.Placeholder
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.sp
import com.tanos.inami.designsystem.LocalReducedMotion
import com.tanos.inami.designsystem.component.tabularFigures
import com.tanos.inami.feature.player.style.playerArtistLink
import com.tanos.inami.feature.player.formatTime
import com.tanos.inami.model.PlayerTitleSize
import com.tanos.inami.model.PlayerStyle
import com.tanos.inami.model.Song

/** The steps the Title size setting moves along; each layout names the one it was drawn in. */
internal enum class TitleStep { TITLE, SMALL, MEDIUM, LARGE, DISPLAY, HUGE }

@Composable
private fun TitleStep.style(): TextStyle = with(MaterialTheme.typography) {
    when (this@style) {
        TitleStep.TITLE -> titleLargeEmphasized
        TitleStep.SMALL -> headlineSmallEmphasized
        TitleStep.MEDIUM -> headlineMediumEmphasized
        TitleStep.LARGE -> headlineLargeEmphasized
        TitleStep.DISPLAY -> displaySmallEmphasized
        TitleStep.HUGE -> displayMediumEmphasized
    }
}

@Composable
internal fun titleStyle(step: TitleStep, size: PlayerTitleSize): TextStyle {
    val shift = when (size) {
        PlayerTitleSize.COMPACT -> -1
        PlayerTitleSize.REGULAR -> 0
        PlayerTitleSize.LARGE -> 1
    }
    return TitleStep.entries[(step.ordinal + shift).coerceIn(TitleStep.entries.indices)].style()
}

@Composable
internal fun LookTitle(song: Song, style: PlayerStyle, step: TitleStep, modifier: Modifier = Modifier, centered: Boolean = false, maxLines: Int = 2) {
    val moving = style.marqueeTitle && !LocalReducedMotion.current
    Text(
        text = song.title,
        style = titleStyle(step, style.titleSize),
        color = LocalContentColor.current,
        textAlign = if (centered) TextAlign.Center else TextAlign.Start,
        maxLines = if (moving) 1 else maxLines,
        overflow = TextOverflow.Ellipsis,
        modifier = if (moving) {
            modifier.graphicsLayer {}.basicMarquee(iterations = Int.MAX_VALUE, initialDelayMillis = MarqueeRestMs)
        } else {
            modifier
        },
    )
}

@Composable
internal fun LookArtist(song: Song, modifier: Modifier = Modifier, style: TextStyle = MaterialTheme.typography.titleMedium) {
    Text(
        text = song.artist,
        style = style,
        color = LocalContentColor.current.copy(alpha = ArtistInk),
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = modifier.playerArtistLink(song.artist),
    )
}

/** Elapsed time, or the time under the finger. Recomposes once a second at most. */
@Composable
internal fun ElapsedText(seek: LookSeek, style: TextStyle, modifier: Modifier = Modifier, remaining: Boolean = false, color: Color = LocalContentColor.current) {
    val seconds = seek.shownSeconds
    val shown = if (remaining) (seek.durationMs / 1000L - seconds).coerceAtLeast(0L) else seconds
    val text = formatTime(shown * 1000L)
    Text(if (remaining) "\u2212$text" else text, modifier, color, style = style.tabularFigures(), maxLines = 1)
}

@Composable
internal fun TotalText(seek: LookSeek, remaining: Boolean, style: TextStyle, modifier: Modifier = Modifier, color: Color = LocalContentColor.current) {
    if (remaining) {
        ElapsedText(seek, style, modifier, remaining = true, color = color)
    } else {
        Text(formatTime(seek.durationMs), modifier, color, style = style.tabularFigures(), maxLines = 1)
    }
}

/**
 * The largest of [sizes] at which [text] fits into [constraints] without cutting a word in half. [placeholders] stand
 * for pictures between the letters and grow with the text.
 */
internal fun TextMeasurer.fittingStyle(
    text: AnnotatedString,
    base: TextStyle,
    sizes: List<Int>,
    constraints: Constraints,
    placeholder: ((Int) -> AnnotatedString.Range<Placeholder>)? = null,
): TextStyle {
    val longestWord = text.text.split(' ', '\n').maxByOrNull(String::length).orEmpty()
    for (size in sizes) {
        val style = base.sized(size)
        if (size != sizes.last()) {
            val word = measure(longestWord, style, softWrap = false, maxLines = 1)
            if (word.size.width > constraints.maxWidth) continue
        }
        val layout = measure(
            text = text,
            style = style,
            constraints = Constraints(maxWidth = constraints.maxWidth),
            placeholders = listOfNotNull(placeholder?.invoke(size)),
        )
        if (layout.size.height <= constraints.maxHeight) return style
    }
    return base.sized(sizes.last())
}

internal fun TextStyle.sized(size: Int): TextStyle = copy(fontSize = size.sp, lineHeight = (size * HugeLineHeight).sp)

@Composable
internal fun rememberFittingStyle(
    text: AnnotatedString,
    base: TextStyle,
    sizes: List<Int>,
    constraints: Constraints,
    placeholder: ((Int) -> AnnotatedString.Range<Placeholder>)? = null,
): TextStyle {
    val measurer = rememberTextMeasurer(cacheSize = 0)
    return remember(measurer, text, base, sizes, constraints) { measurer.fittingStyle(text, base, sizes, constraints, placeholder) }
}

/** [largest] and the steps below it, scaled by the listener's text size. */
internal fun hugeSizes(largest: Int, percent: Int): List<Int> =
    listOf(1f, 0.88f, 0.76f, 0.66f, 0.56f, 0.46f, 0.38f).map { (largest * it * percent / 100f).toInt().coerceAtLeast(SmallestHuge) }.distinct()

private const val SmallestHuge = 22
private const val HugeLineHeight = 1.08f
private const val ArtistInk = 0.78f
private const val MarqueeRestMs = 2_000
