package com.tanos.inami.feature.player.style

// Desktop-class player controls adapted from BitChord (GPL-3.0).

import com.tanos.inami.designsystem.component.ReportScrub
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.Crossfade
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.VolumeDown
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.Forward10
import androidx.compose.material.icons.rounded.Replay10
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import com.tanos.inami.model.PlayButtonStyle
import com.tanos.inami.model.TransportIconStyle
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.feature.player.AudioQuality
import com.tanos.inami.feature.player.ProgressTimeText
import com.tanos.inami.feature.player.livePlaybackPositionMs
import com.tanos.inami.feature.player.playbackFraction
import com.tanos.inami.feature.player.formatTime
import com.tanos.inami.model.QualityBadgeStyle
import com.tanos.inami.playback.audio.AndroidOutputRoute
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

@Composable
internal fun ThinSlider(
    value: Float,
    onValueChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
    onValueChangeFinished: (() -> Unit)? = null,
    idleHeight: Dp = 7.dp,
    activeHeight: Dp = 12.dp,
    enabled: Boolean = true,
    label: String = "Seek",
    activeColor: Color = playerInk.copy(alpha = 0.92f),
    inactiveColor: Color = playerInk.copy(alpha = 0.26f),
) {
    var dragging by remember { mutableStateOf(false) }
    val height by animateDpAsState(
        targetValue = if (dragging) activeHeight else idleHeight,
        animationSpec = spring(
            dampingRatio = InamiMotion.current.damping(Spring.DampingRatioMediumBouncy),
            stiffness = Spring.StiffnessMediumLow,
        ),
        label = "thinSliderHeight",
    )
    val change by rememberUpdatedState(onValueChange)
    val finished by rememberUpdatedState(onValueChangeFinished)
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(activeHeight + 22.dp)
            .semantics {
                contentDescription = label
                progressBarRangeInfo = ProgressBarRangeInfo(value.coerceIn(0f, 1f), 0f..1f)
                if (enabled) {
                    setProgress { target ->
                        change(target.coerceIn(0f, 1f))
                        finished?.invoke()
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
                            finished?.invoke()
                        }
                    }
                },
            ),
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.fillMaxWidth().height(height)) {
            val radius = CornerRadius(size.height / 2f)
            drawRoundRect(color = inactiveColor, cornerRadius = radius)
            val filled = size.width * value.coerceIn(0f, 1f)
            if (filled > 0f) {
                drawRoundRect(
                    color = if (enabled) activeColor else activeColor.copy(alpha = 0.4f),
                    size = Size(filled.coerceAtLeast(size.height).coerceAtMost(size.width), size.height),
                    cornerRadius = radius,
                )
            }
        }
    }
}

@Composable
internal fun AppleScrubber(
    positionMs: Long,
    durationMs: Long,
    remainingTime: Boolean,
    onSeekFraction: (Float) -> Unit,
    microTransitions: Boolean = false,
    centerLabel: @Composable BoxScope.() -> Unit = {},
) {
    var scrub by remember { mutableStateOf<Float?>(null) }
    ReportScrub(scrub)
    val livePositionMs = livePlaybackPositionMs(positionMs)
    val shown = scrub ?: playbackFraction(livePositionMs, durationMs)
    val shownMs = if (scrub != null && durationMs > 0L) (durationMs * shown).toLong() else livePositionMs
    Column(Modifier.fillMaxWidth()) {
        ThinSlider(
            value = shown,
            onValueChange = { scrub = it },
            onValueChangeFinished = {
                scrub?.let(onSeekFraction)
                scrub = null
            },
            enabled = durationMs > 0L,
        )
        // The centre label sizes the row, so a taller tag between the times is never clipped to their height.
        Box(Modifier.fillMaxWidth().offset(y = (-9).dp)) {
            Row(Modifier.fillMaxWidth().align(Alignment.Center), horizontalArrangement = Arrangement.SpaceBetween) {
                val timeStyle = MaterialTheme.typography.labelMedium
                ProgressTimeText(
                    text = formatTime(shownMs),
                    style = timeStyle,
                    color = playerInk.copy(alpha = 0.55f),
                    animate = microTransitions,
                )
                ProgressTimeText(
                    text = if (remainingTime) "-" + formatTime((durationMs - shownMs).coerceAtLeast(0L)) else formatTime(durationMs),
                    style = timeStyle,
                    color = playerInk.copy(alpha = 0.55f),
                    animate = microTransitions,
                )
            }
            // A tag is taller than the times; the inset pushes the row down so the tag clears the bar, times aligned.
            Box(Modifier.align(Alignment.Center).padding(vertical = 6.dp), contentAlignment = Alignment.Center) { centerLabel() }
        }
    }
}

