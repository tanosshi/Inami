package com.tanos.inami.feature.shell.uipresets

import com.tanos.inami.designsystem.component.ReportScrub
import com.tanos.inami.feature.player.style.playerArtistLink
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Comment
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.ThumbUp
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material.icons.rounded.RepeatOne
import androidx.compose.material.icons.rounded.ThumbUp
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.designsystem.component.holdAction
import com.tanos.inami.feature.player.HOLD_SHUFFLE_LABEL
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.feature.player.PlaybackProgressBar
import com.tanos.inami.feature.player.PlayerUiState
import com.tanos.inami.feature.player.blocksPlayerDrag
import com.tanos.inami.feature.player.WavyProgressMetrics
import com.tanos.inami.feature.shell.R
import com.tanos.inami.model.ClassicPlayerColors
import com.tanos.inami.model.ClassicPlayerControls
import com.tanos.inami.model.ClassicTrackButton
import com.tanos.inami.model.ProgressBarStateStyles
import com.tanos.inami.model.ProgressBarStyle
import com.tanos.inami.model.RepeatMode

internal val ClassicContentPadding = 28.dp
private val ClassicSeparateTransportPadding = 12.dp
private val ClassicTransportHeight = 90.dp
private val ClassicPillWidth = 100.dp
private val ClassicPillHeight = 56.dp
private val ClassicGroupedGap = 16.dp
private val ClassicSeparatePausedGap = 16.dp
private val ClassicSeparatePlayingGap = 8.dp
private val ClassicPlayingCorner = 28.dp
private val ClassicChipHeight = 40.dp
private val ClassicHairline = 1.dp

/** Every colour the Classic player paints with; Album reads the cover's scheme, Neutral is fixed greys. */
@Immutable
internal data class ClassicPalette(
    val background: Color?,
    val content: Color,
    val contentVariant: Color,
    val surface: Color,
    val outline: Color,
    val segmentTrack: Color,
    val segmentSelected: Color,
    val panel: Color,
    val tabLabel: Color,
    val handle: Color,
    val trackActive: Color,
    val trackInactive: Color,
    val thumb: Color,
    val playPaused: Color,
    val onPlayPaused: Color,
    val playPlaying: Color,
    val onPlayPlaying: Color,
)

internal fun classicPalette(colors: ClassicPlayerColors, scheme: ColorScheme): ClassicPalette = when (colors) {
    ClassicPlayerColors.ALBUM -> ClassicPalette(
        background = null,
        content = Color.White,
        contentVariant = Color.White.copy(alpha = 0.76f),
        surface = Color.White.copy(alpha = 0.08f),
        outline = Color.White.copy(alpha = 0.08f),
        segmentTrack = Color.White.copy(alpha = 0.07f),
        segmentSelected = Color.White.copy(alpha = 0.18f),
        panel = Color.White.copy(alpha = 0.06f),
        tabLabel = Color.White.copy(alpha = 0.72f),
        handle = Color.White.copy(alpha = 0.4f),
        trackActive = Color.White.copy(alpha = 0.9f),
        trackInactive = Color.White.copy(alpha = 0.35f),
        thumb = scheme.primary,
        playPaused = scheme.primaryContainer,
        onPlayPaused = scheme.onPrimaryContainer,
        playPlaying = scheme.primaryContainer,
        onPlayPlaying = scheme.onPrimaryContainer,
    )
    ClassicPlayerColors.NEUTRAL -> NeutralPalette
}

