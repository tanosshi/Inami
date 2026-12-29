package com.tanos.inami.feature.player

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.isSpecified
import com.tanos.inami.app.BackendUiPolicy
import com.tanos.inami.app.LocalBackendUiPolicy
import com.tanos.inami.designsystem.theme.cardShapes
import com.tanos.inami.feature.lyrics.LoudLines
import com.tanos.inami.feature.player.expressive.LocalPlayerQueueActions
import com.tanos.inami.feature.player.expressive.LocalQuietButtonsShown
import com.tanos.inami.feature.player.expressive.PlayerQueueActions
import com.tanos.inami.feature.player.style.LocalOutputDeviceOnlyWithDevices
import com.tanos.inami.feature.player.style.LocalOutputOpener
import com.tanos.inami.model.AnimationSpeed
import com.tanos.inami.model.LyricLine
import com.tanos.inami.model.OutputDevicePosition
import com.tanos.inami.model.PlaybackRate
import com.tanos.inami.model.PlaybackState
import com.tanos.inami.model.PlayerActionPosition
import com.tanos.inami.model.PlayerLookSnapshot
import com.tanos.inami.model.ProgressBarStateStyles
import com.tanos.inami.model.Song
import com.tanos.inami.model.playerLyricsFontScale
import com.tanos.inami.playback.analysis.WaveformData
import com.tanos.inami.playback.analysis.placeholderWaveform
import com.tanos.inami.playback.audio.AndroidOutputRoute
import kotlinx.coroutines.delay

enum class PlayerPreviewTarget {
    TOP_BAR,
    COVER,
    DETAILS,
    PROGRESS,
    CONTROLS,
    BOTTOM,
    ACTIONS,
    COMMENT,
    AMBIENT,
    VOLUME,
    LYRIC,
    OUTPUT,
    SEPARATOR,
    LIKE,
    SHUFFLE,
    REPEAT,
    QUEUE,
    SHARE,
    VENDOR_LYRICS,
}

val LocalPlayerRegionReporter = staticCompositionLocalOf<(PlayerPreviewTarget, Rect) -> Unit> { { _, _ -> } }

fun Modifier.reportPlayerRegion(target: PlayerPreviewTarget): Modifier = composed {
    val report = LocalPlayerRegionReporter.current
    onGloballyPositioned { coordinates ->
        if (coordinates.isAttached) report(target, coordinates.boundsInWindow())
    }
}

private val PreviewAudioQuality = AudioQuality(
    codec = "FLAC",
    lossless = true,
    dsd = false,
    bitDepth = 16,
    sampleRateHz = 44_100,
    bitrateKbps = null,
)

private val PreviewStreamedQuality = PreviewAudioQuality.copy(origin = "Soulseek")

private val PreviewRate = PlaybackRate(speed = 1.25f)

private const val PreviewStartShare = 0.27f
internal const val PreviewLyric = "A shame, you seemed an honest man"
internal const val PreviewPreviousLyric = "And you don't seem to understand"
internal const val PreviewNextLyric = "And all the fears you hold so dear"

private val PreviewQueue = listOf(
    "Slow Morning" to "Paper Lanterns",
    "Northern Line" to "Ada Vale",
    "Glasshouse" to "The Quiet Hours",
    "Second Summer" to "Marlow",
    "Left on Read" to "Juno Park",
    "Tidewater" to "Paper Lanterns",
)

/**
 * The Player look preview: the real expanded player, fed a stand-in song and a fake clock, so every switch in
 * the editor shows what it actually does. Taps land on the player's own controls and report the part they
 * belong to instead of acting on the fake playback.
 *
 * The host fills whatever room it is given: the settings screen lays it out at the device's own dp size and
 * scales it, so the adaptive branches inside [NowPlayingScreen] see the same numbers as the real player.
 */
