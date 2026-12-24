package com.tanos.inami.feature.player

import com.tanos.inami.designsystem.component.ReportScrub
import com.tanos.inami.feature.player.style.playerArtistLink
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.Placeable
import androidx.compose.ui.layout.layoutId
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.feature.player.style.AppleTransportRow
import com.tanos.inami.feature.player.style.AppleVolumeRow
import com.tanos.inami.feature.player.style.BottomGlyph
import com.tanos.inami.feature.player.style.MarqueeText
import com.tanos.inami.feature.player.style.OutputDevice
import com.tanos.inami.feature.player.style.QualityTag
import com.tanos.inami.feature.player.style.ReferenceIcons
import com.tanos.inami.feature.player.style.SeekStepMs
import com.tanos.inami.feature.player.style.StyledSeekBar
import com.tanos.inami.feature.player.style.icon
import com.tanos.inami.feature.player.style.placedAt
import com.tanos.inami.feature.player.style.playerInk
import com.tanos.inami.feature.player.style.playerPaper
import com.tanos.inami.model.LyricLinePosition
import com.tanos.inami.model.LyricsLook
import com.tanos.inami.model.OutputDeviceLook
import com.tanos.inami.model.OutputDevicePosition
import com.tanos.inami.model.PlayerActionPosition
import com.tanos.inami.model.PlayerCoverStyle
import com.tanos.inami.model.PlayerCustomAction
import com.tanos.inami.model.PlayerOverflowPosition
import com.tanos.inami.model.ProgressBarStyle
import com.tanos.inami.model.QualityBadgeLook
import com.tanos.inami.model.QualityBadgePosition
import com.tanos.inami.model.QualityBadgeStyle
import com.tanos.inami.model.TransportIconStyle
import kotlin.math.max
import kotlin.math.roundToInt

