package com.tanos.inami.feature.lyrics

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.layout.layout
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tanos.inami.designsystem.InamiTheme
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.model.LyricLine
import com.tanos.inami.model.Lyrics
import com.tanos.inami.model.LyricsLook
import com.tanos.inami.model.LyricsStyle
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlin.math.abs

/** Widens the content by [shift] to the left while keeping its own slot, so it can run past the edge it sits in. */
private fun Modifier.reachLeft(shift: androidx.compose.ui.unit.Dp): Modifier =
    if (shift == 0.dp) {
        this
    } else {
        layout { measurable, constraints ->
            val extra = shift.roundToPx()
            val widened = if (constraints.hasBoundedWidth) {
                constraints.copy(minWidth = constraints.minWidth + extra, maxWidth = constraints.maxWidth + extra)
            } else {
                constraints
            }
            val placeable = measurable.measure(widened)
            layout((placeable.width - extra).coerceAtLeast(0), placeable.height) { placeable.place(-extra, 0) }
        }
    }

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
    style: LyricsStyle = LyricsStyle(),
    fontScale: Float = 1f,
    clock: LyricsPlaybackClock? = null,
) {
    val presentation = rememberLyricsPresentation(look, style, fontScale, textColor, accentColor, containerColor)
    Surface(
        modifier = modifier.reachLeft(presentation.leftShift),
        shape = RoundedCornerShape(if (presentation.fadeEdges) 0.dp else 16.dp),
        color = presentation.surfaceColor,
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            when (val lyrics = state.displayedLyrics) {
                is Lyrics.Synced -> SyncedPanel(
                    lines = lyrics.lines,
                    positionMs = positionMs,
                    clock = clock,
                    presentation = presentation,
                    onSeek = onSeek,
                )

                is Lyrics.Plain -> Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 20.dp, vertical = 16.dp),
                ) {
                    Text(
                        text = lyrics.text,
                        style = presentation.inactiveStyle.copy(
                            fontSize = presentation.inactiveStyle.fontSize * PlainLyricsScale,
                            lineHeight = presentation.inactiveStyle.lineHeight * PlainLyricsScale,
                        ),
                        color = presentation.textColor,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }

                Lyrics.Instrumental -> CenteredHint("Instrumental ♪", presentation.textColor)

                Lyrics.None -> Column(
                    modifier = Modifier.fillMaxSize().padding(16.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    Text(
                        text = state.errorMessage ?: "No lyrics yet",
                        style = MaterialTheme.typography.bodyMedium,
                        color = presentation.textColor.copy(alpha = 0.7f),
                        textAlign = TextAlign.Center,
                    )
                    TextButton(onClick = onLoad, enabled = state.canLoad, shapes = ButtonDefaults.shapes()) {
                        Text(if (state.isLoading) "Loading…" else "Load lyrics", color = accentColor)
                    }
                }
            }

            state.credit?.let { credit ->
                LyricsCredit(
                    text = credit,
                    color = presentation.textColor,
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(start = 20.dp, end = 64.dp, bottom = 12.dp),
                )
            }
            if (state.translateIconVisible) {
                TranslateIconButton(
                    isActive = state.showTranslated,
                    isTranslating = state.isTranslating,
                    onClick = onToggleTranslate,
                    tint = presentation.textColor,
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

internal fun Modifier.verticalFade(top: Dp, bottom: Dp): Modifier = this
    .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
    .drawWithContent {
        drawContent()
        val topPx = top.toPx()
        val bottomPx = bottom.toPx()
        if (topPx > 0f) {
            drawRect(
                brush = Brush.verticalGradient(0f to Color.Transparent, 1f to Color.Black, startY = 0f, endY = topPx),
                blendMode = BlendMode.DstIn,
            )
        }
        drawRect(
            brush = Brush.verticalGradient(
                0f to Color.Black, 1f to Color.Transparent,
                startY = size.height - bottomPx, endY = size.height,
            ),
            blendMode = BlendMode.DstIn,
        )
    }

@Composable
private fun SyncedPanel(
    lines: List<LyricLine>,
    positionMs: Long,
    clock: LyricsPlaybackClock?,
    presentation: LyricsPresentation,
    onSeek: (Long) -> Unit,
) {
    val hasWordTiming = remember(lines) { lines.any { it.words.isNotEmpty() } }
    val needsFrameClock = hasWordTiming || presentation.fillsLines || presentation.continuousScroll
    val livePosition = rememberWordPosition(clock, needsFrameClock, positionMs)
    val activeIndex = rememberActiveLineIndex(lines, livePosition)
    if (presentation.look == LyricsLook.STATIC) {
        StaticLyricsPanel(
            lines = lines,
            activeIndex = activeIndex,
            livePosition = livePosition,
            presentation = presentation,
            onSeek = onSeek,
        )
        return
    }

    BoxWithConstraints(Modifier.fillMaxSize()) {
        val viewport = maxHeight
        val anchor = viewport * presentation.anchorFraction
        // A new song starts at its own current line instead of scrolling over from the last song's position.
        val listState = remember(lines) { LazyListState(firstVisibleItemIndex = activeIndex) }
        val dragged by listState.interactionSource.collectIsDraggedAsState()
        var followPaused by remember { mutableStateOf(false) }
        val gapPx = with(LocalDensity.current) { presentation.lineGap.toPx() }

        LaunchedEffect(dragged) {
            if (dragged) {
                followPaused = true
            } else if (followPaused) {
                delay(ResumeFollowDelayMs)
                followPaused = false
            }
        }
        if (presentation.continuousScroll) {
            ContinuousFollow(listState, lines, livePosition, clock, positionMs, gapPx, followPaused)
        } else {
            LaunchedEffect(activeIndex, followPaused, presentation.scrollSpec) {
                if (!followPaused) listState.bringToAnchor(activeIndex, presentation)
            }
        }

        LazyColumn(
            state = listState,
            modifier = Modifier
                .fillMaxSize()
                .then(
                    if (presentation.fadeEdges) {
                        Modifier.verticalFade(top = minOf(TopEdgeFade, anchor * 0.75f), bottom = BottomEdgeFade)
                    } else {
                        Modifier
                    },
                )
                .padding(horizontal = 20.dp),
            contentPadding = PaddingValues(top = anchor, bottom = (viewport - anchor).coerceAtLeast(0.dp)),
            verticalArrangement = Arrangement.spacedBy(presentation.lineGap),
        ) {
            itemsIndexed(lines, key = { index, line -> "$index:${line.startMs}" }) { index, line ->
                LyricRow(
                    lines = lines,
                    index = index,
                    distance = index - activeIndex,
                    livePosition = livePosition,
                    presentation = presentation,
                    onSeek = onSeek,
                )
            }
        }
    }
}

private suspend fun LazyListState.bringToAnchor(index: Int, presentation: LyricsPresentation) {
    val item = layoutInfo.visibleItemsInfo.firstOrNull { it.index == index }
    if (item == null) {
        animateScrollToItem(index)
        return
    }
    val delta = item.offset.toFloat()
    if (abs(delta) >= 1f) animateScrollBy(delta, presentation.scrollSpec)
}

@Composable
private fun ContinuousFollow(
    listState: LazyListState,
    lines: List<LyricLine>,
    livePosition: () -> Long,
    clock: LyricsPlaybackClock?,
    positionMs: Long,
    gapPx: Float,
    paused: Boolean,
) {
    val currentPosition by rememberUpdatedState(livePosition)
    fun align() {
        val position = currentPosition()
        val index = activeLineIndex(lines, position)
        val item = listState.layoutInfo.visibleItemsInfo.firstOrNull { it.index == index } ?: return
        val start = lines[index].startMs
        val fraction = ((position - start).toFloat() / (lineEndMs(lines, index) - start)).coerceIn(0f, 1f)
        val target = item.offset + fraction * (item.size + gapPx)
        if (abs(target) > 0.5f) listState.dispatchRawDelta(target)
    }
    LaunchedEffect(listState, lines, paused, clock) {
        if (paused) return@LaunchedEffect
        snapshotFlow { clock?.advancing?.value == true }.collectLatest { advancing ->
            val index = activeLineIndex(lines, currentPosition())
            if (listState.layoutInfo.visibleItemsInfo.none { it.index == index }) listState.scrollToItem(index)
            if (!advancing) {
                withFrameNanos { }
                align()
                return@collectLatest
            }
            while (true) {
                withFrameNanos { }
                val active = activeLineIndex(lines, currentPosition())
                if (listState.layoutInfo.visibleItemsInfo.none { it.index == active }) listState.scrollToItem(active)
                align()
            }
        }
    }
    LaunchedEffect(positionMs, paused) {
        if (!paused && clock?.advancing?.value != true) {
            val index = activeLineIndex(lines, currentPosition())
            if (listState.layoutInfo.visibleItemsInfo.none { it.index == index }) listState.scrollToItem(index)
            withFrameNanos { }
            align()
        }
    }
}

@Composable
private fun LyricRow(
    lines: List<LyricLine>,
    index: Int,
    distance: Int,
    livePosition: () -> Long,
    presentation: LyricsPresentation,
    onSeek: (Long) -> Unit,
) {
    val haptic = LocalHapticController.current
    val line = lines[index]
    val isActive = distance == 0
    val emphasis by animateFloatAsState(
        targetValue = if (isActive) 1f else 0f,
        animationSpec = presentation.emphasisSpec,
        label = "lyricEmphasis",
    )
    val restingAlpha = presentation.alphaFor(distance)
    val alpha by animateFloatAsState(restingAlpha, presentation.emphasisSpec, label = "lyricAlpha")
    val blurPx = with(LocalDensity.current) { presentation.blurFor(distance).toPx() }
    val blur by animateFloatAsState(blurPx, presentation.emphasisSpec, label = "lyricBlur")
    val rowModifier = Modifier
        .fillMaxWidth()
        .graphicsLayer {
            this.alpha = alpha
            if (presentation.growActiveLine) {
                val scale = InactiveLineScale + (1f - InactiveLineScale) * emphasis
                scaleX = scale
                scaleY = scale
                transformOrigin = presentation.transformOrigin
            }
            if (presentation.wheel) {
                rotationX = (distance * 9f).coerceIn(-40f, 40f)
                cameraDistance = 14f * density
            }
            renderEffect = if (blur > 0.5f) BlurEffect(blur, blur, TileMode.Decal) else null
        }
        .clickable {
            haptic.microDialPrecision()
            onSeek(line.startMs)
        }
        .padding(vertical = 6.dp)
    val timedLine = when {
        !isActive -> null
        line.words.isNotEmpty() -> line
        presentation.fillsLines && line.text.isNotBlank() -> remember(line, lines) {
            line.withEvenWordTiming(lineEndMs(lines, index))
        }
        else -> null
    }
    if (timedLine != null) {
        WordSyncedLyricLine(
            line = timedLine,
            positionMs = livePosition,
            style = presentation.activeStyle,
            sungColor = presentation.sungColor,
            unsungColor = presentation.unsungColor,
            modifier = rowModifier,
            wordStyle = presentation.wordStyle,
        )
    } else {
        Text(
            text = line.text.ifBlank { "♪" },
            style = if (isActive) presentation.activeStyle else presentation.inactiveStyle,
            color = presentation.textColor,
            modifier = rowModifier,
        )
    }
}

@Composable
internal fun LyricsCredit(text: String, color: Color, modifier: Modifier = Modifier) {
    AnimatedContent(
        targetState = text,
        transitionSpec = { fadeIn() togetherWith fadeOut() },
        label = "lyricsCredit",
        modifier = modifier,
    ) { credit ->
        Text(
            text = credit,
            style = MaterialTheme.typography.labelSmall,
            color = color.copy(alpha = 0.6f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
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

private val TopEdgeFade = 96.dp
private val BottomEdgeFade = 72.dp
private const val ResumeFollowDelayMs = 2_500L
private const val InactiveLineScale = 0.92f
private const val PlainLyricsScale = 0.8f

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
