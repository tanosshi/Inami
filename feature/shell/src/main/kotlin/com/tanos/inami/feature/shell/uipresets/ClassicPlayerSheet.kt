package com.tanos.inami.feature.shell.uipresets

import com.tanos.inami.feature.player.TrimSheet
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.lerp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tanos.inami.app.LocalBackendUiPolicy
import com.tanos.inami.data.EnrichedComment
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.designsystem.InamiTheme
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.designsystem.component.ArtworkImage
import com.tanos.inami.designsystem.component.HERO_ARTWORK_REQUEST_PX
import com.tanos.inami.designsystem.component.ModalBottomSheet
import com.tanos.inami.designsystem.component.PlayerArtworkTheme
import com.tanos.inami.designsystem.component.SongSwipeContainer
import com.tanos.inami.designsystem.component.SwipeSkipDirection
import com.tanos.inami.designsystem.component.rememberModalBottomSheetState
import com.tanos.inami.designsystem.theme.ThemePresets
import com.tanos.inami.feature.library.browse.SongActionsViewModel
import com.tanos.inami.feature.library.playlist.PlaylistPickerSheet
import com.tanos.inami.feature.library.playlist.toPickerItems
import com.tanos.inami.feature.lyrics.LyricsPlaybackClock
import com.tanos.inami.feature.lyrics.LyricsUiState
import com.tanos.inami.feature.lyrics.LyricsViewModel
import com.tanos.inami.feature.lyrics.YoutubeLyricsHeader
import com.tanos.inami.feature.lyrics.YoutubeLyricsPanel
import com.tanos.inami.feature.lyrics.rememberLyricsAvailable
import com.tanos.inami.feature.lyrics.rememberLyricsPlaybackClock
import com.tanos.inami.feature.player.PlayerUiState
import com.tanos.inami.feature.player.PlayerViewModel
import com.tanos.inami.feature.player.ProvidePlayerSeekData
import com.tanos.inami.feature.player.ambience.AmbienceSheet
import com.tanos.inami.feature.player.SpeedPitchSheet
import com.tanos.inami.feature.shell.AlbumColorViewModel
import com.tanos.inami.feature.shell.DefaultCommentsOverlay
import com.tanos.inami.feature.shell.shells.BlurredCoverBackdrop
import com.tanos.inami.model.ClassicPlayerColors
import com.tanos.inami.model.ClassicPlayerControls
import com.tanos.inami.model.ClassicPlayerStyle
import com.tanos.inami.model.ClassicTrackButton
import com.tanos.inami.model.PlaybackState
import com.tanos.inami.model.ProgressBarStateStyles
import com.tanos.inami.model.ProgressBarStyle
import com.tanos.inami.model.RepeatMode
import com.tanos.inami.model.Song
import com.tanos.inami.model.SongSource
import com.tanos.inami.model.ThemePresetId
import com.tanos.inami.model.visualNextSong
import com.tanos.inami.model.visualPreviousSong
import kotlinx.coroutines.launch

private val ClassicArtworkShape = RoundedCornerShape(32.dp)
private val ClassicBackdropBase = Color(0xFF0F1112)

