package com.tanos.inami.feature.player

import com.tanos.inami.feature.player.style.playerArtistLink
import androidx.compose.ui.draw.alpha
import androidx.compose.foundation.layout.RowScope

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Comment
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import androidx.compose.material.icons.automirrored.rounded.Comment
import androidx.compose.material.icons.filled.Bedtime
import androidx.compose.material.icons.filled.Waves
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.FormatQuote
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.filled.RepeatOne
import androidx.compose.material.icons.filled.Radio
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.rounded.Radio
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.Waves
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material.icons.rounded.RepeatOne
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.isSpecified
import androidx.compose.ui.unit.sp
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.designsystem.component.ArtworkImage
import com.tanos.inami.designsystem.component.expandedPlayerArtwork
import com.tanos.inami.feature.player.style.playerInk
import com.tanos.inami.feature.player.style.headerSized
import com.tanos.inami.feature.player.style.headerWeightOr
import com.tanos.inami.feature.player.style.rememberHeaderSong
import com.tanos.inami.feature.player.style.AppleScrubber
import com.tanos.inami.feature.player.style.SeekStepMs
import com.tanos.inami.feature.player.style.transportIcon
import com.tanos.inami.feature.player.style.AppleTransportRow
import com.tanos.inami.feature.player.style.AppleVolumeRow
import com.tanos.inami.feature.player.style.BottomGlyph
import com.tanos.inami.feature.player.style.CircleGlyph
import com.tanos.inami.feature.player.style.ControlPill
import com.tanos.inami.feature.player.style.GlassCircleButton
import com.tanos.inami.feature.player.style.GlassMainControls
import com.tanos.inami.feature.player.style.GlassModeButton
import com.tanos.inami.feature.player.style.QualityTag
import com.tanos.inami.feature.player.style.StyledSeekBar
import com.tanos.inami.feature.player.style.MarqueeText
import com.tanos.inami.feature.player.style.OutputCaption
import com.tanos.inami.feature.player.style.PillDivider
import com.tanos.inami.feature.player.style.PillSegment
import com.tanos.inami.feature.player.style.ReferenceIcons
import com.tanos.inami.feature.player.style.icon
import com.tanos.inami.feature.player.style.openOutputSwitcher
import com.tanos.inami.model.LyricLine
import com.tanos.inami.model.LyricLinePosition
import com.tanos.inami.model.LyricsLook
import com.tanos.inami.model.PlayButtonStyle
import com.tanos.inami.model.PlayerActionPosition
import com.tanos.inami.model.withEdgeActions
import com.tanos.inami.model.PlayerControlStyle
import com.tanos.inami.model.PlainPlayerLayout
import com.tanos.inami.model.PlayerCoverStyle
import com.tanos.inami.model.PlayerCustomAction
import com.tanos.inami.model.PlayerHeaderStyle
import com.tanos.inami.model.PlayerOverflowPosition
import com.tanos.inami.model.PlayerStyle
import com.tanos.inami.model.ProgressBarStateStyles
import com.tanos.inami.model.ProgressBarStyle
import com.tanos.inami.model.QualityBadgePosition
import com.tanos.inami.model.QualityBadgeStyle
import com.tanos.inami.model.RepeatMode
import com.tanos.inami.model.Song
import com.tanos.inami.model.TransportIconStyle
import com.tanos.inami.playback.audio.AndroidOutputRoute
import com.tanos.inami.model.OutputDevicePosition
import com.tanos.inami.model.PlayerTitleSize
import com.tanos.inami.feature.player.style.OutputDevice
import com.tanos.inami.feature.player.style.SideActionSize
import com.tanos.inami.feature.player.style.outputCaptionUnderBottomRow
import com.tanos.inami.feature.player.style.outputDeviceUsesButton
import com.tanos.inami.feature.player.style.placedAt
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.TextUnit
import kotlinx.coroutines.launch
import kotlin.math.abs


internal class SkinModel(
    val state: PlayerUiState,
    val song: Song,
    val style: PlayerStyle,
    val accentColors: Triple<Color, Color, Color>,
    val audioQuality: AudioQuality?,
    val outputRoute: AndroidOutputRoute?,
    val showLyrics: Boolean,
    val lyricsLook: LyricsLook,
    val lyricsAvailable: Boolean,
    val currentLyricLine: LyricLine?,
    val lyricsFontScale: Float,
    val oneLineLyricsFontScale: Float,
    val showOneLineLyric: Boolean,
    val centerTrackInfo: Boolean,
    val actions: List<Pair<PlayerCustomAction, PlayerActionPosition>>,
    val overflowPosition: PlayerOverflowPosition?,
    val overflowFallbackInBottom: Boolean,
    val navigateUp: (() -> Unit)?,
    val artworkTapShowsLyrics: Boolean,
    val progressBarStyle: ProgressBarStyle,
    val progressBarStateStyles: ProgressBarStateStyles,
    val fluidProgress: Boolean,
    val showSectionSeparator: Boolean,
    val playShapeCorner: Dp,
    val playShapeWide: Boolean,
    val sleepLabel: String?,
) {
    fun at(position: PlayerActionPosition): List<PlayerCustomAction> =
        actions.filter { it.second == position }.map { it.first }

    val lyricsInRegion: Boolean get() = showLyrics
}

internal class SkinCallbacks(
    val onAction: (PlayerCustomAction) -> Unit,
    val onLyricsLongPress: () -> Unit,
    val onOpenSongOptions: () -> Unit,
    val onToggleLyrics: () -> Unit,
    val onOpenQueue: () -> Unit,
    val onPlayPause: () -> Unit,
    val onSkipNext: () -> Unit,
    val onSkipPrevious: () -> Unit,
    val onSeekFraction: (Float) -> Unit,
    val onHeroBottom: (Dp) -> Unit,
    val onShuffleLongPress: (() -> Unit)? = null,
) {
    fun longPressOf(action: PlayerCustomAction): (() -> Unit)? =
        if (action == PlayerCustomAction.SHUFFLE) onShuffleLongPress else null
}

