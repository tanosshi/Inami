package com.tanos.inami.designsystem.component

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animate
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsBottomHeight
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.CornerBasedShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.IconButtonShapes
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.toSize
import androidx.compose.ui.util.lerp
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.designsystem.component.InamiTooltip
import com.tanos.inami.designsystem.theme.partCorner
import com.tanos.inami.designsystem.theme.partShape
import com.tanos.inami.designsystem.theme.partTopShape
import com.tanos.inami.designsystem.util.fontScaledHeight
import com.tanos.inami.model.CornerPart
import com.tanos.inami.model.PlaybackPositionState
import com.tanos.inami.model.PlaybackState
import com.tanos.inami.model.Song
import com.tanos.inami.model.SongSource
import com.tanos.inami.model.visualNextSong
import com.tanos.inami.model.visualPreviousSong
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

private val MiniPlayerContentHeight = 83.dp

/** Title line plus subtitle line. */
private val MiniPlayerText = 40.sp
private val SwipeOpenVelocity = 900.dp
private const val SwipeResistance = 0.5f
private val MiniPlayerTopCorner = 16.dp

val MiniPlayerArtworkInset = 14.dp

private val MiniPlayerArtworkSize = 52.dp

private val CoverUnfoldSpan = 44.dp

/** Height the bar takes, including the nav inset when the bar draws over it. */
@Composable
fun miniPlayerBarHeight(includeNavigationBarInset: Boolean = true): Dp {
    val inset = if (includeNavigationBarInset) {
        WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    } else {
        0.dp
    }
    return fontScaledHeight(MiniPlayerContentHeight, MiniPlayerText) + inset
}

