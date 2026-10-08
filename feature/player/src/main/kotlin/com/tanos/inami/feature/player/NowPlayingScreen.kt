package com.tanos.inami.feature.player

import com.tanos.inami.designsystem.InamiMotion
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.animateIntAsState
import androidx.compose.animation.core.snap
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import com.tanos.inami.feature.player.style.LocalGlassBackdrop
import com.tanos.inami.feature.player.style.LocalPlayerTint
import com.tanos.inami.feature.player.style.PlayerTint
import com.tanos.inami.feature.player.style.isGlassCapable
import com.tanos.inami.feature.player.style.rememberPlayerBackdrop
import com.tanos.inami.feature.player.style.toTint
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.unit.Dp
import kotlin.math.abs
import com.tanos.inami.feature.player.style.LocalPlayerStyle
import com.tanos.inami.feature.player.style.OutputDeviceCaption
import com.tanos.inami.feature.player.style.PlayerBackdropLayer
import com.tanos.inami.feature.player.style.PlayerHeaderTitle
import com.tanos.inami.feature.player.style.PlayerQualityBadge
import com.tanos.inami.feature.player.style.PlayerStyleTheme
import com.tanos.inami.feature.player.style.PlayerVolumeBar
import com.tanos.inami.feature.player.style.SplitRow
import com.tanos.inami.feature.player.style.StyledIconButton
import com.tanos.inami.feature.player.style.StyledTrackInfo
import com.tanos.inami.feature.player.style.StyledTransportControls
import com.tanos.inami.feature.player.style.glass
import com.tanos.inami.feature.player.style.icon
import com.tanos.inami.feature.player.style.openOutputSwitcher
import com.tanos.inami.feature.player.style.rememberBackdropColors
import com.tanos.inami.model.LyricLinePosition
import com.tanos.inami.model.ArtworkPalette
import com.tanos.inami.model.PlayButtonStyle
import com.tanos.inami.model.PlayerControlStyle
import com.tanos.inami.model.PlayerCoverStyle
import com.tanos.inami.model.PlayerOverflowPosition
import com.tanos.inami.model.PlayerStyle
import com.tanos.inami.model.QualityBadgePosition
import com.tanos.inami.model.QualityBadgeStyle
import com.tanos.inami.model.TransportIconStyle
import com.tanos.inami.playback.audio.AndroidOutputRoute
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.ui.draw.drawBehind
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
import androidx.compose.ui.layout.onSizeChanged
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
    oneLineLyricsFontScale: Float = 1f,
    animationSpeed: AnimationSpeed = AnimationSpeed.FAST,
    showSectionSeparator: Boolean = false,
    actionOrder: List<PlayerCustomAction> = PlayerCustomAction.entries,
    landscape: Boolean = false,
    availableHeightDp: Float = if (landscape) 480f else 720f,
    style: PlayerStyle = PlayerStyle(),
    palette: ArtworkPalette? = null,
    audioQuality: AudioQuality? = null,
    outputRoute: AndroidOutputRoute? = null,
) {
    val haptic = LocalHapticController.current

    val backendPolicy = com.tanos.inami.app.LocalBackendUiPolicy.current
    val bottomPrefLayout = defaultPlayerLayout == DefaultPlayerLayout.BOTTOM_PREF
    val currentSongId = state.currentSong?.id
    var metadataDensity by remember { mutableStateOf(PlayerMetadataDensity.NORMAL) }
    var titleMeasurement by remember { mutableStateOf<Pair<Long, Int>?>(null) }
    var artworkRegionHeightMeasurement by remember { mutableStateOf<Pair<Long, Int>?>(null) }
    var artworkHeightMeasurement by remember { mutableStateOf<Pair<Long, Int>?>(null) }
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
    val styledActionButton: @Composable (PlayerCustomAction, ActionButtonVariant, Modifier) -> Unit = { action, variant, buttonModifier ->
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
            modifier = buttonModifier,
            variant = variant,
        )
    }
    val actionButton: @Composable (PlayerCustomAction) -> Unit = { action ->
        styledActionButton(action, ActionButtonVariant.ICON, Modifier)
    }
    val fullBleed = style.coverStyle == PlayerCoverStyle.FULL_BLEED && !landscape
    val skinned = style.controlStyle != PlayerControlStyle.MATERIAL && !landscape && state.currentSong != null
    val backdropColors = if (style.immersive || fullBleed || skinned) rememberBackdropColors(palette) else null
    val skinColors = backdropColors?.takeIf { style.immersive }
    var heroBottom by remember { mutableStateOf(0.dp) }
    val rootCoordinates = remember { arrayOfNulls<LayoutCoordinates>(1) }
    val layerBackdrop = rememberPlayerBackdrop()
    val glassSource = layerBackdrop.takeIf { skinned && style.controlStyle == PlayerControlStyle.GLASS && isGlassCapable() }
    val reportHeroBottom: (Dp) -> Unit = { bottom -> if (abs(bottom.value - heroBottom.value) > 0.5f) heroBottom = bottom }
    val overflowPosition = style.overflowPosition.takeIf { showSongProperties }
    val trackInfoActionVariant = if (style.controlStyle == PlayerControlStyle.PLAIN) ActionButtonVariant.DISC else ActionButtonVariant.ICON
    val context = LocalContext.current
    val qualityBadge: @Composable (QualityBadgePosition) -> Unit = { position ->
        if (style.qualityBadge != QualityBadgeStyle.HIDDEN && style.qualityBadgePosition == position) {
            PlayerQualityBadge(quality = audioQuality, badgeStyle = style.qualityBadge)
        }
    }
    val trackInfoTrailing: @Composable () -> Unit = {
        configuredActions.filter { it.second == PlayerActionPosition.TRACK_INFO }
            .forEach { styledActionButton(it.first, trackInfoActionVariant, Modifier) }
        if (overflowPosition == PlayerOverflowPosition.TRACK_INFO) {
            StyledIconButton(
                icon = Icons.Filled.MoreHoriz,
                contentDescription = "Song options",
                onClick = onOpenSongOptions,
                disc = style.controlStyle == PlayerControlStyle.PLAIN,
            )
        }
    }
    val styledTransport = style.controlStyle != PlayerControlStyle.MATERIAL ||
        style.playButtonStyle != PlayButtonStyle.SHAPE ||
        style.transportIcons != TransportIconStyle.SKIP
    val transport: @Composable (Boolean) -> Unit = { isBottomPref ->
        val startAction: (@Composable () -> Unit)? = configuredActions
            .firstOrNull { it.second == PlayerActionPosition.TRANSPORT_START }
            ?.first?.let { action -> { actionButton(action) } }
        val endAction: (@Composable () -> Unit)? = configuredActions
            .firstOrNull { it.second == PlayerActionPosition.TRANSPORT_END }
            ?.first?.let { action -> { actionButton(action) } }
        if (styledTransport) {
            StyledTransportControls(
                style = style,
                isPlaying = state.isPlaying,
                isBuffering = state.isStreamingBuffering,
                hasNext = state.hasNext,
                hasPrevious = state.hasPrevious,
                onPlayPause = onPlayPause,
                onSkipNext = onSkipNext,
                onSkipPrevious = onSkipPrevious,
                playButtonCornerRadiusDp = playButtonCornerRadiusDp,
                playButtonWide = playButtonWide,
                playButtonAnimateRadius = playButtonAnimateRadius,
                playButtonPlayingRadiusDp = playButtonPlayingRadiusDp,
                startActionContent = startAction,
                endActionContent = endAction,
            )
        } else {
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
                isBottomPref = isBottomPref,
                playButtonCornerRadiusDp = playButtonCornerRadiusDp,
                playButtonWide = playButtonWide,
                playButtonAnimateRadius = playButtonAnimateRadius,
                playButtonPlayingRadiusDp = playButtonPlayingRadiusDp,
                startActionContent = startAction,
                endActionContent = endAction,
            )
        }
        if (style.showVolumeSlider) {
            Spacer(Modifier.height(14.dp))
            PlayerVolumeBar()
        }
    }
    if (showLyricsSources) {
        LyricsSourcesDialog(report = lyricsSourceReport, onDismiss = { showLyricsSources = false })
    }
    
    Box(modifier = modifier.fillMaxSize().onGloballyPositioned { rootCoordinates[0] = it }) {
        PlayerStyleTheme(style) {
        if (backdropColors != null) {
            PlayerBackdropLayer(
                style = style,
                artworkUri = state.currentSong?.artworkUri,
                colors = backdropColors,
                focusLyrics = showLyrics && lyricsLook != LyricsLook.FULLSCREEN,
                animate = style.animatedBackdrop && animationSpeed != AnimationSpeed.NONE,
                running = state.isPlaying,
                heroBottom = if (fullBleed) heroBottom else 0.dp,
                glassSource = glassSource,
            )
        }
        if (skinned) {
            val skinSong = state.currentSong!!
            CompositionLocalProvider(
                LocalGlassBackdrop provides glassSource,
                LocalPlayerTint provides (skinColors?.toTint() ?: PlayerTint.None),
            ) {
                SkinnedPortraitPlayer(
                    model = SkinModel(
                        state = state,
                        song = skinSong,
                        style = style,
                        accentColors = Triple(
                            skinColors?.accent ?: MaterialTheme.colorScheme.primary,
                            skinColors?.edges?.get(1) ?: MaterialTheme.colorScheme.secondary,
                            skinColors?.deep ?: MaterialTheme.colorScheme.tertiary,
                        ),
                        audioQuality = audioQuality,
                        outputRoute = outputRoute,
                        showLyrics = showLyrics,
                        lyricsLook = lyricsLook,
                        lyricsAvailable = lyricsAvailable,
                        currentLyricLine = currentLyricLine,
                        lyricsFontScale = lyricsFontScale,
                        oneLineLyricsFontScale = oneLineLyricsFontScale,
                        showOneLineLyric = showOneLineLyric,
                        centerTrackInfo = centerTrackInfo,
                        actions = configuredActions,
                        overflowPosition = overflowPosition,
                        overflowFallbackInBottom = !showSongProperties &&
                            configuredActions.any { it.second == PlayerActionPosition.BOTTOM },
                        navigateUp = when {
                            showLyrics && !bottomPrefLayout -> ({ showLyrics = false })
                            showBack -> onNavigateUp
                            else -> null
                        },
                        artworkTapShowsLyrics = artworkTapShowsLyrics,
                        progressBarStyle = progressBarStyle,
                        progressBarStateStyles = progressBarStateStyles,
                        fluidProgress = fluidProgressEnabled,
                        showSectionSeparator = showSectionSeparator,
                        playShapeCorner = (if (playButtonAnimateRadius && state.isPlaying) playButtonPlayingRadiusDp else playButtonCornerRadiusDp).dp,
                        playShapeWide = playButtonWide,
                        sleepLabel = state.sleepTimer.remainingLabel()
                            ?.takeIf { state.sleepTimer is com.tanos.inami.playback.SleepTimerState.Running },
                    ),
                    callbacks = SkinCallbacks(
                        onAction = actionClick,
                        onLyricsLongPress = { showLyricsSources = true },
                        onOpenSongOptions = onOpenSongOptions,
                        onToggleLyrics = { showLyrics = !showLyrics },
                        onOpenQueue = onOpenQueue,
                        onPlayPause = onPlayPause,
                        onSkipNext = onSkipNext,
                        onSkipPrevious = onSkipPrevious,
                        onSeekFraction = onSeekFraction,
                        onHeroBottom = reportHeroBottom,
                    ),
                    rootCoordinates = { rootCoordinates[0] },
                    lyricsPanel = lyricsPanel,
                )
            }
        } else {
        Scaffold(
            modifier = Modifier.fillMaxSize(),
            containerColor = Color.Transparent,
            topBar = {
                val overArtwork = fullBleed && !(showLyrics && lyricsLook != LyricsLook.FULLSCREEN) && state.currentSong != null
                val navigateUp: (() -> Unit)? = when {
                    showLyrics && !bottomPrefLayout -> ({ showLyrics = false })
                    showBack -> onNavigateUp
                    else -> null
                }
                PlayerStyleTheme(style, forceImmersive = overArtwork) {
                CenterAlignedTopAppBar(
                    title = { PlayerHeaderTitle(style.header, state.currentSong) },
                    modifier = Modifier.padding(top = 8.dp),
                    navigationIcon = {
                        if (navigateUp != null) {
                            StyledIconButton(Icons.Filled.ExpandMore, "Navigate up", navigateUp)
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = Color.Transparent,
                        scrolledContainerColor = Color.Transparent,
                    ),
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
                                IconButton(onClick = { topActionsExpanded = !topActionsExpanded }, shapes = IconButtonDefaults.shapes()) {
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
                        if (overflowPosition == PlayerOverflowPosition.TOP_BAR) {
                            StyledIconButton(Icons.Filled.MoreHoriz, "Song properties", onOpenSongOptions)
                        }
                    },
                )
                }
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
                    val landscapeMotion = InamiMotion(MaterialTheme.motionScheme, animationSpeed)
                    AnimatedContent(
                        targetState = showLyrics && !artworkPreview,
                        modifier = Modifier.fillMaxSize(),
                        transitionSpec = { fadeIn(landscapeMotion.effects()) togetherWith fadeOut(landscapeMotion.fastEffects()) },
                        label = "landscapeArt",
                    ) { lyricsVisible ->
                        if (lyricsVisible) {
                            lyricsPanel(
                                Modifier.fillMaxSize().padding(vertical = 12.dp),
                                if (style.immersive) Color.Transparent else MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.82f),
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
                            StyledTrackInfo(
                                song = song,
                                titleSize = style.titleSize,
                                marquee = style.marqueeTitle,
                                modifier = Modifier.weight(1f),
                                horizontalAlignment = if (centerTrackInfo) {
                                    Alignment.CenterHorizontally
                                } else {
                                    Alignment.Start
                                },
                                textAlign = if (centerTrackInfo) TextAlign.Center else TextAlign.Start,
                            )
                            trackInfoTrailing()
                        }
                        qualityBadge(QualityBadgePosition.TRACK_INFO)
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
                            remainingTime = style.remainingTime,
                            centerContent = { qualityBadge(QualityBadgePosition.UNDER_PROGRESS) },
                        )
                        Spacer(Modifier.height(8.dp))
                        transport(false)
                    }
                }
                }
                return@Scaffold
            }

            val pagePadding = if (fullBleed) {
                PaddingValues(bottom = innerPadding.calculateBottomPadding())
            } else {
                innerPadding
            }
            swipeWrap(
                playerSwipeMode == PlayerSwipeMode.FULL_PAGE,
                Modifier
                    .fillMaxSize()
                    .padding(pagePadding),
                song,
                false,
            ) { song, isPreview ->
            val localDensity = LocalDensity.current
            val measuredRegionHeight = artworkRegionHeightMeasurement
                ?.takeIf { it.first == song.id }
                ?.second
            val measuredArtworkHeight = artworkHeightMeasurement
                ?.takeIf { it.first == song.id }
                ?.second
            val measuredGapDp = if (measuredRegionHeight != null && measuredArtworkHeight != null) {
                with(localDensity) { (measuredRegionHeight - measuredArtworkHeight).toDp().value } -
                    ArtworkRegionTopPaddingDp + LyricSlotTopPaddingDp
            } else {
                null
            }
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
                    measuredGapDp = measuredGapDp,
                    availableHeightDp = availableHeightDp,
                    fontScale = localDensity.fontScale * oneLineLyricsFontScale,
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
                (lyricTypography.fontSize.value * oneLineLyricsFontScale).coerceAtLeast(14f)
            val configuredLineHeightSp = if (lyricTypography.lineHeight == TextUnit.Unspecified) {
                lyricTypography.fontSize.value + 8f
            } else {
                lyricTypography.lineHeight.value
            }
            val baseLyricsLineHeightSp = maxOf(
                baseLyricsFontSizeSp + 2f,
                configuredLineHeightSp * oneLineLyricsFontScale,
            )
            val lyricSlotHeight = if (showOneLineLyric) {
                maxOf(MinLyricSlotHeightDp.dp, with(localDensity) { (baseLyricsLineHeightSp * 2f).sp.toDp() })
            } else {
                MinLyricSlotHeightDp.dp
            }
            val adaptiveLayout = resolvePlayerAdaptiveLayout(
                density = metadataDensity,
                baseLyricsFontSizeSp = baseLyricsFontSizeSp,
                baseLyricsLineHeightSp = baseLyricsLineHeightSp,
                measuredGapDp = measuredGapDp,
            )
            val playerMotion = InamiMotion(MaterialTheme.motionScheme, animationSpeed)
            val adaptiveSpatial: FiniteAnimationSpec<Float> =
                if (hasCompletedFirstMeasurement) playerMotion.fastSpatial() else snap()
            val adaptiveEffects: FiniteAnimationSpec<Float> =
                if (hasCompletedFirstMeasurement) playerMotion.fastEffects() else snap()
            val artworkOffsetDp by animateFloatAsState(
                targetValue = adaptiveLayout.artworkOffsetDp,
                animationSpec = adaptiveSpatial,
                label = "playerArtworkAdaptiveOffset",
            )
            val artworkScale by animateFloatAsState(
                targetValue = adaptiveLayout.artworkScale,
                animationSpec = adaptiveSpatial,
                label = "playerArtworkAdaptiveScale",
            )
            val lyricsFontSizeSp by animateFloatAsState(
                targetValue = adaptiveLayout.lyricsFontSizeSp,
                animationSpec = adaptiveEffects,
                label = "playerAdaptiveLyricsSize",
            )
            val lyricsLineHeightSp by animateFloatAsState(
                targetValue = adaptiveLayout.lyricsLineHeightSp,
                animationSpec = adaptiveEffects,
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
                    .padding(horizontal = if (fullBleed) 0.dp else 24.dp),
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
                    transitionSpec = { fadeIn(playerMotion.effects()) togetherWith fadeOut(playerMotion.fastEffects()) },
                    label = "bottomPrefLyrics",
                ) { lyricsVisible ->
                    if (lyricsVisible) {
                        lyricsPanel(
                            Modifier
                                .fillMaxSize()
                                .padding(
                                    top = when {
                                        fullBleed -> innerPadding.calculateTopPadding()
                                        bottomPrefLayout -> 0.dp
                                        else -> 12.dp
                                    },
                                    bottom = 16.dp,
                                )
                                .padding(horizontal = if (fullBleed) 24.dp else 0.dp),
                            if (bottomPrefLayout || style.immersive) {
                                Color.Transparent
                            } else {
                                MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.82f)
                            },
                            lyricsLook,
                            lyricsFontScale,
                        )
                    } else if (fullBleed) {
                        val density = LocalDensity.current
                        Box(
                            Modifier
                                .fillMaxSize()
                                .onGloballyPositioned { coordinates ->
                                    val root = rootCoordinates[0] ?: return@onGloballyPositioned
                                    if (isPreview || artworkPreview || !root.isAttached || !coordinates.isAttached) return@onGloballyPositioned
                                    val bottom = root.localPositionOf(coordinates, Offset(0f, coordinates.size.height.toFloat())).y
                                    reportHeroBottom(with(density) { bottom.toDp() })
                                }
                                .clickable(enabled = artworkTapShowsLyrics && lyricsAvailable) { showLyrics = true }
                                .semantics { contentDescription = "Album art for ${song.title}" },
                        )
                    } else {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .onSizeChanged { size ->
                                    if (!isPreview && !artworkPreview && artworkRegionHeightMeasurement != (song.id to size.height)) {
                                        artworkRegionHeightMeasurement = song.id to size.height
                                    }
                                }
                                .padding(top = ArtworkRegionTopPaddingDp.dp, bottom = 16.dp),
                            contentAlignment = Alignment.TopCenter,
                        ) {
                            ArtworkImage(
                                model = song.artworkUri,
                                contentDescription = "Album art for ${song.title}",
                                modifier = Modifier
                                    .widthIn(max = 420.dp)
                                    .fillMaxWidth()
                                    .aspectRatio(1f)
                                    .onSizeChanged { size ->
                                        if (!isPreview && !artworkPreview && artworkHeightMeasurement != (song.id to size.height)) {
                                            artworkHeightMeasurement = song.id to size.height
                                        }
                                    }
                                    .offset(y = artworkOffsetDp.dp)
                                    .then(
                                        if (isPreview || artworkPreview) Modifier else Modifier.expandedPlayerArtwork(),
                                    )
                                    .graphicsLayer {
                                        scaleX = artworkScale
                                        scaleY = artworkScale
                                    }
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

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = if (fullBleed) 24.dp else 0.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                val lyricBelowTitle = style.lyricLinePosition == LyricLinePosition.ABOVE_PROGRESS
                val lyricSlot: @Composable () -> Unit = {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = if (lyricBelowTitle) 8.dp else LyricSlotTopPaddingDp.dp)
                            .height(lyricSlotHeight),
                        contentAlignment = if (lyricBelowTitle) Alignment.TopStart else Alignment.BottomStart,
                    ) {
                        if (!isPreview) {
                            val visibleLine = currentLyricLine?.takeIf { it.text.isNotBlank() }

                            androidx.compose.animation.AnimatedVisibility(
                                visible = showOneLineLyric && !showLyrics && lyricsAvailable && visibleLine != null,
                                enter = fadeIn(),
                                exit = fadeOut(),
                            ) {
                                AnimatedContent(
                                    targetState = visibleLine,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable { actionClick(PlayerCustomAction.LYRICS) },
                                    transitionSpec = {
                                        (slideInVertically(playerMotion.spatial()) { height -> height } + fadeIn(playerMotion.effects())) togetherWith
                                            (slideOutVertically(playerMotion.spatial()) { height -> -height } + fadeOut(playerMotion.fastEffects()))
                                    },
                                    contentKey = { it?.startMs },
                                    label = "bottomPrefLyric",
                                ) { line ->
                                    val lyric = line?.text.orEmpty()
                                    val lyricScale by animateFloatAsState(
                                        targetValue = if (lyric.length > 40) {
                                            (1f - (lyric.length - 40) * 0.006f).coerceIn(0.82f, 1f)
                                        } else {
                                            1f
                                        },
                                        animationSpec = adaptiveEffects,
                                        label = "bottomPrefLyricScale",
                                    )
                                    val renderedFontSizeSp = maxOf(14f, lyricsFontSizeSp * lyricScale)
                                    val renderedLineHeightSp = maxOf(renderedFontSizeSp + 2f, lyricsLineHeightSp)
                                    Text(
                                        text = lyric,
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
                }
                if (!lyricBelowTitle) lyricSlot()

                Spacer(Modifier.height(if (bottomPrefLayout) 2.dp else 6.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    configuredActions.filter { it.second == PlayerActionPosition.TRACK_INFO_START }
                        .forEach { actionButton(it.first) }
                    StyledTrackInfo(
                        song = song,
                        titleSize = style.titleSize,
                        marquee = style.marqueeTitle,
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
                    trackInfoTrailing()
                }
                Box(
                    Modifier.fillMaxWidth(),
                    contentAlignment = if (centerTrackInfo) Alignment.Center else Alignment.CenterStart,
                ) {
                    qualityBadge(QualityBadgePosition.TRACK_INFO)
                }
                if (lyricBelowTitle) lyricSlot()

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
                    remainingTime = style.remainingTime,
                    centerContent = { qualityBadge(QualityBadgePosition.UNDER_PROGRESS) },
                )

                Spacer(Modifier.size(8.dp))

                transport(bottomPrefLayout)

                val bottomActions = configuredActions.filter { it.second == PlayerActionPosition.BOTTOM }.map { it.first }
                val overflowInBottom = overflowPosition == PlayerOverflowPosition.BOTTOM ||
                    (!showSongProperties && bottomActions.isNotEmpty())
                val badgeInBottom = style.qualityBadge != QualityBadgeStyle.HIDDEN &&
                    style.qualityBadgePosition == QualityBadgePosition.BOTTOM
                val route = outputRoute?.takeIf { style.showOutputDevice }
                val glassRow = style.controlStyle == PlayerControlStyle.GLASS
                if (bottomActions.isNotEmpty() || overflowInBottom || badgeInBottom || route != null) {
                    Spacer(Modifier.height(if (style.showVolumeSlider) 12.dp else 22.dp))
                    SplitRow(
                        items = bottomActions,
                        item = { action ->
                            if (glassRow) {
                                styledActionButton(action, ActionButtonVariant.PILL, Modifier.weight(1f))
                            } else {
                                actionButton(action)
                            }
                        },
                        arrangement = if (glassRow) Arrangement.spacedBy(10.dp) else Arrangement.SpaceEvenly,
                        center = {
                            if (badgeInBottom) qualityBadge(QualityBadgePosition.BOTTOM)
                            if (route != null) {
                                StyledIconButton(
                                    icon = route.icon(),
                                    contentDescription = "Audio output: ${route.name}",
                                    onClick = { haptic.raindropSplashClean(); context.openOutputSwitcher() },
                                )
                            }
                            if (overflowInBottom) {
                                StyledIconButton(Icons.Filled.MoreHoriz, "Song options", onOpenSongOptions)
                            }
                        },
                    )
                    if (route != null) {
                        OutputDeviceCaption(route, Modifier.padding(top = 2.dp))
                    }
                    Spacer(Modifier.height(if (route != null) 12.dp else 24.dp))
                } else {
                    Spacer(Modifier.height(if (style.showVolumeSlider) 40.dp else 88.dp))
                }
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
        if (skinned && lyricsLook == LyricsLook.FULLSCREEN && showLyrics) {
            FullscreenLyrics(
                song = state.currentSong!!,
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
                IconButton(onClick = onClose, shapes = IconButtonDefaults.shapes()) {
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
    remainingTime: Boolean = false,
    centerContent: @Composable () -> Unit = {},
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
            verticalAlignment = Alignment.CenterVertically,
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
            Box(Modifier.weight(1f), contentAlignment = Alignment.Center) { centerContent() }
            Text(
                text = if (remainingTime) "\u2212" + formatTime((durationMs - shownPositionMs).coerceAtLeast(0L)) else formatTime(durationMs),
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

internal fun PlayerCustomAction.isActive(state: PlayerUiState, lyricsShown: Boolean): Boolean = when (this) {
    PlayerCustomAction.LIKE -> state.isLiked
    PlayerCustomAction.SLEEP_TIMER -> state.sleepTimerActive
    PlayerCustomAction.LYRICS -> lyricsShown
    PlayerCustomAction.SHUFFLE -> state.shuffleEnabled
    PlayerCustomAction.REPEAT -> state.repeatMode != RepeatMode.OFF
    else -> false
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

internal enum class ActionButtonVariant { ICON, DISC, PILL }

@Composable
internal fun PlayerActionButton(
    action: PlayerCustomAction,
    state: PlayerUiState,
    lyricsShown: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
    variant: ActionButtonVariant = ActionButtonVariant.ICON,
) {
    val controlStyle = LocalPlayerStyle.current.controlStyle
    val active = action.isActive(state, lyricsShown)
    val scheme = MaterialTheme.colorScheme
    val iconTint by animateColorAsState(
        targetValue = when {
            !enabled -> scheme.onSurfaceVariant.copy(alpha = 0.35f)
            controlStyle != PlayerControlStyle.MATERIAL && active -> scheme.onSurface
            controlStyle == PlayerControlStyle.GLASS -> scheme.onSurface.copy(alpha = 0.85f)
            active -> scheme.onSecondaryContainer
            else -> scheme.onSurfaceVariant
        },
        animationSpec = InamiMotion.current.fastEffects(),
        label = "playerActionTint",
    )
    val containerColor by animateColorAsState(
        targetValue = when {
            controlStyle == PlayerControlStyle.GLASS -> scheme.onSurface.copy(alpha = if (active && enabled) 0.26f else 0.10f)
            controlStyle == PlayerControlStyle.PLAIN && variant == ActionButtonVariant.DISC -> scheme.onSurface.copy(alpha = if (active) 0.24f else 0.12f)
            controlStyle == PlayerControlStyle.PLAIN -> scheme.onSurface.copy(alpha = 0f)
            active && enabled -> scheme.secondaryContainer
            else -> scheme.secondaryContainer.copy(alpha = 0f)
        },
        animationSpec = InamiMotion.current.fastEffects(),
        label = "playerActionContainer",
    )
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val cornerPercent by animateIntAsState(
        targetValue = if (controlStyle == PlayerControlStyle.MATERIAL && (active || pressed)) ActiveActionCornerPercent else 50,
        animationSpec = InamiMotion.current.fastSpatial(),
        label = "playerActionCorner",
    )
    val pressScale by animateFloatAsState(
        targetValue = if (pressed && controlStyle != PlayerControlStyle.MATERIAL) 0.88f else 1f,
        animationSpec = InamiMotion.current.fastSpatial(),
        label = "playerActionPress",
    )
    val shape = RoundedCornerShape(cornerPercent.coerceIn(0, 50))
    val sizing = when {
        variant == ActionButtonVariant.PILL -> Modifier.height(48.dp).widthIn(min = 64.dp)
        controlStyle == PlayerControlStyle.GLASS -> Modifier.size(48.dp).padding(3.dp)
        variant == ActionButtonVariant.DISC -> Modifier.size(44.dp).padding(4.dp)
        else -> Modifier.size(48.dp).padding(2.dp)
    }
    val edge = if (controlStyle == PlayerControlStyle.GLASS) {
        Modifier.border(
            1.dp,
            Brush.verticalGradient(listOf(scheme.onSurface.copy(alpha = 0.30f), scheme.onSurface.copy(alpha = 0.06f))),
            shape,
        )
    } else {
        Modifier
    }
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .then(sizing)
            .graphicsLayer {
                scaleX = pressScale
                scaleY = pressScale
            }
            .clip(shape)
            .drawBehind { drawRect(containerColor) }
            .then(edge)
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
            modifier = if (variant == ActionButtonVariant.DISC) Modifier.size(20.dp) else Modifier,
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
private const val ArtworkRegionTopPaddingDp = 16f
private const val LyricSlotTopPaddingDp = 5f
private const val MinLyricSlotHeightDp = 25f
