package com.tanos.inami.designsystem.component

import com.tanos.inami.designsystem.component.InamiTooltip
import com.tanos.inami.designsystem.InamiMotion
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material3.ButtonGroup
import androidx.compose.material3.ButtonGroupDefaults
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.IconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.tanos.inami.model.Song
import com.tanos.inami.model.RepeatMode
import com.tanos.inami.designsystem.LocalHapticController

@Composable
fun InamiTrackInfo(
    song: Song,
    modifier: Modifier = Modifier,
    horizontalAlignment: Alignment.Horizontal = Alignment.Start,
    textAlign: TextAlign = TextAlign.Start,
    onTitleLineCountChanged: (Int) -> Unit = {},
) {
    Column(
        modifier = modifier.fillMaxWidth(),
        horizontalAlignment = horizontalAlignment,
    ) {
        TaggedTitle(
            title = song.title,
            style = MaterialTheme.typography.headlineSmallEmphasized,
            maxLines = 2,
            onTextLayout = { onTitleLineCountChanged(it.lineCount) },
        )
        Text(
            text = song.artist,
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            textAlign = textAlign,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
fun InamiTransportControls(
    isPlaying: Boolean,
    isBuffering: Boolean,
    hasNext: Boolean,
    hasPrevious: Boolean,
    repeatMode: RepeatMode,
    shuffleEnabled: Boolean,
    onPlayPause: () -> Unit,
    onSkipNext: () -> Unit,
    onSkipPrevious: () -> Unit,
    onCycleRepeat: () -> Unit,
    onToggleShuffle: () -> Unit,
    showShuffle: Boolean = true,
    showRepeat: Boolean = true,
    showLike: Boolean = true,
    isLiked: Boolean = false,
    onToggleLike: () -> Unit = {},
    playButtonCornerRadiusDp: Int = 36,
    playButtonWide: Boolean = false,
    playButtonAnimateRadius: Boolean = false,
    playButtonPlayingRadiusDp: Int = 12,
    isBottomPref: Boolean = false,
    startActionContent: (@Composable () -> Unit)? = null,
    endActionContent: (@Composable () -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val playbackEnabled = com.tanos.inami.app.LocalBackendUiPolicy.current.playback
    val haptic = LocalHapticController.current
    val playButtonSize = if (isBottomPref) 66.dp else 72.dp
    val skipButtonSize = playButtonSize - 16.dp
    val playInteraction = remember { MutableInteractionSource() }
    val playPressed by playInteraction.collectIsPressedAsState()
    val restingRadiusDp = if (playButtonAnimateRadius && isPlaying) {
        playButtonPlayingRadiusDp
    } else {
        playButtonCornerRadiusDp
    }
    val restingRadius = (restingRadiusDp.coerceIn(0, 36) / 36f) * (playButtonSize.value / 2f)
    val animatedRadiusDp by animateFloatAsState(
        targetValue = if (playPressed) restingRadius * PressedRadiusFraction else restingRadius,
        animationSpec = InamiMotion.current.fastSpatial(),
        label = "playButtonRadius",
    )
    val playColors = if (isBottomPref) {
        IconButtonDefaults.filledIconButtonColors(
            containerColor = MaterialTheme.colorScheme.primaryContainer,
            contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
        )
    } else {
        IconButtonDefaults.filledIconButtonColors()
    }
    val skipShapes = IconButtonDefaults.shapes()
    val previousInteraction = remember { MutableInteractionSource() }
    val nextInteraction = remember { MutableInteractionSource() }
    BoxWithConstraints(modifier.fillMaxWidth()) {
        // Previous, play and next with their 8dp group gaps: the floor this row always protects.
        val coreWidth = skipButtonSize * 2 + playButtonSize + 16.dp
        val balanced = maxWidth >= coreWidth + SideSlot * 2
        val sides = (if (startActionContent != null) 1 else 0) + (if (endActionContent != null) 1 else 0)
        val wide = playButtonWide && maxWidth >= coreWidth + playButtonSize * 0.7f + SideSlot * (if (balanced) 2 else sides)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            when {
                startActionContent != null -> startActionContent()
                balanced -> Spacer(Modifier.size(SideSlot))
            }
            ButtonGroup(
                overflowIndicator = { menuState -> ButtonGroupDefaults.OverflowIndicator(menuState) },
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
            ) {
                customItem(
                    buttonGroupContent = {
                        // Same height as the play button so the group stays vertically centred.
                        Box(
                            modifier = Modifier
                                .animateWidth(previousInteraction)
                                .height(playButtonSize),
                            contentAlignment = Alignment.Center,
                        ) {
                            InamiTooltip("Previous") {
                                IconButton(
                                    onClick = {
                                        haptic.raindropSplashClean()
                                        onSkipPrevious()
                                    },
                                    enabled = playbackEnabled && hasPrevious,
                                    shapes = skipShapes,
                                    interactionSource = previousInteraction,
                                    modifier = Modifier.width(skipButtonSize).height(skipButtonSize),
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.SkipPrevious,
                                        contentDescription = "Previous",
                                        modifier = Modifier.size(36.dp),
                                    )
                                }
                            }
                        }
                    },
                    menuContent = { menuState ->
                        TransportMenuItem("Previous", Icons.Filled.SkipPrevious, playbackEnabled && hasPrevious) {
                            menuState.dismiss()
                            onSkipPrevious()
                        }
                    },
                )
                customItem(
                    buttonGroupContent = {
                        FilledIconButton(
                            onClick = onPlayPause,
                            enabled = playbackEnabled,
                            interactionSource = playInteraction,
                            modifier = Modifier
                                .animateWidth(playInteraction)
                                .then(
                                    if (wide) {
                                        Modifier.height(playButtonSize).width(playButtonSize * 1.7f)
                                    } else {
                                        Modifier.size(playButtonSize)
                                    },
                                ),
                            shape = RoundedCornerShape(animatedRadiusDp.coerceAtLeast(0f).dp),
                            colors = playColors,
                        ) {
                            if (isBuffering) {
                                LoadingIndicator(
                                    modifier = Modifier.size(44.dp),
                                    color = LocalContentColor.current,
                                )
                            } else {
                                MorphingPlayPauseIcon(isPlaying = isPlaying, modifier = Modifier.size(40.dp))
                            }
                        }
                    },
                    menuContent = { menuState ->
                        TransportMenuItem(
                            if (isPlaying) "Pause" else "Play",
                            if (isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                            playbackEnabled,
                        ) {
                            menuState.dismiss()
                            onPlayPause()
                        }
                    },
                )
                customItem(
                    buttonGroupContent = {
                        Box(
                            modifier = Modifier
                                .animateWidth(nextInteraction)
                                .height(playButtonSize),
                            contentAlignment = Alignment.Center,
                        ) {
                            InamiTooltip("Next") {
                                IconButton(
                                    onClick = {
                                        haptic.raindropSplashClean()
                                        onSkipNext()
                                    },
                                    enabled = playbackEnabled && hasNext,
                                    shapes = skipShapes,
                                    interactionSource = nextInteraction,
                                    modifier = Modifier.width(skipButtonSize).height(skipButtonSize),
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.SkipNext,
                                        contentDescription = "Next",
                                        modifier = Modifier.size(36.dp),
                                    )
                                }
                            }
                        }
                    },
                    menuContent = { menuState ->
                        TransportMenuItem("Next", Icons.Filled.SkipNext, playbackEnabled && hasNext) {
                            menuState.dismiss()
                            onSkipNext()
                        }
                    },
                )
            }
            when {
                endActionContent != null -> endActionContent()
                balanced -> Spacer(Modifier.size(SideSlot))
            }
        }
    }
}

@Composable
private fun TransportMenuItem(
    label: String,
    icon: ImageVector,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    InamiDropdownMenuItem(
        text = label,
        leadingIcon = { Icon(icon, contentDescription = null) },
        enabled = enabled,
        onClick = onClick,
    )
}

private const val PressedRadiusFraction = 0.55f
private val SideSlot = 48.dp
