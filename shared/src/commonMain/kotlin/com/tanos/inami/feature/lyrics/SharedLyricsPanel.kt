package com.tanos.inami.feature.lyrics

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Translate
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.tanos.inami.model.LyricLine
import com.tanos.inami.model.Lyrics
import com.tanos.inami.model.LyricsLook
import kotlin.math.abs

@Composable
fun SharedLyricsPanel(
    lyrics: Lyrics,
    positionMs: Long,
    onSeek: (Long) -> Unit,
    modifier: Modifier = Modifier,
    textColor: Color = MaterialTheme.colorScheme.onSurface,
    accentColor: Color = MaterialTheme.colorScheme.primary,
    containerColor: Color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.65f),
    look: LyricsLook = LyricsLook.DEFAULT,
    fontScale: Float = 1f,
    showTranslate: Boolean = false,
    translating: Boolean = false,
    translated: Boolean = false,
    onTranslate: () -> Unit = {},
) {
    val bleed = look == LyricsLook.FADED || look == LyricsLook.FULLSCREEN
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(if (bleed) 0.dp else 16.dp),
        color = if (bleed) Color.Transparent else containerColor,
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            when (lyrics) {
                is Lyrics.Synced -> SyncedLyricsContent(
                    lines = lyrics.lines,
                    positionMs = positionMs,
                    textColor = textColor,
                    accentColor = accentColor,
                    onSeek = onSeek,
                    look = look,
                    fontScale = fontScale,
                )

                is Lyrics.Plain -> Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 20.dp, vertical = 16.dp),
                ) {
                    Text(
                        text = lyrics.text,
                        style = MaterialTheme.typography.bodyLarge.scaledLyrics(fontScale),
                        color = textColor,
                    )
                }

                Lyrics.Instrumental -> CenteredHint("Instrumental ♪", textColor)

                Lyrics.None -> CenteredHint("No embedded or sidecar lyrics found", textColor.copy(alpha = 0.6f))
            }

            if (showTranslate) {
                TranslateIconButton(
                    isActive = translated,
                    isTranslating = translating,
                    onClick = onTranslate,
                    tint = textColor,
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(8.dp),
                )
            }
        }
    }
}

@Composable
private fun SyncedLyricsContent(
    lines: List<LyricLine>,
    positionMs: Long,
    textColor: Color,
    accentColor: Color,
    onSeek: (Long) -> Unit,
    look: LyricsLook = LyricsLook.DEFAULT,
    fontScale: Float = 1f,
) {
    val visibleLines = remember(lines) { lines.filter { it.text.isNotBlank() } }
    if (visibleLines.isEmpty()) {
        CenteredHint("♪", textColor)
        return
    }
    val listState = rememberLazyListState()
    val activeIndex = remember(visibleLines, positionMs) {
        activeLineIndex(visibleLines, positionMs)
    }
    LaunchedEffect(activeIndex) {
        listState.animateScrollToItem(
            activeIndex.coerceAtLeast(0),
            scrollOffset = if (look == LyricsLook.CIRCLE) -180 else -220,
        )
    }
    val bleed = look == LyricsLook.FADED || look == LyricsLook.FULLSCREEN
    val listModifier = Modifier
        .fillMaxSize()
        .then(if (bleed) Modifier.verticalFade(96.dp) else Modifier)
        .padding(horizontal = 20.dp)

    LazyColumn(
        state = listState,
        modifier = listModifier,
        contentPadding = PaddingValues(top = if (bleed) 0.dp else 24.dp, bottom = if (bleed) 140.dp else 24.dp),
        verticalArrangement = Arrangement.spacedBy(if (look == LyricsLook.CIRCLE) 14.dp else 10.dp),
    ) {
        itemsIndexed(visibleLines, key = { index, line -> "$index:${line.startMs}" }) { index, line ->
            val isActive = index == activeIndex
            val lineAlpha by animateFloatAsState(
                targetValue = if (isActive) 1f else 0.4f,
                animationSpec = tween(150),
                label = "lyricAlpha",
            )
            val lineModifier = when (look) {
                LyricsLook.CIRCLE -> {
                    val dist = (index - activeIndex).toFloat()
                    Modifier.graphicsLayer {
                        rotationX = (dist * 9f).coerceIn(-40f, 40f)
                        cameraDistance = 14f * density
                        alpha = (1f - abs(dist) * 0.14f).coerceIn(0.3f, 1f)
                    }
                }
                else -> Modifier.graphicsLayer {
                    alpha = lineAlpha
                }
            }
            val baseStyle = when {
                look == LyricsLook.FULLSCREEN -> MaterialTheme.typography.headlineMedium
                look == LyricsLook.FADED -> MaterialTheme.typography.headlineSmall
                isActive -> MaterialTheme.typography.headlineSmall
                else -> MaterialTheme.typography.titleLarge
            }
            Text(
                text = line.text.ifBlank { "♪" },
                style = baseStyle.scaledLyrics(fontScale),
                fontWeight = if (isActive) FontWeight.Bold else FontWeight.Normal,
                color = if (isActive) accentColor else textColor,
                textAlign = if (bleed) TextAlign.Center else TextAlign.Start,
                modifier = Modifier
                    .fillMaxWidth()
                    .then(lineModifier)
                    .clickable { onSeek(line.startMs) }
                    .padding(vertical = 6.dp),
            )
        }
    }
}