@Composable
internal fun SkinnedPortraitPlayer(
    model: SkinModel,
    callbacks: SkinCallbacks,
    rootCoordinates: () -> LayoutCoordinates?,
    lyricsPanel: @Composable (Modifier, Color, LyricsLook, Float) -> Unit,
    modifier: Modifier = Modifier,
    applySystemInsets: Boolean = true,
) {
    if (model.style.controlStyle == PlayerControlStyle.GLASS) {
        GlassPortrait(model, callbacks, rootCoordinates, lyricsPanel, modifier, applySystemInsets)
    } else if (model.style.plainLayout == PlainPlayerLayout.FROSTED_STACK) {
        FrostedStackPortrait(model, callbacks, rootCoordinates, lyricsPanel, modifier, applySystemInsets)
    } else {
        PlainPortrait(model, callbacks, rootCoordinates, lyricsPanel, modifier, applySystemInsets)
    }
}

@Composable
private fun GlassPortrait(
    model: SkinModel,
    callbacks: SkinCallbacks,
    rootCoordinates: () -> LayoutCoordinates?,
    lyricsPanel: @Composable (Modifier, Color, LyricsLook, Float) -> Unit,
    modifier: Modifier,
    applySystemInsets: Boolean,
) {
    val state = model.state
    val song = model.song
    val style = model.style
    val context = LocalContext.current
    val openOutput = com.tanos.inami.feature.player.style.rememberOutputOpener()
    Column(
        modifier
            .fillMaxSize()
            .then(
                if (applySystemInsets) {
                    Modifier.windowInsetsPadding(WindowInsets.statusBars).windowInsetsPadding(WindowInsets.navigationBars)
                } else {
                    Modifier
                },
            ),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(Modifier.fillMaxWidth().heightIn(min = 52.dp).padding(horizontal = 20.dp)) {
            model.navigateUp?.let { up ->
                Box(Modifier.align(Alignment.CenterStart)) {
                    GlassCircleButton(Icons.Filled.ExpandMore, if (model.showLyrics) "Back to player" else "Minimize player", up, iconSize = 26.dp)
                }
            }
            val centerDevice = model.outputRoute.placedAt(style, OutputDevicePosition.CENTER_TOP_BAR) != null
            if (style.header != PlayerHeaderStyle.NONE || centerDevice) {
                Column(Modifier.align(Alignment.Center).padding(horizontal = 96.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    if (style.header != PlayerHeaderStyle.NONE) {
                        val headerSong = rememberHeaderSong(song, model.state.minimalQuickFilterEnabled)
                        if (style.header != PlayerHeaderStyle.NAME_ONLY || model.lyricsInRegion) {
                            Text(
                                when {
                                    model.lyricsInRegion -> "LYRICS"
                                    style.header == PlayerHeaderStyle.PLAYING_FROM -> "PLAYING FROM"
                                    else -> "NOW PLAYING"
                                },
                                style = style.headerSized(MaterialTheme.typography.labelMedium),
                                color = playerInk.copy(alpha = 0.95f),
                                fontWeight = style.headerWeightOr(FontWeight.Bold),
                                letterSpacing = 0.9.sp,
                            )
                        }
                        Text(
                            headerSong?.let {
                                if (model.lyricsInRegion) "${it.title} • ${it.artist}" else it.album.ifBlank { it.artist }
                            }.orEmpty(),
                            style = style.headerSized(
                                if (style.header == PlayerHeaderStyle.NAME_ONLY) MaterialTheme.typography.titleSmall else MaterialTheme.typography.bodySmall,
                            ),
                            fontWeight = if (style.header == PlayerHeaderStyle.NAME_ONLY) style.headerWeightOr(FontWeight.SemiBold) else null,
                            color = playerInk.copy(alpha = 0.70f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    GlassOutputDevice(model, OutputDevicePosition.CENTER_TOP_BAR, size = 44.dp, iconSize = 22.dp)
                }
            }
            Row(Modifier.align(Alignment.CenterEnd), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                model.sleepLabel?.let {
                    Text(it, style = MaterialTheme.typography.labelMedium, color = playerInk.copy(alpha = 0.85f))
                }
                model.at(PlayerActionPosition.TOP_BAR).forEach { action -> GlassAction(action, model, callbacks, size = 44.dp, iconSize = 22.dp) }
                GlassOutputDevice(model, OutputDevicePosition.TOP_BAR, size = 44.dp, iconSize = 22.dp)
                if (model.overflowPosition == PlayerOverflowPosition.TOP_BAR) {
                    GlassCircleButton(Icons.Filled.MoreVert, "Song options", callbacks.onOpenSongOptions)
                }
            }
        }
        Spacer(Modifier.height(6.dp))
        Column(
            Modifier.weight(1f).fillMaxWidth().padding(horizontal = 20.dp).padding(bottom = 18.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            CoverRegion(
                model = model,
                callbacks = callbacks,
                rootCoordinates = rootCoordinates,
                lyricsPanel = lyricsPanel,
                heroExtra = 0.dp,
                cardCorner = 22.dp,
                cardMaxSize = 370.dp,
                cardAlignment = BiasAlignment(0f, -0.55f),
                pausedScale = 0.88f,
                compactHeader = null,
                modifier = Modifier.weight(1f).fillMaxWidth(),
            )
            Spacer(Modifier.height(6.dp))
            Column(Modifier.fillMaxWidth().graphicsLayer { translationY = -8.dp.toPx() }) {
                AnimatedVisibility(
                    visible = !model.lyricsInRegion,
                    enter = expandVertically(InamiMotion.current.spatial()) + fadeIn(InamiMotion.current.effects()),
                    exit = shrinkVertically(InamiMotion.current.spatial()) + fadeOut(InamiMotion.current.effects()),
                ) {
                    Column {
                        Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                            model.at(PlayerActionPosition.TRACK_INFO_START).forEach { GlassAction(it, model, callbacks, 46.dp, 24.dp) }
                            Column(
                                Modifier.weight(1f),
                                horizontalAlignment = if (model.centerTrackInfo) Alignment.CenterHorizontally else Alignment.Start,
                            ) {
                                if (style.lyricLinePosition == LyricLinePosition.ABOVE_TITLE) {
                                    OneLineLyric(model, playerInk.copy(alpha = 0.82f), Modifier.padding(bottom = 4.dp))
                                }
                                MarqueeText(
                                    text = song.title,
                                    style = glassTitleStyle(style.titleSize),
                                    color = playerInk,
                                    enabled = style.marqueeTitle,
                                )
                                Spacer(Modifier.height(4.dp))
                                MarqueeText(
                                    text = song.artist,
                                    modifier = Modifier.playerArtistLink(song.artist),
                                    style = MaterialTheme.typography.titleMedium.copy(fontSize = 17.sp, fontWeight = FontWeight.Medium),
                                    color = playerInk.copy(alpha = 0.72f),
                                    enabled = style.marqueeTitle,
                                )
                            }
                            Spacer(Modifier.width(12.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                                model.at(PlayerActionPosition.TRACK_INFO).forEach { GlassAction(it, model, callbacks, 46.dp, 24.dp) }
                                GlassOutputDevice(model, OutputDevicePosition.TRACK_INFO, size = 46.dp, iconSize = 24.dp)
                                if (model.overflowPosition == PlayerOverflowPosition.TRACK_INFO) {
                                    GlassCircleButton(Icons.Filled.MoreVert, "Song options", callbacks.onOpenSongOptions, size = 46.dp, iconSize = 24.dp)
                                }
                            }
                        }
                    }
                }
                if (style.qualityBadge != QualityBadgeStyle.HIDDEN && style.qualityBadgePosition == QualityBadgePosition.TRACK_INFO) {
                    Spacer(Modifier.height(8.dp))
                    QualityTag(model.audioQuality, style, QualityBadgePosition.TRACK_INFO, Modifier.width(170.dp), widePill = true, alignment = Alignment.CenterStart)
                }
                if (style.lyricLinePosition == LyricLinePosition.ABOVE_PROGRESS) {
                    OneLineLyric(model, playerInk.copy(alpha = 0.82f), Modifier.padding(top = 10.dp, start = 4.dp, end = 4.dp))
                }
                SectionSeparator(model, Modifier.padding(top = 12.dp, start = 4.dp, end = 4.dp))
                Spacer(Modifier.height(if (model.showSectionSeparator) 6.dp else 14.dp))
                StyledSeekBar(
                    style = model.progressBarStyle,
                    stateStyles = model.progressBarStateStyles,
                    fluid = model.fluidProgress,
                    positionMs = state.positionMs,
                    durationMs = state.durationMs,
                    isPlaying = state.isPlaying,
                    remainingTime = style.remainingTime,
                    microTransitions = style.microTransitions,
                    onSeekFraction = callbacks.onSeekFraction,
                    primary = model.accentColors.first,
                    secondary = model.accentColors.second,
                    tertiary = model.accentColors.third,
                ) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        if (style.qualityBadge != QualityBadgeStyle.HIDDEN && style.qualityBadgePosition == QualityBadgePosition.UNDER_PROGRESS) {
                            QualityTag(model.audioQuality, style, QualityBadgePosition.UNDER_PROGRESS)
                        }
                        GlassOutputDevice(model, OutputDevicePosition.UNDER_PROGRESS, size = 36.dp, iconSize = 18.dp)
                    }
                }
                Spacer(Modifier.height(14.dp))
                val seekTen = style.transportIcons == TransportIconStyle.SEEK_10
                val seekBy = rememberSeekBy(state.positionMs, state.durationMs, callbacks.onSeekFraction)
                GlassMainControls(
                    isPlaying = state.isPlaying,
                    isBuffering = state.isStreamingBuffering,
                    hasPrevious = if (seekTen) state.durationMs > 0L else state.hasPrevious,
                    hasNext = if (seekTen) state.durationMs > 0L else state.hasNext,
                    onPrevious = if (seekTen) ({ seekBy(-SeekStepMs) }) else callbacks.onSkipPrevious,
                    onPlayPause = callbacks.onPlayPause,
                    onNext = if (seekTen) ({ seekBy(SeekStepMs) }) else callbacks.onSkipNext,
                    playStyle = style.playButtonStyle,
                    shapeCorner = model.playShapeCorner,
                    shapeWide = model.playShapeWide,
                    previousIcon = if (style.transportIcons == TransportIconStyle.SEEK) ReferenceIcons.Previous else transportIcon(style.transportIcons, forward = false),
                    nextIcon = if (style.transportIcons == TransportIconStyle.SEEK) ReferenceIcons.Next else transportIcon(style.transportIcons, forward = true),
                    previousLabel = if (seekTen) "Back 10 seconds" else "Previous",
                    nextLabel = if (seekTen) "Forward 10 seconds" else "Next",
                    startAction = model.at(PlayerActionPosition.TRANSPORT_START).firstOrNull()?.let { action ->
                        { GlassAction(action, model, callbacks, SideActionSize, 22.dp) }
                    },
                    endAction = model.at(PlayerActionPosition.TRANSPORT_END).firstOrNull()?.let { action ->
                        { GlassAction(action, model, callbacks, SideActionSize, 22.dp) }
                    },
                )
            }
            if (style.showVolumeSlider) {
                Spacer(Modifier.height(12.dp))
                AppleVolumeRow()
                Spacer(Modifier.height(10.dp))
            } else {
                Spacer(Modifier.height(24.dp))
            }
            val bottom = model.at(PlayerActionPosition.BOTTOM).withEdgeActions()
            val badge = style.qualityBadge != QualityBadgeStyle.HIDDEN && style.qualityBadgePosition == QualityBadgePosition.BOTTOM
            val route = model.outputRoute.placedAt(style, OutputDevicePosition.BOTTOM)
            val routeLeft = model.outputRoute.placedAt(style, OutputDevicePosition.BOTTOM_LEFT)
            val routeRight = model.outputRoute.placedAt(style, OutputDevicePosition.BOTTOM_RIGHT)
            val overflowInBottom = model.overflowPosition == PlayerOverflowPosition.BOTTOM || model.overflowFallbackInBottom
            if (bottom.isNotEmpty() || route != null || routeLeft != null || routeRight != null || overflowInBottom) {
                val half = (bottom.size + 1) / 2
                val edgeDevice: @Composable RowScope.(com.tanos.inami.playback.audio.AndroidOutputRoute) -> Unit = { edge ->
                    if (style.outputDeviceUsesButton) {
                        OutputDevice(edge, style.resolvedOutputDeviceLook, iconButton = { open ->
                            GlassModeButton(edge.icon(), "Audio output: ${edge.name}", active = false, onClick = open, modifier = Modifier.weight(1f))
                        })
                    } else {
                        OutputDevice(edge, style.resolvedOutputDeviceLook, iconButton = {})
                    }
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                    routeLeft?.let { edgeDevice(it) }
                    bottom.take(half).forEach { action -> GlassBottomAction(action, model, callbacks, Modifier.weight(1f)) }
                    if (route != null) {
                        if (style.outputDeviceUsesButton) {
                            GlassModeButton(route.icon(), "Audio output: ${route.name}", active = false, onClick = openOutput, modifier = Modifier.weight(1f))
                        } else {
                            Box(Modifier.weight(1.8f), contentAlignment = Alignment.Center) {
                                OutputDevice(route, style.resolvedOutputDeviceLook, iconButton = {})
                            }
                        }
                    }
                    if (overflowInBottom) {
                        GlassModeButton(Icons.Filled.MoreVert, "Song options", active = false, onClick = callbacks.onOpenSongOptions, modifier = Modifier.weight(1f))
                    }
                    bottom.drop(half).forEach { action -> GlassBottomAction(action, model, callbacks, Modifier.weight(1f)) }
                    if (bottom.isEmpty() && route == null && !overflowInBottom && !style.outputDeviceUsesButton) {
                        Spacer(Modifier.weight(1f))
                    }
                    routeRight?.let { edgeDevice(it) }
                }
                if (route != null && style.outputCaptionUnderBottomRow()) {
                    Spacer(Modifier.height(6.dp))
                    OutputCaption(route, openOutput)
                }
            }
            if (badge) {
                Spacer(Modifier.height(8.dp))
                QualityTag(model.audioQuality, style, QualityBadgePosition.BOTTOM, Modifier.fillMaxWidth().heightIn(min = 28.dp).offset(y = GlassBadgeDrop))
            }
        }
    }
}

@Composable
private fun GlassAction(action: PlayerCustomAction, model: SkinModel, callbacks: SkinCallbacks, size: Dp, iconSize: Dp) {
    val active = action.isActive(model.state, model.showLyrics)
    GlassCircleButton(
        icon = action.glassIcon(model.state, active),
        contentDescription = action.displayLabel(model.state, model.showLyrics),
        onClick = { callbacks.onAction(action) },
        onLongClick = callbacks.longPressOf(action),
        size = size,
        iconSize = iconSize,
        active = action == PlayerCustomAction.LIKE && active,
        enabled = action != PlayerCustomAction.LYRICS || model.lyricsAvailable || model.showLyrics,
    )
}

@Composable
private fun GlassBottomAction(action: PlayerCustomAction, model: SkinModel, callbacks: SkinCallbacks, modifier: Modifier) {
    val active = action.isActive(model.state, model.showLyrics)
    GlassModeButton(
        icon = action.glassIcon(model.state, active),
        description = action.displayLabel(model.state, model.showLyrics),
        active = active,
        onClick = { callbacks.onAction(action) },
        onLongClick = callbacks.longPressOf(action),
        modifier = modifier,
        enabled = action != PlayerCustomAction.LYRICS || model.lyricsAvailable || model.showLyrics,
    )
}

private fun PlayerCustomAction.glassIcon(state: PlayerUiState, active: Boolean): ImageVector = when (this) {
    PlayerCustomAction.LIKE -> state.suggestionAdd?.let { if (it.added) Icons.Filled.Check else Icons.Filled.Add }
        ?: if (active) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder
    PlayerCustomAction.SLEEP_TIMER -> Icons.Filled.Bedtime
    PlayerCustomAction.LYRICS -> Icons.Filled.FormatQuote
    PlayerCustomAction.QUEUE -> Icons.AutoMirrored.Filled.QueueMusic
    PlayerCustomAction.SHUFFLE -> if (state.onlineRadioShuffle) Icons.Filled.Radio else Icons.Filled.Shuffle
    PlayerCustomAction.REPEAT -> if (state.repeatMode == RepeatMode.ONE) Icons.Filled.RepeatOne else Icons.Filled.Repeat
    PlayerCustomAction.COMMENTS -> Icons.AutoMirrored.Filled.Comment
    PlayerCustomAction.AMBIENCE -> Icons.Filled.Waves
}

@Composable
private fun PlainPortrait(
    model: SkinModel,
    callbacks: SkinCallbacks,
    rootCoordinates: () -> LayoutCoordinates?,
    lyricsPanel: @Composable (Modifier, Color, LyricsLook, Float) -> Unit,
    modifier: Modifier,
    applySystemInsets: Boolean,
) {
    val state = model.state
    val song = model.song
    val style = model.style
    val context = LocalContext.current
    val openOutput = com.tanos.inami.feature.player.style.rememberOutputOpener()
    Column(
        modifier
            .fillMaxSize()
            .then(
                if (applySystemInsets) {
                    Modifier.windowInsetsPadding(WindowInsets.statusBars).windowInsetsPadding(WindowInsets.navigationBars)
                } else {
                    Modifier
                },
            ),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        PlainTopBar(model, callbacks, Modifier.fillMaxWidth().heightIn(min = 40.dp).padding(horizontal = 18.dp))
        val compactHeader: @Composable () -> Unit = { PlainCompactHeader(model, callbacks) }
        CoverRegion(
            model = model,
            callbacks = callbacks,
            rootCoordinates = rootCoordinates,
            lyricsPanel = lyricsPanel,
            heroExtra = 10.dp,
            cardCorner = 8.dp,
            cardMaxSize = 560.dp,
            cardAlignment = Alignment.Center,
            pausedScale = 0.8f,
            compactHeader = compactHeader,
            modifier = Modifier.weight(1f).fillMaxWidth().padding(horizontal = 30.dp).padding(top = 8.dp),
        )
        Spacer(Modifier.height(20.dp))
        Column(Modifier.fillMaxWidth().padding(horizontal = 30.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            AnimatedVisibility(
                visible = !model.lyricsInRegion,
                enter = expandVertically(InamiMotion.current.spatial()) + fadeIn(InamiMotion.current.effects()),
                exit = shrinkVertically(InamiMotion.current.spatial()) + fadeOut(InamiMotion.current.effects()),
            ) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    model.at(PlayerActionPosition.TRACK_INFO_START).forEach { PlainCircleAction(it, model, callbacks) }
                    var titleOverflowing by remember { mutableStateOf(false) }
                    Column(Modifier.weight(1f), horizontalAlignment = if (model.centerTrackInfo) Alignment.CenterHorizontally else Alignment.Start) {
                        if (style.lyricLinePosition == LyricLinePosition.ABOVE_TITLE) {
                            OneLineLyric(model, playerInk.copy(alpha = 0.6f), Modifier.padding(bottom = 4.dp))
                        }
                        MarqueeText(
                            text = song.title,
                            style = MaterialTheme.typography.titleLarge.copy(fontSize = plainTitleSize(style.titleSize)),
                            color = playerInk,
                            enabled = style.marqueeTitle,
                            onOverflowChange = { titleOverflowing = it },
                        )
                        MarqueeText(
                            text = song.artist,
                            modifier = Modifier.playerArtistLink(song.artist),
                            style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.W500, fontSize = plainTitleSize(style.titleSize)),
                            color = playerInk.copy(alpha = 0.55f),
                            enabled = style.marqueeTitle,
                            startDelayMillis = if (titleOverflowing) 3_000L else 0L,
                        )
                        if (style.qualityBadge != QualityBadgeStyle.HIDDEN && style.qualityBadgePosition == QualityBadgePosition.TRACK_INFO) {
                            QualityTag(model.audioQuality, style, QualityBadgePosition.TRACK_INFO, Modifier.padding(top = 6.dp))
                        }
                    }
                    Spacer(Modifier.width(10.dp))
                    model.at(PlayerActionPosition.TRACK_INFO).forEach {
                        PlainCircleAction(it, model, callbacks)
                        Spacer(Modifier.width(8.dp))
                    }
                    if (model.outputRoute.placedAt(style, OutputDevicePosition.TRACK_INFO) != null) {
                        PlainOutputDevice(model, OutputDevicePosition.TRACK_INFO, disc = true)
                        Spacer(Modifier.width(8.dp))
                    }
                    if (model.overflowPosition == PlayerOverflowPosition.TRACK_INFO) {
                        CircleGlyph(Icons.Rounded.MoreHoriz, "Song options", callbacks.onOpenSongOptions)
                    }
                }
            }
            if (style.lyricLinePosition == LyricLinePosition.ABOVE_PROGRESS) {
                OneLineLyric(model, playerInk.copy(alpha = 0.6f), Modifier.padding(vertical = 4.dp))
            }
            SectionSeparator(model, Modifier.padding(top = 6.dp, bottom = 8.dp))
            val underProgress: @Composable () -> Unit = {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (style.qualityBadge != QualityBadgeStyle.HIDDEN && style.qualityBadgePosition == QualityBadgePosition.UNDER_PROGRESS) {
                        QualityTag(model.audioQuality, style, QualityBadgePosition.UNDER_PROGRESS)
                    }
                    PlainOutputDevice(model, OutputDevicePosition.UNDER_PROGRESS, disc = false)
                }
            }
            if (model.progressBarStyle == ProgressBarStyle.SLIM) {
                AppleScrubber(
                    positionMs = state.positionMs,
                    durationMs = state.durationMs,
                    remainingTime = style.remainingTime,
                    microTransitions = style.microTransitions,
                    onSeekFraction = callbacks.onSeekFraction,
                ) { underProgress() }
            } else {
                StyledSeekBar(
                    style = model.progressBarStyle,
                    stateStyles = model.progressBarStateStyles,
                    fluid = model.fluidProgress,
                    positionMs = state.positionMs,
                    durationMs = state.durationMs,
                    isPlaying = state.isPlaying,
                    remainingTime = style.remainingTime,
                    microTransitions = style.microTransitions,
                    onSeekFraction = callbacks.onSeekFraction,
                    primary = model.accentColors.first,
                    secondary = model.accentColors.second,
                    tertiary = model.accentColors.third,
                    centerLabel = underProgress,
                )
            }
            Spacer(Modifier.height(14.dp))
            val startAction = model.at(PlayerActionPosition.TRANSPORT_START).firstOrNull()
            val endAction = model.at(PlayerActionPosition.TRANSPORT_END).firstOrNull()
            val seekTen = style.transportIcons == TransportIconStyle.SEEK_10
            val seekBy = rememberSeekBy(state.positionMs, state.durationMs, callbacks.onSeekFraction)
            AppleTransportRow(
                isPlaying = state.isPlaying,
                isLoading = state.isStreamingBuffering,
                previousEnabled = if (seekTen) state.durationMs > 0L else state.hasPrevious,
                nextEnabled = if (seekTen) state.durationMs > 0L else state.hasNext,
                onPrevious = if (seekTen) ({ seekBy(-SeekStepMs) }) else callbacks.onSkipPrevious,
                onPlayPause = callbacks.onPlayPause,
                onNext = if (seekTen) ({ seekBy(SeekStepMs) }) else callbacks.onSkipNext,
                icons = style.transportIcons,
                playStyle = style.playButtonStyle,
                shapeCorner = model.playShapeCorner,
                shapeWide = model.playShapeWide,
                startAction = startAction?.let { { PlainBottomAction(it, model, callbacks) } },
                endAction = endAction?.let { { PlainBottomAction(it, model, callbacks) } },
            )
            Spacer(Modifier.height(18.dp))
            if (style.showVolumeSlider) AppleVolumeRow() else Spacer(Modifier.height(20.dp))
            Spacer(Modifier.height(6.dp))
            PlainActionRow(model, callbacks)
            model.outputRoute.placedAt(style, OutputDevicePosition.BOTTOM)
                ?.takeIf { style.outputCaptionUnderBottomRow() }
                ?.let { route ->
                    Spacer(Modifier.height(2.dp))
                    OutputCaption(route, openOutput)
                }
            if (style.qualityBadge != QualityBadgeStyle.HIDDEN && style.qualityBadgePosition == QualityBadgePosition.BOTTOM) {
                Spacer(Modifier.height(4.dp))
                QualityTag(model.audioQuality, style, QualityBadgePosition.BOTTOM, Modifier.fillMaxWidth().heightIn(min = 24.dp))
                Spacer(Modifier.height(10.dp))
            } else {
                Spacer(Modifier.height(18.dp))
            }
        }
    }
}