@Composable
fun PlayerLookPreviewHost(
    look: PlayerLookSnapshot,
    song: PreviewSong,
    playing: Boolean,
    onTarget: (PlayerPreviewTarget) -> Unit,
    modifier: Modifier = Modifier,
    availableHeightDp: Float = 640f,
    landscape: Boolean = false,
    onRegion: (PlayerPreviewTarget, Rect) -> Unit = { _, _ -> },
    animationSpeed: AnimationSpeed = AnimationSpeed.FAST,
    ambienceInPlayer: Boolean = true,
    progressBarStateStyles: ProgressBarStateStyles = ProgressBarStateStyles(),
    /** For editing the buttons of a look that keeps them hidden. */
    showHiddenButtons: Boolean = false,
    /** For editing the top bar, whose speed note is only there while the speed is changed. */
    showChangedSpeed: Boolean = false,
) {
    val track = remember(song) {
        Song(
            id = -1L,
            title = song.title,
            artist = song.artist,
            album = song.artist,
            durationMs = song.durationMs,
            artworkUri = song.artworkUri,
            sourceUri = "",
        )
    }
    val startMs = (song.durationMs * PreviewStartShare).toLong()
    val lines = remember(song) {
        listOf(
            LyricLine(startMs = 0L, text = song.lyrics.before),
            LyricLine(startMs = startMs - 1_500L, text = song.lyrics.current),
            LyricLine(startMs = startMs + 5_000L, text = song.lyrics.after),
        )
    }
    var positionMs by remember(song) { mutableLongStateOf(startMs) }
    LaunchedEffect(playing, song) {
        while (playing) {
            delay(1_000)
            positionMs = (positionMs + 1_000) % song.durationMs
        }
    }
    // Neighbours make the looks that show the queue honest about how full they get.
    val queue = remember(track) {
        val around = song.neighbours.takeIf { it.size > 1 }
            ?: PreviewQueue.map { (title, artist) -> PreviewNeighbour(title, artist, song.artworkUri) }
        around.mapIndexed { index, it ->
            track.copy(id = -2L - index, title = it.title, artist = it.artist, artworkUri = it.artworkUri)
        }.let { others ->
            listOf(others.first(), track) + others.drop(1)
        }
    }
    val state = remember(track, queue, playing, positionMs, showChangedSpeed) {
        PlayerUiState(
            playback = PlaybackState(
                currentSong = track,
                queue = queue,
                currentIndex = 1,
                isPlaying = playing,
                positionMs = positionMs,
                durationMs = track.durationMs,
            ),
            rate = if (showChangedSpeed) PreviewRate else PlaybackRate(),
        )
    }
    // The preview answers to the look, never to the backend this install happens to be pointed at: a remote
    // connection must not hide the like, comments, sleep, ambience, shuffle or repeat the look enabled.
    val policy = remember { BackendUiPolicy() }
    val outputRoute = remember { AndroidOutputRoute() }
    val waveform = remember { WaveformData(placeholderWaveform()) }
    val currentTarget by rememberUpdatedState(onTarget)
    val queueActions = remember {
        PlayerQueueActions(
            play = { currentTarget(PlayerPreviewTarget.ACTIONS) },
            move = { _, _ -> currentTarget(PlayerPreviewTarget.ACTIONS) },
            remove = { currentTarget(PlayerPreviewTarget.ACTIONS) },
        )
    }
    val currentPosition by rememberUpdatedState(positionMs)
    CompositionLocalProvider(
        LocalBackendUiPolicy provides policy,
        LocalPlayerRegionReporter provides onRegion,
        LocalOutputDeviceOnlyWithDevices provides look.playerStyle.outputDeviceOnlyWithDevices,
        LocalOutputOpener provides { position -> onTarget(position.previewTarget()) },
        LocalPlaybackWaveform provides waveform,
        LocalPlayerQueueActions provides queueActions,
        LocalQuietButtonsShown provides showHiddenButtons,
    ) {
        Box(modifier) {
        NowPlayingScreen(
            state = state,
            onNavigateUp = { onTarget(PlayerPreviewTarget.TOP_BAR) },
            onOpenQueue = { onTarget(PlayerPreviewTarget.ACTIONS) },
            onOpenLyrics = { onTarget(PlayerPreviewTarget.COVER) },
            onOpenSongOptions = { onTarget(PlayerPreviewTarget.ACTIONS) },
            onOpenSpeed = { onTarget(PlayerPreviewTarget.TOP_BAR) },
            onPlayPause = { onTarget(PlayerPreviewTarget.CONTROLS) },
            onSkipNext = { onTarget(PlayerPreviewTarget.CONTROLS) },
            onSkipPrevious = { onTarget(PlayerPreviewTarget.CONTROLS) },
            onSeekFraction = { onTarget(PlayerPreviewTarget.PROGRESS) },
            onToggleShuffle = { onTarget(PlayerPreviewTarget.ACTIONS) },
            onCycleRepeat = { onTarget(PlayerPreviewTarget.ACTIONS) },
            onToggleLike = { onTarget(PlayerPreviewTarget.ACTIONS) },
            onOpenSleepTimer = { onTarget(PlayerPreviewTarget.ACTIONS) },
            modifier = Modifier.fillMaxSize(),
            progressBarStyle = look.progressBarStyle,
            defaultPlayerLayout = look.defaultPlayerLayout,
            fluidProgressEnabled = look.fluidProgressEnabled,
            lyricsAvailable = true,
            currentLyricLine = LyricLine(startMs = 0L, text = song.lyrics.current),
            lyricsPanel = { panelModifier, _, _, fontScale ->
                PreviewLyrics(song.lyrics, panelModifier, fontScale)
            },
            loudLyrics = { slotModifier, ink, accent, scale, _ ->
                LoudLines(lines, { currentPosition }, ink, accent, scale, slotModifier)
            },
            commentButtonEnabled = look.playerCommentButtonEnabled,
            onOpenComments = { onTarget(PlayerPreviewTarget.ACTIONS) },
            showBack = look.playerTopShowBack,
            showSongProperties = look.playerTopShowSongProperties,
            showSleepTimer = look.playerTopShowSleepTimer,
            showLyricsAction = look.playerTopShowLyrics,
            showQueue = look.playerTopShowQueue,
            showShuffle = look.playerShowShuffle,
            showRepeat = look.playerShowRepeat,
            showLike = look.playerShowLike,
            autoArtworkFallback = look.playerBottomPrefAutoArtworkFallback,
            showAmbience = ambienceInPlayer && look.playerAmbiencePosition != PlayerActionPosition.HIDDEN,
            ambiencePosition = look.playerAmbiencePosition,
            onOpenAmbience = { onTarget(PlayerPreviewTarget.ACTIONS) },
            topBarStyle = look.playerTopBarStyle,
            likePosition = look.playerLikePosition,
            sleepTimerPosition = look.playerSleepTimerPosition,
            lyricsPosition = look.playerLyricsPosition,
            queuePosition = look.playerQueuePosition,
            shufflePosition = look.playerShufflePosition,
            repeatPosition = look.playerRepeatPosition,
            commentsPosition = look.playerCommentsPosition,
            artworkTapShowsLyrics = look.playerArtworkTapShowsLyrics,
            alwaysShowLyrics = look.playerAlwaysShowLyrics,
            centerTrackInfo = look.playerCenterTrackInfo,
            playButtonCornerRadiusDp = look.playerPlayButtonCornerRadiusDp,
            playButtonWide = look.playerPlayButtonWide,
            playButtonAnimateRadius = look.playerPlayButtonAnimateRadius,
            playButtonPlayingRadiusDp = look.playerPlayButtonPlayingRadiusDp,
            showOneLineLyric = look.playerShowOneLineLyric,
            oneLineLyricsFontScale = playerLyricsFontScale(look.playerOneLineLyricsFontScalePercent),
            showSectionSeparator = look.playerShowSectionSeparator,
            actionOrder = look.playerActionOrder,
            landscape = landscape,
            availableHeightDp = availableHeightDp,
            animationSpeed = animationSpeed,
            progressBarStateStyles = progressBarStateStyles,
            waveform = waveform,
            style = look.playerStyle,
            palette = song.palette,
            audioQuality = if (look.playerStyle.qualityBadgeSource) PreviewStreamedQuality else PreviewAudioQuality,
            outputRoute = outputRoute,
        )
            if (look.playerShowDragHandle) {
                Box(
                    Modifier
                        .align(Alignment.TopCenter)
                        .padding(top = 8.dp)
                        .size(width = 36.dp, height = 4.dp)
                        .clip(cardShapes.extraSmall)
                        .background(MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f)),
                )
            }
        }
    }
}

