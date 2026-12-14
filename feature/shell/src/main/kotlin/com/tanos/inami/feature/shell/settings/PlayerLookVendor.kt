package com.tanos.inami.feature.shell.settings

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Comment
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.Lyrics
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import com.tanos.inami.app.BackendUiPolicy
import com.tanos.inami.app.LocalBackendUiPolicy
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.designsystem.component.ArtworkSchemes
import com.tanos.inami.designsystem.component.PlayerArtworkTheme
import com.tanos.inami.designsystem.theme.ThemePresets
import com.tanos.inami.feature.lyrics.LyricsUiState
import com.tanos.inami.feature.player.PlayerUiState
import com.tanos.inami.feature.shell.uipresets.ClassicPlayerSheetContent
import com.tanos.inami.feature.shell.uipresets.DiscodPlayerSheetContent
import com.tanos.inami.feature.shell.uipresets.VendorPlayerTheme
import com.tanos.inami.feature.shell.uipresets.YtmCommentsUi
import com.tanos.inami.feature.shell.uipresets.rememberArtworkTint
import com.tanos.inami.model.AppSettings
import com.tanos.inami.model.ArtworkPalette
import com.tanos.inami.model.ClassicPlayerColors
import com.tanos.inami.model.PlaybackState
import com.tanos.inami.model.Song
import com.tanos.inami.model.SongSource
import com.tanos.inami.model.UiPreset

/** Visibility switches each vendor sheet honours; they share storage with the Inami player's actions. */
internal enum class VendorPlayerToggle(val title: String, val icon: ImageVector) {
    LIKE("Like", Icons.Filled.FavoriteBorder),
    SHUFFLE("Shuffle", Icons.Filled.Shuffle),
    REPEAT("Repeat", Icons.Filled.Repeat),
    LYRICS("Lyrics", Icons.Filled.Lyrics),
    QUEUE("Up next", Icons.AutoMirrored.Filled.QueueMusic),
    SHARE("Share", Icons.Filled.Share),
    DOWNLOAD("Download", Icons.Filled.Download),
    COMMENTS("Comments", Icons.AutoMirrored.Filled.Comment),
}

internal fun UiPreset.vendorToggles(): List<VendorPlayerToggle> = when (this) {
    UiPreset.CLASSIC -> listOf(
        VendorPlayerToggle.LIKE,
        VendorPlayerToggle.SHUFFLE,
        VendorPlayerToggle.REPEAT,
        VendorPlayerToggle.LYRICS,
        VendorPlayerToggle.QUEUE,
        VendorPlayerToggle.COMMENTS,
        VendorPlayerToggle.SHARE,
        VendorPlayerToggle.DOWNLOAD,
    )
    UiPreset.DISCOD -> listOf(
        VendorPlayerToggle.LIKE,
        VendorPlayerToggle.SHUFFLE,
        VendorPlayerToggle.REPEAT,
        VendorPlayerToggle.LYRICS,
        VendorPlayerToggle.QUEUE,
    )
    UiPreset.DEFAULT -> emptyList()
}

internal fun AppSettings.isShown(toggle: VendorPlayerToggle): Boolean = when (toggle) {
    VendorPlayerToggle.LIKE -> playerShowLike
    VendorPlayerToggle.SHUFFLE -> playerShowShuffle
    VendorPlayerToggle.REPEAT -> playerShowRepeat
    VendorPlayerToggle.LYRICS -> playerShowLyrics
    VendorPlayerToggle.QUEUE -> playerTopShowQueue
    VendorPlayerToggle.SHARE -> playerShowShare
    VendorPlayerToggle.DOWNLOAD -> playerShowDownload
    VendorPlayerToggle.COMMENTS -> playerCommentButtonEnabled
}

private fun UiPreset.displayName(): String = when (this) {
    UiPreset.CLASSIC -> "Classic"
    UiPreset.DISCOD -> "Minimalist"
    UiPreset.DEFAULT -> "Inami"
}

private const val PreviewDurationMs = 205_000L
private const val PreviewPositionMs = 78_000L
private val PreviewComments = YtmCommentsUi()
private val PreviewLyrics = LyricsUiState()