@Composable
internal fun PlainTopBar(model: SkinModel, callbacks: SkinCallbacks, modifier: Modifier) {
    val style = model.style
    Box(modifier) {
        model.navigateUp?.let { up ->
            Box(Modifier.align(Alignment.CenterStart)) {
                BottomGlyph(Icons.Rounded.KeyboardArrowDown, if (model.showLyrics) "Back to player" else "Minimize player", up)
            }
        }
        Column(Modifier.align(Alignment.Center).padding(horizontal = 56.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            if (style.header != PlayerHeaderStyle.NONE) {
                val headerSong = rememberHeaderSong(model.song, model.state.minimalQuickFilterEnabled)
                val headerLabel = headerSong?.album?.takeIf(String::isNotBlank) ?: headerSong?.artist.orEmpty()
                Text(
                    text = when (style.header) {
                        PlayerHeaderStyle.PLAYING_FROM -> "Playing from $headerLabel"
                        PlayerHeaderStyle.NAME_ONLY -> headerLabel
                        else -> "Now playing • $headerLabel"
                    },
                    style = style.headerSized(MaterialTheme.typography.labelMedium),
                    fontWeight = style.headerWeightOr(FontWeight.Normal),
                    color = playerInk.copy(alpha = 0.7f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Center,
                )
            }
            PlainOutputDevice(model, OutputDevicePosition.CENTER_TOP_BAR, disc = false)
        }
        Row(Modifier.align(Alignment.CenterEnd), verticalAlignment = Alignment.CenterVertically) {
            model.sleepLabel?.let {
                Text(it, style = MaterialTheme.typography.labelMedium, color = playerInk.copy(alpha = 0.7f), modifier = Modifier.padding(end = 6.dp))
            }
            model.at(PlayerActionPosition.TOP_BAR).forEach { PlainBottomAction(it, model, callbacks) }
            PlainOutputDevice(model, OutputDevicePosition.TOP_BAR, disc = false)
            if (model.overflowPosition == PlayerOverflowPosition.TOP_BAR) {
                BottomGlyph(Icons.Rounded.MoreHoriz, "Song options", callbacks.onOpenSongOptions)
            }
        }
    }
}

@Composable
internal fun PlainCompactHeader(model: SkinModel, callbacks: SkinCallbacks) {
    val song = model.song
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        ArtworkImage(model = song.artworkUri, contentDescription = null, modifier = Modifier.size(54.dp), shape = MaterialTheme.shapes.small, crossfade = false)
        Column(Modifier.weight(1f).padding(start = 12.dp)) {
            Text(song.title, style = MaterialTheme.typography.titleMedium.copy(fontSize = 17.sp), fontWeight = FontWeight.SemiBold, color = playerInk, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(song.artist, modifier = Modifier.playerArtistLink(song.artist), style = MaterialTheme.typography.titleMedium.copy(fontSize = 17.sp), color = playerInk.copy(alpha = 0.55f), maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        CircleGlyph(Icons.Rounded.MoreHoriz, "Song options", callbacks.onOpenSongOptions)
    }
}

@Composable
private fun PlainActionRow(model: SkinModel, callbacks: SkinCallbacks) {
    val context = LocalContext.current
    val openOutput = com.tanos.inami.feature.player.style.rememberOutputOpener()
    val bottom = model.at(PlayerActionPosition.BOTTOM)
    val left = bottom.firstOrNull { it == PlayerCustomAction.LYRICS }
    val right = bottom.firstOrNull { it == PlayerCustomAction.QUEUE }
    val middle = bottom.filter { it != left && it != right }
    val placed = model.outputRoute.placedAt(model.style, OutputDevicePosition.BOTTOM)
    val route = placed?.takeIf { model.style.outputDeviceUsesButton }
    val routeTag = placed?.takeIf { !model.style.outputDeviceUsesButton }
    val routeLeft = model.outputRoute.placedAt(model.style, OutputDevicePosition.BOTTOM_LEFT)
    val routeRight = model.outputRoute.placedAt(model.style, OutputDevicePosition.BOTTOM_RIGHT)

    val overflowInBottom = model.overflowPosition == PlayerOverflowPosition.BOTTOM || model.overflowFallbackInBottom
    if (left == null && right == null && middle.isEmpty() && placed == null && routeLeft == null && routeRight == null && !overflowInBottom) {
        Spacer(Modifier.height(44.dp))
        return
    }
    val pill: @Composable () -> Unit = {
        if (model.style.separatedBottomActions && (middle.isNotEmpty() || route != null || overflowInBottom)) {
            Row(
                Modifier.alpha(SeparatedActionAlpha),
                horizontalArrangement = Arrangement.spacedBy(SeparatedActionGap),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (route != null) BottomGlyph(route.icon(), "Audio output: ${route.name}", openOutput)
                middle.forEach { action -> PlainBottomAction(action, model, callbacks) }
                if (overflowInBottom) BottomGlyph(Icons.Rounded.MoreHoriz, "Song options", callbacks.onOpenSongOptions)
            }
        } else if (middle.isNotEmpty() || route != null || overflowInBottom) {
            ControlPill {
                var first = true
                fun divider(): Boolean = if (first) {
                    first = false
                    false
                } else {
                    true
                }
                if (route != null) {
                    if (divider()) PillDivider()
                    PillSegment(route.icon(), "Audio output: ${route.name}", openOutput)
                }
                middle.forEach { action ->
                    if (divider()) PillDivider()
                    val active = action.isActive(model.state, model.showLyrics)
                    PillSegment(action.plainIcon(model.state, active), action.displayLabel(model.state, model.showLyrics), { callbacks.onAction(action) }, highlighted = active)
                }
                if (overflowInBottom) {
                    if (divider()) PillDivider()
                    PillSegment(Icons.Rounded.MoreHoriz, "Song options", callbacks.onOpenSongOptions)
                }
            }
        }
        routeTag?.let { OutputDevice(it, model.style.resolvedOutputDeviceLook, iconButton = {}) }
    }
    Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            PlainOutputDevice(model, OutputDevicePosition.BOTTOM_LEFT, disc = false)
            if (left != null) PlainBottomAction(left, model, callbacks) else if (routeLeft == null) Spacer(Modifier.size(44.dp))
        }
        pill()
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (right != null) PlainBottomAction(right, model, callbacks) else if (routeRight == null) Spacer(Modifier.size(44.dp))
            PlainOutputDevice(model, OutputDevicePosition.BOTTOM_RIGHT, disc = false)
        }
    }
}

@Composable
internal fun PlainBottomAction(action: PlayerCustomAction, model: SkinModel, callbacks: SkinCallbacks, highlightFill: Boolean = true) {
    val active = action.isActive(model.state, model.showLyrics)
    val hiddenModes = model.actions.none { it.first == PlayerCustomAction.SHUFFLE || it.first == PlayerCustomAction.REPEAT }
    val badge = if (action == PlayerCustomAction.QUEUE && hiddenModes) {
        when {
            model.state.onlineRadioShuffle -> Icons.Rounded.Radio
            model.state.shuffleEnabled -> ReferenceIcons.Shuffle
            model.state.repeatMode == RepeatMode.ONE -> Icons.Rounded.RepeatOne
            model.state.repeatMode == RepeatMode.ALL -> ReferenceIcons.Repeat
            else -> null
        }
    } else {
        null
    }
    BottomGlyph(
        icon = action.plainIcon(model.state, active),
        contentDescription = action.displayLabel(model.state, model.showLyrics),
        onClick = { callbacks.onAction(action) },
        onLongClick = callbacks.longPressOf(action),
        highlighted = active && action != PlayerCustomAction.LIKE,
        enabled = action != PlayerCustomAction.LYRICS || model.lyricsAvailable || model.showLyrics,
        badge = badge,
        highlightFill = highlightFill,
    )
}

@Composable
private fun PlainCircleAction(action: PlayerCustomAction, model: SkinModel, callbacks: SkinCallbacks) {
    val active = action.isActive(model.state, model.showLyrics)
    CircleGlyph(
        icon = action.plainIcon(model.state, active),
        contentDescription = action.displayLabel(model.state, model.showLyrics),
        onClick = { callbacks.onAction(action) },
        onLongClick = callbacks.longPressOf(action),
        active = active,
    )
}

internal fun PlayerCustomAction.plainIcon(state: PlayerUiState, active: Boolean): ImageVector = when (this) {
    PlayerCustomAction.LIKE -> state.suggestionAdd?.let { if (it.added) Icons.Filled.Check else Icons.Filled.Add }
        ?: if (active) ReferenceIcons.HeartFilled else ReferenceIcons.Heart
    PlayerCustomAction.SLEEP_TIMER -> Icons.Rounded.Bedtime
    PlayerCustomAction.LYRICS -> ReferenceIcons.LyricsQuote
    PlayerCustomAction.QUEUE -> ReferenceIcons.Queue
    PlayerCustomAction.SHUFFLE -> if (state.onlineRadioShuffle) Icons.Rounded.Radio else ReferenceIcons.Shuffle
    PlayerCustomAction.REPEAT -> if (state.repeatMode == RepeatMode.ONE) Icons.Rounded.RepeatOne else ReferenceIcons.Repeat
    PlayerCustomAction.COMMENTS -> Icons.AutoMirrored.Rounded.Comment
    PlayerCustomAction.AMBIENCE -> Icons.Rounded.Waves
}

@Composable
private fun SectionSeparator(model: SkinModel, modifier: Modifier = Modifier) {
    AnimatedVisibility(
        visible = model.showSectionSeparator && !model.lyricsInRegion,
        enter = expandVertically(InamiMotion.current.spatial()) + fadeIn(InamiMotion.current.effects()),
        exit = shrinkVertically(InamiMotion.current.spatial()) + fadeOut(InamiMotion.current.effects()),
    ) {
        HorizontalDivider(modifier.fillMaxWidth(), thickness = 1.dp, color = playerInk.copy(alpha = 0.18f))
    }
}

@Composable
internal fun OneLineLyric(model: SkinModel, color: Color, modifier: Modifier = Modifier) {
    val line = model.currentLyricLine?.takeIf { it.text.isNotBlank() }
    val visible = model.showOneLineLyric && !model.showLyrics && model.lyricsAvailable
    if (!visible) return
    val base = MaterialTheme.typography.titleMedium
    val scale = model.oneLineLyricsFontScale
    val textStyle = remember(base, scale) {
        base.copy(
            fontSize = base.fontSize * scale,
            lineHeight = if (base.lineHeight.isSpecified) base.lineHeight * scale else base.lineHeight,
        )
    }
    val motion = InamiMotion.current
    AnimatedContent(
        targetState = line,
        transitionSpec = {
            (slideInVertically(motion.spatial()) { it } + fadeIn(motion.effects())) togetherWith (slideOutVertically(motion.spatial()) { -it } + fadeOut(motion.effects()))
        },
        contentKey = { it?.startMs },
        contentAlignment = Alignment.TopStart,
        label = "skinOneLineLyric",
        modifier = modifier.fillMaxWidth(),
    ) { shown ->
        Text(
            text = shown?.text ?: " ",
            style = textStyle,
            fontWeight = FontWeight.SemiBold,
            color = color,
            textAlign = if (model.centerTrackInfo) TextAlign.Center else TextAlign.Start,
            modifier = Modifier.fillMaxWidth().semantics { contentDescription = "Current lyric" },
        )
    }
}

@Composable
internal fun CoverRegion(
    model: SkinModel,
    callbacks: SkinCallbacks,
    rootCoordinates: () -> LayoutCoordinates?,
    lyricsPanel: @Composable (Modifier, Color, LyricsLook, Float) -> Unit,
    heroExtra: Dp,
    cardCorner: Dp,
    cardMaxSize: Dp,
    cardAlignment: Alignment,
    pausedScale: Float,
    compactHeader: (@Composable () -> Unit)?,
    modifier: Modifier,
) {
    val density = LocalDensity.current
    val haptic = LocalHapticController.current
    val scope = rememberCoroutineScope()
    val dragX = remember(model.song.id) { Animatable(0f) }
    val returnSpring = InamiMotion.current.tuned<Float>(dampingRatio = 0.7f, stiffness = Spring.StiffnessMediumLow)
    val swipeThreshold = with(density) { 88.dp.toPx() }
    val current by rememberUpdatedState(callbacks)
    val tapLyrics by rememberUpdatedState(model.artworkTapShowsLyrics && model.lyricsAvailable)
    val fullBleed = model.style.coverStyle == PlayerCoverStyle.FULL_BLEED
    Box(
        modifier
            .onGloballyPositioned { coordinates ->
                val root = rootCoordinates() ?: return@onGloballyPositioned
                if (!root.isAttached || !coordinates.isAttached) return@onGloballyPositioned
                val bottomPx = root.localPositionOf(coordinates, Offset(0f, coordinates.size.height.toFloat())).y
                current.onHeroBottom(with(density) { bottomPx.toDp() } + heroExtra)
            }
            .pointerInput(model.song.id, model.lyricsInRegion) {
                if (model.lyricsInRegion) return@pointerInput
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    var horizontal: Boolean? = null
                    var dx = 0f
                    var dy = 0f
                    while (true) {
                        val event = awaitPointerEvent()
                        val change = event.changes.firstOrNull { it.id == down.id } ?: break
                        if (!change.pressed) break
                        dx = change.position.x - down.position.x
                        dy = change.position.y - down.position.y
                        if (horizontal == null && (abs(dx) > viewConfiguration.touchSlop || abs(dy) > viewConfiguration.touchSlop)) {
                            horizontal = abs(dx) > abs(dy)
                            if (horizontal == false && dy > 0f) break
                        }
                        if (horizontal != null) {
                            change.consume()
                            if (horizontal == true) scope.launch { dragX.snapTo(dx) }
                        }
                    }
                    when {
                        horizontal == true && dx < -swipeThreshold -> { haptic.raindropSplashClean(); current.onSkipNext() }
                        horizontal == true && dx > swipeThreshold -> { haptic.raindropSplashClean(); current.onSkipPrevious() }
                        horizontal == false && dy < -swipeThreshold -> { haptic.quickClick(); current.onOpenQueue() }
                        horizontal == null && tapLyrics -> current.onToggleLyrics()
                    }
                    scope.launch { dragX.animateTo(0f, returnSpring) }
                }
            },
    ) {
        Crossfade(targetState = model.lyricsInRegion, animationSpec = InamiMotion.current.effects(), label = "skinCoverOrLyrics") { lyrics ->
            if (lyrics) {
                Column(Modifier.fillMaxSize()) {
                    compactHeader?.let {
                        it()
                        Spacer(Modifier.height(12.dp))
                    }
                    lyricsPanel(Modifier.fillMaxWidth().weight(1f), Color.Transparent, model.lyricsLook, model.lyricsFontScale)
                }
            } else if (!fullBleed) {
                BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = cardAlignment) {
                    val side = (minOf(maxWidth, maxHeight) - 6.dp).coerceIn(0.dp, cardMaxSize)
                    val playingScale by animateFloatAsState(
                        if (model.state.isPlaying) 1f else pausedScale,
                        InamiMotion.current.tuned(
                            dampingRatio = Spring.DampingRatioMediumBouncy,
                            stiffness = Spring.StiffnessMediumLow,
                        ),
                        label = "skinCardScale",
                    )
                    val shape = when (model.style.coverShape) {
                        com.tanos.inami.model.PlayerCoverShape.ROUNDED -> RoundedCornerShape(cardCorner)
                        com.tanos.inami.model.PlayerCoverShape.SQUARE -> androidx.compose.ui.graphics.RectangleShape
                        com.tanos.inami.model.PlayerCoverShape.CIRCLE -> androidx.compose.foundation.shape.CircleShape
                    }
                    ArtworkImage(
                        model = model.song.artworkUri,
                        contentDescription = "Album art for ${model.song.title}",
                        shape = shape,
                        crossfade = false,
                        retainPreviousCover = true,
                        requestSizePx = with(density) { side.roundToPx() },
                        modifier = Modifier
                            .size(side)
                            .expandedPlayerArtwork()
                            .graphicsLayer {
                                scaleX = playingScale
                                scaleY = playingScale
                                translationX = dragX.value
                                rotationZ = dragX.value / 80f
                                shadowElevation = (if (model.state.isPlaying) 28.dp else 12.dp).toPx()
                                this.shape = shape
                                clip = true
                            },
                    )
                }
            } else {
                Box(Modifier.fillMaxSize())
            }
        }
    }
}

