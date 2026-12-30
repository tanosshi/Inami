package com.tanos.inami.feature.player.style

// Poster-style glass player controls adapted from LastWave (GPL-3.0).

import com.tanos.inami.designsystem.component.ReportScrub
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Audiotrack
import androidx.compose.material.icons.filled.HighQuality
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material3.Icon
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.feature.player.AudioQuality
import com.tanos.inami.feature.player.blocksPlayerDrag
import com.tanos.inami.feature.player.livePlaybackPositionMs
import com.tanos.inami.feature.player.playbackFraction
import com.tanos.inami.feature.player.PlaybackProgressBar
import com.tanos.inami.feature.player.ProgressTimeText
import com.tanos.inami.feature.player.RibbonColors
import com.tanos.inami.feature.player.formatTime
import com.tanos.inami.feature.player.luminous
import com.tanos.inami.model.PlayButtonStyle
import com.tanos.inami.model.ProgressBarStateStyles
import com.tanos.inami.model.ProgressBarStyle
import com.tanos.inami.model.QualityBadgeStyle

@Composable
internal fun GlassCircleButton(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    size: Dp = 44.dp,
    iconSize: Dp = 22.dp,
    active: Boolean = false,
    activeContainer: Color = playerInk.copy(alpha = 0.92f),
    activeContent: Color = Color(0xFFE91E63),
    enabled: Boolean = true,
    dimmed: Boolean = false,
    onLongClick: (() -> Unit)? = null,
) {
    val haptic = LocalHapticController.current
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        if (pressed) 0.82f else 1f,
        spring(dampingRatio = InamiMotion.current.damping(Spring.DampingRatioMediumBouncy), stiffness = Spring.StiffnessMediumLow),
        label = "glassButtonScale",
    )
    val content by animateColorAsState(
        when {
            !enabled || dimmed -> playerInk.copy(alpha = 0.35f)
            active -> activeContent
            else -> playerInk.copy(alpha = 0.94f)
        },
        label = "glassButtonContent",
    )
    Box(
        Modifier
            .size(size)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .then(if (active) Modifier.clip(CircleShape).background(activeContainer) else Modifier.liquidGlass(CircleShape))
            .combinedClickable(interactionSource = interaction, indication = null, enabled = enabled, onLongClick = onLongClick) {
                haptic.raindropSplashClean()
                onClick()
            }
            .semantics {
                this.contentDescription = contentDescription
                selected = active
            },
        contentAlignment = Alignment.Center,
    ) {
        Crossfade(targetState = icon, animationSpec = tween(180), label = "glassButtonIcon") { glyph ->
            Icon(glyph, contentDescription = null, tint = content, modifier = Modifier.size(iconSize))
        }
    }
}

