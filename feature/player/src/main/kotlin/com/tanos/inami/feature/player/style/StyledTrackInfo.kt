package com.tanos.inami.feature.player.style

import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.sp
import com.tanos.inami.designsystem.component.TaggedTitle
import com.tanos.inami.model.PlayerControlStyle
import com.tanos.inami.model.PlayerTitleSize
import com.tanos.inami.model.Song

@Composable
internal fun StyledTrackInfo(
    song: Song,
    titleSize: PlayerTitleSize,
    marquee: Boolean,
    modifier: Modifier = Modifier,
    horizontalAlignment: Alignment.Horizontal = Alignment.Start,
    textAlign: TextAlign = TextAlign.Start,
    onTitleLineCountChanged: (Int) -> Unit = {},
) {
    val (titleStyle, artistStyle) = trackInfoStyles(LocalPlayerStyle.current.controlStyle, titleSize)
    val scroll = if (marquee) Modifier.graphicsLayer {}.basicMarquee(iterations = Int.MAX_VALUE, initialDelayMillis = MarqueeDelayMs) else Modifier
    Column(modifier = modifier.fillMaxWidth(), horizontalAlignment = horizontalAlignment) {
        TaggedTitle(
            title = song.title,
            modifier = scroll,
            style = titleStyle,
            maxLines = if (marquee) 1 else 2,
            onTextLayout = { onTitleLineCountChanged(it.lineCount) },
        )
        Text(
            text = song.artist,
            modifier = scroll,
            style = artistStyle,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            textAlign = textAlign,
            overflow = if (marquee) TextOverflow.Clip else TextOverflow.Ellipsis,
        )
    }
}

@Composable
internal fun trackInfoStyles(controlStyle: PlayerControlStyle, size: PlayerTitleSize): Pair<TextStyle, TextStyle> {
    val type = MaterialTheme.typography
    return when (controlStyle) {
        PlayerControlStyle.MATERIAL -> when (size) {
            PlayerTitleSize.COMPACT -> type.titleLargeEmphasized
            PlayerTitleSize.REGULAR -> type.headlineSmallEmphasized
            PlayerTitleSize.LARGE -> type.headlineMediumEmphasized
        } to (if (size == PlayerTitleSize.LARGE) type.titleLarge else type.titleMedium)
        PlayerControlStyle.GLASS -> {
            val titleSp = when (size) {
                PlayerTitleSize.COMPACT -> 24
                PlayerTitleSize.REGULAR -> 28
                PlayerTitleSize.LARGE -> 32
            }
            type.headlineMedium.copy(
                fontSize = titleSp.sp,
                lineHeight = (titleSp + 6).sp,
                fontWeight = FontWeight.ExtraBold,
                letterSpacing = (-0.3).sp,
            ) to type.titleMedium.copy(
                fontSize = (titleSp * 0.64f).sp,
                fontWeight = FontWeight.SemiBold,
            )
        }
        PlayerControlStyle.PLAIN -> {
            val titleSp = when (size) {
                PlayerTitleSize.COMPACT -> 18
                PlayerTitleSize.REGULAR -> 21
                PlayerTitleSize.LARGE -> 25
            }
            type.titleLarge.copy(
                fontSize = titleSp.sp,
                lineHeight = (titleSp + 5).sp,
                fontWeight = FontWeight.SemiBold,
                letterSpacing = (-0.2).sp,
            ) to type.titleLarge.copy(
                fontSize = titleSp.sp,
                lineHeight = (titleSp + 5).sp,
                fontWeight = FontWeight.Normal,
                letterSpacing = (-0.2).sp,
            )
        }
    }
}

private const val MarqueeDelayMs = 2_000
