package com.tanos.inami.feature.lyrics

import android.content.Context
import android.content.Intent
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Reply
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Translate
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.TabRowDefaults
import androidx.compose.material3.TabRowDefaults.tabIndicatorOffset
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.request.crossfade
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.designsystem.InamiTheme
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.designsystem.artworkBlur
import com.tanos.inami.designsystem.component.ArtworkImage
import com.tanos.inami.designsystem.component.SnackbarHost
import com.tanos.inami.model.LyricLine
import com.tanos.inami.model.Lyrics
import com.tanos.inami.model.LyricsAttribution

@Composable
fun LyricsRoute(
    modifier: Modifier = Modifier,
    onNavigateUp: (() -> Unit)? = null,
    viewModel: LyricsViewModel = hiltViewModel(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val positionMs by viewModel.positionMs.collectAsStateWithLifecycle()
    val clock = rememberLyricsPlaybackClock(viewModel)
    LyricsScreen(
        state = uiState,
        positionMs = positionMs,
        clock = clock,
        onSeek = viewModel::onSeek,
        onLoad = viewModel::onLoad,
        onTogglePlayPause = viewModel::onTogglePlayPause,
        onNavigateUp = onNavigateUp,
        onToggleTranslate = viewModel::onToggleTranslate,
        onTranslationErrorShown = viewModel::onTranslationErrorShown,
        modifier = modifier,
    )
}

@Composable
fun LyricsScreen(
    state: LyricsUiState,
    positionMs: Long,
    onSeek: (Long) -> Unit,
    onLoad: () -> Unit,
    onTogglePlayPause: () -> Unit,
    modifier: Modifier = Modifier,
    onNavigateUp: (() -> Unit)? = null,
    onToggleTranslate: () -> Unit = {},
    onTranslationErrorShown: () -> Unit = {},
    clock: LyricsPlaybackClock? = null,
) {
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(YoutubeHeaderColor),
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            YoutubeLyricsHeader(
                state = state,
                onTogglePlayPause = onTogglePlayPause,
                onNavigateUp = onNavigateUp,
            )
            YoutubeLyricsPanel(
                state = state,
                positionMs = positionMs,
                onSeek = onSeek,
                onLoad = onLoad,
                onToggleTranslate = onToggleTranslate,
                onTranslationErrorShown = onTranslationErrorShown,
                clock = clock,
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
fun YoutubeLyricsPanel(
    state: LyricsUiState,
    positionMs: Long,
    onSeek: (Long) -> Unit,
    onLoad: () -> Unit,
    modifier: Modifier = Modifier,
    onToggleTranslate: () -> Unit = {},
    onTranslationErrorShown: () -> Unit = {},
    clock: LyricsPlaybackClock? = null,
    onOpenQueue: (() -> Unit)? = null,
    onOpenRelated: (() -> Unit)? = null,
) {
    val context = LocalContext.current
    val haptic = LocalHapticController.current
    val snackbarHostState = remember { SnackbarHostState() }
    LaunchedEffect(state.translationError) {
        state.translationError?.let { message ->
            onTranslationErrorShown()
            snackbarHostState.showSnackbar(message)
        }
    }
    val shareText = remember(state.displayedLyrics, state.notes, state.title, state.artist, state.lyrics.attribution) {
        lyricsShareText(state.title, state.artist, state.displayedLyrics, state.notes, state.lyrics.attribution)
    }
    Box(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(topStart = 12.dp, topEnd = 12.dp))
            .background(YoutubePanelColor),
    ) {
        val backdrop = remember(state.artworkUri, context) {
            ImageRequest.Builder(context).data(state.artworkUri).crossfade(true).build()
        }
        AsyncImage(
            model = backdrop,
            contentDescription = null,
            modifier = Modifier
                .fillMaxSize()
                .artworkBlur(110.dp)
                .alpha(0.24f),
            contentScale = ContentScale.Crop,
        )
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        colorStops = arrayOf(
                            0f to Color.Black.copy(alpha = 0.34f),
                            0.20f to Color.Transparent,
                            0.72f to Color.Transparent,
                            1f to YoutubeHeaderColor.copy(alpha = 0.78f),
                        ),
                    ),
                ),
        )

        Column(modifier = Modifier.fillMaxSize()) {
            if (onOpenQueue != null || onOpenRelated != null) YoutubeTabs(onOpenQueue, onOpenRelated)
            Box(modifier = Modifier.weight(1f)) {
                // Quick fade between the original and translated lyrics.
                Crossfade(
                    targetState = state.displayedLyrics,
                    animationSpec = InamiMotion.current.effects(),
                    label = "lyricsSwap",
                ) { lyrics ->
                    // The lyrics fading out keep to themselves: the notes already belong to the new ones.
                    val notes = state.notes.takeIf { lyrics === state.displayedLyrics }
                    when (lyrics) {
                        is Lyrics.Synced -> SyncedLyricsView(
                            lines = lyrics.lines,
                            notes = notes,
                            positionMs = positionMs,
                            clock = clock,
                            onSeek = onSeek,
                            contentPadding = PaddingValues(bottom = 124.dp),
                        )

                        is Lyrics.Plain -> PlainLyricsView(
                            lyrics = lyrics,
                            notes = notes,
                            contentPadding = PaddingValues(bottom = 124.dp),
                        )

                        Lyrics.Instrumental -> CenteredLabel(label = "Instrumental")

                        Lyrics.None -> LoadLyricsPrompt(
                            isLoading = state.isLoading,
                            canLoad = state.canLoad,
                            errorMessage = state.errorMessage,
                            onLoad = onLoad,
                        )
                    }
                }
            }
        }

        Box(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .height(148.dp)
                .background(
                    Brush.verticalGradient(
                        colors = listOf(Color.Transparent, YoutubeHeaderColor.copy(alpha = 0.94f)),
                    ),
                ),
        )
        ShareButton(
            enabled = shareText != null,
            onClick = {
                val text = shareText ?: return@ShareButton
                haptic.quickClick()
                shareLyrics(context, state.title, text)
            },
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(bottom = if (state.credit != null) 48.dp else 28.dp),
        )
        state.credit?.let { credit ->
            LyricsCredit(
                text = credit,
                color = Color.White,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .padding(start = 56.dp, end = 56.dp, bottom = 8.dp),
            )
        }
        SnackbarHost(
            hostState = snackbarHostState,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(bottom = if (state.credit != null) 108.dp else 88.dp),
        )
        if (state.translateIconVisible) {
            TranslateIconButton(
                isActive = state.showTranslated,
                isNote = state.translationAbove,
                isTranslating = state.isTranslating,
                onClick = onToggleTranslate,
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .navigationBarsPadding()
                    .padding(end = 8.dp, bottom = 8.dp),
            )
        }
    }
}