@Composable
internal fun VendorPlayerPreview(
    settings: AppSettings,
    songTitle: String,
    songArtist: String,
    artworkUri: String?,
    modifier: Modifier = Modifier,
    palette: ArtworkPalette? = null,
) {
    val vendor = settings.uiPreset
    val state = remember(songTitle, songArtist, artworkUri) {
        val song = Song(
            id = -1L,
            title = songTitle,
            artist = songArtist,
            album = songArtist,
            durationMs = PreviewDurationMs,
            artworkUri = artworkUri,
            sourceUri = "",
            source = SongSource.STREAM,
        )
        PlayerUiState(
            playback = PlaybackState(
                currentSong = song,
                queue = listOf(song),
                currentIndex = 0,
                isPlaying = true,
                positionMs = PreviewPositionMs,
                durationMs = PreviewDurationMs,
            ),
        )
    }
    val policy = remember { BackendUiPolicy() }
    VendorPlayerTheme(settings) {
        CompositionLocalProvider(LocalBackendUiPolicy provides policy) {
            Box(modifier.clearAndSetSemantics { contentDescription = "${vendor.displayName()} player preview" }) {
                when (vendor) {
                    UiPreset.CLASSIC -> ClassicPreviewSheet(settings, state, palette)
                    UiPreset.DISCOD -> DiscodPreviewSheet(settings, state)
                    UiPreset.DEFAULT -> Unit
                }
                Box(
                    Modifier
                        .fillMaxSize()
                        .pointerInput(Unit) { awaitPointerEventScope { while (true) awaitPointerEvent() } },
                )
            }
        }
    }
}

@Composable
private fun ClassicPreviewSheet(settings: AppSettings, state: PlayerUiState, palette: ArtworkPalette?) {
    val style = settings.classicPlayerStyle
    val schemes = remember(palette) {
        palette?.let {
            ArtworkSchemes(
                light = ThemePresets.schemeFromSeed(it.accentColor, dark = false),
                dark = ThemePresets.schemeFromSeed(it.accentColor, dark = true),
            )
        }
    }
    val lyricsPosition = remember { mutableLongStateOf(0L) }
    val content = @Composable {
        ClassicPlayerSheetContent(
            state = state,
            style = style,
            commentsState = PreviewComments,
            lyricsUiState = PreviewLyrics,
            lyricsPositionMs = lyricsPosition,
            isLyricsAvailable = settings.playerShowLyrics,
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
            modifier = Modifier.fillMaxSize(),
            progressBarStyle = settings.progressBarStyle,
            progressBarStateStyles = settings.progressBarStateStyles,
            fluidProgressEnabled = settings.fluidProgressEnabled,
            showLike = settings.playerShowLike,
            showComments = settings.playerCommentButtonEnabled,
            autoLoadComments = false,
            showShare = settings.playerShowShare,
            showDownload = settings.playerShowDownload,
            showShuffle = settings.playerShowShuffle,
            showRepeat = settings.playerShowRepeat,
            showLyrics = settings.playerShowLyrics,
            showQueue = settings.playerTopShowQueue,
        )
    }
    if (style.colors == ClassicPlayerColors.ALBUM && schemes != null) {
        PlayerArtworkTheme(schemes = schemes, animationSpec = InamiMotion.current.effects(), content = content)
    } else {
        content()
    }
}

@Composable
private fun DiscodPreviewSheet(settings: AppSettings, state: PlayerUiState) {
    val tint = rememberArtworkTint(state.currentSong?.artworkUri, MaterialTheme.colorScheme.surface)
    DiscodPlayerSheetContent(
        state = state,
        tintColor = tint,
        isLyricsAvailable = settings.playerShowLyrics,
        onClose = {},
        onToggleLike = {},
        onSeekFraction = {},
        onToggleShuffle = {},
        onSkipToPrevious = {},
        onPlayPause = {},
        onSkipToNext = {},
        onCycleRepeatMode = {},
        onCancelSleepTimer = {},
        onStartSleepTimerEndOfTrack = {},
        modifier = Modifier.fillMaxSize(),
        progressBarStyle = settings.progressBarStyle,
        progressBarStateStyles = settings.progressBarStateStyles,
        fluidProgressEnabled = settings.fluidProgressEnabled,
        showLike = settings.playerShowLike,
        showShuffle = settings.playerShowShuffle,
        showRepeat = settings.playerShowRepeat,
        showLyrics = settings.playerShowLyrics,
        showQueue = settings.playerTopShowQueue,
        shrinkCoverOnPause = settings.discodShrinkCoverOnPause,
    )
}