@Composable
internal fun FrostedStackPortrait(
    model: SkinModel,
    callbacks: SkinCallbacks,
    rootCoordinates: () -> LayoutCoordinates?,
    lyricsPanel: @Composable (Modifier, Color, LyricsLook, Float) -> Unit,
    modifier: Modifier,
    applySystemInsets: Boolean,
) {
    val style = model.style
    val lyrics = model.lyricsInRegion
    val fullBleed = style.coverStyle == PlayerCoverStyle.FULL_BLEED
    val statusTop = if (applySystemInsets) WindowInsets.statusBars.asPaddingValues().calculateTopPadding() else 0.dp
    val navBottom = if (applySystemInsets) WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding() else 0.dp
    val start = model.at(PlayerActionPosition.TRANSPORT_START).firstOrNull()
    val end = model.at(PlayerActionPosition.TRANSPORT_END).firstOrNull()
    Box(modifier.fillMaxSize()) {
        Layout(
            modifier = Modifier.fillMaxSize(),
            content = {
                CoverRegion(
                    model = model,
                    callbacks = callbacks,
                    rootCoordinates = rootCoordinates,
                    lyricsPanel = lyricsPanel,
                    heroExtra = HeroUnderTitle,
                    cardCorner = 12.dp,
                    cardMaxSize = CoverMax,
                    cardAlignment = Alignment.Center,
                    pausedScale = 0.8f,
                    compactHeader = { PlainCompactHeader(model, callbacks) },
                    modifier = Modifier
                        .layoutId(Slot.Cover)
                        .padding(horizontal = if (fullBleed && !lyrics) 0.dp else CardSide),
                )
                if (!lyrics) {
                    Box(Modifier.layoutId(Slot.Details).padding(horizontal = SidePadding)) { FrostedDetails(model, callbacks) }
                }
                Box(Modifier.layoutId(Slot.Transport).padding(horizontal = SidePadding)) { FrostedTransport(model, callbacks) }
                if (start != null || end != null) {
                    Row(
                        Modifier.layoutId(Slot.Modes).fillMaxWidth().padding(horizontal = SidePadding),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(Modifier.offset(x = -GlyphInset)) { start?.let { PlainBottomAction(it, model, callbacks, highlightFill = false) } }
                        Spacer(Modifier.weight(1f))
                        Box(Modifier.offset(x = GlyphInset)) { end?.let { PlainBottomAction(it, model, callbacks, highlightFill = false) } }
                    }
                }
                if (style.lyricLinePosition == LyricLinePosition.ABOVE_PROGRESS) {
                    Box(Modifier.layoutId(Slot.LyricLine).padding(horizontal = SidePadding).padding(bottom = 6.dp)) {
                        OneLineLyric(model, playerInk.copy(alpha = 0.6f))
                    }
                }
                Box(Modifier.layoutId(Slot.Progress).padding(horizontal = SidePadding)) { FrostedProgress(model, callbacks) }
                if (style.showVolumeSlider) {
                    Box(Modifier.layoutId(Slot.Volume).padding(horizontal = SidePadding)) { AppleVolumeRow() }
                }
                Box(Modifier.layoutId(Slot.Bottom).padding(horizontal = SidePadding)) { FrostedBottomRow(model, callbacks) }
            },
        ) { measurables, constraints ->
            val width = constraints.maxWidth
            val height = constraints.maxHeight
            fun at(fraction: Float) = (height * fraction).roundToInt()
            val row = Constraints(minWidth = width, maxWidth = width, minHeight = 0, maxHeight = height)
            val byId = measurables.associateBy { it.layoutId as Slot }
            fun measure(slot: Slot): Placeable? = byId[slot]?.measure(row)

            val details = measure(Slot.Details)
            val transport = measure(Slot.Transport)!!
            val modes = measure(Slot.Modes)
            val line = measure(Slot.LyricLine)
            val progress = measure(Slot.Progress)!!
            val volume = measure(Slot.Volume)
            val bottom = measure(Slot.Bottom)!!
            val gap = RowGap.roundToPx()
            val topBar = (statusTop + TopBarHeight).roundToPx()
            val coverTop = if (fullBleed && !lyrics) 0 else topBar
            val coverBottom = if (fullBleed) at(CoverAnchor) else at(CoverAnchor) - CardBreathing.roundToPx()

            var y = 0
            val detailsY = details?.let { max(coverBottom + DetailsMinGap.roundToPx(), at(DetailsAnchor) - it.height / 2) } ?: 0
            if (details != null) y = detailsY + details.height
            val transportY = max(y + gap, at(TransportAnchor) - transport.height / 2)
            y = transportY + transport.height
            val modesY = modes?.let { max(y + gap, at(ModesAnchor) - it.height / 2) } ?: 0
            if (modes != null) y = modesY + modes.height
            val lineHeight = line?.height ?: 0
            val progressY = max(y + gap + lineHeight, at(TimeAnchor) - (TimeRowHeight / 2).roundToPx())
            y = progressY + progress.height
            val volumeY = y + gap
            if (volume != null) y = volumeY + volume.height
            val bottomY = max(y, at(BottomAnchor) - bottom.height / 2)
            val floor = height - (navBottom + BottomBreathing).roundToPx()
            val lift = (bottomY + bottom.height - floor).coerceAtLeast(0)

            val coverHeight = when {
                lyrics -> transportY - lift - gap - coverTop
                fullBleed -> coverBottom
                else -> (width - (CardSide * 2).roundToPx()).coerceAtMost(coverBottom - coverTop)
            }
            val cover = byId.getValue(Slot.Cover).measure(Constraints.fixed(width, coverHeight.coerceAtLeast(0)))
            layout(width, height) {
                cover.place(0, coverTop)
                details?.place(0, detailsY - lift)
                transport.place(0, transportY - lift)
                modes?.place(0, modesY - lift)
                line?.place(0, progressY - lineHeight - lift)
                progress.place(0, progressY - lift)
                volume?.place(0, volumeY - lift)
                bottom.place(0, bottomY - lift)
            }
        }
        PlainTopBar(
            model = model,
            callbacks = callbacks,
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = statusTop)
                .height(TopBarHeight)
                .padding(horizontal = SidePadding - GlyphInset),
        )
    }
}