@Composable
internal fun TranslateIconButton(
    isActive: Boolean,
    isTranslating: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    tint: Color = Color.White,
    /** The translation sits above the original instead of in its place. */
    isNote: Boolean = false,
) {
    val alpha by animateFloatAsState(
        targetValue = if (isActive || isTranslating) 0.9f else 0.35f,
        animationSpec = InamiMotion.current.effects(),
        label = "translateAlpha",
    )
    val haptic = LocalHapticController.current
    Box(
        modifier = modifier
            .size(48.dp)
            .clip(CircleShape)
            .semantics {
                contentDescription = when {
                    isTranslating -> "Translating lyrics"
                    isActive && isNote -> "Hide translation"
                    isActive -> "Show original lyrics"
                    else -> "Translate lyrics"
                }
                selected = isActive
                if (isTranslating) stateDescription = "Translation in progress"
            }
            .clickable(
                enabled = !isTranslating,
                role = Role.Button,
                onClick = {
                    haptic.toggleSwitch()
                    onClick()
                },
            ),
        contentAlignment = Alignment.Center,
    ) {
        if (isTranslating) {
            LoadingIndicator(
                modifier = Modifier.size(32.dp),
                color = tint.copy(alpha = 0.9f),
            )
        } else {
            Icon(
                imageVector = Icons.Filled.Translate,
                contentDescription = null,
                tint = tint.copy(alpha = alpha),
                modifier = Modifier.size(24.dp),
            )
        }
    }
}

