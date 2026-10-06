package com.tanos.inami.feature.player

import com.tanos.inami.designsystem.InamiMotion
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.animateIntAsState
import androidx.compose.animation.core.snap
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.ui.draw.drawBehind
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Comment
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Bedtime
import androidx.compose.material.icons.filled.ChevronLeft
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.Lyrics
import androidx.compose.material.icons.filled.MoreHoriz
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.filled.RepeatOne
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.designsystem.component.ArtworkImage
import com.tanos.inami.designsystem.component.InamiArtworkShapes
import com.tanos.inami.designsystem.component.expandedPlayerArtwork
import com.tanos.inami.designsystem.component.tabularFigures
import com.tanos.inami.designsystem.component.InamiTopBar
import com.tanos.inami.designsystem.component.InamiTrackInfo
import com.tanos.inami.designsystem.component.InamiTransportControls
import com.tanos.inami.designsystem.component.MorphingPlayPauseIcon
import com.tanos.inami.designsystem.component.SongSwipeContainer
import com.tanos.inami.designsystem.component.SwipeSkipDirection
import com.tanos.inami.designsystem.component.TaggedTitle
import com.tanos.inami.model.AnimationSpeed
import com.tanos.inami.model.DefaultPlayerLayout
import com.tanos.inami.model.LyricsLook
import com.tanos.inami.model.PlayerActionPosition
import com.tanos.inami.model.PlayerCustomAction
import com.tanos.inami.model.PlayerTopBarStyle
import com.tanos.inami.model.ProgressBarStateStyles
import com.tanos.inami.model.ProgressBarStyle
import com.tanos.inami.model.RepeatMode
import com.tanos.inami.model.PlayerSwipeMode
import com.tanos.inami.model.Song
import com.tanos.inami.model.visualNextSong
import com.tanos.inami.model.visualPreviousSong
import com.tanos.inami.playback.analysis.WaveformData
import kotlinx.coroutines.delay
import kotlin.math.abs

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NowPlayingScreen(
    state: PlayerUiState,
    onNavigateUp: () -> Unit,
    onOpenQueue: () -> Unit,
    onOpenLyrics: () -> Unit,
    onOpenSongOptions: () -> Unit = {},
    onPlayPause: () -> Unit,
    onSkipNext: () -> Unit,
    onSkipPrevious: () -> Unit,
    onSeekFraction: (Float) -> Unit,
    onToggleShuffle: () -> Unit,
    onCycleRepeat: () -> Unit,
    onToggleLike: () -> Unit,
    onOpenSleepTimer: () -> Unit,
    modifier: Modifier = Modifier,
    progressBarStyle: ProgressBarStyle = ProgressBarStyle.CAPSULE,
    progressBarStateStyles: ProgressBarStateStyles = ProgressBarStateStyles(),
    defaultPlayerLayout: DefaultPlayerLayout = DefaultPlayerLayout.CLASSIC,
    fluidProgressEnabled: Boolean = true,
    lyricsAvailable: Boolean = false,
    currentLyricLine: com.tanos.inami.model.LyricLine? = null,
    lyricsSourceReport: com.tanos.inami.model.LyricsSourceReport? = null,
    lyricsPanel: @Composable (Modifier, Color, LyricsLook, Float) -> Unit = { _, _, _, _ -> },
    platformBackHandler: @Composable (Boolean, () -> Unit) -> Unit = { _, _ -> },
    commentButtonEnabled: Boolean = false,
    onOpenComments: () -> Unit = {},
    showBack: Boolean = true,
    showSongProperties: Boolean = true,
    showSleepTimer: Boolean = true,
    showLyricsAction: Boolean = true,
    showQueue: Boolean = true,
    showShuffle: Boolean = true,
    showRepeat: Boolean = true,
    showLike: Boolean = true,
    autoArtworkFallback: Boolean = true,
    topBarStyle: PlayerTopBarStyle = PlayerTopBarStyle.ACTIONS,
    likePosition: PlayerActionPosition = PlayerActionPosition.TRACK_INFO,
    sleepTimerPosition: PlayerActionPosition = PlayerActionPosition.TOP_BAR,
    lyricsPosition: PlayerActionPosition = PlayerActionPosition.TOP_BAR,
    queuePosition: PlayerActionPosition = PlayerActionPosition.TOP_BAR,
    shufflePosition: PlayerActionPosition = PlayerActionPosition.TRANSPORT_START,
    repeatPosition: PlayerActionPosition = PlayerActionPosition.TRANSPORT_END,
    commentsPosition: PlayerActionPosition = PlayerActionPosition.TRACK_INFO,
    artworkTapShowsLyrics: Boolean = false,
    playerSwipeMode: PlayerSwipeMode = PlayerSwipeMode.ARTWORK,
    waveform: WaveformData? = null,
    alwaysShowLyrics: Boolean = false,
    centerTrackInfo: Boolean = false,
    playButtonCornerRadiusDp: Int = 36,
    playButtonWide: Boolean = false,
    playButtonAnimateRadius: Boolean = false,
    playButtonPlayingRadiusDp: Int = 12,
    showOneLineLyric: Boolean = true,
    lyricsLook: LyricsLook = LyricsLook.DEFAULT,
    lyricsFontScale: Float = 1f,
    animationSpeed: AnimationSpeed = AnimationSpeed.FAST,
    showSectionSeparator: Boolean = false,
    actionOrder: List<PlayerCustomAction> = PlayerCustomAction.entries,
    landscape: Boolean = false,
    availableHeightDp: Float = if (landscape) 480f else 720f,
) {
    val haptic = LocalHapticController.current

    val backendPolicy = com.tanos.inami.app.LocalBackendUiPolicy.current
    val bottomPrefLayout = defaultPlayerLayout == DefaultPlayerLayout.BOTTOM_PREF
    val currentSongId = state.currentSong?.id
    var metadataDensity by remember { mutableStateOf(PlayerMetadataDensity.NORMAL) }
    var titleMeasurement by remember { mutableStateOf<Pair<Long, Int>?>(null) }
    var artworkBottomMeasurement by remember { mutableStateOf<Pair<Long, Float>?>(null) }
    var lyricsTopMeasurement by remember { mutableStateOf<Pair<Long, Float>?>(null) }
    var availableHeightMeasurement by remember { mutableStateOf<Pair<Long, Int>?>(null) }
    var hasCompletedFirstMeasurement by remember { mutableStateOf(false) }
    var showLyrics by rememberSaveable(
        defaultPlayerLayout,
        currentSongId,
        lyricsAvailable,
        autoArtworkFallback,
        alwaysShowLyrics,
    ) {
        mutableStateOf(
            if (alwaysShowLyrics) {
                true
            } else if (bottomPrefLayout) {
                if (autoArtworkFallback) {
                    lyricsAvailable
                } else {
                    true
                }
            } else {
                false
            }
        )
    }
    platformBackHandler(showLyrics && !bottomPrefLayout) { showLyrics = false }
    var topActionsExpanded by rememberSaveable { mutableStateOf(false) }
    val configuredActions = buildList {
        if (showLike && backendPolicy.favoritesEditing) add(PlayerCustomAction.LIKE to likePosition)
        if (showSleepTimer && backendPolicy.localFiles) add(PlayerCustomAction.SLEEP_TIMER to sleepTimerPosition)
        if (showLyricsAction && backendPolicy.capabilities.lyrics) add(PlayerCustomAction.LYRICS to lyricsPosition)
        if (showQueue) add(PlayerCustomAction.QUEUE to queuePosition)
        if (showShuffle && backendPolicy.playback) add(PlayerCustomAction.SHUFFLE to shufflePosition)
        if (showRepeat && backendPolicy.playback) add(PlayerCustomAction.REPEAT to repeatPosition)
        if (commentButtonEnabled && backendPolicy.localFiles) add(PlayerCustomAction.COMMENTS to commentsPosition)
    }.sortedBy { (action, _) -> actionOrder.indexOf(action).takeIf { it >= 0 } ?: Int.MAX_VALUE }
    val topActions = configuredActions.filter { it.second == PlayerActionPosition.TOP_BAR }.map { it.first }
    val actionClick: (PlayerCustomAction) -> Unit = { action ->
        haptic.raindropSplashClean()
        when (action) {
            PlayerCustomAction.LIKE -> onToggleLike()
            PlayerCustomAction.SLEEP_TIMER -> onOpenSleepTimer()
            PlayerCustomAction.LYRICS -> showLyrics = !showLyrics
            PlayerCustomAction.QUEUE -> onOpenQueue()
            PlayerCustomAction.SHUFFLE -> onToggleShuffle()
            PlayerCustomAction.REPEAT -> onCycleRepeat()
            PlayerCustomAction.COMMENTS -> onOpenComments()
        }
    }
    var showLyricsSources by remember { mutableStateOf(false) }
    val artworkPlaybackScale by animateFloatAsState(
        targetValue = if (state.isPlaying || animationSpeed == AnimationSpeed.NONE) 1f else PausedArtworkScale,
        animationSpec = if (animationSpeed == AnimationSpeed.NONE) {
            snap()
        } else {
            InamiMotion.current.slowSpatial()
        },
        label = "artworkPlaybackScale",
    )
    val heroArtworkShape = InamiArtworkShapes.hero
    val actionButton: @Composable (PlayerCustomAction) -> Unit = { action ->
        PlayerActionButton(
            action = action,
            state = state,
            lyricsShown = showLyrics,
            enabled = action != PlayerCustomAction.LYRICS || lyricsAvailable || showLyrics,
            onClick = { actionClick(action) },
            onLongClick = if (action == PlayerCustomAction.LYRICS) {
                { showLyricsSources = true }
            } else {
                null
            },
        )
    }
    if (showLyricsSources) {
        LyricsSourcesDialog(report = lyricsSourceReport, onDismiss = { showLyricsSources = false })
    }
    
    Box(modifier = modifier.fillMaxSize()) {
        Scaffold(
            modifier = Modifier.fillMaxSize(),
            containerColor = Color.Transparent,
            topBar = {
                InamiTopBar(
                    title = "",
                    modifier = Modifier.padding(top = 8.dp),
                    onNavigateUp = when {
                        showLyrics && !bottomPrefLayout -> ({ showLyrics = false })
                        showBack -> onNavigateUp
                        else -> null
                    },
                    navigationIcon = Icons.Filled.ExpandMore,
                    actions = {
                        if (com.tanos.inami.remote.RemoteFeatures.ENABLED) {
                            com.tanos.inami.app.PlayHereSourceBadge()
                            com.tanos.inami.app.DeviceTargetChip()
                            com.tanos.inami.app.DeviceControlOverflow()
                        }
                        val sleepLabel = state.sleepTimer.remainingLabel()
                        if (topBarStyle != PlayerTopBarStyle.COLLAPSIBLE) {
                            topActions.forEach { actionButton(it) }
                        }
                        if (topBarStyle == PlayerTopBarStyle.COLLAPSIBLE && topActions.isNotEmpty()) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                androidx.compose.animation.AnimatedVisibility(
                                    visible = topActionsExpanded,
                                    enter = expandHorizontally(expandFrom = Alignment.End) + fadeIn(),
                                    exit = shrinkHorizontally(shrinkTowards = Alignment.End) + fadeOut(),
                                ) {
                                    Row { topActions.forEach { actionButton(it) } }
                                }
                                IconButton(onClick = { topActionsExpanded = !topActionsExpanded }) {
                                    Icon(
                                        if (topActionsExpanded) Icons.Filled.ChevronRight else Icons.Filled.ChevronLeft,
                                        contentDescription = if (topActionsExpanded) "Collapse actions" else "Expand actions",
                                    )
                                }
                            }
                        }
                        if (sleepLabel != null && state.sleepTimer is com.tanos.inami.playback.SleepTimerState.Running) {
                            Text(
                                text = sleepLabel,
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.padding(end = 8.dp),
                            )
                        }
                        if (showSongProperties) {
                            IconButton(onClick = onOpenSongOptions) {
                                Icon(
                                    Icons.Filled.MoreHoriz,
                                    contentDescription = "Song properties",
                                )
                            }
                        }
                    },
                )
            },
        ) { innerPadding ->
            val song = state.currentSong
            if (song == null) {
                Box(
                    modifier = Modifier.fillMaxSize().padding(innerPadding),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = "Nothing is playing",
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                return@Scaffold
            }

            val swipeNext = state.playback.visualNextSong()
            val swipePrevious = state.playback.visualPreviousSong()
            val swipeWrap: @Composable (
                Boolean,
                Modifier,
                Song,
                Boolean,
                @Composable (Song, Boolean) -> Unit,
            ) -> Unit =
                { active, wrapModifier, renderedSong, inheritedPreview, inner ->
                    if (active) {
                        SongSwipeContainer(
                            enabled = backendPolicy.playback,
                            nextSong = swipeNext,
                            previousSong = swipePrevious,
                            currentSong = renderedSong,
                            onCommit = { direction ->
                                if (direction == SwipeSkipDirection.NEXT) onSkipNext() else onSkipPrevious()
                            },
                            modifier = wrapModifier,
                            previewContent = { previewSong -> inner(previewSong, true) },
                        ) { displayedSong ->
                            inner(displayedSong ?: renderedSong, inheritedPreview)
                        }
                    } else {
                        Box(wrapModifier) { inner(renderedSong, inheritedPreview) }
                    }
                }

            if (landscape) {
                swipeWrap(
                    playerSwipeMode == PlayerSwipeMode.FULL_PAGE,
                    Modifier
                        .fillMaxSize()
                        .padding(innerPadding),
                    song,
                    false,
                ) { song, isPreview ->
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 24.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    swipeWrap(
                        playerSwipeMode == PlayerSwipeMode.ARTWORK,
                        Modifier.weight(1f).fillMaxHeight(),
                        song,
                        isPreview,
                    ) { song, artworkPreview ->
                    AnimatedContent(
                        targetState = showLyrics && !artworkPreview,
                        modifier = Modifier.fillMaxSize(),
                        transitionSpec = { fadeIn() togetherWith fadeOut() },
                        label = "landscapeArt",
                    ) { lyricsVisible ->
                        if (lyricsVisible) {
                            lyricsPanel(
                                Modifier.fillMaxSize().padding(vertical = 12.dp),
                                MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.82f),
                                lyricsLook,
                                lyricsFontScale,
                            )
                        } else {
                            Box(
                                modifier = Modifier.fillMaxSize(),
                                contentAlignment = Alignment.Center,
                            ) {
                                ArtworkImage(
                                    model = song.artworkUri,
                                    contentDescription = "Album art for ${song.title}",
                                    modifier = Modifier
                                        .fillMaxHeight()
                                        .aspectRatio(1f)
                                        .then(
                                            if (isPreview || artworkPreview) Modifier else Modifier.expandedPlayerArtwork(),
                                        )
                                        .graphicsLayer {
                                            scaleX = artworkPlaybackScale
                                            scaleY = artworkPlaybackScale
                                        },
                                    shape = heroArtworkShape,
                                    crossfade = false,
                                )
                            }
                        }
                    }
                    }
                    Spacer(Modifier.width(24.dp))
                    Column(
                        modifier = Modifier.weight(1f).fillMaxHeight(),
                        verticalArrangement = Arrangement.Center,
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            configuredActions.filter { it.second == PlayerActionPosition.TRACK_INFO_START }
                                .forEach { actionButton(it.first) }
                            InamiTrackInfo(
                                song = song,
                                modifier = Modifier.weight(1f),
                                horizontalAlignment = if (centerTrackInfo) {
                                    Alignment.CenterHorizontally
                                } else {
                                    Alignment.Start
                                },
                                textAlign = if (centerTrackInfo) TextAlign.Center else TextAlign.Start,
                            )
                            configuredActions.filter { it.second == PlayerActionPosition.TRACK_INFO }
                                .forEach { actionButton(it.first) }
                        }
                        if (showSectionSeparator) HorizontalDivider(Modifier.padding(vertical = 8.dp))
                        Spacer(Modifier.height(16.dp))
                        SeekBar(
                            progressFraction = state.progressFraction,
                            positionMs = state.positionMs,
                            durationMs = state.durationMs,
                            onSeekFraction = onSeekFraction,
                            style = progressBarStyle,
                            stateStyles = progressBarStateStyles,
                            isPlaying = state.isPlaying,
                            fluid = fluidProgressEnabled,
                            waveform = waveform,
                        )
                        Spacer(Modifier.height(8.dp))
                        InamiTransportControls(
                            isPlaying = state.isPlaying,
                            isBuffering = state.isStreamingBuffering,
                            hasNext = state.hasNext,
                            hasPrevious = state.hasPrevious,
                            repeatMode = state.repeatMode,
                            shuffleEnabled = state.shuffleEnabled,
                            onPlayPause = onPlayPause,
                            onSkipNext = onSkipNext,
                            onSkipPrevious = onSkipPrevious,
                            onCycleRepeat = onCycleRepeat,
                            onToggleShuffle = onToggleShuffle,
                            showShuffle = showShuffle,
                            showRepeat = showRepeat,
                            showLike = showLike,
                            isLiked = state.isLiked,
                            onToggleLike = onToggleLike,
                            isBottomPref = false,
                            playButtonCornerRadiusDp = playButtonCornerRadiusDp,
                            playButtonWide = playButtonWide,
                            playButtonAnimateRadius = playButtonAnimateRadius,
                            playButtonPlayingRadiusDp = playButtonPlayingRadiusDp,
                            startActionContent = configuredActions.firstOrNull { it.second == PlayerActionPosition.TRANSPORT_START }
                                ?.first?.let { action -> { actionButton(action) } },
                            endActionContent = configuredActions.firstOrNull { it.second == PlayerActionPosition.TRANSPORT_END }
                                ?.first?.let { action -> { actionButton(action) } },
                        )
                    }
                }
                }
                return@Scaffold
            }

            swipeWrap(
                playerSwipeMode == PlayerSwipeMode.FULL_PAGE,
                Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
                song,
                false,
            ) { song, isPreview ->
            val localDensity = LocalDensity.current
            val measuredArtworkBottom = artworkBottomMeasurement
                ?.takeIf { it.first == song.id }
                ?.second
            val measuredLyricsTop = lyricsTopMeasurement
                ?.takeIf { it.first == song.id }
                ?.second
            val measuredGapDp = if (measuredArtworkBottom != null && measuredLyricsTop != null) {
                with(localDensity) { (measuredLyricsTop - measuredArtworkBottom).toDp().value }
            } else {
                null
            }
            val baselineGapDp = measuredGapDp?.plus(
                when (metadataDensity) {
                    PlayerMetadataDensity.NORMAL -> 0f
                    PlayerMetadataDensity.COMPACT -> -10f
                    PlayerMetadataDensity.TIGHT -> -17f
                },
            )
            val measuredTitleLines = titleMeasurement
                ?.takeIf { it.first == song.id }
                ?.second
            val availableHeightDp = availableHeightMeasurement
                ?.takeIf { it.first == song.id }
                ?.second
                ?.let { with(localDensity) { it.toDp().value } }
                ?: availableHeightDp
            val adaptivePreviewVisible = showOneLineLyric && !showLyrics && lyricsAvailable
            val resolvedDensity = if (isPreview) {
                metadataDensity
            } else if (!adaptivePreviewVisible) {
                PlayerMetadataDensity.NORMAL
            } else if (measuredTitleLines == null) {
                metadataDensity
            } else {
                resolvePlayerMetadataDensity(
                    currentDensity = metadataDensity,
                    titleLineCount = measuredTitleLines,
                    measuredGapDp = baselineGapDp,
                    availableHeightDp = availableHeightDp,
                    fontScale = localDensity.fontScale * lyricsFontScale,
                    isLandscape = false,
                )
            }
            LaunchedEffect(song.id, resolvedDensity, measuredTitleLines) {
                if (!isPreview && measuredTitleLines != null) {
                    metadataDensity = resolvedDensity
                    if (!hasCompletedFirstMeasurement) {
                        delay(32)
                        hasCompletedFirstMeasurement = true
                    }
                }
            }
            val lyricTypography = MaterialTheme.typography.titleMedium
            val baseLyricsFontSizeSp =
                (lyricTypography.fontSize.value * lyricsFontScale).coerceAtLeast(14f)
            val configuredLineHeightSp = if (lyricTypography.lineHeight == TextUnit.Unspecified) {
                lyricTypography.fontSize.value + 8f
            } else {
                lyricTypography.lineHeight.value
            }
            val baseLyricsLineHeightSp = maxOf(
                baseLyricsFontSizeSp + 2f,
                configuredLineHeightSp * lyricsFontScale,
            )
            val adaptiveLayout = resolvePlayerAdaptiveLayout(
                density = metadataDensity,
                baseLyricsFontSizeSp = baseLyricsFontSizeSp,
                baseLyricsLineHeightSp = baseLyricsLineHeightSp,
                measuredGapDp = measuredGapDp,
            )
            val adaptiveDurationMillis = if (hasCompletedFirstMeasurement) {
                animationSpeed.playerAdaptiveDurationMillis()
            } else {
                0
            }
            val artworkOffsetDp by animateFloatAsState(
                targetValue = adaptiveLayout.artworkOffsetDp,
                animationSpec = tween(adaptiveDurationMillis, easing = FastOutSlowInEasing),
                label = "playerArtworkAdaptiveOffset",
            )
            val artworkScale by animateFloatAsState(
                targetValue = adaptiveLayout.artworkScale,
                animationSpec = tween(adaptiveDurationMillis, easing = FastOutSlowInEasing),
                label = "playerArtworkAdaptiveScale",
            )
            val lyricsFontSizeSp by animateFloatAsState(
                targetValue = adaptiveLayout.lyricsFontSizeSp,
                animationSpec = tween(adaptiveDurationMillis, easing = FastOutSlowInEasing),
                label = "playerAdaptiveLyricsSize",
            )
            val lyricsLineHeightSp by animateFloatAsState(
                targetValue = adaptiveLayout.lyricsLineHeightSp,
                animationSpec = tween(adaptiveDurationMillis, easing = FastOutSlowInEasing),
                label = "playerAdaptiveLyricsLineHeight",
            )

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .onSizeChanged { size ->
                        if (!isPreview) {
                            val previous = availableHeightMeasurement
                            if (previous == null || previous.first != song.id || previous.second != size.height) {
                                availableHeightMeasurement = song.id to size.height
                            }
                        }
                    }
                    .padding(horizontal = 24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                swipeWrap(
                    playerSwipeMode == PlayerSwipeMode.ARTWORK,
                    Modifier.fillMaxWidth().weight(1f),
                    song,
                    isPreview,
                ) { song, artworkPreview ->
                AnimatedContent(
                    targetState = showLyrics && !artworkPreview && lyricsLook != LyricsLook.FULLSCREEN,
                    modifier = Modifier.fillMaxSize(),
                    transitionSpec = { fadeIn() togetherWith fadeOut() },
                    label = "bottomPrefLyrics",
                ) { lyricsVisible ->
                    if (lyricsVisible) {
                        lyricsPanel(
                            Modifier
                                .fillMaxSize()
                                .padding(top = if (bottomPrefLayout) 0.dp else 12.dp, bottom = 16.dp),
                            if (bottomPrefLayout) {
                                Color.Transparent
                            } else {
                                MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.82f)
                            },
                            lyricsLook,
                            lyricsFontScale,
                        )
                    } else {
                        Box(
                            modifier = Modifier.fillMaxSize().padding(top = 16.dp, bottom = 16.dp),
                            contentAlignment = Alignment.TopCenter,
                        ) {
                            ArtworkImage(
                                model = song.artworkUri,
                                contentDescription = "Album art for ${song.title}",
                                modifier = Modifier
                                    .widthIn(max = 420.dp)
                                    .fillMaxWidth()
                                    .aspectRatio(1f)
                                    .offset(y = artworkOffsetDp.dp)
                                    .then(
                                        if (isPreview || artworkPreview) Modifier else Modifier.expandedPlayerArtwork(),
                                    )
                                    .graphicsLayer {
                                        scaleX = artworkScale
                                        scaleY = artworkScale
                                    }
                                    .onGloballyPositioned { coordinates ->
                                        if (!isPreview && !artworkPreview) {
                                            val bottom = coordinates.positionInRoot().y + coordinates.size.height
                                            val previous = artworkBottomMeasurement
                                            if (previous == null || previous.first != song.id || abs(previous.second - bottom) >= 1f) {
                                                artworkBottomMeasurement = song.id to bottom
                                            }
                                        }
                                    }
                                    // Applied after measuring so pausing never feeds back into the adaptive layout.
                                    .graphicsLayer {
                                        scaleX = artworkPlaybackScale
                                        scaleY = artworkPlaybackScale
                                    }
                                    .clickable(enabled = artworkTapShowsLyrics && lyricsAvailable) { showLyrics = true },
                                shape = heroArtworkShape,
                                crossfade = false,
                            )
                        }
                    }
                }
                }

                Box(
                    modifier = Modifier.fillMaxWidth().heightIn(min = 30.dp).padding(top = 5.dp),
                    contentAlignment = Alignment.BottomStart,
                ) {
                    if (!isPreview) {
                        var visibleLyric by remember { mutableStateOf<String?>(null) }
                        LaunchedEffect(currentLyricLine) {
                            if (currentLyricLine != null) {
                                visibleLyric = null
                                kotlinx.coroutines.delay(50)
                                visibleLyric = currentLyricLine.text.takeIf { it.isNotBlank() }
                            } else {
                                visibleLyric = null
                            }
                        }

                        androidx.compose.animation.AnimatedVisibility(
                            visible = showOneLineLyric && !showLyrics && lyricsAvailable && visibleLyric != null,
                            enter = fadeIn(),
                            exit = fadeOut(),
                        ) {
                            AnimatedContent(
                                targetState = visibleLyric.orEmpty(),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { actionClick(PlayerCustomAction.LYRICS) },
                                transitionSpec = {
                                    (slideInVertically { height -> height } + fadeIn()) togetherWith
                                        (slideOutVertically { height -> -height } + fadeOut())
                                },
                                label = "bottomPrefLyric",
                            ) { lyric ->
                                val lyricScale by animateFloatAsState(
                                    targetValue = if (lyric.length > 40) {
                                        (1f - (lyric.length - 40) * 0.006f).coerceIn(0.82f, 1f)
                                    } else {
                                        1f
                                    },
                                    animationSpec = tween(durationMillis = adaptiveDurationMillis),
                                    label = "bottomPrefLyricScale",
                                )
                                val renderedFontSizeSp = maxOf(14f, lyricsFontSizeSp * lyricScale)
                                val renderedLineHeightSp = maxOf(renderedFontSizeSp + 2f, lyricsLineHeightSp)
                                Text(
                                    text = lyric,
                                    modifier = Modifier.onGloballyPositioned { coordinates ->
                                        if (!isPreview) {
                                            val top = coordinates.positionInRoot().y
                                            val previous = lyricsTopMeasurement
                                            if (previous == null || previous.first != song.id || abs(previous.second - top) >= 1f) {
                                                lyricsTopMeasurement = song.id to top
                                            }
                                        }
                                    },
                                    style = MaterialTheme.typography.titleMedium,
                                    fontSize = renderedFontSizeSp.sp,
                                    lineHeight = renderedLineHeightSp.sp,
                                    color = MaterialTheme.colorScheme.primary,
                                    maxLines = adaptiveLayout.lyricsMaxLines,
                                    overflow = if (adaptiveLayout.density == PlayerMetadataDensity.TIGHT) {
                                        TextOverflow.Ellipsis
                                    } else {
                                        TextOverflow.Clip
                                    },
                                )
                            }
                        }
                    }
                }

                Spacer(Modifier.height(if (bottomPrefLayout) 2.dp else 6.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    configuredActions.filter { it.second == PlayerActionPosition.TRACK_INFO_START }
                        .forEach { actionButton(it.first) }
                    InamiTrackInfo(
                        song = song,
                        modifier = Modifier.weight(1f),
                        horizontalAlignment = if (centerTrackInfo) {
                            Alignment.CenterHorizontally
                        } else {
                            Alignment.Start
                        },
                        textAlign = if (centerTrackInfo) TextAlign.Center else TextAlign.Start,
                        onTitleLineCountChanged = { lineCount ->
                            if (!isPreview && titleMeasurement != (song.id to lineCount)) {
                                titleMeasurement = song.id to lineCount
                            }
                        },
                    )
                    configuredActions.filter { it.second == PlayerActionPosition.TRACK_INFO }
                        .forEach { actionButton(it.first) }
                }

                if (showSectionSeparator) {
                    HorizontalDivider(
                        modifier = Modifier.padding(top = 10.dp),
                        color = MaterialTheme.colorScheme.outlineVariant,
                    )
                }

                Spacer(Modifier.size(if (bottomPrefLayout) 8.dp else 16.dp))

                SeekBar(
                    progressFraction = state.progressFraction,
                    positionMs = state.positionMs,
                    durationMs = state.durationMs,
                    onSeekFraction = onSeekFraction,
                    style = progressBarStyle,
                    stateStyles = progressBarStateStyles,
                    isPlaying = state.isPlaying,
                    fluid = fluidProgressEnabled,
                    waveform = waveform,
                )

                Spacer(Modifier.size(8.dp))

                    InamiTransportControls(
                    isPlaying = state.isPlaying,
                    isBuffering = state.isStreamingBuffering,
                    hasNext = state.hasNext,
                    hasPrevious = state.hasPrevious,
                    repeatMode = state.repeatMode,
                    shuffleEnabled = state.shuffleEnabled,
                    onPlayPause = onPlayPause,
                    onSkipNext = onSkipNext,
                    onSkipPrevious = onSkipPrevious,
                    onCycleRepeat = onCycleRepeat,
                    onToggleShuffle = onToggleShuffle,
                    showShuffle = showShuffle,
                    showRepeat = showRepeat,
                    showLike = showLike,
                    isLiked = state.isLiked,
                    onToggleLike = onToggleLike,
                    isBottomPref = bottomPrefLayout,
                    playButtonCornerRadiusDp = playButtonCornerRadiusDp,
                    playButtonWide = playButtonWide,
                    playButtonAnimateRadius = playButtonAnimateRadius,
                    playButtonPlayingRadiusDp = playButtonPlayingRadiusDp,
                    startActionContent = configuredActions.firstOrNull { it.second == PlayerActionPosition.TRANSPORT_START }
                        ?.first?.let { action -> { actionButton(action) } },
                    endActionContent = configuredActions.firstOrNull { it.second == PlayerActionPosition.TRANSPORT_END }
                        ?.first?.let { action -> { actionButton(action) } },
                )

                val bottomActions = configuredActions.filter { it.second == PlayerActionPosition.BOTTOM }.map { it.first }
                if (bottomActions.isNotEmpty()) {
                    Spacer(Modifier.height(22.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceEvenly,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        bottomActions.forEach { actionButton(it) }
                        IconButton(onClick = onOpenSongOptions) {
                            Icon(Icons.Filled.MoreHoriz, contentDescription = "Song options")
                        }
                    }
                    Spacer(Modifier.height(24.dp))
                } else {
                    Spacer(Modifier.height(88.dp))
                }
            }
            }

            if (lyricsLook == LyricsLook.FULLSCREEN && showLyrics) {
                FullscreenLyrics(
                    song = song,
                    state = state,
                    onSeekFraction = onSeekFraction,
                    progressBarStyle = progressBarStyle,
                    progressBarStateStyles = progressBarStateStyles,
                    fluidProgressEnabled = fluidProgressEnabled,
                    onPlayPause = onPlayPause,
                    onSkipNext = onSkipNext,
                    onSkipPrevious = onSkipPrevious,
                    onCycleRepeat = onCycleRepeat,
                    onToggleShuffle = onToggleShuffle,
                    showShuffle = showShuffle,
                    showRepeat = showRepeat,
                    showLike = showLike,
                    onToggleLike = onToggleLike,
                    playButtonCornerRadiusDp = playButtonCornerRadiusDp,
                    playButtonWide = playButtonWide,
                    playButtonAnimateRadius = playButtonAnimateRadius,
                    playButtonPlayingRadiusDp = playButtonPlayingRadiusDp,
                    lyricsFontScale = lyricsFontScale,
                    lyricsPanel = lyricsPanel,
                    onClose = { showLyrics = false },
                )
            }
        }
    }
}