@Composable
fun MiniPlayerBar(
    state: PlaybackState,
    onPlayPause: () -> Unit,
    onSkipNext: () -> Unit,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    onSkipPrevious: () -> Unit = {},
    onRetry: () -> Unit = {},
    playbackEnabled: Boolean = true,
    livePosition: State<PlaybackPositionState>? = null,
    includeNavigationBarInset: Boolean = true,
    containerColor: Color = MaterialTheme.colorScheme.surfaceContainer,
    showSkipButton: Boolean = true,
    playButtonFilled: Boolean = true,
    repairing: Boolean = false,
) {
    val haptic = LocalHapticController.current
    val motion = InamiMotion.current
    val stretchState = LocalMiniPlayerStretch.current
    val song = state.currentSong ?: return
    // While the source is being repaired the song is still on its way, so it looks busy instead of dead.
    val waitsForRepair = repairing && state.playbackError != null
    val failure = state.playbackError.takeUnless { waitsForRepair }
    DisposableEffect(stretchState) {
        onDispose { stretchState?.pullUpPx = 0f }
    }
    val navigationBarHeight = if (includeNavigationBarInset) {
        WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    } else {
        0.dp
    }
    val topCornerRadius = partCorner(CornerPart.MINI_PLAYER, MiniPlayerTopCorner)
    // Content may scale or slide (press spring, song swipe) but never past the outline of the bar.
    val contentShape = partTopShape(CornerPart.MINI_PLAYER, MiniPlayerTopCorner)
    val artworkShape = partShape(CornerPart.MINI_PLAYER_COVER)
    val density = LocalDensity.current
    val openDistance = with(density) { SwipeOpenDistance.toPx() }
    val openVelocity = with(density) { SwipeOpenVelocity.toPx() }
    val settleSpec = InamiMotion.current.spatial<Float>()
    val latestOnClick by rememberUpdatedState(onClick)
    val maxStretch = openDistance * MaxStretchFactor
    val openThreshold = openDistance * SwipeResistance
    val onCover = containerColor.alpha == 0f
    if (stretchState != null) {
        SideEffect {
            stretchState.restingCorner = topCornerRadius
            stretchState.onCover = onCover
        }
    }
    var settling by remember { mutableStateOf<Job?>(null) }
    val containerPath = remember { Path() }
    // Upward drag stretches the container from its anchored bottom edge; all reads happen in
    // draw/layer phases so following the finger never recomposes the bar.
    var swipeOffset by remember { mutableFloatStateOf(0f) }
    val swipeState = rememberDraggableState { delta ->
        val previous = swipeOffset
        swipeOffset = (swipeOffset + delta * SwipeResistance).coerceIn(-maxStretch, 0f)
        stretchState?.pullUpPx = -swipeOffset
        if (previous > -openThreshold && swipeOffset <= -openThreshold) haptic.quickClick()
    }
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(fontScaledHeight(MiniPlayerContentHeight, MiniPlayerText) + navigationBarHeight)
            // Like Surface: swallow taps on empty areas so they never reach the list underneath.
            .pointerInput(Unit) {}
            .onGloballyPositioned { stretchState?.restingBounds = Rect(it.positionInWindow(), it.size.toSize()) }
            // A transparent bar sits on the album cover, which stretches with the pull; only a
            // solid bar needs a plate of its own to cover what the stretch reveals.
            .drawBehind {
                if (!onCover) {
                    val stretch = -swipeOffset
                    val corner = pulledCorner(topCornerRadius, stretch)
                    containerPath.reset()
                    containerPath.addRoundRect(
                        RoundRect(
                            left = 0f,
                            top = -stretch,
                            right = size.width,
                            bottom = size.height,
                            topLeftCornerRadius = corner,
                            topRightCornerRadius = corner,
                        ),
                    )
                    drawPath(containerPath, containerColor)
                }
            }
            .draggable(
                state = swipeState,
                orientation = Orientation.Vertical,
                // Caught again on its way back, the bar follows the finger, not the spring.
                onDragStarted = { settling?.cancel() },
                onDragStopped = { velocity ->
                    if (swipeOffset <= -openThreshold || velocity <= -openVelocity) {
                        latestOnClick()
                    }
                    settling = launch {
                        animate(swipeOffset, 0f, velocity * SwipeResistance, settleSpec) { value, _ ->
                            swipeOffset = value
                            stretchState?.pullUpPx = -value
                        }
                    }
                },
            ),
    ) {
        CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.onSurface) {
            Column(
                Modifier
                    .graphicsLayer { translationY = swipeOffset }
                    .clip(contentShape),
            ) {
                val openInteraction = remember { MutableInteractionSource() }
                var actionsWidthPx by remember { mutableIntStateOf(0) }
                val actionsDp = with(density) { actionsWidthPx.toDp() }
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .pressScale(openInteraction, pressedScale = 0.98f)
                        .clickable(
                            interactionSource = openInteraction,
                            indication = LocalIndication.current,
                            onClick = onClick,
                        )
                        .padding(end = 8.dp, top = 10.dp, bottom = 8.dp),
                ) {
                    val nextSong = state.visualNextSong()
                    SongSwipeContainer(
                        enabled = playbackEnabled,
                        nextSong = nextSong,
                        previousSong = state.visualPreviousSong(),
                        currentSong = song,
                        onCommit = { direction ->
                            if (direction == SwipeSkipDirection.NEXT) onSkipNext() else onSkipPrevious()
                        },
                        modifier = Modifier.fillMaxWidth().padding(end = actionsDp),
                        previewContent = { preview ->
                            val emergesFromPlay = preview.id == nextSong?.id
                            val travelPx = LocalSwipeTravelPx.current.value
                            Box(Modifier.fillMaxWidth().padding(start = MiniPlayerArtworkInset)) {
                                MiniPlayerSongRow(
                                    preview,
                                    preview.artist,
                                    sharedArtwork = false,
                                    retainCover = false,
                                    artworkShape = if (emergesFromPlay) {
                                        emergingArtworkShape(MiniPlayerArtworkSize, travelPx)
                                    } else {
                                        artworkShape
                                    },
                                )
                            }
                        },
                    ) { displayedSong ->
                        val visibleSong = displayedSong ?: song
                        Box(Modifier.fillMaxWidth().padding(start = MiniPlayerArtworkInset)) {
                            MiniPlayerSongRow(
                                visibleSong,
                                if (waitsForRepair) "Repairing YouTube…" else state.miniPlayerSubtitle(visibleSong.artist),
                                sharedArtwork = true,
                                retainCover = true,
                                subtitleIsError = failure != null,
                            )
                        }
                    }
                    Row(
                        modifier = Modifier
                            .align(Alignment.CenterEnd)
                            .onSizeChanged { actionsWidthPx = it.width },
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                    val playContainer by animateColorAsState(
                        if (playButtonFilled) MaterialTheme.colorScheme.secondaryContainer else Color.Transparent,
                        motion.fastEffects(),
                        label = "miniPlayContainer",
                    )
                    val playContent by animateColorAsState(
                        if (playButtonFilled) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onSurface,
                        motion.fastEffects(),
                        label = "miniPlayContent",
                    )
                    FilledTonalIconButton(
                        enabled = playbackEnabled && !waitsForRepair,
                        onClick = {
                            if (failure != null) {
                                haptic.quickClick()
                                onRetry()
                            } else {
                                haptic.raindropSplashClean()
                                onPlayPause()
                            }
                        },
                        shapes = miniPlayerButtonShapes(),
                        colors = IconButtonDefaults.filledTonalIconButtonColors(
                            containerColor = if (failure != null) MaterialTheme.colorScheme.errorContainer else playContainer,
                            contentColor = if (failure != null) MaterialTheme.colorScheme.onErrorContainer else playContent,
                            disabledContainerColor = if (waitsForRepair) MaterialTheme.colorScheme.tertiaryContainer else Color.Unspecified,
                            disabledContentColor = if (waitsForRepair) MaterialTheme.colorScheme.onTertiaryContainer else Color.Unspecified,
                        ),
                        modifier = Modifier.size(48.dp),
                    ) {
                        when {
                            // A dead stream must look dead, not busy: the spinner is replaced by a retry.
                            failure != null -> Icon(
                                Icons.Rounded.Refresh,
                                contentDescription = "Retry playback",
                                modifier = Modifier.size(26.dp),
                            )
                            waitsForRepair || state.isBufferingIndicatorVisible && song.source == SongSource.STREAM -> LoadingIndicator(
                                modifier = Modifier.size(32.dp),
                                color = LocalContentColor.current,
                            )
                            else -> MorphingPlayPauseIcon(
                                isPlaying = state.isPlaying,
                                modifier = Modifier.size(26.dp),
                            )
                        }
                    }
                    AnimatedVisibility(
                        visible = showSkipButton,
                        enter = fadeIn(motion.fastEffects()) + expandHorizontally(motion.fastSpatial(), expandFrom = Alignment.Start),
                        exit = fadeOut(motion.fastEffects()) + shrinkHorizontally(motion.fastSpatial(), shrinkTowards = Alignment.Start),
                    ) {
                        InamiTooltip("Skip to next") {
                            IconButton(
                                onClick = {
                                    haptic.raindropSplashClean()
                                    onSkipNext()
                                },
                                enabled = playbackEnabled && nextSong != null,
                                shapes = IconButtonDefaults.shapes(),
                                // Inside the shrinking part, so the gap closes with it.
                                modifier = Modifier.padding(start = 12.dp).size(48.dp),
                            ) {
                                Icon(
                                    Icons.Filled.SkipNext,
                                    contentDescription = "Skip to next",
                                    modifier = Modifier.size(27.dp),
                                )
                            }
                        }
                    }
                    }
                }
                val progress by rememberLivePlaybackFraction(state, livePosition)
                val progressColor = MaterialTheme.colorScheme.primary
                val trackColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.14f)
                Canvas(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp)
                        .height(3.dp),
                ) {
                    val playhead = size.width * progress
                    val halfGap = if (state.durationMs > 0L) 3.dp.toPx() else 0f
                    val playedEnd = (playhead - halfGap).coerceAtLeast(0f)
                    val remainingStart = (playhead + halfGap).coerceAtMost(size.width)

                    if (playedEnd > 0f) {
                        drawLine(
                            color = progressColor,
                            start = androidx.compose.ui.geometry.Offset(0f, size.height / 2f),
                            end = androidx.compose.ui.geometry.Offset(playedEnd, size.height / 2f),
                            strokeWidth = size.height,
                            cap = StrokeCap.Round,
                        )
                    }
                    if (remainingStart < size.width) {
                        drawLine(
                            color = trackColor,
                            start = androidx.compose.ui.geometry.Offset(remainingStart, size.height / 2f),
                            end = androidx.compose.ui.geometry.Offset(size.width, size.height / 2f),
                            strokeWidth = size.height,
                            cap = StrokeCap.Round,
                        )
                    }
                }
                androidx.compose.foundation.layout.Spacer(Modifier.height(10.dp))
                if (includeNavigationBarInset) {
                    androidx.compose.foundation.layout.Spacer(
                        Modifier.windowInsetsBottomHeight(WindowInsets.navigationBars),
                    )
                }
            }
        }
    }
}