@Composable
internal fun AppleQualityLabel(quality: AudioQuality?, badgeStyle: QualityBadgeStyle, modifier: Modifier = Modifier, compact: Boolean = false) {
    val text = quality?.label(badgeStyle) ?: return
    AnimatedContent(
        targetState = text to quality.lossless,
        transitionSpec = {
            ((slideInVertically { it / 2 } + fadeIn()) togetherWith (slideOutVertically { -it / 2 } + fadeOut()))
                .using(SizeTransform(clip = false))
        },
        contentAlignment = Alignment.Center,
        label = "appleQualityLabel",
        modifier = modifier,
    ) { (shownText, confirmed) ->
        AppleQualityLabelContent(shownText, confirmed, compact)
    }
}

@Composable
private fun AppleQualityLabelContent(text: String, confirmed: Boolean, compact: Boolean) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
        Icon(
            Icons.Rounded.Headphones,
            contentDescription = null,
            tint = playerInk.copy(alpha = if (confirmed) 0.7f else 0.45f),
            modifier = Modifier.size(if (compact) 11.dp else 13.dp),
        )
        Spacer(Modifier.width(if (compact) 3.dp else 4.dp))
        val style = MaterialTheme.typography.labelMedium.let {
            it.copy(fontWeight = FontWeight.SemiBold, fontSize = (it.fontSize.value + 1).sp)
        }
        if (confirmed) {
            ShimmerText(text, style)
        } else {
            Text(text, style = style, color = playerInk.copy(alpha = 0.45f), maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
internal fun ShimmerText(text: String, style: TextStyle, modifier: Modifier = Modifier, baseAlpha: Float = 0.55f) {
    if (!InamiMotion.current.decorative) {
        Text(text, style = style, color = playerInk, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = modifier)
        return
    }
    val transition = rememberInfiniteTransition(label = "shimmer")
    val progress = transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(3_000, easing = LinearEasing), RepeatMode.Restart),
        label = "shimmerProgress",
    )
    val ink = playerInk
    val base = ink.copy(alpha = baseAlpha)
    Text(
        text = text,
        style = style,
        color = ink,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = modifier
            .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
            .drawWithContent {
                drawContent()
                val band = size.width * 0.6f
                val center = -band + progress.value * (size.width + 2 * band)
                drawRect(
                    brush = Brush.linearGradient(
                        colorStops = arrayOf(0f to base, 0.5f to ink, 1f to base),
                        start = Offset(center - band, 0f),
                        end = Offset(center + band, 0f),
                    ),
                    blendMode = BlendMode.SrcIn,
                )
            },
    )
}

@Composable
internal fun AppleTransportRow(
    isPlaying: Boolean,
    isLoading: Boolean,
    previousEnabled: Boolean,
    nextEnabled: Boolean,
    onPrevious: () -> Unit,
    onPlayPause: () -> Unit,
    onNext: () -> Unit,
    icons: TransportIconStyle,
    playStyle: PlayButtonStyle,
    shapeCorner: Dp = 36.dp,
    shapeWide: Boolean = false,
    startAction: (@Composable () -> Unit)? = null,
    endAction: (@Composable () -> Unit)? = null,
    arrangement: Arrangement.Horizontal = Arrangement.SpaceAround,
) {
    val haptic = LocalHapticController.current
    val seekTen = icons == TransportIconStyle.SEEK_10
    Row(Modifier.fillMaxWidth(), horizontalArrangement = arrangement, verticalAlignment = Alignment.CenterVertically) {
        startAction?.invoke()
        TransportGlyph(
            icon = when (icons) {
                TransportIconStyle.SEEK -> ReferenceIcons.Previous
                TransportIconStyle.SEEK_10 -> Icons.Rounded.Replay10
                TransportIconStyle.SKIP -> Icons.Rounded.SkipPrevious
            },
            label = if (seekTen) "Back 10 seconds" else "Previous",
            size = if (seekTen) 34.dp else 40.dp,
            touch = 56.dp,
            heightScale = if (seekTen) 1f else 0.85f,
            enabled = previousEnabled,
        ) {
            haptic.raindropSplashClean()
            onPrevious()
        }
        if (isLoading) {
            Box(Modifier.size(72.dp), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = playerInk, strokeWidth = 3.dp, modifier = Modifier.size(30.dp))
            }
        } else if (playStyle != PlayButtonStyle.GLYPH) {
            PlainPlayButton(isPlaying, onPlayPause, playStyle, shapeCorner, shapeWide)
        } else {
            TransportGlyph(
                icon = if (isPlaying) ReferenceIcons.Pause else ReferenceIcons.Play,
                label = if (isPlaying) "Pause" else "Play",
                size = 54.dp,
                touch = 72.dp,
                onClick = onPlayPause,
            )
        }
        TransportGlyph(
            icon = when (icons) {
                TransportIconStyle.SEEK -> ReferenceIcons.Next
                TransportIconStyle.SEEK_10 -> Icons.Rounded.Forward10
                TransportIconStyle.SKIP -> Icons.Rounded.SkipNext
            },
            label = if (seekTen) "Forward 10 seconds" else "Next",
            size = if (seekTen) 34.dp else 40.dp,
            touch = 56.dp,
            heightScale = if (seekTen) 1f else 0.85f,
            enabled = nextEnabled,
        ) {
            haptic.raindropSplashClean()
            onNext()
        }
        endAction?.invoke()
    }
}