private val NeutralPalette = ClassicPalette(
    background = Color(0xFF1E1F1F),
    content = Color.White,
    contentVariant = Color.White.copy(alpha = 0.72f),
    surface = Color(0xFF2A2D2E),
    outline = Color.White.copy(alpha = 0.04f),
    segmentTrack = Color(0xFF2A2D2E),
    segmentSelected = Color(0xFF3B3E40),
    panel = Color(0xFF252727),
    tabLabel = Color.White.copy(alpha = 0.64f),
    handle = Color.White.copy(alpha = 0.36f),
    trackActive = Color(0xFFD9D9D9),
    trackInactive = Color(0xFF575757),
    thumb = Color(0xFFE6E6E6),
    playPaused = Color(0xFFE3E5E4),
    onPlayPaused = Color(0xFF1E1F1F),
    playPlaying = Color(0xFF393D3D),
    onPlayPlaying = Color.White,
)

@Composable
internal fun ClassicTopBar(
    palette: ClassicPalette,
    onClose: () -> Unit,
    onMore: () -> Unit,
    menu: @Composable () -> Unit,
    modifier: Modifier = Modifier,
) {
    val haptic = LocalHapticController.current
    Box(
        modifier = modifier
            .fillMaxWidth()
            .padding(top = 4.dp)
            .height(64.dp)
            .padding(horizontal = 16.dp),
    ) {
        IconButton(onClick = { haptic.sectionClose(); onClose() }, modifier = Modifier.align(Alignment.CenterStart)) {
            Icon(Icons.Rounded.KeyboardArrowDown, contentDescription = "Close player", tint = palette.content)
        }
        ClassicSongVideoToggle(palette, Modifier.align(Alignment.Center))
        Box(Modifier.align(Alignment.CenterEnd)) {
            IconButton(onClick = { haptic.quickClick(); onMore() }) {
                Icon(Icons.Rounded.MoreHoriz, contentDescription = "More options", tint = palette.content)
            }
            menu()
        }
    }
}

/** Song is the only view Inami has; Video is shown for the look and stays disabled. */
@Composable
private fun ClassicSongVideoToggle(palette: ClassicPalette, modifier: Modifier = Modifier) {
    Row(
        modifier = modifier
            .height(40.dp)
            .clip(CircleShape)
            .background(palette.segmentTrack)
            .padding(2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .width(104.dp)
                .height(36.dp)
                .clip(CircleShape)
                .background(palette.segmentSelected)
                .semantics { selected = true; role = Role.Tab },
            contentAlignment = Alignment.Center,
        ) {
            Text("Song", color = palette.content, fontSize = 16.sp, lineHeight = 20.sp, fontWeight = FontWeight.Medium)
        }
        Box(
            modifier = Modifier
                .width(88.dp)
                .height(36.dp)
                .semantics { disabled(); role = Role.Tab },
            contentAlignment = Alignment.Center,
        ) {
            Text("Video", color = palette.content.copy(alpha = 0.6f), fontSize = 16.sp, lineHeight = 20.sp)
        }
    }
}

