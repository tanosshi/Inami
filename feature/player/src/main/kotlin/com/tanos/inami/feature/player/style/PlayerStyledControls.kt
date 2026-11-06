package com.tanos.inami.feature.player.style

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.model.PlayButtonStyle
import com.tanos.inami.model.PlayerControlStyle
import com.tanos.inami.model.PlayerStyle
import com.tanos.inami.model.TransportIconStyle

@Composable
internal fun StyledTransportControls(
    style: PlayerStyle,
    isPlaying: Boolean,
    isBuffering: Boolean,
    hasNext: Boolean,
    hasPrevious: Boolean,
    onPlayPause: () -> Unit,
    onSkipNext: () -> Unit,
    onSkipPrevious: () -> Unit,
    playButtonCornerRadiusDp: Int,
    playButtonWide: Boolean,
    playButtonAnimateRadius: Boolean,
    playButtonPlayingRadiusDp: Int,
    modifier: Modifier = Modifier,
    startActionContent: (@Composable () -> Unit)? = null,
    endActionContent: (@Composable () -> Unit)? = null,
) {
    val playbackEnabled = com.tanos.inami.app.LocalBackendUiPolicy.current.playback
    val haptic = LocalHapticController.current
    val seek = style.transportIcons == TransportIconStyle.SEEK
    val previous: @Composable () -> Unit = {
        TransportSkipButton(style.controlStyle, forward = false, seek = seek, enabled = playbackEnabled && hasPrevious) {
            haptic.raindropSplashClean()
            onSkipPrevious()
        }
    }
    val next: @Composable () -> Unit = {
        TransportSkipButton(style.controlStyle, forward = true, seek = seek, enabled = playbackEnabled && hasNext) {
            haptic.raindropSplashClean()
            onSkipNext()
        }
    }
    val play: @Composable (Modifier) -> Unit = { playModifier ->
        StyledPlayButton(
            style = style,
            isPlaying = isPlaying,
            isBuffering = isBuffering,
            enabled = playbackEnabled,
            cornerRadiusDp = if (playButtonAnimateRadius && isPlaying) playButtonPlayingRadiusDp else playButtonCornerRadiusDp,
            wide = playButtonWide,
            onClick = onPlayPause,
            modifier = playModifier,
        )
    }

    when {
        style.playButtonStyle == PlayButtonStyle.PILL -> Row(
            modifier = modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            startActionContent?.invoke()
            previous()
            play(Modifier.weight(1f))
            next()
            endActionContent?.invoke()
        }
        startActionContent == null && endActionContent == null -> Row(
            modifier = modifier.fillMaxWidth().padding(horizontal = 12.dp),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            previous()
            play(Modifier)
            next()
        }
        else -> Row(
            modifier = modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.size(SideSlotSize), contentAlignment = Alignment.Center) { startActionContent?.invoke() }
            Row(
                modifier = Modifier.weight(1f),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                previous()
                play(Modifier)
                next()
            }
            Box(Modifier.size(SideSlotSize), contentAlignment = Alignment.Center) { endActionContent?.invoke() }
        }
    }
}

@Composable
private fun TransportSkipButton(
    controlStyle: PlayerControlStyle,
    forward: Boolean,
    seek: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    val label = if (forward) "Next" else "Previous"
    val glyph: @Composable (Dp) -> Unit = { size ->
        if (seek) {
            SeekGlyph(forward = forward, modifier = Modifier.size(size), color = LocalContentColor.current)
        } else {
            Icon(
                if (forward) Icons.Filled.SkipNext else Icons.Filled.SkipPrevious,
                contentDescription = null,
                modifier = Modifier.size(size),
            )
        }
    }
    when (controlStyle) {
        PlayerControlStyle.MATERIAL -> FilledTonalIconButton(
            onClick = onClick,
            enabled = enabled,
            shapes = IconButtonDefaults.shapes(),
            modifier = Modifier.size(56.dp).semantics { contentDescription = label },
        ) {
            glyph(30.dp)
        }
        PlayerControlStyle.GLASS -> PressScaleBox(
            onClick = onClick,
            enabled = enabled,
            label = label,
            modifier = Modifier.size(GlassSkipSize).glass(CircleShape),
        ) {
            glyph(if (seek) 30.dp else 26.dp)
        }
        PlayerControlStyle.PLAIN -> PressScaleBox(
            onClick = onClick,
            enabled = enabled,
            label = label,
            pressedScale = 0.82f,
            modifier = Modifier.size(PlainSkipSize).clip(CircleShape),
        ) {
            glyph(if (seek) 50.dp else 40.dp)
        }
    }
}

