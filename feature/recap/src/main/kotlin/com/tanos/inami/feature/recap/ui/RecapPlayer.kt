package com.tanos.inami.feature.recap.ui

import android.text.format.DateFormat
import android.view.accessibility.AccessibilityManager
import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.ViewAgenda
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.key
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.withFrameMillis
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.feature.recap.RecapUiState
import com.tanos.inami.feature.recap.deck.RecapChapter
import kotlinx.coroutines.awaitCancellation

private fun dwellMillis(chapter: RecapChapter): Int = when (chapter) {
    is RecapChapter.Opening -> 6_000
    is RecapChapter.Songs, is RecapChapter.Habits, is RecapChapter.Seasons -> 11_000
    else -> 9_000
}

private val ControlsHeight = 64.dp

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RecapStoryPlayer(
    ready: RecapUiState.Ready,
    onClose: () -> Unit,
    onSelectYear: (Int) -> Unit,
    onSeen: (Int) -> Unit,
    onSharePoster: () -> Unit,
) {
    val deck = ready.deck
    val chapters = deck.chapters
    val year = deck.story.year
    var index by rememberSaveable(year) { mutableStateOf(ready.startIndex.coerceIn(0, chapters.lastIndex)) }
    var held by remember { mutableStateOf(false) }
    var userPaused by rememberSaveable { mutableStateOf(false) }
    var showChapters by remember { mutableStateOf(false) }
    val context = LocalContext.current
    val haptic = LocalHapticController.current
    val motion = InamiMotion.current
    val screenReader = remember {
        (context.getSystemService(AccessibilityManager::class.java))?.isTouchExplorationEnabled == true
    }
    val chapter = chapters[index]
    val isSummary = chapter is RecapChapter.Summary
    val tone = ready.tones.getValue(ToneRecipe.of(chapter))
    val ground by animateColorAsState(tone.ground, motion.slowEffects(), label = "recapGround")
    val progress = remember(index, year) { mutableFloatStateOf(if (isSummary) 1f else 0f) }
    val is24Hour = remember { DateFormat.is24HourFormat(context) }

    val go: (Int) -> Unit = { target ->
        val clamped = target.coerceIn(0, chapters.lastIndex)
        if (clamped != index) {
            haptic.quickClick()
            index = clamped
        }
    }
    val next by rememberUpdatedState { go(index + 1) }
    val previous by rememberUpdatedState { go(index - 1) }

    BackHandler(onBack = onClose)
    LaunchedEffect(isSummary, year) { if (isSummary) onSeen(year) }

    val view = LocalView.current
    LaunchedEffect(tone.isLight) {
        val window = (view.context as? android.app.Activity)?.window ?: return@LaunchedEffect
        WindowCompat.getInsetsController(window, view).apply {
            isAppearanceLightStatusBars = tone.isLight
            isAppearanceLightNavigationBars = tone.isLight
        }
    }

    // Frame time, not an animation spec, so it keeps real time when system animations are scaled or off.
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val running = !held && !userPaused && !screenReader && !isSummary && !showChapters
    LaunchedEffect(index, running, year) {
        if (!running) return@LaunchedEffect
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            val total = dwellMillis(chapter).toFloat()
            var last = withFrameMillis { it }
            while (progress.floatValue < 1f) {
                val now = withFrameMillis { it }
                progress.floatValue = (progress.floatValue + (now - last) / total).coerceAtMost(1f)
                last = now
            }
            next()
            awaitCancellation()
        }
    }

    val safe = WindowInsets.safeDrawing.asPaddingValues()
    val layoutDirection = LocalLayoutDirection.current
    val chapterInsets = PaddingValues(
        start = safe.calculateStartPadding(layoutDirection),
        end = safe.calculateEndPadding(layoutDirection),
        top = safe.calculateTopPadding() + ControlsHeight + 8.dp,
        bottom = safe.calculateBottomPadding() + 28.dp,
    )
    val windowHeight = with(LocalDensity.current) { LocalWindowInfo.current.containerSize.height.toDp() }
    val stageHeight = windowHeight - chapterInsets.calculateTopPadding() - chapterInsets.calculateBottomPadding()

    Box(
        Modifier
            .fillMaxSize()
            .background(ground)
            .semantics {
                stateDescription = "Chapter ${index + 1} of ${chapters.size}, ${chapter.label}"
                customActions = listOf(
                    CustomAccessibilityAction("Next chapter") { next(); true },
                    CustomAccessibilityAction("Previous chapter") { previous(); true },
                )
            },
    ) {
        key(year) {
        val pager = rememberPagerState(initialPage = index) { chapters.size }
        LaunchedEffect(index) {
            if (pager.currentPage == index && !pager.isScrollInProgress) return@LaunchedEffect
            if (motion.decorative) pager.animateScrollToPage(index, animationSpec = motion.slowSpatial()) else pager.scrollToPage(index)
        }
        HorizontalPager(
            state = pager,
            userScrollEnabled = false,
            // Neighbours stay composed, so Next shows a chapter whose text, shapes and artwork are already laid out.
            beyondViewportPageCount = PRELOADED_NEIGHBOURS,
            key = { it },
            modifier = Modifier
                .fillMaxSize()
                .then(
                    if (isSummary) Modifier else Modifier.pointerInput(year) {
                        detectTapGestures(
                            onPress = {
                                held = true
                                tryAwaitRelease()
                                held = false
                            },
                            onTap = { offset ->
                                val back = if (layoutDirection == LayoutDirection.Ltr) offset.x < size.width / 3f else offset.x > size.width * 2f / 3f
                                if (back) previous() else next()
                            },
                        )
                    },
                ),
        ) { shown ->
            val shownChapter = chapters[shown]
            val shownTone = ready.tones.getValue(ToneRecipe.of(shownChapter))
            CompositionLocalProvider(
                LocalChapter provides ChapterContext(shownTone, shown, year, is24Hour, chapterInsets, stageHeight),
                LocalChapterActive provides (shown == index),
            ) {
                Box(Modifier.fillMaxSize().clipToBounds()) {
                    ChapterContent(shownChapter, ready, onSelectYear, onReplay = { go(0) }, onSharePoster = onSharePoster)
                }
            }
        }
        }
        StoryControls(
            count = chapters.size,
            index = index,
            progress = { progress.floatValue },
            tone = tone,
            label = chapter.label,
            paused = userPaused || held,
            showPause = !isSummary && !screenReader,
            onTogglePause = {
                haptic.quickClick()
                userPaused = !userPaused
            },
            onChapters = {
                haptic.sectionOpen()
                showChapters = true
            },
            onClose = onClose,
            modifier = Modifier.align(Alignment.TopCenter),
        )
    }

    if (showChapters) {
        val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(onDismissRequest = { showChapters = false }, sheetState = sheet) {
            LazyColumn(Modifier.fillMaxWidth().navigationBarsPadding()) {
                itemsIndexed(chapters) { i, item ->
                    val current = i == index
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clickable {
                                showChapters = false
                                go(i)
                            }
                            .padding(horizontal = 24.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        MonoLabel("%02d".format(i), if (current) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
                        Spacer(Modifier.width(18.dp))
                        Text(
                            text = item.label,
                            style = if (current) {
                                MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
                            } else {
                                MaterialTheme.typography.titleMedium
                            },
                            color = if (current) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                        )
                    }
                }
            }
        }
    }
}