private fun OutputDevicePosition?.previewTarget(): PlayerPreviewTarget = when (this) {
    OutputDevicePosition.TOP_BAR, OutputDevicePosition.CENTER_TOP_BAR -> PlayerPreviewTarget.TOP_BAR
    OutputDevicePosition.TRACK_INFO -> PlayerPreviewTarget.DETAILS
    OutputDevicePosition.UNDER_PROGRESS -> PlayerPreviewTarget.PROGRESS
    OutputDevicePosition.BOTTOM,
    OutputDevicePosition.BOTTOM_LEFT,
    OutputDevicePosition.BOTTOM_RIGHT,
    null,
    -> PlayerPreviewTarget.BOTTOM
}

/**
 * Enough of the lyrics view to judge its look; the real panel needs a timed lyrics file. The text keeps the
 * theme's own ink: the player's lyric colour is mixed for artwork the preview may not have.
 */
@Composable
private fun PreviewLyrics(lines: PreviewLines, modifier: Modifier, scale: Float) {
    val base = MaterialTheme.typography.bodyLarge
    val sized = base.copy(
        fontSize = base.fontSize * scale,
        lineHeight = if (base.lineHeight.isSpecified) base.lineHeight * scale else base.lineHeight,
    )
    val surrounding = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f)
    val current = MaterialTheme.colorScheme.onSurface
    Column(
        modifier = modifier.fillMaxSize().padding(horizontal = 24.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp, androidx.compose.ui.Alignment.CenterVertically),
    ) {
        Text(
            lines.before,
            style = sized,
            color = surrounding,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth(),
        )
        Text(
            lines.current,
            style = MaterialTheme.typography.headlineSmall,
            color = current,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth(),
        )
        Text(
            lines.after,
            style = sized,
            color = surrounding,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}