private enum class Slot { Cover, Details, Transport, Modes, LyricLine, Progress, Volume, Bottom }

@Composable
private fun FrostedDetails(model: SkinModel, callbacks: SkinCallbacks) {
    val style = model.style
    val song = model.song
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        model.at(PlayerActionPosition.TRACK_INFO_START).forEach { action ->
            FrostedActionCircle(action, model, callbacks)
            Spacer(Modifier.width(8.dp))
        }
        var titleOverflowing by remember { mutableStateOf(false) }
        Column(Modifier.weight(1f)) {
            if (style.lyricLinePosition == LyricLinePosition.ABOVE_TITLE) {
                OneLineLyric(model, playerInk.copy(alpha = 0.6f), Modifier.padding(bottom = 4.dp))
            }
            val titleSize = plainTitleSize(style.titleSize)
            MarqueeText(
                text = song.title,
                style = MaterialTheme.typography.titleLarge.copy(
                    fontSize = titleSize,
                    lineHeight = titleSize * 1.18f,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = (-0.3).sp,
                ),
                color = playerInk.copy(alpha = 0.92f),
                enabled = style.marqueeTitle,
                onOverflowChange = { titleOverflowing = it },
            )
            Spacer(Modifier.height(2.dp))
            MarqueeText(
                text = song.artist,
                modifier = Modifier.playerArtistLink(song.artist),
                style = MaterialTheme.typography.titleMedium.copy(fontSize = 19.sp, lineHeight = 23.sp, fontWeight = FontWeight.Medium),
                color = playerInk.copy(alpha = 0.55f),
                enabled = style.marqueeTitle,
                startDelayMillis = if (titleOverflowing) 3_000L else 0L,
            )
            if (style.qualityBadge != QualityBadgeStyle.HIDDEN && style.qualityBadgePosition == QualityBadgePosition.TRACK_INFO) {
                QualityTag(model.audioQuality, style, QualityBadgePosition.TRACK_INFO, Modifier.padding(top = 6.dp), alignment = Alignment.CenterStart)
            }
        }
        val trailing = model.at(PlayerActionPosition.TRACK_INFO)
        val route = model.outputRoute.placedAt(style, OutputDevicePosition.TRACK_INFO)
        val overflow = model.overflowPosition == PlayerOverflowPosition.TRACK_INFO
        if (trailing.isNotEmpty() || route != null || overflow) {
            Spacer(Modifier.width(12.dp))
            Row(
                Modifier.offset(x = CircleInset),
                horizontalArrangement = Arrangement.spacedBy(CircleVisualGap - CircleInset * 2),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                trailing.forEach { action -> FrostedActionCircle(action, model, callbacks) }
                route?.let { edge ->
                    OutputDevice(edge, style.resolvedOutputDeviceLook, iconButton = { open ->
                        FrostedCircle(edge.icon(), "Audio output: ${edge.name}", open)
                    })
                }
                if (overflow) FrostedCircle(Icons.Rounded.MoreHoriz, "Song options", callbacks.onOpenSongOptions)
            }
        }
    }
}

@Composable
private fun FrostedTransport(model: SkinModel, callbacks: SkinCallbacks) {
    val state = model.state
    val style = model.style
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
        arrangement = Arrangement.spacedBy(TransportGap, Alignment.CenterHorizontally),
    )
}

@Composable
private fun FrostedProgress(model: SkinModel, callbacks: SkinCallbacks) {
    val state = model.state
    val style = model.style
    val centerLabel: @Composable () -> Unit = {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            if (style.qualityBadge != QualityBadgeStyle.HIDDEN && style.qualityBadgePosition == QualityBadgePosition.UNDER_PROGRESS) {
                if (style.resolvedQualityBadgeLook(QualityBadgePosition.UNDER_PROGRESS) == QualityBadgeLook.TEXT) {
                    FrostedQualityLabel(model.audioQuality?.label(style.qualityBadge))
                } else {
                    QualityTag(model.audioQuality, style, QualityBadgePosition.UNDER_PROGRESS)
                }
            }
            PlainOutputDevice(model, OutputDevicePosition.UNDER_PROGRESS, disc = false)
        }
    }
    if (model.progressBarStyle == ProgressBarStyle.SLIM) {
        FrostedScrubber(
            positionMs = state.positionMs,
            durationMs = state.durationMs,
            remainingTime = style.remainingTime,
            microTransitions = style.microTransitions,
            onSeekFraction = callbacks.onSeekFraction,
            centerLabel = centerLabel,
        )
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
            centerLabel = centerLabel,
        )
    }
}