@Composable
fun YoutubeLyricsHeader(
    state: LyricsUiState,
    onTogglePlayPause: () -> Unit,
    @Suppress("UNUSED_PARAMETER") onNavigateUp: (() -> Unit)?,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 68.dp)
            .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ArtworkImage(
            model = state.artworkUri,
            contentDescription = null,
            modifier = Modifier.size(48.dp),
            shape = MaterialTheme.shapes.extraSmall,
            requestSizePx = 96,
        )
        Spacer(modifier = Modifier.width(16.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = state.title,
                fontSize = 18.sp,
                fontWeight = FontWeight.SemiBold,
                color = Color.White,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = state.artist,
                fontSize = 13.sp,
                color = Color.White.copy(alpha = 0.62f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        IconButton(
            onClick = onTogglePlayPause,
            modifier = Modifier.size(48.dp),
            shapes = IconButtonDefaults.shapes(),
        ) {
            YoutubePlaybackGlyph(isPlaying = state.isPlaying)
        }
    }
}

@Composable
private fun YoutubePlaybackGlyph(
    isPlaying: Boolean,
) {
    if (isPlaying) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(7.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            repeat(2) {
                Box(
                    modifier = Modifier
                        .width(3.dp)
                        .height(22.dp)
                        .background(Color.White),
                )
            }
        }
    } else {
        Icon(
            imageVector = Icons.Default.PlayArrow,
            contentDescription = null,
            tint = Color.White,
            modifier = Modifier.size(32.dp),
        )
    }
}

@Composable
private fun YoutubeTabs(
    onOpenQueue: (() -> Unit)?,
    onOpenRelated: (() -> Unit)?,
    modifier: Modifier = Modifier,
) {
    val haptic = LocalHapticController.current
    // The other two open sheets over the lyrics, so Lyrics stays the selected tab.
    val tabs = buildList<Pair<String, (() -> Unit)?>> {
        onOpenQueue?.let { add("UP NEXT" to it) }
        add("LYRICS" to null)
        onOpenRelated?.let { add("RELATED" to it) }
    }
    val selectedTabIndex = if (onOpenQueue != null) 1 else 0

    TabRow(
        selectedTabIndex = selectedTabIndex,
        containerColor = Color.Transparent,
        contentColor = Color.White,
        divider = {
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(1.dp)
                    .background(Color.White.copy(alpha = 0.12f)),
            )
        },
        indicator = { tabPositions ->
            if (selectedTabIndex < tabPositions.size) {
                TabRowDefaults.SecondaryIndicator(
                    Modifier
                        .tabIndicatorOffset(tabPositions[selectedTabIndex])
                        .padding(horizontal = 1.dp),
                    color = Color.White,
                    height = 3.dp,
                )
            }
        },
        modifier = modifier
            .fillMaxWidth()
            .height(79.dp)
            .padding(top = 2.dp, start = 16.dp, end = 16.dp),
    ) {
        tabs.forEachIndexed { index, (title, open) ->
            Tab(
                selected = selectedTabIndex == index,
                onClick = {
                    open?.let {
                        haptic.sectionOpen()
                        it()
                    }
                },
                text = {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleSmallEmphasized,
                        color = if (selectedTabIndex == index) Color.White else Color.White.copy(alpha = 0.58f),
                    )
                },
            )
        }
    }
}

@Composable
fun ShareButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    Button(
        onClick = onClick,
        enabled = enabled,
        shape = CircleShape,
        colors = androidx.compose.material3.ButtonDefaults.buttonColors(
            containerColor = Color.White,
            contentColor = Color.Black,
        ),
        contentPadding = PaddingValues(horizontal = 22.dp, vertical = 12.dp),
        modifier = modifier,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                Icons.AutoMirrored.Outlined.Reply,
                contentDescription = null,
                modifier = Modifier
                    .size(22.dp)
                    .graphicsLayer { scaleX = -1f },
            )
            Spacer(modifier = Modifier.width(12.dp))
            Text("Share", style = MaterialTheme.typography.titleMediumEmphasized)
        }
    }
}