private const val PRELOADED_NEIGHBOURS = 2

@Composable
private fun ChapterContent(
    chapter: RecapChapter,
    ready: RecapUiState.Ready,
    onSelectYear: (Int) -> Unit,
    onReplay: () -> Unit,
    onSharePoster: () -> Unit,
) {
    val story = ready.deck.story
    when (chapter) {
        is RecapChapter.Opening -> OpeningChapter(chapter, ready.serial)
        is RecapChapter.Time -> TimeChapter(chapter)
        is RecapChapter.Clock -> ClockChapter(chapter)
        is RecapChapter.Seasons -> SeasonsChapter(chapter)
        is RecapChapter.Artist -> ArtistChapter(chapter, story.artwork)
        is RecapChapter.Songs -> SongsChapter(chapter, story.artwork)
        is RecapChapter.Repeat -> RepeatChapter(chapter, story.artwork)
        is RecapChapter.Almost -> AlmostChapter(chapter, story.artwork)
        is RecapChapter.Discoveries -> DiscoveriesChapter(chapter, story.year)
        is RecapChapter.Collection -> CollectionChapter(chapter, story.artwork)
        is RecapChapter.Sources -> SourcesChapter(chapter)
        is RecapChapter.Habits -> HabitsChapter(chapter)
        RecapChapter.Summary -> SummaryChapter(ready, onSelectYear, onReplay, onSharePoster)
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun StoryControls(
    count: Int,
    index: Int,
    progress: () -> Float,
    tone: RecapTone,
    label: String,
    paused: Boolean,
    showPause: Boolean,
    onTogglePause: () -> Unit,
    onChapters: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = IconButtonDefaults.iconButtonColors(contentColor = tone.ink)
    Column(
        modifier
            .fillMaxWidth()
            .statusBarsPadding()
            .padding(horizontal = 16.dp)
            .height(ControlsHeight),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Canvas(Modifier.fillMaxWidth().padding(top = 8.dp).height(4.dp)) {
            val gap = 4.dp.toPx()
            val w = (size.width - gap * (count - 1)) / count
            val r = CornerRadius(size.height / 2f)
            for (i in 0 until count) {
                val x = i * (w + gap)
                drawRoundRect(tone.inkMuted.copy(alpha = 0.35f), Offset(x, 0f), Size(w, size.height), r)
                val fill = when {
                    i < index -> 1f
                    i == index -> progress().coerceIn(0f, 1f)
                    else -> 0f
                }
                if (fill > 0f) drawRoundRect(tone.ink, Offset(x, 0f), Size(w * fill, size.height), r)
            }
        }
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Row(Modifier.weight(1f).padding(start = 4.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                MonoLabel("%02d/%02d".format(index + 1, count), tone.inkMuted)
                MonoLabel(label, tone.ink, maxLines = 1)
            }
            if (showPause) {
                IconButton(onClick = onTogglePause, colors = colors, shapes = IconButtonDefaults.shapes()) {
                    Icon(
                        if (paused) Icons.Rounded.PlayArrow else Icons.Rounded.Pause,
                        contentDescription = if (paused) "Resume" else "Pause",
                    )
                }
            }
            IconButton(onClick = onChapters, colors = colors, shapes = IconButtonDefaults.shapes()) {
                Icon(Icons.Rounded.ViewAgenda, contentDescription = "Chapters")
            }
            IconButton(onClick = onClose, colors = colors, shapes = IconButtonDefaults.shapes()) {
                Icon(Icons.Rounded.Close, contentDescription = "Close recap")
            }
        }
    }
}