@Composable
fun ClassicPlayerSheet(
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
    style: ClassicPlayerStyle = ClassicPlayerStyle(),
    progressBarStyle: ProgressBarStyle = ProgressBarStyle.WAVY,
    progressBarStateStyles: ProgressBarStateStyles = ProgressBarStateStyles(),
    fluidProgressEnabled: Boolean = true,
    showLike: Boolean = true,
    showComments: Boolean = true,
    autoLoadComments: Boolean = true,
    allowManualCommentFetch: Boolean = true,
    showCommentProfilePictures: Boolean = true,
    showShare: Boolean = true,
    showDownload: Boolean = true,
    showShuffle: Boolean = true,
    showRepeat: Boolean = true,
    showLyrics: Boolean = true,
    showQueue: Boolean = true,
    online: Boolean = true,
    viewModel: PlayerViewModel = hiltViewModel(),
    commentsViewModel: YtmCommentsViewModel = hiltViewModel(),
    lyricsViewModel: LyricsViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val findingDownloadSources by viewModel.findingDownloadSources.collectAsStateWithLifecycle()
    val commentsState by commentsViewModel.state.collectAsStateWithLifecycle()
    val lyricsState by lyricsViewModel.uiState.collectAsStateWithLifecycle()
    val lyricsPositionMs = lyricsViewModel.positionMs.collectAsStateWithLifecycle()
    val lyricsClock = rememberLyricsPlaybackClock(lyricsViewModel)
    val lyricsAvailable = rememberLyricsAvailable(lyricsViewModel)
    var sheet by rememberSaveable { mutableStateOf(ClassicSheet.NONE) }

    ProvidePlayerSeekData(viewModel) {
        ClassicArtworkColors(enabled = style.colors == ClassicPlayerColors.ALBUM) {
            ClassicPlayerSheetContent(
                state = state,
                style = style,
                findingDownloadSources = findingDownloadSources,
                commentsState = commentsState,
                lyricsUiState = lyricsState,
                lyricsPositionMs = lyricsPositionMs,
                lyricsClock = lyricsClock,
                isLyricsAvailable = lyricsAvailable && showLyrics,
                onClose = onClose,
                onToggleLike = viewModel::toggleLike,
                onSeekFraction = viewModel::seekToFraction,
                onToggleShuffle = viewModel::toggleShuffle,
                onHoldShuffle = viewModel::startOnlineRadioShuffle,
                onSkipToPrevious = viewModel::skipToPrevious,
                onPlayPause = viewModel::playPause,
                onSkipToNext = viewModel::skipToNext,
                onCycleRepeatMode = viewModel::cycleRepeatMode,
                onDownload = viewModel::downloadCurrentSong,
                onLoadComments = commentsViewModel::load,
                onLyricsTogglePlayPause = lyricsViewModel::onTogglePlayPause,
                onLyricsSeek = lyricsViewModel::onSeek,
                onLyricsLoad = lyricsViewModel::onLoad,
                onOpenQueue = { sheet = ClassicSheet.QUEUE },
                onOpenRelated = { sheet = ClassicSheet.RELATED },
                onAddToPlaylist = { sheet = ClassicSheet.PLAYLIST },
                onOpenComments = { sheet = ClassicSheet.COMMENTS },
                modifier = modifier,
                progressBarStyle = progressBarStyle,
                progressBarStateStyles = progressBarStateStyles,
                fluidProgressEnabled = fluidProgressEnabled,
                showLike = showLike,
                showComments = showComments,
                autoLoadComments = autoLoadComments,
                showShare = showShare,
                showDownload = showDownload,
                showShuffle = showShuffle,
                showRepeat = showRepeat,
                showLyrics = showLyrics,
                showQueue = showQueue,
                relatedEnabled = online,
            )
        }
    }

    val song = state.currentSong
    when (sheet) {
        ClassicSheet.NONE -> Unit
        ClassicSheet.QUEUE -> PresetQueueSheet(state, viewModel) { sheet = ClassicSheet.NONE }
        ClassicSheet.COMMENTS -> ClassicCommentsSheet(
            allowNetworkFetch = allowManualCommentFetch,
            showProfilePictures = showCommentProfilePictures,
            onDismiss = { sheet = ClassicSheet.NONE },
        )
        ClassicSheet.RELATED -> if (song != null) {
            ClassicRelatedSheet(song = song, onDismiss = { sheet = ClassicSheet.NONE })
        } else {
            LaunchedEffect(Unit) { sheet = ClassicSheet.NONE }
        }
        ClassicSheet.PLAYLIST -> if (song != null) {
            PresetPlaylistPicker(song, onDismiss = { sheet = ClassicSheet.NONE })
        } else {
            LaunchedEffect(Unit) { sheet = ClassicSheet.NONE }
        }
    }
}

private enum class ClassicSheet { NONE, QUEUE, COMMENTS, RELATED, PLAYLIST }

