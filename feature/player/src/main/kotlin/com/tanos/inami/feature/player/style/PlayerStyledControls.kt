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
import androidx.compose.foundation.layout.BoxWithConstraints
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
import androidx.compose.material.icons.filled.Forward10
import androidx.compose.material.icons.filled.Replay10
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
import com.tanos.inami.model.TransportShape
import com.tanos.inami.feature.player.rememberSeekBy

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
    positionMs: Long,
    durationMs: Long,
    onSeekFraction: (Float) -> Unit,
    modifier: Modifier = Modifier,
    startActionContent: (@Composable () -> Unit)? = null,
    endActionContent: (@Composable () -> Unit)? = null,
) {
    val playbackEnabled = com.tanos.inami.app.LocalBackendUiPolicy.current.playback
    val haptic = LocalHapticController.current
    val seekTen = style.transportIcons == TransportIconStyle.SEEK_10
    val seekBy = rememberSeekBy(positionMs, durationMs, onSeekFraction)
    val canSeek = durationMs > 0L
    val playSize = when (style.playButtonStyle) {
        PlayButtonStyle.SHAPE -> PlayButtonSize
        PlayButtonStyle.PILL -> PillHeight
        PlayButtonStyle.CIRCLE -> CircleSize
        PlayButtonStyle.GLYPH -> GlyphSize
    }
    val large = style.transportShape == TransportShape.LARGE
    val skipSize = when {
        large -> if (style.playButtonStyle == PlayButtonStyle.GLYPH) PlayButtonSize else playSize
        style.controlStyle == PlayerControlStyle.MATERIAL -> MaterialSkipSize
        style.controlStyle == PlayerControlStyle.GLASS -> GlassSkipSize
        else -> PlainSkipSize
    }
    val previous: @Composable () -> Unit = {
        TransportSkipButton(
            controlStyle = style.controlStyle,
            icons = style.transportIcons,
            forward = false,
            large = large,
            size = skipSize,
            enabled = playbackEnabled && if (seekTen) canSeek else hasPrevious,
        ) {
            haptic.raindropSplashClean()
            if (seekTen) seekBy(-SeekStepMs) else onSkipPrevious()
        }
    }
    val next: @Composable () -> Unit = {
        TransportSkipButton(
            controlStyle = style.controlStyle,
            icons = style.transportIcons,
            forward = true,
            large = large,
            size = skipSize,
            enabled = playbackEnabled && if (seekTen) canSeek else hasNext,
        ) {
            haptic.raindropSplashClean()
            if (seekTen) seekBy(SeekStepMs) else onSkipNext()
        }
    }
    val play: @Composable (Modifier, Boolean) -> Unit = { playModifier, wide ->
        StyledPlayButton(
            style = style,
            isPlaying = isPlaying,
            isBuffering = isBuffering,
            enabled = playbackEnabled,
            cornerRadiusDp = if (playButtonAnimateRadius && isPlaying) playButtonPlayingRadiusDp else playButtonCornerRadiusDp,
            wide = wide,
            onClick = onPlayPause,
            modifier = playModifier,
        )
    }
    // Previous, play and next with the minimum gap between each; the floor every layout below protects.
    val coreWidth = skipSize * 2 + playSize + TransportGap * 2
    val wideExtra = if (playButtonWide && style.playButtonStyle == PlayButtonStyle.SHAPE) PlayButtonSize * 0.7f else 0.dp

    when {
        style.playButtonStyle == PlayButtonStyle.PILL -> Row(
            modifier = modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            startActionContent?.invoke()
            previous()
            play(Modifier.weight(1f), false)
            next()
            endActionContent?.invoke()
        }
        startActionContent == null && endActionContent == null -> BoxWithConstraints(modifier.fillMaxWidth()) {
            val wide = wideExtra > 0.dp && maxWidth - 24.dp >= coreWidth + wideExtra
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                previous()
                play(Modifier, wide)
                next()
            }
        }
        else -> BoxWithConstraints(modifier.fillMaxWidth()) {
            val sides = listOfNotNull(startActionContent, endActionContent).size
            // Both side slots keep play centred; when that no longer fits, an empty slot costs nothing.
            val balanced = maxWidth >= coreWidth + SideSlotSize * 2
            val reserved = if (balanced) 2 else sides
            val wide = wideExtra > 0.dp && maxWidth >= coreWidth + wideExtra + SideSlotSize * reserved
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (startActionContent != null || balanced) {
                    Box(Modifier.size(SideSlotSize), contentAlignment = Alignment.Center) { startActionContent?.invoke() }
                }
                Row(
                    modifier = Modifier.weight(1f),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    previous()
                    play(Modifier, wide)
                    next()
                }
                if (endActionContent != null || balanced) {
                    Box(Modifier.size(SideSlotSize), contentAlignment = Alignment.Center) { endActionContent?.invoke() }
                }
            }
        }
    }
}

