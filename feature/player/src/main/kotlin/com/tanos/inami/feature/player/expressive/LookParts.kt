package com.tanos.inami.feature.player.expressive

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MoreHoriz
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.tanos.inami.designsystem.component.ArtworkImage
import com.tanos.inami.designsystem.component.HERO_ARTWORK_REQUEST_PX
import com.tanos.inami.designsystem.component.expandedPlayerArtwork
import com.tanos.inami.designsystem.theme.cardCorner
import com.tanos.inami.feature.player.LocalPlaybackWaveform
import com.tanos.inami.feature.player.OneLineLyric
import com.tanos.inami.feature.player.PlaybackProgressBar
import com.tanos.inami.feature.player.WavyProgressMetrics
import com.tanos.inami.feature.player.PlayerActionButton
import com.tanos.inami.feature.player.PlayerPreviewTarget
import com.tanos.inami.feature.player.SeekBar
import com.tanos.inami.feature.player.blocksPlayerDrag
import com.tanos.inami.feature.player.picture
import com.tanos.inami.feature.player.reportPlayerRegion
import com.tanos.inami.feature.player.style.placedAt
import com.tanos.inami.feature.player.turnedFrame
import com.tanos.inami.model.LyricLinePosition
import com.tanos.inami.model.OutputDevicePosition
import com.tanos.inami.model.PlayerActionPosition
import com.tanos.inami.model.PlayerCustomAction
import com.tanos.inami.model.PlayerOverflowPosition
import com.tanos.inami.model.QualityBadgePosition
import com.tanos.inami.model.QualityBadgeStyle
import androidx.compose.ui.graphics.GraphicsLayerScope
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.graphicsLayer

/**
 * The song's cover. The one big cover of a layout is [shared], so the mini player's cover flies into it. [reach] is
 * for outlines that leave the corners of the cover free, see [picture].
 */
@Composable
internal fun LookCover(modifier: Modifier, shared: Boolean = true, requestPx: Int = HERO_ARTWORK_REQUEST_PX, reach: (() -> Float)? = null, layer: GraphicsLayerScope.() -> Unit) {
    val look = LocalLook.current
    val song = look.song
    ArtworkImage(
        model = song.artworkUri,
        contentDescription = "Album art for ${song.title}",
        shape = RectangleShape,
        crossfade = false,
        retainPreviousCover = true,
        coverOwner = song.id,
        requestSizePx = requestPx,
        pictureModifier = look.model.coverTurn.picture(reach),
        modifier = modifier
            .reportPlayerRegion(PlayerPreviewTarget.COVER)
            .then(if (shared) Modifier.expandedPlayerArtwork() else Modifier)
            .graphicsLayer {
                layer()
                shape = look.model.coverTurn.turnedFrame(shape, reach?.invoke())
            },
    )
}

@Composable
internal fun LookSurface(colors: LookPair, corner: Dp, modifier: Modifier = Modifier, content: @Composable BoxScope.() -> Unit) {
    Box(modifier.clip(RoundedCornerShape(corner)).background(colors.container), contentAlignment = Alignment.Center) {
        CompositionLocalProvider(LocalContentColor provides colors.ink) { content() }
    }
}

/** A cover beside the title, for layouts whose big picture is something else. */
@Composable
internal fun CoverAndTitle(size: Dp, corner: Dp, step: TitleStep, showActions: Boolean = true) {
    val look = LocalLook.current
    val clipped = RoundedCornerShape(cardCorner(corner))
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
        val cover: @Composable () -> Unit = {
            LookCover(Modifier.size(size)) {
                shape = clipped
                clip = true
            }
        }
        if (!look.style.mirrored) cover()
        LookDetails(step, Modifier.weight(1f), showActions = showActions)
        if (look.style.mirrored) cover()
    }
}

@Composable
internal fun LyricLine(position: LyricLinePosition, modifier: Modifier = Modifier) {
    val model = LocalLook.current.model
    if (!model.showOneLineLyric || model.showLyrics || model.style.lyricLinePosition != position) return
    OneLineLyric(model, LocalContentColor.current, modifier.reportPlayerRegion(PlayerPreviewTarget.LYRIC).padding(bottom = 6.dp))
}