/** The same comments sheet the Inami player opens, with its filters, moments and sorting. */
@Composable
private fun ClassicCommentsSheet(allowNetworkFetch: Boolean, showProfilePictures: Boolean, onDismiss: () -> Unit) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()
    val close: () -> Unit = { scope.launch { sheetState.hide() }.invokeOnCompletion { onDismiss() } }
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        contentWindowInsets = { WindowInsets(0) },
        dragHandle = null,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        DefaultCommentsOverlay(
            onBack = close,
            allowNetworkFetch = allowNetworkFetch,
            showProfilePictures = showProfilePictures,
        )
    }
}

/** Album colours: the playing cover's scheme for everything inside, eased between songs. */
@Composable
private fun ClassicArtworkColors(enabled: Boolean, content: @Composable () -> Unit) {
    if (!enabled) {
        content()
        return
    }
    val albumColors: AlbumColorViewModel = hiltViewModel()
    val schemes by albumColors.playerSchemes.collectAsStateWithLifecycle()
    PlayerArtworkTheme(schemes = schemes, animationSpec = InamiMotion.current.effects(), content = content)
}

@Composable
internal fun PresetPlaylistPicker(song: Song, onDismiss: () -> Unit, viewModel: SongActionsViewModel = hiltViewModel()) {
    val playlists by viewModel.playlists.collectAsStateWithLifecycle()
    val haptic = LocalHapticController.current
    PlaylistPickerSheet(
        items = remember(playlists) {
            playlists.toPickerItems()
        },
        onSelect = { item ->
            haptic.quickClick()
            viewModel.addToPlaylist(song, item.id.toLong())
            onDismiss()
        },
        onDismiss = onDismiss,
    )
}