@Composable
internal fun SyncedLyricsView(
    lines: List<LyricLine>,
    notes: LyricNotes?,
    positionMs: Long,
    onSeek: (Long) -> Unit,
    contentPadding: PaddingValues,
    clock: LyricsPlaybackClock? = null,
) {
    val visible = remember(lines) { lines.indices.filter { lines[it].text.isNotBlank() } }
    val visibleLines = remember(lines, visible) { visible.map(lines::get) }
    val visibleNotes = remember(notes, visible) { notes?.pick(visible) }
    val notesAlpha = rememberNotesAlpha(visibleNotes)
    val hasWordTiming = remember(visibleLines) { visibleLines.any { it.words.isNotEmpty() } }
    val wordPositionMs = rememberWordPosition(clock, hasWordTiming, positionMs)
    val activeIndex = rememberActiveLineIndex(visibleLines, wordPositionMs)
    val lineStyle = androidx.compose.material3.LocalTextStyle.current.merge(SyncedLineStyle)
    val noteStyle = MaterialTheme.typography.titleSmall
    val listState = remember(visibleLines) { LazyListState(firstVisibleItemIndex = activeIndex) }
    val scroller = remember(listState) { LyricsScroller(listState) }
    val follow = rememberLyricsFollow(listState)
    val haptic = LocalHapticController.current
    val motion = InamiMotion.current
    val anchorPx = with(LocalDensity.current) { LineAnchor.toPx() }
    val scrubbing by remember(clock) { derivedStateOf { clock?.scrub?.value != null } }

    LaunchedEffect(scroller, activeIndex, follow.paused, scrubbing, motion, visibleNotes) {
        if (follow.paused || visibleLines.isEmpty()) {
            scroller.rest()
            return@LaunchedEffect
        }
        val spec: AnimationSpec<Float> = when {
            !motion.enabled -> snap()
            scrubbing -> motion.spatial()
            else -> motion.slowSpatial()
        }
        scroller.animateTo(activeIndex, spec, anchorPx)
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        state = listState,
        contentPadding = contentPadding,
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        itemsIndexed(visibleLines, key = { index, line -> "$index:${line.startMs}" }) { index, line ->
            val isActive = index == activeIndex
            val lineAlpha by animateFloatAsState(
                targetValue = if (isActive) 1f else 0.32f,
                animationSpec = motion.effects(),
                label = "lyricAlpha",
            )
            val baseColor = if (isActive) Color.White else Color.White.copy(alpha = 0.82f)
            val rowModifier = Modifier
                .fillMaxWidth()
                .alpha(lineAlpha)
                .clickable {
                    haptic.microDialPrecision()
                    follow.paused = false
                    onSeek(line.startMs)
                }
                .padding(horizontal = 22.dp)

            Column(rowModifier) {
                LyricNotesText(visibleNotes?.get(index).orEmpty(), noteStyle, Color.White.copy(alpha = 0.78f), notesAlpha)
                if (isActive && line.words.isNotEmpty()) {
                    WordSyncedLyricLine(
                        line = line,
                        positionMs = wordPositionMs,
                        style = lineStyle,
                        sungColor = Color.White,
                        unsungColor = Color.White.copy(alpha = 0.38f),
                        modifier = Modifier.fillMaxWidth(),
                    )
                } else {
                    Text(
                        text = line.text,
                        color = baseColor,
                        style = lineStyle,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        }
    }
}

private val LineAnchor = 56.dp
private val SyncedLineStyle = androidx.compose.ui.text.TextStyle(
    fontSize = 20.sp,
    lineHeight = 25.sp,
    fontWeight = FontWeight.Bold,
    textAlign = TextAlign.Start,
)

internal fun activeLineIndex(lines: List<LyricLine>, positionMs: Long): Int {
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

@Composable
internal fun PlainLyricsView(
    lyrics: Lyrics.Plain,
    notes: LyricNotes?,
    contentPadding: PaddingValues,
) {
    val noteStyle = MaterialTheme.typography.titleMedium
    val shown = remember(lyrics, notes, noteStyle) { lyrics.withNotes(notes, noteStyle, Color.White.copy(alpha = 0.62f)) }
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(contentPadding)
            .padding(horizontal = 32.dp, vertical = 20.dp),
    ) {
        Text(
            text = shown,
            style = MaterialTheme.typography.headlineMediumEmphasized,
            color = Color.White.copy(alpha = 0.8f),
        )
    }
}

private val YoutubeHeaderColor = Color(0xFF171717)
private val YoutubePanelColor = Color(0xFF575454)

@Composable
fun CenteredLabel(
    label: String,
    modifier: Modifier = Modifier,
) {
    Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Text(
            text = label,
            style = MaterialTheme.typography.titleLarge,
            color = Color.White.copy(alpha = 0.5f),
        )
    }
}

@Composable
fun LoadLyricsPrompt(
    isLoading: Boolean,
    canLoad: Boolean,
    errorMessage: String?,
    onLoad: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val prompt = rememberLyricsSourcePrompt(onReady = onLoad)
    Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp),
            modifier = Modifier.padding(24.dp),
        ) {
            Text(
                text = prompt?.message ?: "No lyrics yet",
                style = MaterialTheme.typography.titleMedium,
                color = Color.White,
                textAlign = TextAlign.Center,
            )
            errorMessage?.let {
                Text(
                    text = it,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.error,
                    textAlign = TextAlign.Center,
                )
            }
            if (isLoading) {
                LoadingIndicator(color = Color.White)
            } else {
                Button(
                    onClick = onLoad,
                    enabled = canLoad,
                    colors = androidx.compose.material3.ButtonDefaults.buttonColors(
                        containerColor = Color.White,
                        contentColor = Color.Black,
                    ),
                    shapes = ButtonDefaults.shapes(),
                ) {
                    Text("Load lyrics")
                }
                if (prompt != null) LyricsSourceButtons(prompt, Color.White)
            }
        }
    }
}

