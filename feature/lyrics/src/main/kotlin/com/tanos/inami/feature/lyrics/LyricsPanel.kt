package com.tanos.inami.feature.lyrics

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tanos.inami.designsystem.InamiTheme
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.model.LyricLine
import com.tanos.inami.model.Lyrics
import com.tanos.inami.model.LyricsLook
import kotlin.math.abs


@Composable
fun EmbeddedLyricsContent(
    state: LyricsUiState,
    positionMs: Long,
    onSeek: (Long) -> Unit,
    onLoad: () -> Unit,
    onToggleTranslate: () -> Unit,
    modifier: Modifier = Modifier,
    textColor: Color = MaterialTheme.colorScheme.onSurface,
    accentColor: Color = MaterialTheme.colorScheme.primary,
    containerColor: Color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.65f),
    look: LyricsLook = LyricsLook.DEFAULT,
    fontScale: Float = 1f,
    clock: LyricsPlaybackClock? = null,
) {
    val bleed = look == LyricsLook.FADED
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(if (bleed) 0.dp else 16.dp),
        color = if (bleed) Color.Transparent else containerColor,
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            when (val lyrics = state.displayedLyrics) {
                is Lyrics.Synced -> SyncedPanel(
                    lines = lyrics.lines,
                    positionMs = positionMs,
                    clock = clock,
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
                        .padding(16.dp),
                ) {
                    Text(
                        text = lyrics.text,
                        style = MaterialTheme.typography.bodyLarge.scaledLyrics(fontScale),
                        color = textColor,
                    )
                }

                Lyrics.Instrumental -> CenteredHint("Instrumental ♪", textColor)

                Lyrics.None -> Column(
                    modifier = Modifier.fillMaxSize().padding(16.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    Text(
                        text = state.errorMessage ?: "No lyrics yet",
                        style = MaterialTheme.typography.bodyMedium,
                        color = textColor.copy(alpha = 0.7f),
                        textAlign = TextAlign.Center,
                    )
                    TextButton(onClick = onLoad, enabled = state.canLoad, shapes = ButtonDefaults.shapes()) {
                        Text(if (state.isLoading) "Loading…" else "Load lyrics", color = accentColor)
                    }
                }
            }

            if (state.translateIconVisible) {
                TranslateIconButton(
                    isActive = state.showTranslated,
                    isTranslating = state.isTranslating,
                    onClick = onToggleTranslate,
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
fun rememberCurrentLyricLine(viewModel: LyricsViewModel = hiltViewModel()): LyricLine? {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val positionMs by viewModel.positionMs.collectAsStateWithLifecycle()
    val lyrics = state.displayedLyrics
    val lines = (lyrics as? Lyrics.Synced)?.lines ?: return null
    if (lines.isEmpty()) return null
    return remember(lines, positionMs) {
        lines.getOrNull(activeLineIndex(lines, positionMs))
    }
}

@Composable
fun rememberLyricsAvailable(
    viewModel: LyricsViewModel = hiltViewModel(),
    expectedSongId: Long? = null,
): Boolean {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    if (expectedSongId != null && state.songId != expectedSongId) return false
    return when (val lyrics = state.lyrics) {
        is Lyrics.Synced -> lyrics.lines.any { it.text.isNotBlank() }
        is Lyrics.Plain -> lyrics.text.isNotBlank()
        Lyrics.Instrumental, Lyrics.None -> false
    }
}

private fun Modifier.verticalFade(fade: androidx.compose.ui.unit.Dp): Modifier = this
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

@Composable
private fun SyncedPanel(
    lines: List<LyricLine>,
    positionMs: Long,
    clock: LyricsPlaybackClock?,
    textColor: Color,
    accentColor: Color,
    onSeek: (Long) -> Unit,
    look: LyricsLook = LyricsLook.DEFAULT,
    fontScale: Float = 1f,
) {
    val listState = rememberLazyListState()
    val haptic = LocalHapticController.current
    val hasWordTiming = remember(lines) { lines.any { it.words.isNotEmpty() } }
    val wordPositionMs = rememberWordPosition(clock, hasWordTiming, positionMs)
    val activeIndex = rememberActiveLineIndex(lines, wordPositionMs)
    LaunchedEffect(activeIndex) {
        listState.animateScrollToItem(activeIndex.coerceAtLeast(0), scrollOffset = -240)
    }
    val bleed = look == LyricsLook.FADED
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
        itemsIndexed(lines, key = { index, line -> "$index:${line.startMs}" }) { index, line ->
            val isActive = index == activeIndex
            val lineModifier = when (look) {
                LyricsLook.CIRCLE -> {
                    val dist = (index - activeIndex).toFloat()
                    Modifier.graphicsLayer {
                        rotationX = (dist * 9f).coerceIn(-40f, 40f)
                        cameraDistance = 14f * density
                        alpha = (1f - abs(dist) * 0.14f).coerceIn(0.3f, 1f)
                    }
                }
                else -> Modifier
            }
            val lineStyle = (
                if (bleed) MaterialTheme.typography.headlineMedium else MaterialTheme.typography.headlineSmall
            ).scaledLyrics(fontScale).copy(
                fontWeight = if (isActive) FontWeight.Bold else FontWeight.Normal,
                textAlign = if (bleed) TextAlign.Center else TextAlign.Start,
            )
            val rowModifier = Modifier
                .fillMaxWidth()
                .then(lineModifier)
                .clickable {
                    haptic.microDialPrecision()
                    onSeek(line.startMs)
                }
                .padding(vertical = 6.dp)
            if (isActive && line.words.isNotEmpty()) {
                WordSyncedLyricLine(
                    line = line,
                    positionMs = wordPositionMs,
                    style = lineStyle,
                    sungColor = textColor,
                    unsungColor = textColor.copy(alpha = 0.45f),
                    modifier = rowModifier,
                )
            } else {
                Text(
                    text = line.text.ifBlank { "♪" },
                    style = lineStyle,
                    color = if (isActive) textColor else textColor.copy(alpha = 0.45f),
                    modifier = rowModifier,
                )
            }
        }
    }
}

private fun TextStyle.scaledLyrics(scale: Float): TextStyle {
    val safeScale = scale.coerceIn(0.7f, 1.6f)
    return copy(
        fontSize = fontSize * safeScale,
        lineHeight = lineHeight * safeScale,
    )
}

@Composable
private fun CenteredHint(text: String, textColor: Color) {
    Box(Modifier.fillMaxSize().padding(16.dp), contentAlignment = Alignment.Center) {
        Text(
            text = text,
            style = MaterialTheme.typography.bodyMedium,
            color = textColor.copy(alpha = 0.7f),
        )
    }
}

@Preview(showBackground = true)
@Composable
private fun EmbeddedLyricsContentPreview() {
    val sampleLines = listOf(
        LyricLine(0L, "First line of the song"),
        LyricLine(5000L, "Second line is here"),
        LyricLine(10000L, "Third line follows")
    )
    InamiTheme {
        EmbeddedLyricsContent(
            state = LyricsUiState(lyrics = Lyrics.Synced(sampleLines)),
            positionMs = 6000L,
            onSeek = {},
            onLoad = {},
            onToggleTranslate = {},
            modifier = Modifier.height(300.dp)
        )
    }
}