@Composable
fun ClassicPlayerSheetContent(
    state: PlayerUiState,
    commentsState: YtmCommentsUi,
    lyricsUiState: LyricsUiState,
    lyricsPositionMs: State<Long>,
    isLyricsAvailable: Boolean,
    onClose: () -> Unit,
    onToggleLike: () -> Unit,
    onSeekFraction: (Float) -> Unit,
    onToggleShuffle: () -> Unit,
    onHoldShuffle: () -> Unit = {},
    onSkipToPrevious: () -> Unit,
    onPlayPause: () -> Unit,
    onSkipToNext: () -> Unit,
    onCycleRepeatMode: () -> Unit,
    onLoadComments: (Long?, String?, String?, String?) -> Unit,
    onLyricsTogglePlayPause: () -> Unit,
    onLyricsSeek: (Long) -> Unit,
    onLyricsLoad: () -> Unit,
    modifier: Modifier = Modifier,
    style: ClassicPlayerStyle = ClassicPlayerStyle(),
    findingDownloadSources: Boolean = false,
    lyricsClock: LyricsPlaybackClock? = null,
    onDownload: () -> Unit = {},
    onOpenQueue: () -> Unit = {},
    onOpenRelated: () -> Unit = {},
    onAddToPlaylist: () -> Unit = {},
    onOpenComments: () -> Unit = {},
    progressBarStyle: ProgressBarStyle = ProgressBarStyle.WAVY,
    progressBarStateStyles: ProgressBarStateStyles = ProgressBarStateStyles(),
    fluidProgressEnabled: Boolean = true,
    showLike: Boolean = true,
    showComments: Boolean = true,
    autoLoadComments: Boolean = true,
    showShare: Boolean = true,
    showDownload: Boolean = true,
    showShuffle: Boolean = true,
    showRepeat: Boolean = true,
    showLyrics: Boolean = true,
    showQueue: Boolean = true,
    relatedEnabled: Boolean = true,
) {
    val song = state.currentSong
    val context = LocalContext.current
    val policy = LocalBackendUiPolicy.current
    val scheme = MaterialTheme.colorScheme
    val palette = remember(style.colors, scheme) { classicPalette(style.colors, scheme) }
    var lyricsExpanded by rememberSaveable { mutableStateOf(false) }
    var menuOpen by remember { mutableStateOf(false) }
    var ambienceOpen by remember { mutableStateOf(false) }
    var speedOpen by remember { mutableStateOf(false) }
    var trimOpen by remember { mutableStateOf(false) }

    BackHandler(enabled = lyricsExpanded) { lyricsExpanded = false }
    LaunchedEffect(song?.id, autoLoadComments) {
        if (autoLoadComments) onLoadComments(song?.id, song?.artist, song?.title, song?.streamSourceUrl)
    }

    val visibleTabs = remember(showQueue, showLyrics) {
        buildList {
            if (showQueue) add(ClassicTab.UP_NEXT)
            if (showLyrics) add(ClassicTab.LYRICS)
            add(ClassicTab.RELATED)
        }
    }
    val enabledTabs = remember(isLyricsAvailable, relatedEnabled, song != null) {
        buildSet {
            add(ClassicTab.UP_NEXT)
            if (isLyricsAvailable) add(ClassicTab.LYRICS)
            if (relatedEnabled && song != null) add(ClassicTab.RELATED)
        }
    }
    val onTab: (ClassicTab) -> Unit = { tab ->
        when (tab) {
            ClassicTab.UP_NEXT -> onOpenQueue()
            ClassicTab.LYRICS -> lyricsExpanded = true
            ClassicTab.RELATED -> onOpenRelated()
        }
    }

    val parts = ClassicParts(
        topBar = {
            ClassicTopBar(
                palette = palette,
                onClose = onClose,
                onMore = { menuOpen = true },
                menu = {
                    DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                        if (isLyricsAvailable) {
                            DropdownMenuItem(text = { Text("Show lyrics") }, onClick = { menuOpen = false; lyricsExpanded = true })
                        }
                        if (showQueue) {
                            DropdownMenuItem(text = { Text("Up next") }, onClick = { menuOpen = false; onOpenQueue() })
                        }
                        DropdownMenuItem(text = { Text("Speed and pitch") }, onClick = { menuOpen = false; speedOpen = true })
                        if (policy.localFiles && song != null) {
                            DropdownMenuItem(text = { Text("Trim") }, onClick = { menuOpen = false; trimOpen = true })
                        }
                        DropdownMenuItem(text = { Text("Ambience") }, onClick = { menuOpen = false; ambienceOpen = true })
                    }
                },
            )
        },
        artwork = { artModifier ->
            SongSwipeContainer(
                nextSong = state.playback.visualNextSong(),
                previousSong = state.playback.visualPreviousSong(),
                currentSong = song,
                onCommit = { direction -> if (direction == SwipeSkipDirection.NEXT) onSkipToNext() else onSkipToPrevious() },
                modifier = artModifier,
                previewContent = { preview -> PresetCoverSwipePreview(preview, ClassicArtworkShape) },
            ) { current ->
                ArtworkImage(
                    model = current?.artworkUri,
                    contentDescription = null,
                    modifier = Modifier.fillMaxSize(),
                    shape = ClassicArtworkShape,
                    retainPreviousCover = true,
                    requestSizePx = HERO_ARTWORK_REQUEST_PX,
                )
            }
        },
        trackInfo = {
            ClassicTrackInfo(
                title = song?.title ?: "Nothing is playing",
                artist = song?.artist.orEmpty(),
                palette = palette,
                trackButton = style.trackButton,
                liked = state.isLiked,
                likeEnabled = song != null && policy.favoritesEditing,
                addToPlaylistEnabled = song != null && policy.playlistEditing,
                onToggleLike = onToggleLike,
                onAddToPlaylist = onAddToPlaylist,
                suggestionAdd = state.suggestionAdd,
            )
        },
        chips = {
            ClassicActionChips(
                palette = palette,
                showLike = showLike && song != null,
                liked = state.isLiked,
                likeBusy = findingDownloadSources,
                showComments = showComments && song != null,
                commentsLoading = commentsState.loading,
                commentCount = commentsState.comments.size,
                showShare = showShare && song != null,
                showDownload = showDownload && song?.source == SongSource.STREAM,
                downloadBusy = findingDownloadSources,
                onToggleLike = onToggleLike,
                onOpenComments = onOpenComments,
                onShare = { context.shareSong(song) },
                onDownload = onDownload,
            )
        },
        seekBar = {
            ClassicSeekBar(
                state = state,
                palette = palette,
                style = progressBarStyle,
                stateStyles = progressBarStateStyles,
                fluid = fluidProgressEnabled,
                waveWhilePaused = style.waveWhilePaused,
                onSeekFraction = onSeekFraction,
            )
        },
        transport = {
            ClassicTransport(
                state = state,
                palette = palette,
                controls = style.controls,
                showShuffle = showShuffle,
                showRepeat = showRepeat,
                enabled = song != null && policy.playback,
                onToggleShuffle = onToggleShuffle,
                onHoldShuffle = onHoldShuffle,
                onPrevious = { if (state.hasPrevious) onSkipToPrevious() else onSeekFraction(0f) },
                onPlayPause = onPlayPause,
                onNext = onSkipToNext,
                onCycleRepeat = onCycleRepeatMode,
            )
        },
        tabs = { ClassicBottomTabs(palette, enabledTabs, visibleTabs, onTab) },
    )

    BoxWithConstraints(modifier.fillMaxSize()) {
        ClassicBackground(palette, song?.artworkUri)
        val landscape = maxWidth > maxHeight
        AnimatedVisibility(visible = !lyricsExpanded, enter = fadeIn(), exit = fadeOut()) {
            if (landscape) ClassicLandscapeLayout(parts) else ClassicPortraitLayout(parts)
        }
        AnimatedVisibility(
            visible = lyricsExpanded,
            enter = slideInVertically(InamiMotion.current.spatial(), initialOffsetY = { it }) +
                fadeIn(InamiMotion.current.effects()),
            exit = slideOutVertically(InamiMotion.current.fastSpatial(), targetOffsetY = { it }) +
                fadeOut(InamiMotion.current.fastEffects()),
        ) {
            Column(Modifier.fillMaxSize().statusBarsPadding().sideInsetsPadding()) {
                YoutubeLyricsHeader(
                    state = lyricsUiState,
                    onTogglePlayPause = onLyricsTogglePlayPause,
                    onNavigateUp = { lyricsExpanded = false },
                )
                YoutubeLyricsPanel(
                    state = lyricsUiState,
                    positionMs = lyricsPositionMs.value,
                    onSeek = onLyricsSeek,
                    onLoad = onLyricsLoad,
                    clock = lyricsClock,
                    onOpenQueue = onOpenQueue.takeIf { showQueue },
                    onOpenRelated = onOpenRelated.takeIf { relatedEnabled && song != null },
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }

    if (speedOpen) SpeedPitchSheet(onDismiss = { speedOpen = false })
    if (trimOpen) TrimSheet(onDismiss = { trimOpen = false })
    if (ambienceOpen) AmbienceSheet(onDismiss = { ambienceOpen = false })
}

private class ClassicParts(
    val topBar: @Composable () -> Unit,
    val artwork: @Composable (Modifier) -> Unit,
    val trackInfo: @Composable () -> Unit,
    val chips: @Composable () -> Unit,
    val seekBar: @Composable () -> Unit,
    val transport: @Composable () -> Unit,
    val tabs: @Composable () -> Unit,
)

@Composable
private fun ClassicBackground(palette: ClassicPalette, artworkUri: String?) {
    val solid = palette.background
    when {
        solid != null -> Box(Modifier.fillMaxSize().background(solid))
        artworkUri != null -> BlurredCoverBackdrop(
            artworkUri = artworkUri,
            base = ClassicBackdropBase,
            modifier = Modifier.fillMaxSize(),
            coverAlpha = 0.6f,
            scrimTopAlpha = 0.45f,
            scrimBottomAlpha = 0.62f,
            blurRadius = 48.dp,
            coverSizePx = 24,
        )
        else -> Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surface))
    }
}