@Composable
internal fun StyledSeekBar(
    style: ProgressBarStyle,
    stateStyles: ProgressBarStateStyles,
    fluid: Boolean,
    positionMs: Long,
    durationMs: Long,
    isPlaying: Boolean,
    remainingTime: Boolean,
    onSeekFraction: (Float) -> Unit,
    primary: Color,
    secondary: Color,
    tertiary: Color,
    microTransitions: Boolean = false,
    centerLabel: @Composable () -> Unit = {},
) {
    var scrub by remember { mutableStateOf<Float?>(null) }
    ReportScrub(scrub)
    val livePositionMs = livePlaybackPositionMs(positionMs)
    val progress = playbackFraction(livePositionMs, durationMs)
    val fraction = (scrub ?: progress).coerceIn(0f, 1f)
    val shownMs = if (scrub != null && durationMs > 0L) (durationMs * fraction).toLong() else livePositionMs
    val overArtwork = LocalPlayerStyle.current.immersive
    val ribbon = remember(primary, secondary, tertiary, overArtwork) {
        if (overArtwork) {
            RibbonColors.of(lead = primary.luminous(0.60f), middle = secondary.luminous(0.52f), back = tertiary.luminous(0.48f))
        } else {
            RibbonColors.of(lead = primary, middle = secondary, back = tertiary)
        }
    }
    Column(Modifier.fillMaxWidth().blocksPlayerDrag()) {
        PlaybackProgressBar(
            progress = progress,
            onProgressChange = { scrub = it },
            onProgressChangeFinished = {
                scrub = null
                onSeekFraction(it)
            },
            style = style,
            activeColor = playerInk,
            inactiveColor = playerInk.copy(alpha = 0.22f),
            stateStyles = stateStyles,
            isPlaying = isPlaying,
            fluid = fluid,
            isScrubbing = scrub != null,
            microTransitions = microTransitions,
            roundedTrackWidth = 5.dp,
            roundedThumbRadius = 6.dp,
            ribbonColors = ribbon,
        )
        Box(Modifier.fillMaxWidth().padding(horizontal = 4.dp)) {
            val labelStyle = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Medium)
            ProgressTimeText(
                text = formatTime(shownMs),
                style = labelStyle,
                color = playerInk.copy(alpha = 0.85f),
                modifier = Modifier.align(Alignment.CenterStart),
                animate = microTransitions,
            )
            Box(Modifier.align(Alignment.Center)) { centerLabel() }
            ProgressTimeText(
                text = if (remainingTime) "−" + formatTime((durationMs - shownMs).coerceAtLeast(0L)) else formatTime(durationMs),
                style = labelStyle,
                color = playerInk.copy(alpha = 0.85f),
                modifier = Modifier.align(Alignment.CenterEnd),
                animate = microTransitions,
            )
        }
    }
}

@Composable
internal fun GlassMainControls(
    isPlaying: Boolean,
    isBuffering: Boolean,
    hasPrevious: Boolean,
    hasNext: Boolean,
    onPrevious: () -> Unit,
    onPlayPause: () -> Unit,
    onNext: () -> Unit,
    playStyle: PlayButtonStyle,
    shapeCorner: Dp = 36.dp,
    shapeWide: Boolean = false,
    previousIcon: ImageVector = Icons.Filled.SkipPrevious,
    nextIcon: ImageVector = Icons.Filled.SkipNext,
    previousLabel: String = "Previous",
    nextLabel: String = "Next",
    startAction: (@Composable () -> Unit)? = null,
    endAction: (@Composable () -> Unit)? = null,
) {
    val side = 54.dp
    val gap = 18.dp
    val bare = playStyle == PlayButtonStyle.GLYPH
    val haptic = LocalHapticController.current
    val sideActions = listOfNotNull(startAction, endAction).size
    BoxWithConstraints(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        val pillWidth = (maxWidth - side * 2 - gap * 2 - (SideActionSize + gap) * sideActions).coerceIn(96.dp, 180.dp)
        Row(
            horizontalArrangement = Arrangement.spacedBy(
                if (bare) 28.dp else if (sideActions > 0) gap * 0.7f else gap,
                Alignment.CenterHorizontally,
            ),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            startAction?.invoke()
            if (bare) {
                GlassGlyphButton(previousIcon, previousLabel, 42.dp, enabled = hasPrevious) { haptic.raindropSplashClean(); onPrevious() }
            } else {
                GlassCircleButton(previousIcon, previousLabel, { haptic.raindropSplashClean(); onPrevious() }, size = side, iconSize = 28.dp, enabled = hasPrevious)
            }
            GlassPlayButton(isPlaying, isBuffering, onPlayPause, playStyle, pillWidth, shapeCorner, shapeWide)
            if (bare) {
                GlassGlyphButton(nextIcon, nextLabel, 42.dp, enabled = hasNext) { haptic.raindropSplashClean(); onNext() }
            } else {
                GlassCircleButton(nextIcon, nextLabel, { haptic.raindropSplashClean(); onNext() }, size = side, iconSize = 28.dp, enabled = hasNext)
            }
            endAction?.invoke()
        }
    }
}

internal val SideActionSize = 46.dp
private val PlayShapeHeight = 76.dp