@Composable
private fun TransportSkipButton(
    controlStyle: PlayerControlStyle,
    icons: TransportIconStyle,
    forward: Boolean,
    large: Boolean,
    size: Dp,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    val label = when (icons) {
        TransportIconStyle.SEEK_10 -> if (forward) "Forward 10 seconds" else "Back 10 seconds"
        else -> if (forward) "Next" else "Previous"
    }
    val arrows = icons == TransportIconStyle.SEEK
    val glyph: @Composable (Dp) -> Unit = { glyphSize ->
        if (arrows) {
            SeekGlyph(forward = forward, modifier = Modifier.size(glyphSize), color = LocalContentColor.current)
        } else {
            Icon(transportIcon(icons, forward), contentDescription = null, modifier = Modifier.size(glyphSize))
        }
    }
    when (controlStyle) {
        PlayerControlStyle.MATERIAL -> FilledTonalIconButton(
            onClick = onClick,
            enabled = enabled,
            shapes = IconButtonDefaults.shapes(),
            modifier = Modifier.size(size).semantics { contentDescription = label },
        ) {
            glyph(if (large) LargeSkipGlyph else 30.dp)
        }
        PlayerControlStyle.GLASS -> PressScaleBox(
            onClick = onClick,
            enabled = enabled,
            label = label,
            modifier = Modifier.size(size).glass(CircleShape),
        ) {
            glyph(if (large) LargeSkipGlyph else if (arrows) 30.dp else 26.dp)
        }
        PlayerControlStyle.PLAIN -> PressScaleBox(
            onClick = onClick,
            enabled = enabled,
            label = label,
            pressedScale = if (large) 0.9f else 0.82f,
            modifier = Modifier.size(size).then(if (large) Modifier.softDisc(CircleShape) else Modifier.clip(CircleShape)),
        ) {
            glyph(if (large) LargeSkipGlyph else if (arrows) 50.dp else 40.dp)
        }
    }
}