/**
 * Spacing measured off the reference at 412 × 915dp. On shorter screens the gaps tighten first so the cover
 * keeps lining up with the text edges; only past that does the cover shrink.
 */
@Composable
private fun ClassicPortraitLayout(parts: ClassicParts) {
    val navigationBar = with(LocalDensity.current) { WindowInsets.navigationBars.getBottom(this).toDp() }
    BoxWithConstraints(Modifier.fillMaxSize().statusBarsPadding()) {
        val gaps = remember(maxWidth, maxHeight, navigationBar) {
            ClassicPortraitGaps.fit(maxWidth, maxHeight, navigationBar)
        }
        Column(Modifier.fillMaxSize()) {
            parts.topBar()
            Spacer(Modifier.height(gaps.top))
            Box(Modifier.fillMaxWidth().height(gaps.artwork), contentAlignment = Alignment.Center) {
                parts.artwork(Modifier.size(gaps.artwork))
            }
            Spacer(Modifier.height(gaps.title))
            Padded { parts.trackInfo() }
            Spacer(Modifier.height(gaps.chips))
            Padded { parts.chips() }
            Spacer(Modifier.height(gaps.seek))
            Padded { parts.seekBar() }
            parts.transport()
            Spacer(Modifier.weight(1f).heightIn(min = gaps.bottomMin))
            parts.tabs()
        }
    }
}