/** Title and artist, with the buttons placed beside the title. */
@Composable
internal fun LookDetails(
    step: TitleStep,
    modifier: Modifier = Modifier,
    actionSize: Dp = 56.dp,
    showActions: Boolean = true,
) {
    val look = LocalLook.current
    val model = look.model
    Row(
        modifier.fillMaxWidth().reportPlayerRegion(PlayerPreviewTarget.DETAILS),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (showActions) look.at(PlayerActionPosition.TRACK_INFO_START).forEach { TitleAction(it, actionSize) }
        Column(
            Modifier.weight(1f),
            horizontalAlignment = if (model.centerTrackInfo) Alignment.CenterHorizontally else Alignment.Start,
        ) {
            LyricLine(LyricLinePosition.ABOVE_TITLE)
            LookTitle(look.song, model.style, step, centered = model.centerTrackInfo)
            LookArtist(look.song, Modifier.padding(top = 2.dp))
            look.slots.qualityBadge(QualityBadgePosition.TRACK_INFO)
        }
        TrailingExtras()
        if (showActions) look.at(PlayerActionPosition.TRACK_INFO).forEach { TitleAction(it, actionSize) }
    }
}

/** The output device and song menu, where those are set to stand beside the title. */
@Composable
internal fun TrailingExtras() {
    val look = LocalLook.current
    if (look.model.outputRoute.placedAt(look.model.style, OutputDevicePosition.TRACK_INFO) != null) {
        look.slots.outputDevice(OutputDevicePosition.TRACK_INFO)
    }
    if (look.model.overflowPosition == PlayerOverflowPosition.TRACK_INFO) MoreButton(Modifier.size(MinTouch))
}

@Composable
internal fun TitleAction(action: PlayerCustomAction, size: Dp) {
    val colors = LocalLookColors.current
    val first = LocalLook.current.besideTitle.firstOrNull() == action
    LookAction(action, Modifier.size(size), colors = if (first) colors.highlight else colors.tile)
}

@Composable
internal fun MoreButton(modifier: Modifier, startCorner: Dp = 16.dp, endCorner: Dp = 16.dp) {
    val open = LocalLook.current.callbacks.onOpenSongOptions
    val start = cardCorner(startCorner)
    val end = cardCorner(endCorner)
    LookButton(onClick = open, label = "Song options", colors = LocalLookColors.current.tile, corners = { ButtonCorners(start, end) }, modifier = modifier) {
        Icon(Icons.Filled.MoreHoriz, contentDescription = null)
    }
}

/** The seek bar in the listener's own style, with both times. */
@Composable
internal fun LookProgress(modifier: Modifier = Modifier) {
    val look = LocalLook.current
    val model = look.model
    Column(modifier.reportPlayerRegion(PlayerPreviewTarget.PROGRESS)) {
        LyricLine(LyricLinePosition.ABOVE_PROGRESS)
        SeekBar(
            positionMs = look.state.positionMs,
            durationMs = look.state.durationMs,
            onSeekFraction = look.callbacks.onSeekFraction,
            style = model.progressBarStyle,
            stateStyles = model.progressBarStateStyles,
            isPlaying = look.state.isPlaying,
            fluid = model.fluidProgress,
            waveform = LocalPlaybackWaveform.current,
            remainingTime = model.style.remainingTime,
            microTransitions = model.style.microTransitions,
            centerContent = { UnderProgress() },
        )
    }
}

/** The seek bar alone, for layouts that write the time somewhere else. */
@Composable
internal fun LookBar(
    modifier: Modifier = Modifier,
    canvasHeight: Dp = 36.dp,
    wavyMetrics: WavyProgressMetrics = WavyProgressMetrics.Default,
) {
    val look = LocalLook.current
    val seek = look.seek
    PlaybackProgressBar(
        progress = seek.held ?: seek.liveFraction,
        onProgressChange = seek::hold,
        onProgressChangeFinished = {
            seek.hold(it)
            seek.release()
        },
        style = look.model.progressBarStyle,
        stateStyles = look.model.progressBarStateStyles,
        isPlaying = look.state.isPlaying,
        fluid = look.model.fluidProgress,
        isScrubbing = seek.dragging,
        microTransitions = look.model.style.microTransitions,
        activeColor = MaterialTheme.colorScheme.primary,
        inactiveColor = MaterialTheme.colorScheme.surfaceVariant,
        canvasHeight = canvasHeight,
        wavyMetrics = wavyMetrics,
        modifier = modifier.blocksPlayerDrag(),
    )
}