@Composable
private fun StyledPlayButton(
    style: PlayerStyle,
    isPlaying: Boolean,
    isBuffering: Boolean,
    enabled: Boolean,
    cornerRadiusDp: Int,
    wide: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val label = if (isPlaying) "Pause" else "Play"
    val motion = InamiMotion.current
    val glyph: @Composable (Dp) -> Unit = { size ->
        if (isBuffering) {
            LoadingIndicator(modifier = Modifier.size(size), color = LocalContentColor.current)
        } else {
            PlayPauseGlyph(isPlaying = isPlaying, modifier = Modifier.size(size))
        }
    }
    val tint = LocalPlayerTint.current
    val scheme = MaterialTheme.colorScheme
    when (style.playButtonStyle) {
        PlayButtonStyle.SHAPE -> {
            val interaction = remember { MutableInteractionSource() }
            val pressed by interaction.collectIsPressedAsState()
            val resting = (cornerRadiusDp.coerceIn(0, 36) / 36f) * (PlayButtonSize.value / 2f)
            val radius by animateFloatAsState(
                targetValue = if (pressed) resting * 0.55f else resting,
                animationSpec = motion.fastSpatial(),
                label = "styledPlayRadius",
            )
            FilledIconButton(
                onClick = onClick,
                enabled = enabled,
                interactionSource = interaction,
                shape = RoundedCornerShape(radius.coerceAtLeast(0f).dp),
                modifier = modifier
                    .height(PlayButtonSize)
                    .width(if (wide) PlayButtonSize * 1.7f else PlayButtonSize),
            ) {
                glyph(34.dp)
            }
        }
        PlayButtonStyle.PILL -> PressScaleBox(
            onClick = onClick,
            enabled = enabled,
            label = label,
            pressedScale = 0.95f,
            modifier = modifier.height(PillHeight).filledContainer(style.controlStyle, CircleShape, tint),
        ) {
            CompositionLocalProvider(LocalContentColor provides filledContent(style.controlStyle)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
                    glyph(22.dp)
                    Spacer(Modifier.width(12.dp))
                    AnimatedContent(
                        targetState = label,
                        transitionSpec = { fadeIn(motion.fastEffects()) togetherWith fadeOut(motion.fastEffects()) },
                        label = "playPillLabel",
                    ) { text ->
                        Text(text, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }
        PlayButtonStyle.CIRCLE -> PressScaleBox(
            onClick = onClick,
            enabled = enabled,
            label = label,
            modifier = modifier.size(CircleSize).filledContainer(style.controlStyle, CircleShape, tint),
        ) {
            CompositionLocalProvider(LocalContentColor provides filledContent(style.controlStyle)) { glyph(34.dp) }
        }
        PlayButtonStyle.GLYPH -> PressScaleBox(
            onClick = onClick,
            enabled = enabled,
            label = label,
            pressedScale = 0.8f,
            modifier = modifier.size(GlyphSize).clip(CircleShape),
        ) {
            CompositionLocalProvider(LocalContentColor provides scheme.onSurface) { glyph(GlyphIconSize) }
        }
    }
}

@Composable
private fun Modifier.filledContainer(controlStyle: PlayerControlStyle, shape: androidx.compose.ui.graphics.Shape, tint: PlayerTint): Modifier =
    when (controlStyle) {
        PlayerControlStyle.GLASS -> {
            val warm = if (tint.glass != Color.Unspecified && tint.accent != Color.Unspecified) {
                lerp(tint.glass, tint.accent, 0.45f)
            } else {
                Color.Unspecified
            }
            glass(shape, tint = warm)
        }
        PlayerControlStyle.MATERIAL -> clip(shape).background(MaterialTheme.colorScheme.primaryContainer, shape)
        PlayerControlStyle.PLAIN -> clip(shape).background(MaterialTheme.colorScheme.onSurface, shape)
    }

@Composable
private fun filledContent(controlStyle: PlayerControlStyle): Color = when (controlStyle) {
    PlayerControlStyle.GLASS -> MaterialTheme.colorScheme.onSurface
    PlayerControlStyle.MATERIAL -> MaterialTheme.colorScheme.onPrimaryContainer
    PlayerControlStyle.PLAIN -> MaterialTheme.colorScheme.surface
}

@Composable
internal fun PressScaleBox(
    onClick: () -> Unit,
    enabled: Boolean,
    label: String,
    modifier: Modifier = Modifier,
    pressedScale: Float = 0.9f,
    content: @Composable () -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) pressedScale else 1f,
        animationSpec = InamiMotion.current.fastSpatial(),
        label = "pressScale",
    )
    val tint = LocalContentColor.current.copy(alpha = if (enabled) 1f else 0.38f)
    Box(
        modifier = modifier
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clickable(
                interactionSource = interaction,
                indication = LocalIndication.current,
                enabled = enabled,
                role = Role.Button,
                onClick = onClick,
            )
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) {
        CompositionLocalProvider(LocalContentColor provides tint, content = content)
    }
}

@Composable
internal fun StyledIconButton(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    disc: Boolean = false,
    emphasized: Boolean = false,
) {
    when (LocalPlayerStyle.current.controlStyle) {
        PlayerControlStyle.GLASS -> PressScaleBox(
            onClick = onClick,
            enabled = true,
            label = contentDescription,
            modifier = modifier
                .padding(4.dp)
                .size(44.dp)
                .then(if (emphasized) Modifier.accentDisc(CircleShape) else Modifier.glass(CircleShape)),
        ) {
            Icon(icon, contentDescription = null, modifier = Modifier.size(22.dp))
        }
        PlayerControlStyle.PLAIN -> PressScaleBox(
            onClick = onClick,
            enabled = true,
            label = contentDescription,
            pressedScale = 0.85f,
            modifier = modifier
                .padding(4.dp)
                .size(if (disc) 34.dp else 44.dp)
                .then(if (disc) Modifier.softDisc(CircleShape) else Modifier.clip(CircleShape)),
        ) {
            Icon(icon, contentDescription = null, modifier = Modifier.size(if (disc) 20.dp else 26.dp))
        }
        PlayerControlStyle.MATERIAL -> IconButton(onClick = onClick, shapes = IconButtonDefaults.shapes(), modifier = modifier) {
            Icon(icon, contentDescription = contentDescription)
        }
    }
}

@Composable
internal fun <T> SplitRow(
    items: List<T>,
    item: @Composable RowScope.(T) -> Unit,
    modifier: Modifier = Modifier,
    center: (@Composable RowScope.() -> Unit)? = null,
    arrangement: Arrangement.Horizontal = Arrangement.SpaceEvenly,
    start: (@Composable RowScope.() -> Unit)? = null,
    end: (@Composable RowScope.() -> Unit)? = null,
) {
    val half = (items.size + 1) / 2
    val middle: @Composable () -> Unit = {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = arrangement, verticalAlignment = Alignment.CenterVertically) {
            items.take(half).forEach { item(it) }
            center?.invoke(this)
            items.drop(half).forEach { item(it) }
        }
    }
    if (start == null && end == null) {
        Box(modifier.fillMaxWidth()) { middle() }
        return
    }
    // The ends sit at the row's edges at their own width; the middle stays centred between equal side gutters.
    Layout(
        contents = listOf(
            { Row(verticalAlignment = Alignment.CenterVertically) { start?.invoke(this) } },
            middle,
            { Row(verticalAlignment = Alignment.CenterVertically) { end?.invoke(this) } },
        ),
        modifier = modifier.fillMaxWidth(),
    ) { (startMeasurables, middleMeasurables, endMeasurables), constraints ->
        val width = constraints.maxWidth
        val side = constraints.copy(minWidth = 0, maxWidth = width / 2)
        val startPlaceable = startMeasurables.firstOrNull()?.measure(side)
        val endPlaceable = endMeasurables.firstOrNull()?.measure(side)
        val gutter = maxOf(startPlaceable?.width ?: 0, endPlaceable?.width ?: 0)
        val middleWidth = (width - gutter * 2).coerceAtLeast(0)
        val middlePlaceable = middleMeasurables.firstOrNull()?.measure(constraints.copy(minWidth = middleWidth, maxWidth = middleWidth))
        val height = maxOf(startPlaceable?.height ?: 0, endPlaceable?.height ?: 0, middlePlaceable?.height ?: 0)
        layout(width, height) {
            startPlaceable?.place(0, (height - startPlaceable.height) / 2)
            middlePlaceable?.place(gutter, (height - middlePlaceable.height) / 2)
            endPlaceable?.place(width - endPlaceable.width, (height - endPlaceable.height) / 2)
        }
    }
}

private val SideSlotSize = 48.dp
private val PlayButtonSize = 72.dp
private val PillHeight = 64.dp
private val CircleSize = 76.dp
private val GlyphSize = 88.dp
private val GlyphIconSize = 60.dp
private val GlassSkipSize = 64.dp
private val PlainSkipSize = 72.dp