@Composable
private fun FullscreenLyrics(
    song: Song,
    state: PlayerUiState,
    onSeekFraction: (Float) -> Unit,
    progressBarStyle: ProgressBarStyle,
    progressBarStateStyles: ProgressBarStateStyles,
    fluidProgressEnabled: Boolean,
    onPlayPause: () -> Unit,
    onSkipNext: () -> Unit,
    onSkipPrevious: () -> Unit,
    onCycleRepeat: () -> Unit,
    onToggleShuffle: () -> Unit,
    showShuffle: Boolean,
    showRepeat: Boolean,
    showLike: Boolean,
    onToggleLike: () -> Unit,
    playButtonCornerRadiusDp: Int,
    playButtonWide: Boolean,
    playButtonAnimateRadius: Boolean,
    playButtonPlayingRadiusDp: Int,
    lyricsFontScale: Float,
    lyricsPanel: @Composable (Modifier, Color, LyricsLook, Float) -> Unit,
    onClose: () -> Unit,
) {
    val haptic = LocalHapticController.current
    Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surface) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .pointerInput(Unit) {
                    detectVerticalDragGestures(
                        onDragEnd = { onClose() }
                    ) { _: PointerInputChange, dragAmount: Float -> 
                        if (dragAmount > 5f) {
                            haptic.dockIconMagnetism(intensity = (dragAmount / 100f).coerceIn(0.1f, 1f))
                        }
                    }
                }
                .padding(horizontal = 20.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                ArtworkImage(
                    model = song.artworkUri,
                    contentDescription = null,
                    modifier = Modifier.size(52.dp),
                    shape = RoundedCornerShape(10.dp),
                    crossfade = false,
                )
                Column(modifier = Modifier.weight(1f).padding(start = 12.dp)) {
                    Text(
                        text = song.title,
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = song.artist,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                IconButton(onClick = onClose) {
                    Icon(Icons.Filled.Close, contentDescription = "Close lyrics")
                }
            }
            lyricsPanel(
                Modifier.fillMaxWidth().weight(1f),
                Color.Transparent,
                LyricsLook.FULLSCREEN,
                lyricsFontScale,
            )
            SeekBar(
                progressFraction = state.progressFraction,
                positionMs = state.positionMs,
                durationMs = state.durationMs,
                onSeekFraction = onSeekFraction,
                style = progressBarStyle,
                stateStyles = progressBarStateStyles,
                isPlaying = state.isPlaying,
                fluid = fluidProgressEnabled,
            )
            Spacer(Modifier.height(8.dp))
            InamiTransportControls(
                isPlaying = state.isPlaying,
                isBuffering = state.isStreamingBuffering,
                hasNext = state.hasNext,
                hasPrevious = state.hasPrevious,
                repeatMode = state.repeatMode,
                shuffleEnabled = state.shuffleEnabled,
                onPlayPause = onPlayPause,
                onSkipNext = onSkipNext,
                onSkipPrevious = onSkipPrevious,
                onCycleRepeat = onCycleRepeat,
                onToggleShuffle = onToggleShuffle,
                showShuffle = showShuffle,
                showRepeat = showRepeat,
                showLike = showLike,
                isLiked = state.isLiked,
                onToggleLike = onToggleLike,
                isBottomPref = false,
                playButtonCornerRadiusDp = playButtonCornerRadiusDp,
                playButtonWide = playButtonWide,
                playButtonAnimateRadius = playButtonAnimateRadius,
                playButtonPlayingRadiusDp = playButtonPlayingRadiusDp,
            )
            Spacer(Modifier.height(24.dp))
        }
    }
}