@Composable
internal fun UnderProgress() {
    val look = LocalLook.current
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        look.slots.qualityBadge(QualityBadgePosition.UNDER_PROGRESS)
        look.slots.outputDevice(OutputDevicePosition.UNDER_PROGRESS)
    }
}

/** True when anything is set to [UnderProgress]; layouts without a bar give it a line of its own then. */
internal val LookContext.hasUnderProgress: Boolean
    get() = (model.style.qualityBadge != QualityBadgeStyle.HIDDEN && model.style.qualityBadgePosition == QualityBadgePosition.UNDER_PROGRESS) ||
        model.outputRoute.placedAt(model.style, OutputDevicePosition.UNDER_PROGRESS) != null

private val LookContext.moreInRow: Boolean
    get() = model.overflowPosition == PlayerOverflowPosition.BOTTOM || model.overflowFallbackInBottom

/** The bottom row: one connected group, or loose icons when the buttons are set to stand apart. */
@Composable
internal fun LookActions(modifier: Modifier = Modifier, actions: List<PlayerCustomAction> = LocalLook.current.at(PlayerActionPosition.BOTTOM)) {
    val look = LocalLook.current
    val style = look.model.style
    val more = look.moreInRow
    val devices = BottomDevices.filter { look.model.outputRoute.placedAt(style, it) != null }
    val badge = style.qualityBadge != QualityBadgeStyle.HIDDEN && style.qualityBadgePosition == QualityBadgePosition.BOTTOM
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (actions.isNotEmpty() || more) {
            if (style.separatedBottomActions) LooseRow(actions, more) else ConnectedActions(actions, more)
        }
        devices.forEach { position ->
            Box(Modifier.fillMaxWidth().tideInk(), contentAlignment = position.alignment()) { look.slots.outputDevice(position) }
        }
        if (badge) {
            Box(Modifier.fillMaxWidth().tideInk(), contentAlignment = Alignment.Center) { look.slots.qualityBadge(QualityBadgePosition.BOTTOM) }
        }
    }
}

private val BottomDevices = listOf(OutputDevicePosition.BOTTOM_LEFT, OutputDevicePosition.BOTTOM, OutputDevicePosition.BOTTOM_RIGHT)

private fun OutputDevicePosition.alignment(): Alignment = when (this) {
    OutputDevicePosition.BOTTOM_LEFT -> Alignment.CenterStart
    OutputDevicePosition.BOTTOM_RIGHT -> Alignment.CenterEnd
    else -> Alignment.Center
}

@Composable
private fun ConnectedActions(actions: List<PlayerCustomAction>, more: Boolean) {
    val height = LocalLook.current.controlHeight(GroupHeight)
    val outer = height / 2
    val count = actions.size + if (more) 1 else 0
    Row(
        Modifier.fillMaxWidth().reportPlayerRegion(PlayerPreviewTarget.BOTTOM),
        horizontalArrangement = Arrangement.spacedBy(GroupGap),
    ) {
        actions.forEachIndexed { index, action ->
            LookAction(
                action = action,
                startCorner = if (index == 0) outer else GroupInner,
                endCorner = if (index == count - 1) outer else GroupInner,
                modifier = Modifier.weight(1f).height(height),
            )
        }
        if (more) {
            MoreButton(
                Modifier.weight(1f).height(height),
                startCorner = if (actions.isEmpty()) outer else GroupInner,
                endCorner = outer,
            )
        }
    }
}

@Composable
internal fun LooseRow(actions: List<PlayerCustomAction>, more: Boolean = false) {
    val look = LocalLook.current
    val model = look.model
    Row(
        Modifier.fillMaxWidth().tideInk().reportPlayerRegion(PlayerPreviewTarget.BOTTOM),
        horizontalArrangement = Arrangement.SpaceEvenly,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        actions.forEach { action ->
            PlayerActionButton(
                action = action,
                state = look.state,
                lyricsShown = model.showLyrics,
                dimmed = model.isDimmed(action),
                onClick = { look.callbacks.onAction(action) },
                onLongClick = look.callbacks.longPressOf(action),
            )
        }
        if (more) {
            com.tanos.inami.feature.player.style.StyledIconButton(Icons.Filled.MoreHoriz, "Song options", look.callbacks.onOpenSongOptions)
        }
    }
}

private val GroupHeight = 56.dp
private val GroupGap = 2.dp
private val GroupInner = 8.dp