@Composable
private fun FrostedQualityLabel(text: String?) {
    if (text == null) return
    val ink = playerInk.copy(alpha = 0.55f)
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(ReferenceIcons.LosslessWave, contentDescription = null, tint = ink, modifier = Modifier.size(15.dp))
        Spacer(Modifier.width(4.dp))
        Text(
            text = text,
            style = MaterialTheme.typography.labelMedium.copy(fontSize = 12.sp, fontWeight = FontWeight.Medium),
            color = ink,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun FrostedBottomRow(model: SkinModel, callbacks: SkinCallbacks) {
    val style = model.style
    val actions = remember(model.actions) { model.at(PlayerActionPosition.BOTTOM).sortedBy(::bottomRank) }
    val routeLeft = model.outputRoute.placedAt(style, OutputDevicePosition.BOTTOM_LEFT)
    val routeRight = model.outputRoute.placedAt(style, OutputDevicePosition.BOTTOM)
        ?: model.outputRoute.placedAt(style, OutputDevicePosition.BOTTOM_RIGHT)
    val overflow = model.overflowPosition == PlayerOverflowPosition.BOTTOM || model.overflowFallbackInBottom
    val badge = style.qualityBadge != QualityBadgeStyle.HIDDEN && style.qualityBadgePosition == QualityBadgePosition.BOTTOM
    val look = style.resolvedOutputDeviceLook
    val iconLook = look == OutputDeviceLook.MATCH_BUTTONS || look == OutputDeviceLook.ICON
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        Row(Modifier.fillMaxWidth().height(BottomRowHeight), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                routeLeft?.let { edge ->
                    Box(Modifier.offset(x = if (iconLook) -GlyphInset else -OutputTextInset)) {
                        OutputDevice(
                            route = edge,
                            look = look,
                            iconButton = { open -> BottomGlyph(edge.icon(), "Audio output: ${edge.name}", open) },
                            large = true,
                        )
                    }
                }
            }
            Row(
                Modifier.offset(x = GlyphInset),
                horizontalArrangement = Arrangement.spacedBy(BottomActionGap),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                routeRight?.let { edge ->
                    OutputDevice(edge, look, iconButton = { open -> BottomGlyph(edge.icon(), "Audio output: ${edge.name}", open) })
                }
                actions.forEach { action -> PlainBottomAction(action, model, callbacks, highlightFill = false) }
                if (overflow) BottomGlyph(Icons.Rounded.MoreHoriz, "Song options", callbacks.onOpenSongOptions)
            }
        }
        if (badge) QualityTag(model.audioQuality, style, QualityBadgePosition.BOTTOM, Modifier.padding(top = 2.dp))
    }
}

private fun bottomRank(action: PlayerCustomAction): Int = when (action) {
    PlayerCustomAction.LYRICS -> 0
    PlayerCustomAction.COMMENTS -> 1
    PlayerCustomAction.QUEUE -> 2
    else -> 3
}

@Composable
private fun FrostedActionCircle(action: PlayerCustomAction, model: SkinModel, callbacks: SkinCallbacks) {
    val active = action.isActive(model.state, model.showLyrics)
    FrostedCircle(
        icon = action.plainIcon(model.state, active),
        contentDescription = action.displayLabel(model.state, model.showLyrics),
        onClick = { callbacks.onAction(action) },
        onLongClick = callbacks.longPressOf(action),
        active = active || (action == PlayerCustomAction.LIKE && model.state.suggestionAdd?.added == true),
        enabled = action != PlayerCustomAction.LYRICS || model.lyricsAvailable || model.showLyrics,
    )
}