private class ClassicPortraitGaps(
    val top: Dp,
    val artwork: Dp,
    val title: Dp,
    val chips: Dp,
    val seek: Dp,
    val bottomMin: Dp,
) {
    companion object {
        private val Fixed = 68.dp + 58.dp + 40.dp + 62.dp + 90.dp + 65.dp
        private val Nominal = listOf(13.dp, 16.dp, 25.dp, 14.dp, 34.dp)
        private val Tight = listOf(4.dp, 12.dp, 16.dp, 6.dp, 12.dp)

        fun fit(width: Dp, height: Dp, navigationBar: Dp): ClassicPortraitGaps {
            val target = (width - ClassicContentPadding * 2).coerceAtLeast(0.dp)
            val room = height - Fixed - navigationBar
            val nominalTotal = Nominal.fold(0.dp) { sum, gap -> sum + gap }
            val slack = nominalTotal - Tight.fold(0.dp) { sum, gap -> sum + gap }
            val missing = (target - (room - nominalTotal)).coerceAtLeast(0.dp)
            val tighten = if (slack > 0.dp) (missing / slack).coerceIn(0f, 1f) else 0f
            val gaps = Nominal.zip(Tight) { nominal, tight -> lerp(nominal, tight, tighten) }
            val artwork = minOf(target, room - gaps.fold(0.dp) { sum, gap -> sum + gap }).coerceAtLeast(96.dp)
            return ClassicPortraitGaps(gaps[0], artwork, gaps[1], gaps[2], gaps[3], gaps[4])
        }
    }
}

@Composable
private fun ClassicLandscapeLayout(parts: ClassicParts) {
    val navigationBar = with(LocalDensity.current) { WindowInsets.navigationBars.getBottom(this).toDp() }
    Row(Modifier.fillMaxSize().statusBarsPadding().sideInsetsPadding()) {
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxHeight()
                .weight(0.45f)
                .navigationBarsPadding()
                .padding(horizontal = ClassicContentPadding, vertical = 16.dp),
            contentAlignment = Alignment.Center,
        ) {
            parts.artwork(Modifier.size(minOf(maxWidth, maxHeight)))
        }
        BoxWithConstraints(Modifier.fillMaxHeight().weight(0.55f)) {
            val gaps = remember(maxHeight, navigationBar) { ClassicLandscapeGaps.fit(maxHeight - navigationBar) }
            // At least as tall as the window, so the weights rest the tabs on the bottom edge; taller content scrolls.
            Column(Modifier.verticalScroll(rememberScrollState()).heightIn(min = maxHeight)) {
                parts.topBar()
                Spacer(Modifier.weight(1f))
                Padded { parts.trackInfo() }
                Spacer(Modifier.height(gaps.chips))
                Padded { parts.chips() }
                Spacer(Modifier.height(gaps.seek))
                Padded { parts.seekBar() }
                Spacer(Modifier.height(gaps.transport))
                parts.transport()
                Spacer(Modifier.height(gaps.bottomMin))
                Spacer(Modifier.weight(1f))
                parts.tabs()
            }
        }
    }
}