@Preview(showBackground = true)
@Composable
private fun LyricsScreenPreview() {
    val sampleLines = listOf(
        LyricLine(0L, "I'm feeling like my heart is hollow"),
        LyricLine(4000L, "I'm feeling like I'm not whole"),
        LyricLine(8000L, "And I'm falling in a deep black hole")
    )
    val state = LyricsUiState(
        lyrics = Lyrics.Synced(sampleLines),
        title = "Moonlight Sunrise",
        artist = "TWICE",
        artworkUri = null,
        isPlaying = true
    )
    InamiTheme {
        LyricsScreen(
            state = state,
            positionMs = 2000L,
            onSeek = {},
            onLoad = {},
            onTogglePlayPause = {}
        )
    }
}

private fun lyricsShareText(title: String, artist: String, lyrics: Lyrics, notes: LyricNotes?, attribution: LyricsAttribution?): String? {
    val lines = when (lyrics) {
        is Lyrics.Synced -> lyrics.lines.map { it.text }
        is Lyrics.Plain -> lyrics.text.split('\n')
        else -> emptyList()
    }
    val body = lines.withIndex().joinToString("\n") { (index, line) -> (notes?.get(index).orEmpty() + line).joinToString("\n") }.trim()
    if (body.isEmpty()) return null
    val heading = listOf(title, artist).filter { it.isNotBlank() }.joinToString(" — ")
    val credit = attribution?.let {
        listOfNotNull("Lyrics from ${it.source}", it.submitter?.let { name -> "submitted by $name" }, it.sourceUrl).joinToString(" · ")
    }
    return listOfNotNull(heading.takeIf(String::isNotEmpty), body, credit).joinToString("\n\n")
}

private fun shareLyrics(context: Context, title: String, text: String) {
    val intent = Intent(Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(Intent.EXTRA_SUBJECT, title)
        putExtra(Intent.EXTRA_TEXT, text)
    }
    context.startActivity(Intent.createChooser(intent, "Share lyrics"))
}