@Composable
internal fun ClassicTrackInfo(
    title: String,
    artist: String,
    palette: ClassicPalette,
    trackButton: ClassicTrackButton,
    liked: Boolean,
    likeEnabled: Boolean,
    addToPlaylistEnabled: Boolean,
    onToggleLike: () -> Unit,
    onAddToPlaylist: () -> Unit,
    suggestionAdd: com.tanos.inami.feature.player.SuggestionAdd? = null,
    modifier: Modifier = Modifier,
) {
    val haptic = LocalHapticController.current
    Row(modifier.fillMaxWidth().height(58.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(
                text = title,
                color = palette.content,
                fontSize = 24.sp,
                lineHeight = 30.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = artist,
                modifier = Modifier.playerArtistLink(artist),
                color = palette.contentVariant,
                fontSize = 16.sp,
                lineHeight = 22.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(Modifier.width(16.dp))
        val enabled = if (trackButton == ClassicTrackButton.LIKE) likeEnabled else addToPlaylistEnabled
        Box(
            modifier = Modifier
                .size(58.dp)
                .clip(CircleShape)
                .background(palette.surface)
                .border(ClassicHairline, palette.outline, CircleShape)
                .clickable(enabled = enabled, role = Role.Button) {
                    if (trackButton == ClassicTrackButton.LIKE) {
                        haptic.raindropSplashClean()
                        onToggleLike()
                    } else {
                        haptic.sectionOpen()
                        onAddToPlaylist()
                    }
                },
            contentAlignment = Alignment.Center,
        ) {
            val tint = palette.content.copy(alpha = if (enabled) 1f else 0.38f)
            when (trackButton) {
                ClassicTrackButton.ADD_TO_PLAYLIST -> Icon(
                    Icons.AutoMirrored.Rounded.PlaylistAdd,
                    contentDescription = if (enabled) "Add to playlist" else "Add to playlist, unavailable",
                    tint = tint,
                )
                ClassicTrackButton.LIKE -> {
                    val addState = suggestionAdd
                    if (addState != null) {
                        // A rail built the queue: this button edits the playlist it came from, not favourites.
                        Crossfade(addState.added, animationSpec = InamiMotion.current.fastEffects(), label = "classicAdd") { added ->
                            Icon(
                                if (added) Icons.Rounded.Check else Icons.Rounded.Add,
                                contentDescription = if (added) "In ${addState.playlistName}" else "Add to ${addState.playlistName}",
                                tint = tint,
                            )
                        }
                    } else {
                        Crossfade(liked, animationSpec = InamiMotion.current.fastEffects(), label = "classicHeart") { on ->
                            Icon(
                                if (on) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                                contentDescription = if (on) "Remove like" else "Like",
                                tint = tint,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun ClassicActionChips(
    palette: ClassicPalette,
    showLike: Boolean,
    liked: Boolean,
    likeBusy: Boolean,
    showComments: Boolean,
    commentsLoading: Boolean,
    commentCount: Int,
    showShare: Boolean,
    showDownload: Boolean,
    downloadBusy: Boolean,
    onToggleLike: () -> Unit,
    onOpenComments: () -> Unit,
    onShare: () -> Unit,
    onDownload: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val haptic = LocalHapticController.current
    val scroll = rememberScrollState()
    Row(
        modifier = modifier
            .fillMaxWidth()
            .fadingEdges(scroll)
            .horizontalScroll(scroll),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (showLike) {
            ClassicChip(
                palette = palette,
                icon = if (liked) Icons.Rounded.ThumbUp else Icons.Outlined.ThumbUp,
                label = if (liked) "Liked" else "Like",
                busy = likeBusy,
                onClick = { haptic.raindropSplashClean(); onToggleLike() },
            )
        }
        if (showComments) {
            ClassicChip(
                palette = palette,
                icon = Icons.AutoMirrored.Outlined.Comment,
                label = when {
                    commentsLoading && commentCount == 0 -> null
                    commentCount == 0 -> "Comments"
                    else -> formatCount(commentCount)
                },
                busy = commentsLoading && commentCount == 0,
                busyKeepsIcon = true,
                onClick = { haptic.sectionOpen(); onOpenComments() },
            )
        }
        if (showShare) {
            ClassicChip(
                palette = palette,
                icon = Icons.Outlined.Share,
                label = "Share",
                onClick = { haptic.quickClick(); onShare() },
            )
        }
        if (showDownload) {
            ClassicChip(
                palette = palette,
                icon = Icons.Rounded.Download,
                label = if (downloadBusy) "Finding…" else "Download",
                busy = downloadBusy,
                onClick = { haptic.quickClick(); onDownload() },
            )
        }
    }
}

@Composable
private fun ClassicChip(
    palette: ClassicPalette,
    icon: ImageVector,
    label: String?,
    onClick: () -> Unit,
    busy: Boolean = false,
    busyKeepsIcon: Boolean = false,
) {
    Row(
        modifier = Modifier
            .height(ClassicChipHeight)
            .clip(CircleShape)
            .background(palette.surface)
            .border(ClassicHairline, palette.outline, CircleShape)
            .clickable(enabled = !busy || busyKeepsIcon, role = Role.Button, onClick = onClick)
            .padding(start = 14.dp, end = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        if (busy && !busyKeepsIcon) {
            CircularProgressIndicator(Modifier.size(18.dp), color = palette.content, strokeWidth = 2.dp)
        } else {
            Icon(icon, contentDescription = null, tint = palette.content, modifier = Modifier.size(20.dp))
        }
        if (label != null) {
            Text(label, color = palette.content, fontSize = 15.sp, lineHeight = 20.sp, fontWeight = FontWeight.Medium)
        } else {
            CircularProgressIndicator(Modifier.size(14.dp), color = palette.contentVariant, strokeWidth = 2.dp)
        }
    }
}

/** Fades chips into the edge they scroll under; the scroll position is read while drawing only. */
private fun Modifier.fadingEdges(scroll: ScrollState, width: Dp = 36.dp): Modifier = this
    .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
    .drawWithContent {
        drawContent()
        val fade = width.toPx().coerceAtMost(size.width / 2f)
        if (scroll.canScrollForward) {
            drawRect(
                Brush.horizontalGradient(listOf(Color.Black, Color.Transparent), startX = size.width - fade, endX = size.width),
                topLeft = Offset(size.width - fade, 0f),
                size = Size(fade, size.height),
                blendMode = BlendMode.DstIn,
            )
        }
        if (scroll.canScrollBackward) {
            drawRect(
                Brush.horizontalGradient(listOf(Color.Transparent, Color.Black), startX = 0f, endX = fade),
                size = Size(fade, size.height),
                blendMode = BlendMode.DstIn,
            )
        }
    }

@Composable
internal fun ClassicSeekBar(
    state: PlayerUiState,
    palette: ClassicPalette,
    style: ProgressBarStyle,
    stateStyles: ProgressBarStateStyles,
    fluid: Boolean,
    waveWhilePaused: Boolean,
    onSeekFraction: (Float) -> Unit,
    modifier: Modifier = Modifier,
) {
    var scrubFraction by remember { mutableStateOf<Float?>(null) }
    ReportScrub(scrubFraction)
    val fraction = scrubFraction ?: state.progressFraction
    Box(modifier.fillMaxWidth().height(62.dp).blocksPlayerDrag()) {
        PlaybackProgressBar(
            progress = fraction,
            onProgressChange = { scrubFraction = it },
            onProgressChangeFinished = {
                onSeekFraction(it)
                scrubFraction = null
            },
            style = style,
            stateStyles = stateStyles,
            isPlaying = state.isPlaying,
            fluid = fluid,
            isScrubbing = scrubFraction != null,
            activeColor = palette.trackActive,
            inactiveColor = palette.trackInactive,
            canvasHeight = 24.dp,
            roundedTrackWidth = 4.dp,
            roundedThumbRadius = 6.dp,
            wavyMetrics = WavyProgressMetrics.Hairline,
            thumbColor = palette.thumb,
            waveWhilePaused = waveWhilePaused,
            modifier = Modifier.align(Alignment.TopCenter),
        )
        Row(
            modifier = Modifier.fillMaxWidth().padding(top = 36.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            val positionMs = scrubFraction?.takeIf { state.durationMs > 0L }?.let { (state.durationMs * it).toLong() }
                ?: state.positionMs
            Text(formatMs(positionMs), color = palette.contentVariant, fontSize = 15.sp, lineHeight = 20.sp)
            Text(formatMs(state.durationMs), color = palette.contentVariant, fontSize = 15.sp, lineHeight = 20.sp)
        }
    }
}

/**
 * Laid out once in its playing geometry; while paused the side buttons slide in and the play button
 * draws as a circle. Every change is a graphicsLayer or draw read, so playing and pausing never re-measures.
 */
@Composable
internal fun ClassicTransport(
    state: PlayerUiState,
    palette: ClassicPalette,
    controls: ClassicPlayerControls,
    showShuffle: Boolean,
    showRepeat: Boolean,
    enabled: Boolean,
    onToggleShuffle: () -> Unit,
    onHoldShuffle: () -> Unit,
    onPrevious: () -> Unit,
    onPlayPause: () -> Unit,
    onNext: () -> Unit,
    onCycleRepeat: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val haptic = LocalHapticController.current
    val motion = InamiMotion.current
    val playing = state.isPlaying
    val expansion = remember { Animatable(if (playing) 1f else 0f) }
    LaunchedEffect(playing) { expansion.animateTo(if (playing) 1f else 0f, motion.spatial()) }
    val playColor by animateColorAsState(if (playing) palette.playPlaying else palette.playPaused, motion.effects(), label = "classicPlay")
    val onPlayColor by animateColorAsState(if (playing) palette.onPlayPlaying else palette.onPlayPaused, motion.effects(), label = "classicOnPlay")
    val grouped = controls == ClassicPlayerControls.GROUPED
    val sidePadding = if (grouped) ClassicContentPadding else ClassicSeparateTransportPadding
    BoxWithConstraints(modifier.fillMaxWidth().height(ClassicTransportHeight).padding(horizontal = sidePadding)) {
        val sideWidth = if (grouped) ClassicPillWidth else ClassicTransportHeight
        val playingGap = if (grouped) ClassicGroupedGap else ClassicSeparatePlayingGap
        val pausedGap = if (grouped) ClassicGroupedGap else ClassicSeparatePausedGap
        val slot = (maxWidth - sideWidth * 2 - playingGap * 2).coerceAtLeast(ClassicTransportHeight)
        val shift = (slot - ClassicTransportHeight) / 2 + playingGap - pausedGap
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            val slideIn = Modifier.graphicsLayer { translationX = (1f - expansion.value) * shift.toPx() }
            val slideOut = Modifier.graphicsLayer { translationX = -(1f - expansion.value) * shift.toPx() }
            if (grouped) {
                ClassicPill(palette, slideIn) {
                    if (showShuffle) {
                        ClassicPillIcon(
                            painter = painterResource(R.drawable.symbol_shuffle),
                            description = if (state.shuffleEnabled) "Shuffle on" else "Shuffle off",
                            palette = palette,
                            active = state.shuffleEnabled,
                            enabled = enabled,
                            onHold = state.holdForRadio {
                                haptic.successPulse()
                                onHoldShuffle()
                            },
                        ) { haptic.raindropSplashClean(); onToggleShuffle() }
                    }
                    ClassicPillIcon(
                        painter = painterResource(R.drawable.symbol_skip_previous_fill),
                        description = "Previous",
                        palette = palette,
                        enabled = enabled,
                    ) { haptic.raindropSplashClean(); onPrevious() }
                }
            } else {
                ClassicRoundButton(palette, R.drawable.symbol_skip_previous_fill, "Previous", enabled, slideIn) {
                    haptic.raindropSplashClean()
                    onPrevious()
                }
            }
            Spacer(Modifier.width(playingGap))
            ClassicPlayButton(
                state = state,
                expansion = { expansion.value },
                color = { playColor },
                iconTint = onPlayColor,
                enabled = enabled,
                modifier = Modifier.width(slot).height(ClassicTransportHeight),
            ) { haptic.raindropSplashClean(); onPlayPause() }
            Spacer(Modifier.width(playingGap))
            if (grouped) {
                ClassicPill(palette, slideOut) {
                    ClassicPillIcon(
                        painter = painterResource(R.drawable.symbol_skip_next_fill),
                        description = "Next",
                        palette = palette,
                        enabled = enabled && state.hasNext,
                    ) { haptic.raindropSplashClean(); onNext() }
                    if (showRepeat) {
                        ClassicPillIcon(
                            painter = if (state.repeatMode == RepeatMode.ONE) {
                                rememberVectorPainter(Icons.Rounded.RepeatOne)
                            } else {
                                painterResource(R.drawable.symbol_repeat)
                            },
                            description = when (state.repeatMode) {
                                RepeatMode.OFF -> "Repeat off"
                                RepeatMode.ALL -> "Repeat all"
                                RepeatMode.ONE -> "Repeat one"
                            },
                            palette = palette,
                            active = state.repeatMode != RepeatMode.OFF,
                            enabled = enabled,
                        ) { haptic.raindropSplashClean(); onCycleRepeat() }
                    }
                }
            } else {
                ClassicRoundButton(palette, R.drawable.symbol_skip_next_fill, "Next", enabled && state.hasNext, slideOut) {
                    haptic.raindropSplashClean()
                    onNext()
                }
            }
        }
    }
}

@Composable
private fun ClassicPill(palette: ClassicPalette, modifier: Modifier, content: @Composable () -> Unit) {
    Row(
        modifier = modifier
            .width(ClassicPillWidth)
            .height(ClassicPillHeight)
            .clip(CircleShape)
            .background(palette.surface)
            .border(ClassicHairline, palette.outline, CircleShape)
            .padding(horizontal = 8.dp),
        horizontalArrangement = Arrangement.SpaceEvenly,
        verticalAlignment = Alignment.CenterVertically,
    ) { content() }
}

/** Shuffle and repeat show they are on with the accent colour and a dot under the glyph, not a filled box. */
@Composable
private fun ClassicPillIcon(
    painter: Painter,
    description: String,
    palette: ClassicPalette,
    enabled: Boolean,
    active: Boolean = false,
    onHold: (() -> Unit)? = null,
    onClick: () -> Unit,
) {
    val motion = InamiMotion.current
    val tint by animateColorAsState(
        when {
            !enabled -> palette.content.copy(alpha = 0.38f)
            active -> palette.thumb
            else -> palette.content
        },
        motion.fastEffects(),
        label = "classicPillTint",
    )
    val dot by animateFloatAsState(if (active && enabled) 1f else 0f, motion.fastSpatial(), label = "classicPillDot")
    IconButton(
        onClick = onClick,
        enabled = enabled,
        modifier = Modifier.width(42.dp).height(ClassicPillHeight).holdAction(HOLD_SHUFFLE_LABEL, onHold.takeIf { enabled }),
    ) {
        Icon(
            painter,
            contentDescription = description,
            tint = tint,
            modifier = Modifier
                .size(24.dp)
                .drawBehind {
                    if (dot > 0f) {
                        drawCircle(
                            color = tint,
                            radius = 2.dp.toPx() * dot,
                            center = Offset(size.width / 2f, size.height + 5.dp.toPx()),
                        )
                    }
                },
        )
    }
}

@Composable
private fun ClassicRoundButton(
    palette: ClassicPalette,
    iconRes: Int,
    description: String,
    enabled: Boolean,
    modifier: Modifier,
    onClick: () -> Unit,
) {
    Box(
        modifier = modifier
            .size(ClassicTransportHeight)
            .clip(CircleShape)
            .background(palette.surface)
            .border(ClassicHairline, palette.outline, CircleShape)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            painterResource(iconRes),
            contentDescription = description,
            tint = palette.content.copy(alpha = if (enabled) 1f else 0.38f),
            modifier = Modifier.size(32.dp),
        )
    }
}

/** A circle while paused that widens into a rounded rectangle while playing, squeezing a little when pressed. */
@Composable
private fun ClassicPlayButton(
    state: PlayerUiState,
    expansion: () -> Float,
    color: () -> Color,
    iconTint: Color,
    enabled: Boolean,
    modifier: Modifier,
    onClick: () -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val press by animateFloatAsState(if (pressed) 1f else 0f, InamiMotion.current.fastSpatial(), label = "classicPlayPress")
    Box(
        modifier = modifier
            .drawBehind {
                val progress = expansion()
                val squeeze = 1f - 0.06f * press
                val height = size.height * squeeze
                val width = (size.height + (size.width - size.height) * progress) * squeeze
                val corner = lerp(size.height / 2f, ClassicPlayingCorner.toPx(), progress) * (1f - 0.25f * press)
                drawRoundRect(
                    color = color(),
                    topLeft = Offset((size.width - width) / 2f, (size.height - height) / 2f),
                    size = Size(width, height),
                    cornerRadius = CornerRadius(corner),
                )
            }
            .clickable(
                interactionSource = interaction,
                indication = null,
                enabled = enabled,
                role = Role.Button,
                onClick = onClick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        if (state.isStreamingBuffering) {
            LoadingIndicator(Modifier.size(44.dp), color = iconTint)
        } else {
            Crossfade(state.isPlaying, animationSpec = InamiMotion.current.fastEffects(), label = "classicPlayIcon") { playing ->
                Icon(
                    painterResource(if (playing) R.drawable.symbol_pause_fill else R.drawable.symbol_play_arrow_fill),
                    contentDescription = if (playing) "Pause" else "Play",
                    tint = iconTint,
                    modifier = Modifier.size(40.dp),
                )
            }
        }
    }
}

private fun lerp(start: Float, stop: Float, fraction: Float): Float = start + (stop - start) * fraction

internal enum class ClassicTab(val label: String) { UP_NEXT("UP NEXT"), LYRICS("LYRICS"), RELATED("RELATED") }

@Composable
internal fun ClassicBottomTabs(
    palette: ClassicPalette,
    enabledTabs: Set<ClassicTab>,
    visibleTabs: List<ClassicTab>,
    onTab: (ClassicTab) -> Unit,
    modifier: Modifier = Modifier,
) {
    val haptic = LocalHapticController.current
    val shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
    var drag by remember { mutableStateOf(0f) }
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .background(palette.panel)
            .border(BorderStroke(ClassicHairline, palette.outline), shape)
            .pointerInput(visibleTabs, enabledTabs) {
                detectVerticalDragGestures(
                    onDragStart = { drag = 0f },
                    onDragCancel = { drag = 0f },
                    onDragEnd = {
                        if (drag < -48.dp.toPx()) visibleTabs.firstOrNull(enabledTabs::contains)?.let(onTab)
                        drag = 0f
                    },
                    onVerticalDrag = { change, amount ->
                        change.consume()
                        drag += amount
                    },
                )
            }
            .navigationBarsPadding(),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Spacer(Modifier.height(11.dp))
        Box(Modifier.width(32.dp).height(4.dp).clip(CircleShape).background(palette.handle))
        Spacer(Modifier.height(2.dp))
        Row(
            modifier = Modifier.fillMaxWidth().height(48.dp).padding(horizontal = 30.dp),
            horizontalArrangement = if (visibleTabs.size > 1) Arrangement.SpaceBetween else Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            visibleTabs.forEach { tab ->
                val enabled = tab in enabledTabs
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(12.dp))
                        .clickable(enabled = enabled, role = Role.Tab) {
                            haptic.sectionOpen()
                            onTab(tab)
                        }
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                ) {
                    Text(
                        text = tab.label,
                        color = palette.tabLabel.copy(alpha = if (enabled) palette.tabLabel.alpha else 0.3f),
                        fontSize = 16.sp,
                        lineHeight = 20.sp,
                        letterSpacing = 0.4.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }
        }
    }
}

private fun formatCount(count: Int): String = when {
    count >= 1_000_000 -> "%.1fM".format(java.util.Locale.US, count / 1_000_000f)
    count >= 10_000 -> "${count / 1_000}K"
    count >= 1_000 -> "%.1fK".format(java.util.Locale.US, count / 1_000f)
    else -> count.toString()
}