@Composable
private fun FrostedCircle(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    active: Boolean = false,
    enabled: Boolean = true,
    onLongClick: (() -> Unit)? = null,
) {
    val haptic = LocalHapticController.current
    val motion = InamiMotion.current
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val disc by animateColorAsState(
        if (active) playerInk.copy(alpha = 0.82f) else playerInk.copy(alpha = 0.14f),
        motion.effects(),
        label = "frostedCircleDisc",
    )
    val glyph by animateColorAsState(
        (if (active) playerPaper else playerInk).copy(alpha = if (enabled) 1f else 0.3f),
        motion.effects(),
        label = "frostedCircleGlyph",
    )
    val scale by animateFloatAsState(if (pressed) 0.88f else 1f, motion.fastSpatial(), label = "frostedCirclePress")
    Box(
        Modifier
            .size(CircleTouch)
            .combinedClickable(
                interactionSource = interaction,
                indication = null,
                enabled = enabled,
                onLongClick = onLongClick,
            ) {
                haptic.quickClick()
                onClick()
            }
            .semantics { this.contentDescription = contentDescription },
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier
                .size(CircleSize)
                .graphicsLayer {
                    scaleX = scale
                    scaleY = scale
                }
                .clip(CircleShape)
                .background(disc),
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, contentDescription = null, tint = glyph, modifier = Modifier.size(19.dp))
        }
    }
}

@Composable
private fun FrostedScrubber(
    positionMs: Long,
    durationMs: Long,
    remainingTime: Boolean,
    microTransitions: Boolean,
    onSeekFraction: (Float) -> Unit,
    centerLabel: @Composable () -> Unit,
) {
    var scrub by remember { mutableStateOf<Float?>(null) }
    ReportScrub(scrub)
    val livePositionMs = livePlaybackPositionMs(positionMs)
    val shown = scrub ?: playbackFraction(livePositionMs, durationMs)
    val shownMs = if (scrub != null && durationMs > 0L) (durationMs * shown).toLong() else livePositionMs
    val timeStyle = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp, fontWeight = FontWeight.Medium, fontFeatureSettings = "tnum")
    val timeColor = playerInk.copy(alpha = 0.55f)
    Column(Modifier.fillMaxWidth()) {
        Box(Modifier.fillMaxWidth().heightIn(min = TimeRowHeight), contentAlignment = Alignment.Center) {
            ProgressTimeText(
                text = paddedTime(shownMs),
                style = timeStyle,
                color = timeColor,
                animate = microTransitions,
                modifier = Modifier.align(Alignment.CenterStart),
            )
            Box(Modifier.padding(horizontal = 56.dp), contentAlignment = Alignment.Center) { centerLabel() }
            ProgressTimeText(
                text = if (remainingTime) "-" + paddedTime((durationMs - shownMs).coerceAtLeast(0L)) else paddedTime(durationMs),
                style = timeStyle,
                color = timeColor,
                animate = microTransitions,
                modifier = Modifier.align(Alignment.CenterEnd),
            )
        }
        FrostedSeekTrack(
            value = shown,
            enabled = durationMs > 0L,
            onValueChange = { scrub = it },
            onValueChangeFinished = {
                scrub?.let(onSeekFraction)
                scrub = null
            },
        )
    }
}

private fun paddedTime(ms: Long): String {
    val total = (ms / 1000L).coerceAtLeast(0L)
    val hours = total / 3600
    val minutes = (total % 3600) / 60
    val seconds = total % 60
    return if (hours > 0) "%d:%02d:%02d".format(hours, minutes, seconds) else "%02d:%02d".format(minutes, seconds)
}

