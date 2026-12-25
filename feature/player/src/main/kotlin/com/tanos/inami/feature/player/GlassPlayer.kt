package com.tanos.inami.feature.player

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Comment
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import androidx.compose.material.icons.automirrored.rounded.Comment
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Bedtime
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.FormatQuote
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Radio
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.filled.RepeatOne
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.filled.Waves
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.Radio
import androidx.compose.material.icons.rounded.RepeatOne
import androidx.compose.material.icons.rounded.Waves
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.feature.player.style.AppleVolumeRow
import com.tanos.inami.feature.player.style.GlassCircleButton
import com.tanos.inami.feature.player.style.GlassMainControls
import com.tanos.inami.feature.player.style.GlassModeButton
import com.tanos.inami.feature.player.style.MarqueeText
import com.tanos.inami.feature.player.style.OutputCaption
import com.tanos.inami.feature.player.style.OutputDevice
import com.tanos.inami.feature.player.style.QualityTag
import com.tanos.inami.feature.player.style.ReferenceIcons
import com.tanos.inami.feature.player.style.SeekStepMs
import com.tanos.inami.feature.player.style.SideActionSize
import com.tanos.inami.feature.player.style.StyledSeekBar
import com.tanos.inami.feature.player.style.headerSized
import com.tanos.inami.feature.player.style.headerWeightOr
import com.tanos.inami.feature.player.style.icon
import com.tanos.inami.feature.player.style.outputCaptionUnderBottomRow
import com.tanos.inami.feature.player.style.outputDeviceUsesButton
import com.tanos.inami.feature.player.style.placedAt
import com.tanos.inami.feature.player.style.playerArtistLink
import com.tanos.inami.feature.player.style.playerInk
import com.tanos.inami.feature.player.style.rememberHeaderSong
import com.tanos.inami.feature.player.style.transportIcon
import com.tanos.inami.model.LyricLinePosition
import com.tanos.inami.model.LyricsLook
import com.tanos.inami.model.OutputDevicePosition
import com.tanos.inami.model.PlayerActionPosition
import com.tanos.inami.model.PlayerCustomAction
import com.tanos.inami.model.PlayerHeaderStyle
import com.tanos.inami.model.PlayerOverflowPosition
import com.tanos.inami.model.PlayerTitleSize
import com.tanos.inami.model.QualityBadgePosition
import com.tanos.inami.model.QualityBadgeStyle
import com.tanos.inami.model.RepeatMode
import com.tanos.inami.model.Song
import com.tanos.inami.model.TransportIconStyle
import com.tanos.inami.model.withEdgeActions
import com.tanos.inami.playback.audio.AndroidOutputRoute

@Composable
internal fun GlassPortrait(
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

private fun glassTitleStyle(size: PlayerTitleSize): TextStyle = when (size) {
    PlayerTitleSize.COMPACT -> GlassTitleBase.copy(fontSize = 21.sp, lineHeight = 26.sp)
    PlayerTitleSize.REGULAR -> GlassTitleBase.copy(fontSize = 24.sp, lineHeight = 30.sp)
    PlayerTitleSize.LARGE -> GlassTitleBase.copy(fontSize = 29.sp, lineHeight = 35.sp)
}

private val GlassTitleBase = TextStyle(letterSpacing = (-0.35).sp, fontWeight = FontWeight.ExtraBold)

// Glass content sits 18dp padding + 8dp lift above the nav inset; pull the bottom tag back toward the gesture bar.
private val GlassBadgeDrop = 12.dp

@Composable
private fun GlassOutputDevice(model: SkinModel, position: OutputDevicePosition, size: Dp, iconSize: Dp) {
    val route = model.outputRoute.placedAt(model.style, position) ?: return
    OutputDevice(route, model.style.resolvedOutputDeviceLook, iconButton = { open ->
        GlassCircleButton(route.icon(), "Audio output: ${route.name}", open, size = size, iconSize = iconSize)
    })
}
