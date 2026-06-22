package com.tanos.inami.feature.lyrics.overlay

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.tanos.inami.designsystem.appFontFamily

@Composable
fun FloatingLyricsOverlayContent(
    lines: List<String>,
    activeIndex: Int,
    style: FloatingLyricsStyle,
    modifier: Modifier = Modifier,
) {
    val background = style.bgColor?.let { Color(it.toULong()) }
        ?: MaterialTheme.colorScheme.surface.copy(alpha = 0.82f)
    val textColor = style.textColor?.let { Color(it.toULong()) }
        ?: MaterialTheme.colorScheme.onSurface
    val fontFamily = appFontFamily(style.font)
    val lineCount = style.lineCount.coerceAtLeast(1)

    val window = if (lines.isEmpty()) {
        emptyList()
    } else {
        val start = activeIndex.coerceIn(0, lines.lastIndex)
        lines.subList(start, minOf(start + lineCount, lines.size))
    }

    Column(
        modifier = modifier
            .widthIn(max = 320.dp)
            .clip(RoundedCornerShape(style.cornerRadiusDp.dp))
            .background(background)
            .padding(style.paddingDp.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        if (window.isEmpty()) {
            Text(
                text = "♪",
                color = textColor,
                fontFamily = fontFamily,
                fontSize = style.fontSizeSp.sp,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center,
            )
        } else {
            window.forEachIndexed { index, text ->
                val isActive = index == 0
                Text(
                    text = text.ifBlank { "♪" },
                    color = if (isActive) textColor else textColor.copy(alpha = 0.6f),
                    fontFamily = fontFamily,
                    fontSize = style.fontSizeSp.sp,
                    fontWeight = if (isActive) FontWeight.Bold else FontWeight.Normal,
                    textAlign = TextAlign.Center,
                )
            }
        }
    }
}