private fun Modifier.verticalFade(fade: Dp): Modifier = this
    .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
    .drawWithContent {
        drawContent()
        val fpx = fade.toPx()
        drawRect(
            brush = Brush.verticalGradient(0f to Color.Transparent, 1f to Color.Black, startY = 0f, endY = fpx),
            blendMode = BlendMode.DstIn,
        )
        drawRect(
            brush = Brush.verticalGradient(
                0f to Color.Black, 1f to Color.Transparent,
                startY = size.height - fpx, endY = size.height,
            ),
            blendMode = BlendMode.DstIn,
        )
    }

private fun activeLineIndex(lines: List<LyricLine>, positionMs: Long): Int {
    var low = 0
    var high = lines.lastIndex
    var result = 0
    while (low <= high) {
        val middle = (low + high).ushr(1)
        if (lines[middle].startMs <= positionMs) {
            result = middle
            low = middle + 1
        } else {
            high = middle - 1
        }
    }
    return result
}

private fun TextStyle.scaledLyrics(scale: Float): TextStyle {
    val safeScale = scale.coerceIn(0.7f, 1.6f)
    return copy(
        fontSize = fontSize * safeScale,
        lineHeight = lineHeight * safeScale,
    )
}

@Composable
private fun TranslateIconButton(
    isActive: Boolean,
    isTranslating: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    tint: Color = MaterialTheme.colorScheme.onSurface,
) {
    val alpha by animateFloatAsState(
        targetValue = if (isActive || isTranslating) 0.95f else 0.4f,
        animationSpec = tween(200),
        label = "translateAlpha",
    )
    Box(
        modifier = modifier
            .size(44.dp)
            .clip(CircleShape)
            .semantics {
                contentDescription = when {
                    isTranslating -> "Translating lyrics"
                    isActive -> "Show original lyrics"
                    else -> "Translate lyrics"
                }
                selected = isActive
                if (isTranslating) stateDescription = "Translation in progress"
            }
            .clickable(
                enabled = !isTranslating,
                role = Role.Button,
                onClick = onClick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        if (isTranslating) {
            CircularProgressIndicator(
                modifier = Modifier.size(20.dp),
                color = tint.copy(alpha = 0.9f),
                strokeWidth = 2.dp,
            )
        } else {
            Icon(
                imageVector = Icons.Filled.Translate,
                contentDescription = null,
                tint = if (isActive) MaterialTheme.colorScheme.primary else tint.copy(alpha = alpha),
                modifier = Modifier.size(22.dp),
            )
        }
    }
}

@Composable
private fun CenteredHint(text: String, textColor: Color) {
    Box(Modifier.fillMaxSize().padding(16.dp), contentAlignment = Alignment.Center) {
        Text(
            text = text,
            style = MaterialTheme.typography.bodyLarge,
            color = textColor,
            textAlign = TextAlign.Center,
        )
    }
}