internal fun transportIcon(icons: TransportIconStyle, forward: Boolean): ImageVector = when (icons) {
    TransportIconStyle.SEEK_10 -> if (forward) Icons.Filled.Forward10 else Icons.Filled.Replay10
    else -> if (forward) Icons.Filled.SkipNext else Icons.Filled.SkipPrevious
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
                // A squeezed pill drops its label before its glyph, so it never clips mid-word.
                BoxWithConstraints(contentAlignment = Alignment.Center) {
                    val showLabel = maxWidth >= PillLabelMinWidth
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
                        glyph(22.dp)
                        if (showLabel) {
                            Spacer(Modifier.width(12.dp))
                            AnimatedContent(
                                targetState = label,
                                transitionSpec = { fadeIn(motion.fastEffects()) togetherWith fadeOut(motion.fastEffects()) },
                                label = "playPillLabel",
                            ) { text ->
                                Text(
                                    text,
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                )
                            }
                        }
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
    // The ends sit at the row's edges at their own width. The middle stays centred between equal gutters when it
    // fits there, slides off-centre when only the free space between the ends fits it, and otherwise takes its own
    // line under the ends, so a long device name or a full action row never overlaps or squeezes a button away.
    Layout(
        contents = listOf(
            { Row(verticalAlignment = Alignment.CenterVertically) { start?.invoke(this) } },
            middle,
            { Row(verticalAlignment = Alignment.CenterVertically) { end?.invoke(this) } },
        ),
        modifier = modifier.fillMaxWidth(),
    ) { (startMeasurables, middleMeasurables, endMeasurables), constraints ->
        val width = constraints.maxWidth
        val gap = SplitRowGap.roundToPx()
        val side = constraints.copy(minWidth = 0, maxWidth = width / 2)
        val startPlaceable = startMeasurables.firstOrNull()?.measure(side)
        val endPlaceable = endMeasurables.firstOrNull()?.measure(side)
        val startWidth = startPlaceable?.width ?: 0
        val endWidth = endPlaceable?.width ?: 0
        val middleMeasurable = middleMeasurables.firstOrNull()
        val middleNatural = middleMeasurable?.maxIntrinsicWidth(constraints.maxHeight) ?: 0
        val gutter = maxOf(startWidth, endWidth)
        val symmetricWidth = (width - gutter * 2).coerceAtLeast(0)
        val betweenWidth = (width - startWidth - endWidth - gap * 2).coerceAtLeast(0)
        val (middleX, middleWidth, stacked) = when {
            middleNatural <= symmetricWidth -> Triple(gutter, symmetricWidth, false)
            middleNatural <= betweenWidth -> Triple(startWidth + gap, betweenWidth, false)
            else -> Triple(0, width, true)
        }
        val middlePlaceable = middleMeasurable?.measure(constraints.copy(minWidth = middleWidth, maxWidth = middleWidth, minHeight = 0))
        val endsHeight = maxOf(startPlaceable?.height ?: 0, endPlaceable?.height ?: 0)
        val middleHeight = middlePlaceable?.height ?: 0
        if (!stacked) {
            val height = maxOf(endsHeight, middleHeight)
            layout(width, height) {
                startPlaceable?.place(0, (height - startPlaceable.height) / 2)
                middlePlaceable?.place(middleX, (height - middleHeight) / 2)
                endPlaceable?.place(width - endWidth, (height - endPlaceable.height) / 2)
            }
        } else {
            val height = endsHeight + gap + middleHeight
            layout(width, height) {
                startPlaceable?.place(0, (endsHeight - startPlaceable.height) / 2)
                endPlaceable?.place(width - endWidth, (endsHeight - endPlaceable.height) / 2)
                middlePlaceable?.place(0, endsHeight + gap)
            }
        }
    }
}

/**
 * The title with its side actions. Actions sit beside the title while the title keeps a readable width
 * (`min(its own width, max(112dp, 40%))`); past that they move to their own line under it, so the title never
 * shrinks to a sliver and every action stays reachable.
 */
@Composable
internal fun TitleActionsRow(
    leading: @Composable RowScope.() -> Unit,
    title: @Composable () -> Unit,
    trailing: @Composable RowScope.() -> Unit,
    modifier: Modifier = Modifier,
) {
    Layout(
        contents = listOf(
            { Row(verticalAlignment = Alignment.CenterVertically, content = leading) },
            title,
            { Row(verticalAlignment = Alignment.CenterVertically, content = trailing) },
        ),
        modifier = modifier.fillMaxWidth(),
    ) { (leadingMeasurables, titleMeasurables, trailingMeasurables), constraints ->
        val width = constraints.maxWidth
        val loose = constraints.copy(minWidth = 0, minHeight = 0)
        val leadingMeasurable = leadingMeasurables.first()
        val trailingMeasurable = trailingMeasurables.first()
        val titleMeasurable = titleMeasurables.first()
        val leadingNatural = leadingMeasurable.maxIntrinsicWidth(constraints.maxHeight)
        val trailingNatural = trailingMeasurable.maxIntrinsicWidth(constraints.maxHeight)
        val titleNatural = titleMeasurable.maxIntrinsicWidth(constraints.maxHeight)
        val titleFloor = minOf(titleNatural, maxOf(TitleFloor.roundToPx(), (width * 0.4f).toInt()))
        val inline = leadingNatural + trailingNatural + titleFloor <= width
        if (inline) {
            val leadingPlaceable = leadingMeasurable.measure(loose)
            val trailingPlaceable = trailingMeasurable.measure(loose)
            val titleWidth = (width - leadingPlaceable.width - trailingPlaceable.width).coerceAtLeast(0)
            val titlePlaceable = titleMeasurable.measure(loose.copy(minWidth = titleWidth, maxWidth = titleWidth))
            val height = maxOf(leadingPlaceable.height, titlePlaceable.height, trailingPlaceable.height)
            layout(width, height) {
                leadingPlaceable.place(0, (height - leadingPlaceable.height) / 2)
                titlePlaceable.place(leadingPlaceable.width, (height - titlePlaceable.height) / 2)
                trailingPlaceable.place(width - trailingPlaceable.width, (height - trailingPlaceable.height) / 2)
            }
        } else {
            val titlePlaceable = titleMeasurable.measure(loose.copy(minWidth = width, maxWidth = width))
            val leadingPlaceable = leadingMeasurable.measure(loose.copy(maxWidth = width / 2))
            val trailingPlaceable = trailingMeasurable.measure(loose.copy(maxWidth = (width - leadingPlaceable.width).coerceAtLeast(0)))
            val lineHeight = maxOf(leadingPlaceable.height, trailingPlaceable.height)
            val gap = if (lineHeight > 0) TitleActionsGap.roundToPx() else 0
            layout(width, titlePlaceable.height + gap + lineHeight) {
                titlePlaceable.place(0, 0)
                val lineTop = titlePlaceable.height + gap
                leadingPlaceable.place(0, lineTop + (lineHeight - leadingPlaceable.height) / 2)
                trailingPlaceable.place(width - trailingPlaceable.width, lineTop + (lineHeight - trailingPlaceable.height) / 2)
            }
        }
    }
}

private val SplitRowGap = 8.dp
private val TitleFloor = 112.dp
private val TitleActionsGap = 4.dp

private val SideSlotSize = 48.dp
private val TransportGap = 8.dp
private val PillLabelMinWidth = 112.dp
private val PlayButtonSize = 72.dp
private val PillHeight = 64.dp
private val CircleSize = 76.dp
private val GlyphSize = 88.dp
private val GlyphIconSize = 60.dp
private val GlassSkipSize = 64.dp
private val MaterialSkipSize = 56.dp
private val LargeSkipGlyph = 32.dp
internal const val SeekStepMs = 10_000L
private val PlainSkipSize = 72.dp