/** Short windows (a phone on its side) keep the gaps tight; taller ones (cars, tablets) open them up. */
private class ClassicLandscapeGaps(val chips: Dp, val seek: Dp, val transport: Dp, val bottomMin: Dp) {
    companion object {
        private val TightHeight = 420.dp
        private val RoomyHeight = 560.dp

        fun fit(height: Dp): ClassicLandscapeGaps {
            val room = ((height - TightHeight) / (RoomyHeight - TightHeight)).coerceIn(0f, 1f)
            return ClassicLandscapeGaps(
                chips = lerp(10.dp, 28.dp, room),
                seek = lerp(4.dp, 24.dp, room),
                transport = lerp(0.dp, 12.dp, room),
                bottomMin = lerp(8.dp, 20.dp, room),
            )
        }
    }
}

/** Keeps clear of a camera cutout or navigation buttons beside the player. */
@Composable
private fun Modifier.sideInsetsPadding(): Modifier =
    windowInsetsPadding(WindowInsets.navigationBars.union(WindowInsets.displayCutout).only(WindowInsetsSides.Horizontal))

@Composable
private fun ColumnScope.Padded(content: @Composable () -> Unit) {
    Box(Modifier.fillMaxWidth().padding(horizontal = ClassicContentPadding)) { content() }
}

private val PreviewSong = Song(
    id = 1L,
    title = "Paradigm",
    artist = "Au5, Psyuri",
    album = "Paradigm",
    durationMs = 364_000L,
    sourceUri = "content://media/1",
    artworkUri = null,
)

@Composable
private fun ClassicPreview(style: ClassicPlayerStyle, playing: Boolean) {
    InamiTheme(preset = ThemePresets.builtIn(ThemePresetId.CLASSIC), darkTheme = true) {
        ClassicPlayerSheetContent(
            state = PlayerUiState(
                playback = PlaybackState(
                    currentSong = PreviewSong,
                    isPlaying = playing,
                    positionMs = if (playing) 148_000L else 134_000L,
                    durationMs = 364_000L,
                    repeatMode = RepeatMode.OFF,
                ),
            ),
            style = style,
            commentsState = YtmCommentsUi(comments = List(3) { EnrichedComment("YouTube", "user$it", "Great track", "", "") }),
            lyricsUiState = LyricsUiState(),
            lyricsPositionMs = remember { mutableLongStateOf(0L) },
            isLyricsAvailable = true,
            onClose = {},
            onToggleLike = {},
            onSeekFraction = {},
            onToggleShuffle = {},
            onSkipToPrevious = {},
            onPlayPause = {},
            onSkipToNext = {},
            onCycleRepeatMode = {},
            onLoadComments = { _, _, _, _ -> },
            onLyricsTogglePlayPause = {},
            onLyricsSeek = {},
            onLyricsLoad = {},
        )
    }
}

@Preview(name = "Portrait", widthDp = 412, heightDp = 915)
@Preview(name = "Landscape", widthDp = 859, heightDp = 396)
@Composable
private fun ClassicAlbumPausedPreview() = ClassicPreview(ClassicPlayerStyle(), playing = false)

@Preview(widthDp = 412, heightDp = 915)
@Composable
private fun ClassicNeutralPlayingPreview() = ClassicPreview(
    ClassicPlayerStyle(
        colors = ClassicPlayerColors.NEUTRAL,
        controls = ClassicPlayerControls.SEPARATE,
        trackButton = ClassicTrackButton.LIKE,
        waveWhilePaused = true,
    ),
    playing = true,
)
