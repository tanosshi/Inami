package com.tanos.inami.feature.shell

import android.content.res.Configuration
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation3.runtime.NavKey
import com.tanos.inami.designsystem.component.MiniPlayerBar
import com.tanos.inami.designsystem.component.ModalBottomSheet
import com.tanos.inami.designsystem.component.abovePlayerArtwork
import com.tanos.inami.designsystem.component.rememberModalBottomSheetState
import com.tanos.inami.designsystem.theme.cardShapes
import com.tanos.inami.designsystem.theme.partTopShape
import com.tanos.inami.feature.library.browse.ArtistPickerHost
import com.tanos.inami.feature.library.browse.rememberArtistCreditOpener
import com.tanos.inami.feature.player.PlayerScreen
import com.tanos.inami.feature.player.SpeedPitchSheet
import com.tanos.inami.feature.player.TrimSheet
import com.tanos.inami.feature.player.style.LocalPlayerArtistOpener
import com.tanos.inami.feature.player.summary
import com.tanos.inami.feature.shell.activity.LocalMiniPlayerAnchor
import com.tanos.inami.feature.shell.activity.reportMiniPlayerBounds
import com.tanos.inami.feature.shell.nav.AlbumDetail
import com.tanos.inami.feature.shell.nav.ArtistDetail
import com.tanos.inami.feature.shell.nav.SettingsCategoryDetail
import com.tanos.inami.feature.shell.nav.SongProperties
import com.tanos.inami.feature.shell.nav.onlineProperties
import com.tanos.inami.feature.shell.settings.SettingsCategory
import com.tanos.inami.feature.shell.uipresets.ClassicPlayerSheet
import com.tanos.inami.feature.shell.uipresets.DiscodPlayerSheet
import com.tanos.inami.feature.shell.uipresets.VendorPlayerTheme
import com.tanos.inami.model.AppSettings
import com.tanos.inami.model.CornerPart
import com.tanos.inami.model.UiPreset
import com.tanos.inami.model.playerLyricsFontScale
import kotlinx.coroutines.launch

/** The full-screen player of the default look, with its song menu. */
@Composable
internal fun DefaultPlayer(
    settings: AppSettings,
    pages: ShellPages,
    playerBarViewModel: PlayerBarViewModel,
    onBack: () -> Unit,
    onOpen: (NavKey) -> Unit,
) {
    PlayerArtistLinks(onOpenArtist = { name -> onBack(); onOpen(artistByName(name)) }) {
        PlayerScreen(
            onNavigateUp = onBack,
            progressBarStyle = settings.progressBarStyle,
            progressBarStateStyles = settings.progressBarStateStyles,
            defaultPlayerLayout = settings.defaultPlayerLayout,
            fluidProgressEnabled = settings.fluidProgressEnabled,
            commentButtonEnabled = settings.playerCommentButtonEnabled,
            onOpenComments = { pages.showDefaultComments = true },
            onOpenSongOptions = { pages.showPlayerSongOptions = true },
            onOpenSpeed = { pages.showSpeedPitch = true },
            showBack = settings.playerTopShowBack,
            showSongProperties = settings.playerTopShowSongProperties,
            showSleepTimer = settings.playerTopShowSleepTimer,
            showLyrics = settings.playerTopShowLyrics,
            showQueue = settings.playerTopShowQueue,
            showShuffle = settings.playerShowShuffle,
            showRepeat = settings.playerShowRepeat,
            showLike = settings.playerShowLike,
            autoArtworkFallback = true,
            topBarStyle = settings.playerTopBarStyle,
            likePosition = settings.playerLikePosition,
            sleepTimerPosition = settings.playerSleepTimerPosition,
            lyricsPosition = settings.playerLyricsPosition,
            queuePosition = settings.playerQueuePosition,
            shufflePosition = settings.playerShufflePosition,
            repeatPosition = settings.playerRepeatPosition,
            commentsPosition = settings.playerCommentsPosition,
            artworkTapShowsLyrics = settings.playerArtworkTapShowsLyrics,
            playerSwipeMode = settings.playerSwipeMode,
            alwaysShowLyrics = settings.playerAlwaysShowLyrics,
            centerTrackInfo = settings.playerCenterTrackInfo,
            playButtonCornerRadiusDp = settings.playerPlayButtonCornerRadiusDp,
            playButtonWide = settings.playerPlayButtonWide,
            playButtonAnimateRadius = settings.playerPlayButtonAnimateRadius,
            playButtonPlayingRadiusDp = settings.playerPlayButtonPlayingRadiusDp,
            showOneLineLyric = settings.playerShowOneLineLyric,
            lyricsLook = settings.lyricsLook,
            lyricsFontScale = playerLyricsFontScale(settings.playerLyricsFontScalePercent),
            oneLineLyricsFontScale = playerLyricsFontScale(settings.playerOneLineLyricsFontScalePercent),
            animationSpeed = settings.animationSpeed,
            showSectionSeparator = settings.playerShowSectionSeparator,
            actionOrder = settings.playerActionOrder,
            playerStyle = settings.playerStyle,
            showAmbience = settings.ambienceInPlayer,
            ambiencePosition = settings.ambience.playerPosition,
            onOpenAmbienceSettings = {
                onBack()
                onOpen(SettingsCategoryDetail(SettingsCategory.AMBIENCE))
            },
            modifier = Modifier.fillMaxSize(),
        )
        val playback by playerBarViewModel.state.collectAsStateWithLifecycle()
        playback.currentSong?.takeIf { pages.showPlayerSongOptions }?.let { song ->
            com.tanos.inami.feature.library.browse.SongActionsSheet(
                song = song,
                onDismiss = { pages.showPlayerSongOptions = false },
                onOpenArtist = { id -> onBack(); onOpen(ArtistDetail(id.toString())) },
                onOpenAlbum = { id -> onBack(); onOpen(AlbumDetail(id.toString())) },
                onOpenProperties = { id -> onBack(); onOpen(SongProperties(id)) },
                onOpenArtistByName = { name -> onBack(); onOpen(artistByName(name)) },
                onOpenOnlineProperties = { online -> onBack(); onOpen(online.onlineProperties()) },
                fromPlayer = true,
                onOpenSpeed = { pages.showSpeedPitch = true },
                speedSummary = settings.playbackRate.summary(),
                onOpenTrim = { pages.showTrim = true },
            )
        }
        if (pages.showSpeedPitch) SpeedPitchSheet(onDismiss = { pages.showSpeedPitch = false })
        if (pages.showTrim) TrimSheet(onDismiss = { pages.showTrim = false })
    }
}

