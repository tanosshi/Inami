package com.tanos.inami.feature.lyrics

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tanos.inami.designsystem.component.InamiTopBar
import com.tanos.inami.model.LyricLine
import com.tanos.inami.model.Lyrics

@Composable
fun LyricsRoute(
    modifier: Modifier = Modifier,
    onNavigateUp: (() -> Unit)? = null,
    viewModel: LyricsViewModel = hiltViewModel(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val positionMs by viewModel.positionMs.collectAsStateWithLifecycle()
    val progressiveGlow by viewModel.progressiveLyricGlowEnabled.collectAsStateWithLifecycle()
    LyricsScreen(
        state = uiState,
        positionMs = positionMs,
        onSeek = viewModel::onSeek,
        onLoad = viewModel::onLoad,
        onNavigateUp = onNavigateUp,
        progressiveGlow = progressiveGlow,
        modifier = modifier,
    )
}

@Composable
fun LyricsScreen(
    state: LyricsUiState,
    positionMs: Long,
    onSeek: (Long) -> Unit,
    onLoad: () -> Unit,
    modifier: Modifier = Modifier,
    onNavigateUp: (() -> Unit)? = null,
    progressiveGlow: Boolean = false,
) {
    Scaffold(
        modifier = modifier.fillMaxSize(),
        topBar = {
            InamiTopBar(
                title = state.title.ifBlank { "Lyrics" },
                onNavigateUp = onNavigateUp,
            )
        },
    ) { innerPadding ->
        when (val lyrics = state.lyrics) {
            is Lyrics.Synced -> SyncedLyricsView(
                lines = lyrics.lines,
                positionMs = positionMs,
                onSeek = onSeek,
                contentPadding = innerPadding,
                progressiveGlow = progressiveGlow,
            )

            is Lyrics.Plain -> PlainLyricsView(
                text = lyrics.text,
                contentPadding = innerPadding,
            )

            Lyrics.Instrumental -> CenteredLabel(
                label = "Instrumental",
                modifier = Modifier.padding(innerPadding),
            )

            Lyrics.None -> LoadLyricsPrompt(
                isLoading = state.isLoading,
                canLoad = state.canLoad,
                errorMessage = state.errorMessage,
                onLoad = onLoad,
                modifier = Modifier.padding(innerPadding),
            )
        }
    }
}

@Composable
private fun SyncedLyricsView(
    lines: List<LyricLine>,
    positionMs: Long,
    onSeek: (Long) -> Unit,
    contentPadding: PaddingValues,
    progressiveGlow: Boolean = false,
) {
    val activeIndex = remember(positionMs, lines) { activeLineIndex(lines, positionMs) }
    val listState = rememberLazyListState()

    LaunchedEffect(activeIndex, lines.size) {
        if (lines.isNotEmpty()) {
            listState.animateScrollToItem(activeIndex, scrollOffset = -240)
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        state = listState,
        contentPadding = contentPadding,
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        itemsIndexed(lines, key = { index, line -> "$index:${line.startMs}" }) { index, line ->
            val isActive = index == activeIndex
            val lineAlpha by animateFloatAsState(
                targetValue = if (isActive) 1f else 0.45f,
                label = "lyricAlpha",
            )
            val baseColor = MaterialTheme.colorScheme.onSurface
            val glowColor = MaterialTheme.colorScheme.primary
            val dimColor = MaterialTheme.colorScheme.onSurfaceVariant
            val rowModifier = Modifier
                .fillMaxWidth()
                .alpha(lineAlpha)
                .clickable { onSeek(line.startMs) }
                .padding(horizontal = 24.dp, vertical = 6.dp)
            if (progressiveGlow && isActive) {
                val nextStartMs = lines.getOrNull(index + 1)?.startMs
                val progress = lineProgress(line, nextStartMs, positionMs)
                Text(
                    text = buildGlowingLine(line.text, progress, glowColor, dimColor),
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Start,
                    modifier = rowModifier,
                )
            } else {
                Text(
                    text = line.text,
                    color = baseColor,
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = if (isActive) FontWeight.Bold else FontWeight.Normal,
                    textAlign = TextAlign.Start,
                    modifier = rowModifier,
                )
            }
        }
    }
}

internal fun activeLineIndex(lines: List<LyricLine>, positionMs: Long): Int =
    lines.indexOfLast { it.startMs <= positionMs }.coerceAtLeast(0)

internal fun lineProgress(line: LyricLine, nextStartMs: Long?, positionMs: Long): Float {
    val end = nextStartMs ?: (line.startMs + 4_000L)
    val span = (end - line.startMs).coerceAtLeast(1L)
    return ((positionMs - line.startMs).toFloat() / span.toFloat()).coerceIn(0f, 1f)
}

private fun buildGlowingLine(
    text: String,
    progress: Float,
    glowColor: androidx.compose.ui.graphics.Color,
    dimColor: androidx.compose.ui.graphics.Color,
) = buildAnnotatedString {
    if (text.isEmpty()) {
        append(text)
        return@buildAnnotatedString
    }
    val litCount = (text.length * progress).toInt().coerceIn(0, text.length)
    if (litCount > 0) {
        withStyle(SpanStyle(color = glowColor)) { append(text.substring(0, litCount)) }
    }
    if (litCount < text.length) {
        withStyle(SpanStyle(color = dimColor)) { append(text.substring(litCount)) }
    }
}

@Composable
private fun PlainLyricsView(
    text: String,
    contentPadding: PaddingValues,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(contentPadding)
            .padding(horizontal = 24.dp, vertical = 16.dp),
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurface,
        )
    }
}

@Composable
private fun CenteredLabel(
    label: String,
    modifier: Modifier = Modifier,
) {
    Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Text(
            text = label,
            style = MaterialTheme.typography.titleLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun LoadLyricsPrompt(
    isLoading: Boolean,
    canLoad: Boolean,
    errorMessage: String?,
    onLoad: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp),
            modifier = Modifier.padding(24.dp),
        ) {
            Text(
                text = "No lyrics yet",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
                textAlign = TextAlign.Center,
            )
            if (errorMessage != null) {
                Text(
                    text = errorMessage,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.error,
                    textAlign = TextAlign.Center,
                )
            }
            if (isLoading) {
                CircularProgressIndicator()
            } else {
                Button(onClick = onLoad, enabled = canLoad) {
                    Text("Load lyrics")
                }
            }
        }
    }
}