private fun glassTitleStyle(size: PlayerTitleSize): TextStyle = when (size) {
    PlayerTitleSize.COMPACT -> GlassTitleBase.copy(fontSize = 21.sp, lineHeight = 26.sp)
    PlayerTitleSize.REGULAR -> GlassTitleBase.copy(fontSize = 24.sp, lineHeight = 30.sp)
    PlayerTitleSize.LARGE -> GlassTitleBase.copy(fontSize = 29.sp, lineHeight = 35.sp)
}

private val GlassTitleBase = TextStyle(letterSpacing = (-0.35).sp, fontWeight = FontWeight.ExtraBold)
private const val SeparatedActionAlpha = 0.72f
private val SeparatedActionGap = 18.dp

// Glass content sits 18dp padding + 8dp lift above the nav inset; pull the bottom tag back toward the gesture bar.
private val GlassBadgeDrop = 12.dp

internal fun plainTitleSize(size: PlayerTitleSize): TextUnit = when (size) {
    PlayerTitleSize.COMPACT -> 17.sp
    PlayerTitleSize.REGULAR -> 20.sp
    PlayerTitleSize.LARGE -> 24.sp
}

@Composable
private fun GlassOutputDevice(model: SkinModel, position: OutputDevicePosition, size: Dp, iconSize: Dp) {
    val route = model.outputRoute.placedAt(model.style, position) ?: return
    OutputDevice(route, model.style.resolvedOutputDeviceLook, iconButton = { open ->
        GlassCircleButton(route.icon(), "Audio output: ${route.name}", open, size = size, iconSize = iconSize)
    })
}

@Composable
internal fun PlainOutputDevice(model: SkinModel, position: OutputDevicePosition, disc: Boolean) {
    val route = model.outputRoute.placedAt(model.style, position) ?: return
    OutputDevice(route, model.style.resolvedOutputDeviceLook, iconButton = { open ->
        if (disc) CircleGlyph(route.icon(), "Audio output: ${route.name}", open) else BottomGlyph(route.icon(), "Audio output: ${route.name}", open)
    })
}
