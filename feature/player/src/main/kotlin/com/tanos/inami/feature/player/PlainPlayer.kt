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
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Comment
import androidx.compose.material.icons.automirrored.rounded.Comment
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Bedtime
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Radio
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.filled.RepeatOne
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.filled.Waves
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material.icons.rounded.Radio
import androidx.compose.material.icons.rounded.RepeatOne
import androidx.compose.material.icons.rounded.Waves
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.designsystem.component.ArtworkImage
import com.tanos.inami.designsystem.component.InamiArtworkShapes
import com.tanos.inami.feature.player.style.AppleScrubber
import com.tanos.inami.feature.player.style.AppleTransportRow
import com.tanos.inami.feature.player.style.AppleVolumeRow
import com.tanos.inami.feature.player.style.BottomGlyph
import com.tanos.inami.feature.player.style.CircleGlyph
import com.tanos.inami.feature.player.style.ControlPill
import com.tanos.inami.feature.player.style.MarqueeText
import com.tanos.inami.feature.player.style.OutputCaption
import com.tanos.inami.feature.player.style.OutputDevice
import com.tanos.inami.feature.player.style.PillDivider
import com.tanos.inami.feature.player.style.PillSegment
import com.tanos.inami.feature.player.style.QualityTag
import com.tanos.inami.feature.player.style.ReferenceIcons
import com.tanos.inami.feature.player.style.SeekStepMs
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
import com.tanos.inami.model.LyricLinePosition
import com.tanos.inami.model.LyricsLook
import com.tanos.inami.model.OutputDevicePosition
import com.tanos.inami.model.PlayerActionPosition
import com.tanos.inami.model.PlayerCustomAction
import com.tanos.inami.model.PlayerHeaderStyle
import com.tanos.inami.model.PlayerOverflowPosition
import com.tanos.inami.model.PlayerTitleSize
import com.tanos.inami.model.ProgressBarStyle
import com.tanos.inami.model.QualityBadgePosition
import com.tanos.inami.model.QualityBadgeStyle
import com.tanos.inami.model.RepeatMode
import com.tanos.inami.model.Song
import com.tanos.inami.model.TransportIconStyle

@Composable
internal fun PlainPortrait(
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
        ArtworkImage(model = song.artworkUri, contentDescription = null, modifier = Modifier.size(54.dp), shape = InamiArtworkShapes.compact, crossfade = false)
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
internal fun SectionSeparator(model: SkinModel, modifier: Modifier = Modifier) {
    AnimatedVisibility(
        visible = model.showSectionSeparator && !model.lyricsInRegion,
        enter = expandVertically(InamiMotion.current.spatial()) + fadeIn(InamiMotion.current.effects()),
        exit = shrinkVertically(InamiMotion.current.spatial()) + fadeOut(InamiMotion.current.effects()),
    ) {
        HorizontalDivider(modifier.fillMaxWidth(), thickness = 1.dp, color = playerInk.copy(alpha = 0.18f))
    }
}

private const val SeparatedActionAlpha = 0.72f
private val SeparatedActionGap = 18.dp

internal fun plainTitleSize(size: PlayerTitleSize): TextUnit = when (size) {
    PlayerTitleSize.COMPACT -> 17.sp
    PlayerTitleSize.REGULAR -> 20.sp
    PlayerTitleSize.LARGE -> 24.sp
}

@Composable
internal fun PlainOutputDevice(model: SkinModel, position: OutputDevicePosition, disc: Boolean) {
    val route = model.outputRoute.placedAt(model.style, position) ?: return
    OutputDevice(route, model.style.resolvedOutputDeviceLook, iconButton = { open ->
        if (disc) CircleGlyph(route.icon(), "Audio output: ${route.name}", open) else BottomGlyph(route.icon(), "Audio output: ${route.name}", open)
    })
}