@Composable
private fun SeekBar(
    progressFraction: Float,
    positionMs: Long,
    durationMs: Long,
    onSeekFraction: (Float) -> Unit,
    style: ProgressBarStyle,
    stateStyles: ProgressBarStateStyles,
    isPlaying: Boolean,
    fluid: Boolean,
    modifier: Modifier = Modifier,
    waveform: WaveformData? = null,
) {
    var scrubFraction by remember { mutableStateOf<Float?>(null) }
    val sliderValue = scrubFraction ?: progressFraction
    val shownPositionMs = if (scrubFraction != null && durationMs > 0L) {
        (durationMs * sliderValue).toLong()
    } else {
        positionMs
    }

    Column(modifier = modifier.fillMaxWidth()) {
        PlaybackProgressBar(
            progress = sliderValue,
            waveform = waveform,
            onProgressChange = { scrubFraction = it },
            onProgressChangeFinished = {
                onSeekFraction(it)
                scrubFraction = null
            },
            style = style,
            stateStyles = stateStyles,
            isPlaying = isPlaying,
            fluid = fluid,
            isScrubbing = scrubFraction != null,
            activeColor = MaterialTheme.colorScheme.primary,
            inactiveColor = MaterialTheme.colorScheme.surfaceVariant,
            canvasHeight = if (
                style == ProgressBarStyle.SPLIT_MARKER ||
                (stateStyles.draggingEnabled && stateStyles.draggingStyle == ProgressBarStyle.SPLIT_MARKER) ||
                (stateStyles.pausedEnabled && stateStyles.pausedStyle == ProgressBarStyle.SPLIT_MARKER)
            ) 44.dp else 36.dp,
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            val timeStyle = MaterialTheme.typography.labelMedium.tabularFigures()
            Text(
                text = formatTime(shownPositionMs),
                style = if (scrubFraction != null) {
                    MaterialTheme.typography.labelMediumEmphasized.tabularFigures()
                } else {
                    timeStyle
                },
                color = if (scrubFraction != null) {
                    MaterialTheme.colorScheme.primary
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
            )
            Text(
                text = formatTime(durationMs),
                style = timeStyle,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.End,
            )
        }
    }
}

private fun PlayerCustomAction.icon(state: PlayerUiState): ImageVector = when (this) {
    PlayerCustomAction.LIKE -> if (state.isLiked) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder
    PlayerCustomAction.SLEEP_TIMER -> Icons.Filled.Bedtime
    PlayerCustomAction.LYRICS -> Icons.Filled.Lyrics
    PlayerCustomAction.QUEUE -> Icons.AutoMirrored.Filled.QueueMusic
    PlayerCustomAction.SHUFFLE -> Icons.Filled.Shuffle
    PlayerCustomAction.REPEAT -> if (state.repeatMode == RepeatMode.ONE) Icons.Filled.RepeatOne else Icons.Filled.Repeat
    PlayerCustomAction.COMMENTS -> Icons.AutoMirrored.Filled.Comment
}

internal fun PlayerCustomAction.displayLabel(state: PlayerUiState, lyricsShown: Boolean): String = when (this) {
    PlayerCustomAction.LIKE -> if (state.isLiked) "Unlike" else "Like"
    PlayerCustomAction.SLEEP_TIMER -> "Sleep timer"
    PlayerCustomAction.LYRICS -> if (lyricsShown) "Hide lyrics" else "Show lyrics"
    PlayerCustomAction.QUEUE -> "Queue"
    PlayerCustomAction.SHUFFLE -> when {
        state.smartShuffleEnabled && state.shuffleEnabled -> "Smart shuffle on"
        state.smartShuffleEnabled -> "Smart shuffle off"
        state.shuffleEnabled -> "Shuffle on"
        else -> "Shuffle off"
    }
    PlayerCustomAction.REPEAT -> "Repeat"
    PlayerCustomAction.COMMENTS -> "Comments"
}

@Composable
private fun LyricsSourcesDialog(
    report: com.tanos.inami.model.LyricsSourceReport?,
    onDismiss: () -> Unit,
) {
    androidx.compose.material3.AlertDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            androidx.compose.material3.TextButton(onClick = onDismiss) { Text("Close") }
        },
        title = { Text("Lyric sources") },
        text = {
            if (report == null || report.attempts.isEmpty()) {
                Text("No lyric sources have been checked for this song yet.")
            } else {
                Column(
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    report.chosen?.let {
                        Text("Using $it", style = MaterialTheme.typography.labelLarge)
                    }
                    report.attempts.forEach { attempt ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(
                                text = if (attempt.matched) "✓ ${attempt.source}" else attempt.source,
                                color = if (attempt.matched) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                },
                            )
                            Text("${attempt.accuracyPercent}%")
                        }
                    }
                }
            }
        },
    )
}