/** The player of the Classic and Disco'd presets, which opens as a sheet. */
@Composable
internal fun VendorPlayerSheet(
    settings: AppSettings,
    pages: ShellPages,
    playerBarViewModel: PlayerBarViewModel,
    onOpen: (NavKey) -> Unit,
    defaultPlayer: @Composable (onBack: () -> Unit) -> Unit,
) {
    val openFreshMixPicker: () -> Unit = { pages.showFreshMixPicker = true }
    val isLandscape = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE
    val playerSheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val sheetScope = rememberCoroutineScope()
    val closePlayer: () -> Unit = {
        sheetScope.launch { playerSheetState.hide() }.invokeOnCompletion {
            pages.showFullPlayer = false
            pages.showDefaultComments = false
        }
    }
    VendorPlayerTheme(settings) {
    ModalBottomSheet(
        onDismissRequest = { pages.showFullPlayer = false },
        sheetState = playerSheetState,
        containerColor = MaterialTheme.colorScheme.surface,
        contentWindowInsets = { WindowInsets(0) },
        dragHandle = null,
        sheetMaxWidth = if (isLandscape) Dp.Unspecified else BottomSheetDefaults.SheetMaxWidth,
        shape = if (isLandscape) {
            RectangleShape
        } else {
            partTopShape(CornerPart.SHEET, 16.dp)
        },
    ) {
        PlayerArtistLinks(onOpenArtist = { name -> closePlayer(); onOpen(artistByName(name)) }) {
        when (settings.uiPreset) {
            UiPreset.DEFAULT -> Box(Modifier.fillMaxSize()) {
                defaultPlayer(closePlayer)
                if (settings.playerShowDragHandle) {
                    PlayerSheetPill(
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f),
                        modifier = Modifier.align(Alignment.TopCenter),
                    )
                }
            }
            UiPreset.CLASSIC -> ClassicPlayerSheet(
                onClose = closePlayer,
                modifier = Modifier.fillMaxSize(),
                style = settings.classicPlayerStyle,
                online = !settings.networking.isOffline,
                progressBarStyle = settings.progressBarStyle,
                progressBarStateStyles = settings.progressBarStateStyles,
                fluidProgressEnabled = settings.fluidProgressEnabled,
                showLike = settings.playerShowLike,
                showComments = settings.playerCommentButtonEnabled,
                autoLoadComments = settings.networking.fetchesCommentsAhead,
                allowManualCommentFetch = !settings.networking.isOffline,
                showCommentProfilePictures = settings.networking.showsCommentPictures,
                showShare = settings.playerShowShare,
                showDownload = settings.playerShowDownload,
                showShuffle = settings.playerShowShuffle,
                showRepeat = settings.playerShowRepeat,
                showLyrics = settings.playerShowLyrics,
                showQueue = settings.playerTopShowQueue,
            )
            UiPreset.DISCOD -> DiscodPlayerSheet(
                onClose = closePlayer,
                progressBarStyle = settings.progressBarStyle,
                progressBarStateStyles = settings.progressBarStateStyles,
                fluidProgressEnabled = settings.fluidProgressEnabled,
                modifier = Modifier.fillMaxSize(),
                showLike = settings.playerShowLike,
                showShuffle = settings.playerShowShuffle,
                showRepeat = settings.playerShowRepeat,
                showLyrics = settings.playerShowLyrics,
                showQueue = settings.playerTopShowQueue,
                shrinkCoverOnPause = settings.discodShrinkCoverOnPause,
                onOpenEqualizer = {
                    closePlayer()
                    pages.showEqualizer = true
                },
            )
        }
        PlayerFreshMixChip(playerBarViewModel, pages.showFreshMixPicker, openFreshMixPicker)
        }
    }
    }
}