@Composable
private fun GlassPlayButton(
    isPlaying: Boolean,
    isBuffering: Boolean,
    onPlayPause: () -> Unit,
    playStyle: PlayButtonStyle,
    pillWidth: Dp,
    shapeCorner: Dp,
    shapeWide: Boolean,
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        if (pressed) 0.88f else 1f,
        spring(dampingRatio = InamiMotion.current.damping(Spring.DampingRatioMediumBouncy), stiffness = Spring.StiffnessMediumLow),
        label = "glassPlayScale",
    )
    // 36 dp means fully round, the same scale the Material play button uses, so one radius setting fits every skin.
    val resting = PlayShapeHeight / 2 * (shapeCorner.value.coerceIn(0f, 36f) / 36f)
    val corner by animateDpAsState(
        if (pressed && playStyle == PlayButtonStyle.SHAPE) resting * 0.55f else resting,
        spring(dampingRatio = InamiMotion.current.damping(Spring.DampingRatioMediumBouncy), stiffness = Spring.StiffnessMediumLow),
        label = "glassPlayCorner",
    )
    val shapeWidth by animateDpAsState(if (shapeWide) PlayShapeHeight * 1.5f else PlayShapeHeight, label = "glassPlayWidth")
    val bare = playStyle == PlayButtonStyle.GLYPH
    val shape: Shape = when (playStyle) {
        PlayButtonStyle.PILL -> RoundedCornerShape(100)
        PlayButtonStyle.SHAPE -> RoundedCornerShape(corner.coerceAtLeast(0.dp))
        PlayButtonStyle.CIRCLE, PlayButtonStyle.GLYPH -> CircleShape
    }
    Box(
        Modifier
            .then(
                when (playStyle) {
                    PlayButtonStyle.PILL -> Modifier.width(pillWidth).height(56.dp)
                    PlayButtonStyle.SHAPE -> Modifier.width(shapeWidth).height(PlayShapeHeight)
                    PlayButtonStyle.CIRCLE -> Modifier.size(76.dp)
                    PlayButtonStyle.GLYPH -> Modifier.size(84.dp)
                },
            )
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .then(if (bare) Modifier else Modifier.liquidGlass(shape))
            .clickable(interactionSource = interaction, indication = null, onClick = onPlayPause)
            .semantics { contentDescription = if (isPlaying) "Pause" else "Play" },
        contentAlignment = Alignment.Center,
    ) {
        CompositionLocalProvider(LocalContentColor provides playerInk) {
            if (isBuffering) {
                LoadingIndicator(modifier = Modifier.size(if (bare) 44.dp else 28.dp), color = playerInk)
            } else {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
                    val glyphDamping = InamiMotion.current.damping(0.7f)
                    AnimatedContent(
                        targetState = isPlaying,
                        transitionSpec = {
                            (fadeIn(tween(120)) + scaleIn(spring(dampingRatio = glyphDamping, stiffness = 500f), initialScale = 0.7f)) togetherWith
                                (fadeOut(tween(120)) + scaleOut(tween(120), targetScale = 0.7f))
                        },
                        label = "glassPlayIcon",
                    ) { playing ->
                        when {
                            bare -> Icon(if (playing) ReferenceIcons.Pause else ReferenceIcons.Play, null, Modifier.size(54.dp))
                            playStyle == PlayButtonStyle.PILL -> Icon(if (playing) Icons.Filled.Pause else Icons.Filled.PlayArrow, null, Modifier.size(28.dp))
                            else -> Icon(if (playing) Icons.Filled.Pause else Icons.Filled.PlayArrow, null, Modifier.size(36.dp))
                        }
                    }
                    if (playStyle == PlayButtonStyle.PILL) {
                        Spacer(Modifier.width(8.dp))
                        MorphingText(
                            text = if (isPlaying) "Pause" else "Play",
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                            color = playerInk,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun GlassGlyphButton(icon: ImageVector, description: String, size: Dp, enabled: Boolean, onClick: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed) 0.82f else 1f, spring(dampingRatio = InamiMotion.current.damping(0.6f), stiffness = 500f), label = "glassGlyphPress")
    val alpha by animateFloatAsState(if (enabled) 0.96f else 0.35f, label = "glassGlyphAlpha")
    Box(
        Modifier
            .size(size + 18.dp)
            .clickable(interactionSource = interaction, indication = null, enabled = enabled, onClick = onClick)
            .semantics { contentDescription = description },
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            icon,
            contentDescription = null,
            tint = playerInk.copy(alpha = alpha),
            modifier = Modifier.size(size).graphicsLayer {
                scaleX = scale
                scaleY = scale
            },
        )
    }
}

@Composable
internal fun GlassModeButton(
    icon: ImageVector,
    description: String,
    active: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    dimmed: Boolean = false,
    onLongClick: (() -> Unit)? = null,
) {
    val haptic = LocalHapticController.current
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed) 0.92f else 1f, spring(dampingRatio = InamiMotion.current.damping(0.6f), stiffness = 500f), label = "modePress")
    val content by animateColorAsState(
        when {
            !enabled || dimmed -> playerInk.copy(alpha = 0.35f)
            active -> MaterialTheme.colorScheme.onPrimaryContainer
            else -> playerInk.copy(alpha = 0.85f)
        },
        label = "modeContent",
    )
    val shape = RoundedCornerShape(100)
    Box(
        modifier
            .height(44.dp)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .then(
                if (active) {
                    Modifier.clip(shape).background(LocalPlayerTint.current.accent.takeIf { it != Color.Unspecified } ?: playerInk.copy(alpha = 0.3f))
                } else {
                    Modifier.liquidGlass(shape, fallback = playerInk.copy(alpha = 0.12f))
                },
            )
            .combinedClickable(interactionSource = interaction, indication = null, enabled = enabled, onLongClick = onLongClick) {
                haptic.raindropSplashClean()
                onClick()
            }
            .semantics {
                selected = active
                contentDescription = description
            },
        contentAlignment = Alignment.Center,
    ) {
        Crossfade(targetState = icon, animationSpec = tween(180), label = "modeIcon") { glyph ->
            Icon(glyph, contentDescription = null, tint = if (active) playerInk else content, modifier = Modifier.size(19.dp))
        }
        if (active) {
            Box(Modifier.align(Alignment.BottomCenter).padding(bottom = 5.dp).size(4.dp).background(playerInk, CircleShape))
        }
    }
}