@Composable
internal fun PlayerActionButton(
    action: PlayerCustomAction,
    state: PlayerUiState,
    lyricsShown: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)? = null,
) {
    val active = when (action) {
        PlayerCustomAction.LIKE -> state.isLiked
        PlayerCustomAction.SLEEP_TIMER -> state.sleepTimerActive
        PlayerCustomAction.LYRICS -> lyricsShown
        PlayerCustomAction.SHUFFLE -> state.shuffleEnabled
        PlayerCustomAction.REPEAT -> state.repeatMode != RepeatMode.OFF
        else -> false
    }
    val iconTint by animateColorAsState(
        targetValue = when {
            !enabled -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.35f)
            active -> MaterialTheme.colorScheme.onSecondaryContainer
            else -> MaterialTheme.colorScheme.onSurfaceVariant
        },
        animationSpec = InamiMotion.current.fastEffects(),
        label = "playerActionTint",
    )
    val containerColor by animateColorAsState(
        targetValue = if (active && enabled) {
            MaterialTheme.colorScheme.secondaryContainer
        } else {
            MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0f)
        },
        animationSpec = InamiMotion.current.fastEffects(),
        label = "playerActionContainer",
    )
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    // Toggle shape language: round at rest, square when selected or pressed.
    val cornerPercent by animateIntAsState(
        targetValue = if (active || pressed) ActiveActionCornerPercent else 50,
        animationSpec = InamiMotion.current.fastSpatial(),
        label = "playerActionCorner",
    )
    val shape = RoundedCornerShape(cornerPercent.coerceIn(0, 50))
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(48.dp)
            .padding(2.dp)
            .clip(shape)
            .drawBehind { drawRect(containerColor) }
            .semantics { this.selected = active }
            .combinedClickable(
                interactionSource = interactionSource,
                indication = LocalIndication.current,
                enabled = enabled,
                role = Role.Button,
                onClick = onClick,
                onLongClick = onLongClick,
            ),
    ) {
        Icon(
            imageVector = action.icon(state),
            contentDescription = action.displayLabel(state, lyricsShown),
            tint = iconTint,
        )
        if (action == PlayerCustomAction.SHUFFLE && state.smartShuffleEnabled) {
            Icon(
                imageVector = Icons.Filled.AutoAwesome,
                contentDescription = null,
                modifier = Modifier.align(Alignment.TopEnd).size(12.dp),
                tint = iconTint,
            )
        }
    }
}


private const val PausedArtworkScale = 0.88f
private const val ActiveActionCornerPercent = 30
