package com.tanos.inami.feature.lyrics.overlay

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.tanos.inami.model.AppFont
import com.tanos.inami.model.FloatingLyricAnimation

@Composable
fun FloatingLyricLine(
    line: String?,
    modifier: Modifier = Modifier,
    style: FloatingLyricsStyle = DefaultSingleLineStyle,
) {
    FloatingLyricsOverlayContent(
        lines = listOfNotNull(line?.takeIf { it.isNotBlank() }),
        activeIndex = 0,
        style = style.copy(lineCount = 1),
        modifier = modifier,
    )
}

private val DefaultSingleLineStyle = FloatingLyricsStyle(
    bgColor = null,
    textColor = null,
    font = AppFont.AUTO,
    fontSizeSp = 16,
    cornerRadiusDp = 16,
    paddingDp = 16,
    lineCount = 1,
    locked = false,
    animation = FloatingLyricAnimation.FADE,
    opacity = 100,
    noBackground = false,
    autoContrast = false,
)