@Composable
private fun TransportGlyph(
    icon: ImageVector,
    label: String,
    size: Dp,
    touch: Dp,
    enabled: Boolean = true,
    heightScale: Float = 1f,
    onClick: () -> Unit,
) {
    val alpha by animateFloatAsState(if (enabled) 1f else 0.3f, label = "transportGlyphAlpha")
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed) 0.84f else 1f, spring(dampingRatio = InamiMotion.current.damping(0.6f), stiffness = 500f), label = "transportGlyphPress")
    Box(
        modifier = Modifier
            .size(touch)
            .clickable(interactionSource = interaction, indication = null, enabled = enabled, onClick = onClick)
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) {
        Crossfade(targetState = icon, animationSpec = tween(140), label = "transportGlyph") { glyph ->
            Icon(
                imageVector = glyph,
                contentDescription = null,
                tint = playerInk.copy(alpha = alpha),
                modifier = Modifier
                    .size(size)
                    .graphicsLayer {
                        scaleX = scale
                        scaleY = scale * heightScale
                    },
            )
        }
    }
}

@Composable
internal fun AppleVolumeRow() {
    val volume = rememberSystemVolume()
    var dragging by remember { mutableStateOf<Float?>(null) }
    val shown = dragging ?: (volume.level / volume.max.toFloat())
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Icon(Icons.AutoMirrored.Rounded.VolumeDown, null, tint = playerInk.copy(alpha = 0.5f), modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(10.dp))
        ThinSlider(
            value = shown,
            onValueChange = {
                dragging = it
                volume.set((it * volume.max).roundToInt())
            },
            onValueChangeFinished = { dragging = null },
            idleHeight = 6.dp,
            activeHeight = 10.dp,
            enabled = !volume.fixed,
            label = "Volume",
            modifier = Modifier.weight(1f),
        )
        Spacer(Modifier.width(10.dp))
        Icon(Icons.AutoMirrored.Rounded.VolumeUp, null, tint = playerInk.copy(alpha = 0.5f), modifier = Modifier.size(20.dp))
    }
}

@Composable
internal fun CircleGlyph(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    active: Boolean = false,
    onLongClick: (() -> Unit)? = null,
) {
    val haptic = LocalHapticController.current
    val discAlpha by animateFloatAsState(if (active) 0.34f else 0.18f, label = "circleGlyphDisc")
    Box(
        Modifier
            .size(34.dp)
            .clip(CircleShape)
            .background(playerInk.copy(alpha = discAlpha))
            .combinedClickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onLongClick = onLongClick,
            ) {
                haptic.quickClick()
                onClick()
            }
            .semantics { this.contentDescription = contentDescription },
        contentAlignment = Alignment.Center,
    ) {
        Crossfade(targetState = icon, animationSpec = tween(180), label = "circleGlyph") { glyph ->
            Icon(glyph, contentDescription = null, tint = playerInk, modifier = Modifier.size(19.dp))
        }
    }
}

