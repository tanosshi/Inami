package com.tanos.inami.feature.player.expressive

import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import com.tanos.inami.app.LocalBackendUiPolicy
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.designsystem.theme.cardCorner
import com.tanos.inami.feature.player.PlayerPreviewTarget
import com.tanos.inami.feature.player.displayLabel
import com.tanos.inami.feature.player.icon
import com.tanos.inami.feature.player.isActive
import com.tanos.inami.feature.player.rememberSeekBy
import com.tanos.inami.feature.player.reportPlayerRegion
import com.tanos.inami.feature.player.style.PlayPauseGlyph
import com.tanos.inami.feature.player.style.SeekStepMs
import com.tanos.inami.feature.player.style.transportIcon
import com.tanos.inami.model.PlayerActionPosition
import com.tanos.inami.model.PlayerCustomAction
import com.tanos.inami.model.TransportIconStyle

/** Corners of one button, start and end side apart so neighbours can join up. */
internal class ButtonCorners(val start: Dp, val end: Dp = start)

/** A half circle at any height; clamped by the shape itself. */
private val Round = 500.dp

/**
 * The one button all expressive players are made of. [corners] gives the corner for a playing amount of 0..1 and is
 * read while drawing; a press pulls every corner to [PressedCorner].
 */
@Composable
internal fun LookButton(
    onClick: () -> Unit,
    label: String,
    colors: LookPair,
    corners: () -> ButtonCorners,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    active: Boolean? = null,
    onLongClick: (() -> Unit)? = null,
    content: @Composable BoxScope.() -> Unit,
) {
    val motion = InamiMotion.current
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val press = animateFloatAsState(if (pressed) 1f else 0f, motion.fastSpatial(), label = "lookPress")
    val container = animateColorAsState(
        if (enabled) colors.container else colors.container.copy(alpha = colors.container.alpha * DisabledContainer),
        motion.fastEffects(),
        label = "lookContainer",
    )
    val ink by animateColorAsState(
        if (enabled) colors.ink else colors.ink.copy(alpha = DisabledInk),
        motion.fastEffects(),
        label = "lookInk",
    )
    val pressedCorner = cardCorner(PressedCorner)
    Box(
        modifier = modifier
            .graphicsLayer {
                val half = size.minDimension / 2f
                val rest = corners()
                val target = pressedCorner.toPx().coerceAtMost(half)
                fun corner(value: Dp) = lerp(value.toPx().coerceIn(0f, half), target, press.value).coerceIn(0f, half)
                val start = corner(rest.start)
                val end = corner(rest.end)
                shape = RoundedCornerShape(topStart = start, topEnd = end, bottomEnd = end, bottomStart = start)
                clip = true
            }
            .drawBehind { drawRect(container.value) }
            .semantics {
                contentDescription = label
                active?.let { selected = it }
            }
            .combinedClickable(
                interactionSource = interaction,
                indication = LocalIndication.current,
                enabled = enabled,
                role = Role.Button,
                onClick = onClick,
                onLongClick = onLongClick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        CompositionLocalProvider(LocalContentColor provides ink) { content() }
    }
}

/** Corners that differ between playing and paused. For a round button give half its height, so the change stays visible all the way. */
@Composable
internal fun morphCorners(playing: Dp, paused: Dp): () -> ButtonCorners {
    val look = LocalLook.current
    val from = cardCorner(paused)
    val to = cardCorner(playing)
    return { ButtonCorners(androidx.compose.ui.unit.lerp(from, to, look.playing.value).coerceAtLeast(0.dp)) }
}

/** Sizes and shapes of a layout's previous, play and next. */
internal class TransportDesign(
    val height: Dp,
    val sideWeight: Float,
    /** 0 leaves the play button out, for a layout that has it elsewhere. */
    val playWeight: Float,
    val playPlaying: Dp,
    val playPaused: Dp,
    val sidePlaying: Dp = 28.dp,
    val sidePaused: Dp = 28.dp,
    val gap: Dp = 8.dp,
)

@Composable
internal fun LookTransport(
    design: TransportDesign,
    modifier: Modifier = Modifier,
    accent: LookPair = LocalLookColors.current.accent,
    side: LookPair = LocalLookColors.current.side,
) {
    val look = LocalLook.current
    val height = look.controlHeight(design.height)
    val corners = morphCorners(design.sidePlaying, design.sidePaused)
    Row(
        modifier.fillMaxWidth().reportPlayerRegion(PlayerPreviewTarget.CONTROLS),
        horizontalArrangement = Arrangement.spacedBy(design.gap),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        look.at(PlayerActionPosition.TRANSPORT_START).forEach { LookAction(it, Modifier.size(SideActionSize)) }
        SkipButton(false, corners, side, Modifier.weight(design.sideWeight).height(height))
        if (design.playWeight > 0f) {
            PlayButton(
                corners = morphCorners(design.playPlaying, design.playPaused),
                colors = accent,
                modifier = Modifier.weight(design.playWeight).height(height),
                glyph = glyphFor(height),
            )
        }
        SkipButton(true, corners, side, Modifier.weight(design.sideWeight).height(height))
        look.at(PlayerActionPosition.TRANSPORT_END).forEach { LookAction(it, Modifier.size(SideActionSize)) }
    }
}

internal fun glyphFor(height: Dp): Dp = (height * 0.38f).coerceIn(28.dp, 64.dp)

@Composable
internal fun PlayButton(
    corners: () -> ButtonCorners,
    colors: LookPair,
    modifier: Modifier = Modifier,
    glyph: Dp = 40.dp,
) {
    val look = LocalLook.current
    val state = look.state
    LookButton(
        onClick = look.callbacks.onPlayPause,
        label = if (state.isPlaying) "Pause" else "Play",
        colors = colors,
        corners = corners,
        enabled = LocalBackendUiPolicy.current.playback,
        modifier = modifier,
    ) { PlayGlyph(glyph) }
}

@Composable
internal fun PlayGlyph(size: Dp) {
    val state = LocalLook.current.state
    Crossfade(state.isStreamingBuffering, animationSpec = InamiMotion.current.fastEffects(), label = "playOrLoading") { loading ->
        if (loading) {
            LoadingIndicator(Modifier.size(size.coerceAtLeast(MinTouch)), color = LocalContentColor.current)
        } else {
            Box(Modifier.size(size.coerceAtLeast(MinTouch)).clearAndSetSemantics {}, contentAlignment = Alignment.Center) {
                PlayPauseGlyph(state.isPlaying, Modifier.size(size), LocalContentColor.current)
            }
        }
    }
}

@Composable
internal fun SkipButton(
    forward: Boolean,
    corners: () -> ButtonCorners,
    colors: LookPair,
    modifier: Modifier = Modifier,
    glyph: Dp = 32.dp,
) {
    val look = LocalLook.current
    val state = look.state
    val haptic = LocalHapticController.current
    val icons = look.model.style.transportIcons
    val seeks = icons == TransportIconStyle.SEEK_10
    val seekBy = rememberSeekBy(state.positionMs, state.durationMs, look.callbacks.onSeekFraction)
    val possible = when {
        seeks -> state.durationMs > 0L
        forward -> state.hasNext
        else -> state.hasPrevious
    }
    LookButton(
        onClick = {
            haptic.raindropSplashClean()
            when {
                seeks -> seekBy(if (forward) SeekStepMs else -SeekStepMs)
                forward -> look.callbacks.onSkipNext()
                else -> look.callbacks.onSkipPrevious()
            }
        },
        label = when {
            seeks -> if (forward) "Forward 10 seconds" else "Back 10 seconds"
            forward -> "Next"
            else -> "Previous"
        },
        colors = colors,
        corners = corners,
        enabled = LocalBackendUiPolicy.current.playback && possible,
        modifier = modifier,
    ) {
        if (icons == TransportIconStyle.SEEK) {
            com.tanos.inami.feature.player.style.SeekGlyph(forward, Modifier.size(glyph), LocalContentColor.current)
        } else {
            Icon(transportIcon(icons, forward), contentDescription = null, modifier = Modifier.size(glyph))
        }
    }
}

/**
 * Like, queue, shuffle and the others. A switched-on button turns round and takes the selected colour.
 * [startCorner] and [endCorner] are what it rests at, so a row can join its buttons.
 */
@Composable
internal fun LookAction(
    action: PlayerCustomAction,
    modifier: Modifier = Modifier,
    colors: LookPair = LocalLookColors.current.tile,
    startCorner: Dp = 16.dp,
    endCorner: Dp = startCorner,
    glyph: Dp = 24.dp,
) {
    val look = LocalLook.current
    val model = look.model
    val state = look.state
    val active = action.isActive(state, model.showLyrics)
    val enabled = action != PlayerCustomAction.LYRICS || model.lyricsAvailable || model.showLyrics
    val on = animateFloatAsState(if (active) 1f else 0f, InamiMotion.current.fastSpatial(), label = "lookActionOn")
    val start = if (startCorner >= Round) startCorner else cardCorner(startCorner)
    val end = if (endCorner >= Round) endCorner else cardCorner(endCorner)
    LookButton(
        onClick = { look.callbacks.onAction(action) },
        label = action.displayLabel(state, model.showLyrics),
        colors = if (active) LocalLookColors.current.selected else colors,
        corners = {
            ButtonCorners(
                androidx.compose.ui.unit.lerp(start, OnCorner, on.value),
                androidx.compose.ui.unit.lerp(end, OnCorner, on.value),
            )
        },
        enabled = enabled,
        active = active,
        onLongClick = when (action) {
            PlayerCustomAction.LYRICS -> look.callbacks.onLyricsLongPress
            else -> look.callbacks.longPressOf(action)
        },
        modifier = modifier.then(action.region()?.let { Modifier.reportPlayerRegion(it) } ?: Modifier),
    ) {
        Crossfade(action.icon(state), animationSpec = InamiMotion.current.fastEffects(), label = "lookActionIcon") { icon ->
            Icon(icon, contentDescription = null, modifier = Modifier.size(glyph))
        }
    }
}

private fun PlayerCustomAction.region(): PlayerPreviewTarget? = when (this) {
    PlayerCustomAction.COMMENTS -> PlayerPreviewTarget.COMMENT
    PlayerCustomAction.AMBIENCE -> PlayerPreviewTarget.AMBIENT
    PlayerCustomAction.LIKE -> PlayerPreviewTarget.LIKE
    PlayerCustomAction.SHUFFLE -> PlayerPreviewTarget.SHUFFLE
    PlayerCustomAction.REPEAT -> PlayerPreviewTarget.REPEAT
    PlayerCustomAction.QUEUE -> PlayerPreviewTarget.QUEUE
    else -> null
}

internal val SideActionSize = 48.dp
internal val RoundCorner = Round
private val OnCorner = 40.dp
private val PressedCorner = 12.dp
private const val DisabledContainer = 0.5f
private const val DisabledInk = 0.38f