@Composable
internal fun GlassQualityPill(quality: AudioQuality?, badgeStyle: QualityBadgeStyle, modifier: Modifier = Modifier, onClick: () -> Unit = {}) {
    val label = quality?.label(if (badgeStyle == QualityBadgeStyle.HIDDEN) QualityBadgeStyle.DETAILED else badgeStyle)
        ?: quality?.label(QualityBadgeStyle.DETAILED)
        ?: "Audio"
    val shape = RoundedCornerShape(24.dp)
    Row(
        modifier
            .height(44.dp)
            .liquidGlass(shape, fallback = playerInk.copy(alpha = 0.12f))
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp)
            .semantics { contentDescription = "Audio quality: $label" },
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            if (quality?.lossless == true) Icons.Filled.HighQuality else Icons.Filled.Audiotrack,
            contentDescription = null,
            tint = playerInk.copy(alpha = 0.92f),
            modifier = Modifier.size(17.dp),
        )
        BoxWithConstraints(Modifier.padding(start = 6.dp), contentAlignment = Alignment.Center) {
            val measurer = rememberTextMeasurer()
            val base = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold, letterSpacing = 0.4.sp, fontSize = 11.sp)
            val available = constraints.maxWidth
            val fitted = remember(label, available, base) {
                var size = 11f
                if (constraints.hasBoundedWidth) {
                    while (size > 8f && measurer.measure(label, base.copy(fontSize = size.sp), maxLines = 1, softWrap = false).size.width > available) {
                        size *= 0.92f
                    }
                }
                base.copy(fontSize = size.sp)
            }
            MorphingText(label, fitted, playerInk.copy(alpha = 0.95f))
        }
    }
}