@Composable
internal fun BottomGlyph(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    highlighted: Boolean = false,
    enabled: Boolean = true,
    badge: ImageVector? = null,
    onLongClick: (() -> Unit)? = null,
    highlightFill: Boolean = true,
) {
    val haptic = LocalHapticController.current
    Box(
        Modifier
            .size(BottomActionSize)
            .clip(CircleShape)
            .background(if (highlighted && highlightFill) playerInk.copy(alpha = 0.20f) else Color.Transparent)
            .combinedClickable(
                interactionSource = remember { MutableInteractionSource() },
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
        Crossfade(targetState = icon, animationSpec = tween(180), label = "bottomGlyph") { glyph ->
            Icon(
                glyph,
                contentDescription = null,
                tint = playerInk.copy(alpha = if (!enabled) 0.3f else if (highlighted) 1f else 0.75f),
                modifier = Modifier.size(26.dp),
            )
        }
        if (badge != null) {
            Box(
                Modifier.align(Alignment.TopEnd).size(16.dp).clip(CircleShape).background(playerInk.copy(alpha = 0.9f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(badge, contentDescription = null, tint = playerPaper, modifier = Modifier.size(11.dp))
            }
        }
    }
}

@Composable
internal fun ControlPill(modifier: Modifier = Modifier, content: @Composable RowScope.() -> Unit) {
    Row(
        modifier = modifier.height(BottomActionSize).clip(CircleShape).background(playerInk.copy(alpha = 0.12f)),
        verticalAlignment = Alignment.CenterVertically,
        content = content,
    )
}

@Composable
internal fun PillDivider() {
    Box(Modifier.width(1.dp).fillMaxHeight().background(playerInk.copy(alpha = 0.20f)))
}

@Composable
internal fun PillSegment(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    highlighted: Boolean = false,
    iconSize: Dp = 23.dp,
    width: Dp = 64.dp,
) {
    val haptic = LocalHapticController.current
    Box(
        Modifier
            .width(width)
            .height(BottomActionSize)
            .background(if (highlighted) playerInk.copy(alpha = 0.14f) else Color.Transparent)
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {
                haptic.quickClick()
                onClick()
            }
            .semantics { this.contentDescription = contentDescription },
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, contentDescription = null, tint = playerInk.copy(alpha = if (highlighted) 1f else 0.75f), modifier = Modifier.size(iconSize))
    }
}

@Composable
internal fun OutputCaption(route: AndroidOutputRoute, onClick: () -> Unit) {
    Crossfade(targetState = route.caption(), label = "outputCaption") { caption ->
        Text(
            text = caption,
            style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp),
            color = playerInk.copy(alpha = 0.55f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth(0.65f).clickable(onClick = onClick),
        )
    }
}

@Composable
internal fun MarqueeText(
    text: String,
    style: TextStyle,
    color: Color,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    startDelayMillis: Long = 0L,
    onOverflowChange: (Boolean) -> Unit = {},
) {
    val density = LocalDensity.current
    val measurer = rememberTextMeasurer()
    if (!enabled) {
        Text(text, style = style, color = color, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = modifier)
        return
    }
    BoxWithConstraints(modifier.clipToBounds()) {
        val maxWidthPx = constraints.maxWidth
        val layout = remember(text, style, maxWidthPx) { measurer.measure(text = text, style = style, maxLines = 1, softWrap = false) }
        val overflowing = layout.size.width > maxWidthPx
        LaunchedEffect(overflowing) { onOverflowChange(overflowing) }
        val travelPx = if (overflowing) layout.size.width + with(density) { MarqueeGap.roundToPx() } else 0
        val offsetX = remember { Animatable(0f) }
        LaunchedEffect(text, travelPx, startDelayMillis) {
            offsetX.snapTo(0f)
            if (travelPx <= 0) return@LaunchedEffect
            val pxPerMs = with(density) { MarqueeDpPerSec.dp.toPx() } / 1000f
            val scrollMs = (travelPx / pxPerMs).roundToInt().coerceAtLeast(400)
            delay(MarqueeRestMs + startDelayMillis)
            while (true) {
                offsetX.animateTo(-travelPx.toFloat(), tween(scrollMs, easing = LinearEasing))
                offsetX.snapTo(0f)
                delay(MarqueeRestMs)
            }
        }
        Row(
            Modifier
                .wrapContentWidth(align = Alignment.Start, unbounded = true)
                .offset { IntOffset(offsetX.value.roundToInt(), 0) },
        ) {
            Text(text, style = style, color = color, maxLines = 1, softWrap = false, overflow = TextOverflow.Clip)
            if (overflowing) {
                Spacer(Modifier.width(MarqueeGap))
                Text(text, style = style, color = color, maxLines = 1, softWrap = false, overflow = TextOverflow.Clip)
            }
        }
    }
}

internal val BottomActionSize = 44.dp
private val MarqueeGap = 48.dp
private const val MarqueeDpPerSec = 26f
private const val MarqueeRestMs = 3_000L