@Composable
private fun FrostedSeekTrack(
    value: Float,
    enabled: Boolean,
    onValueChange: (Float) -> Unit,
    onValueChangeFinished: () -> Unit,
) {
    var dragging by remember { mutableStateOf(false) }
    val motion = InamiMotion.current
    val thumbWidth by animateDpAsState(if (dragging) 8.dp else ThumbWidth, motion.fastSpatial(), label = "frostedThumbWidth")
    val thumbHeight by animateDpAsState(if (dragging) 19.dp else ThumbHeight, motion.fastSpatial(), label = "frostedThumbHeight")
    val change by rememberUpdatedState(onValueChange)
    val finished by rememberUpdatedState(onValueChangeFinished)
    val played = playerInk.copy(alpha = if (enabled) 0.75f else 0.3f)
    val rest = playerInk.copy(alpha = 0.2f)
    val thumb = playerInk.copy(alpha = if (enabled) 0.85f else 0.3f)
    Box(
        Modifier
            .fillMaxWidth()
            .height(SeekTouchHeight)
            .semantics {
                contentDescription = "Seek"
                progressBarRangeInfo = ProgressBarRangeInfo(value.coerceIn(0f, 1f), 0f..1f)
                if (enabled) {
                    setProgress { target ->
                        change(target.coerceIn(0f, 1f))
                        finished()
                        true
                    }
                }
            }
            .then(
                if (!enabled) {
                    Modifier
                } else {
                    Modifier.pointerInput(Unit) {
                        awaitEachGesture {
                            val down = awaitFirstDown(requireUnconsumed = false)
                            dragging = true
                            change((down.position.x / size.width).coerceIn(0f, 1f))
                            while (true) {
                                val event = awaitPointerEvent()
                                val pointer = event.changes.firstOrNull { it.id == down.id } ?: break
                                if (!pointer.pressed) {
                                    pointer.consume()
                                    break
                                }
                                if (pointer.positionChanged()) {
                                    change((pointer.position.x / size.width).coerceIn(0f, 1f))
                                    pointer.consume()
                                }
                            }
                            dragging = false
                            finished()
                        }
                    }
                },
            ),
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val track = TrackHeight.toPx()
            val centre = TrackCenterFromTop.toPx()
            val top = centre - track / 2f
            val radius = CornerRadius(track / 2f)
            val tw = thumbWidth.toPx()
            val th = thumbHeight.toPx()
            val clearance = ThumbClearance.toPx()
            val x = (size.width * value.coerceIn(0f, 1f)).coerceIn(tw / 2f, size.width - tw / 2f)
            val playedEnd = x - tw / 2f - clearance
            if (playedEnd > track) drawRoundRect(played, Offset(0f, top), Size(playedEnd, track), radius)
            val restStart = x + tw / 2f + clearance
            if (size.width - restStart > track) drawRoundRect(rest, Offset(restStart, top), Size(size.width - restStart, track), radius)
            drawRoundRect(thumb, Offset(x - tw / 2f, centre - th / 2f), Size(tw, th), CornerRadius(tw / 2f))
        }
    }
}

// Share of the full screen height each row is centred on, measured on the reference (393 x 852 dp).
private const val CoverAnchor = 0.50f
private const val DetailsAnchor = 0.556f
private const val TransportAnchor = 0.698f
private const val ModesAnchor = 0.807f
private const val TimeAnchor = 0.860f
private const val BottomAnchor = 0.939f

private val SidePadding = 22.dp
private val CoverMax = 520.dp
private val CardSide = 16.dp
private val CardBreathing = 12.dp
private val HeroUnderTitle = 24.dp
private val TopBarHeight = 48.dp
private val DetailsMinGap = 8.dp
private val RowGap = 4.dp
private val BottomBreathing = 2.dp
private val CircleSize = 35.dp
private val CircleTouch = 48.dp
private val CircleInset = (CircleTouch - CircleSize) / 2
private val CircleVisualGap = 8.dp
private val TransportGap = 40.dp
private val GlyphInset = 9.dp
private val OutputTextInset = 6.dp
private val BottomRowHeight = 44.dp
private val BottomActionGap = 4.dp
private val TimeRowHeight = 16.dp
private val SeekTouchHeight = 36.dp
private val TrackCenterFromTop = 14.dp
private val TrackHeight = 3.dp
private val ThumbWidth = 6.dp
private val ThumbHeight = 13.dp
private val ThumbClearance = 2.5.dp