@Composable
internal fun PlayerCommentsSheet(settings: AppSettings, pages: ShellPages) {
    val commentsSheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val commentsScope = rememberCoroutineScope()
    val closeComments: () -> Unit = {
        commentsScope.launch { commentsSheetState.hide() }.invokeOnCompletion {
            pages.showDefaultComments = false
        }
    }
    ModalBottomSheet(
        onDismissRequest = { pages.showDefaultComments = false },
        sheetState = commentsSheetState,
        contentWindowInsets = { WindowInsets(0) },
        dragHandle = null,
        shape = partTopShape(CornerPart.SHEET, 28.dp),
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        DefaultCommentsOverlay(
            onBack = closeComments,
            allowNetworkFetch = !settings.networking.isOffline,
            showProfilePictures = settings.networking.showsCommentPictures,
        )
    }
}

/** The artist page finds the library's artist by this name itself and shows online songs when there is none. */
internal fun artistByName(name: String) = ArtistDetail(artistId = "lastfm:$name", artistName = name)

/** Lets the artist line of the player inside open its artist, asking which one when the credit names several. */
@Composable
internal fun PlayerArtistLinks(onOpenArtist: (String) -> Unit, content: @Composable BoxScope.() -> Unit) {
    val opener = rememberArtistCreditOpener(onOpenArtist)
    val openCredit: (String) -> Unit = remember(opener) { opener::open }
    CompositionLocalProvider(LocalPlayerArtistOpener provides openCredit) {
        Box(Modifier.fillMaxSize(), content = content)
    }
    ArtistPickerHost(opener)
}

@Composable
internal fun BoxScope.PlayerFreshMixChip(viewModel: PlayerBarViewModel, hidden: Boolean, onOpenPicker: () -> Unit) {
    val prompt by viewModel.freshMixPrompt.collectAsStateWithLifecycle()
    FreshMixChip(
        prompt = prompt,
        hidden = hidden,
        onOpenPicker = onOpenPicker,
        onDismiss = viewModel::dismissFreshMix,
        modifier = Modifier
            .align(Alignment.TopCenter)
            .abovePlayerArtwork()
            .statusBarsPadding()
            .padding(horizontal = 16.dp, vertical = 20.dp),
    )
}

@Composable
internal fun PlayerSheetPill(color: Color, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .statusBarsPadding()
            .padding(top = 8.dp)
            .size(width = 36.dp, height = 4.dp)
            .clip(cardShapes.extraSmall)
            .background(color),
    )
}

@Composable
internal fun ShellMiniPlayer(
    viewModel: PlayerBarViewModel,
    onClick: () -> Unit,
    includeNavigationBarInset: Boolean = true,
    transparent: Boolean = false,
    showSkipButton: Boolean = true,
    playButtonFilled: Boolean = true,
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val livePosition = viewModel.positionState.collectAsStateWithLifecycle()
    val repair by viewModel.repair.collectAsStateWithLifecycle()
    Box(Modifier.testTag(MINI_PLAYER_TEST_TAG).reportMiniPlayerBounds(LocalMiniPlayerAnchor.current)) {
        MiniPlayerBar(
            state = state,
            onPlayPause = viewModel::playPause,
            onSkipNext = viewModel::skipNext,
            onSkipPrevious = viewModel::skipPrevious,
            onRetry = viewModel::retryCurrent,
            onClick = onClick,
            livePosition = livePosition,
            includeNavigationBarInset = includeNavigationBarInset,
            containerColor = if (transparent) Color.Transparent else MaterialTheme.colorScheme.surfaceContainer,
            showSkipButton = showSkipButton,
            playButtonFilled = playButtonFilled,
            repairing = repair.step.running,
        )
    }
}

const val MINI_PLAYER_TEST_TAG = "mini_player"