@Composable
private fun MiniPlayerSongRow(
    song: Song,
    subtitle: String,
    sharedArtwork: Boolean,
    retainCover: Boolean,
    subtitleIsError: Boolean = false,
    artworkShape: Shape = partShape(CornerPart.MINI_PLAYER_COVER),
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (sharedArtwork) {
            MiniPlayerArtworkSlot(Modifier.size(MiniPlayerArtworkSize)) { sharedModifier ->
                MiniPlayerArtwork(song, sharedModifier, retainCover, artworkShape)
            }
        } else {
            MiniPlayerArtwork(song, Modifier, retainCover, artworkShape)
        }
        Column(Modifier.weight(1f)) {
            Text(
                text = song.title,
                style = MaterialTheme.typography.titleMediumEmphasized,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = if (subtitleIsError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun MiniPlayerArtwork(song: Song, modifier: Modifier, retainCover: Boolean, shape: Shape) {
    ArtworkImage(
        model = song.artworkUri,
        contentDescription = null,
        modifier = modifier.size(MiniPlayerArtworkSize),
        shape = shape,
        crossfade = false,
        retainPreviousCover = retainCover,
        coverOwner = song.id,
    )
}

/** The play button has a corner of its own; the skip button next to it is a plain button. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun miniPlayerButtonShapes(): IconButtonShapes {
    val resting = partShape(CornerPart.MINI_PLAYER_BUTTON)
    if (resting == CircleShape) return IconButtonShapes(CircleShape, RoundedCornerShape(PressedButtonCorner))
    val corner = partCorner(CornerPart.MINI_PLAYER_BUTTON)
    return IconButtonShapes(resting, RoundedCornerShape(if (corner < 12.dp) corner + PressedButtonCorner else PressedButtonCorner))
}

private val PressedButtonCorner = 8.dp

/**
 * The cover stays a circle while it squeezes out of the play button, then unfolds into the artwork's
 * own rounding over the first [CoverUnfoldSpan] of travel.
 */
@Composable
private fun emergingArtworkShape(size: Dp, travelPx: Float): Shape {
    val themeShape = partShape(CornerPart.MINI_PLAYER_COVER)
    val corner = (themeShape as? CornerBasedShape)?.topStart ?: return themeShape
    val density = LocalDensity.current
    val sizePx = with(density) { size.toPx() }
    val unfoldedPx = with(density) { corner.toPx(Size(sizePx, sizePx), density) }
    val revealPx = with(density) { MiniPlayerArtworkInset.toPx() }
    val spanPx = with(density) { CoverUnfoldSpan.toPx() }
    val t = ((travelPx - revealPx) / spanPx).coerceIn(0f, 1f)
    val eased = 1f - (1f - t) * (1f - t)
    return RoundedCornerShape(with(density) { lerp(sizePx / 2f, unfoldedPx, eased).toDp() })
}

private fun PlaybackState.miniPlayerSubtitle(artist: String): String = when {
    playbackError != null -> com.tanos.inami.model.PlaybackErrorSummary.from(playbackError.orEmpty()).title
    isBufferingIndicatorVisible && currentSong?.source == SongSource.STREAM -> "Buffering stream…"
    else -> artist
}

