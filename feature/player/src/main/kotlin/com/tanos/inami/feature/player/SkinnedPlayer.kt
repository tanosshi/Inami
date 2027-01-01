package com.tanos.inami.feature.player

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.isSpecified
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.designsystem.component.ArtworkImage
import com.tanos.inami.designsystem.component.expandedPlayerArtwork
import com.tanos.inami.model.LyricLine
import com.tanos.inami.model.LyricsLook
import com.tanos.inami.model.PlainPlayerLayout
import com.tanos.inami.model.PlayerActionPosition
import com.tanos.inami.model.PlaybackRate
import com.tanos.inami.model.PlayerControlStyle
import com.tanos.inami.model.PlayerCoverStyle
import com.tanos.inami.model.PlayerCustomAction
import com.tanos.inami.model.PlayerOverflowPosition
import com.tanos.inami.model.PlayerStyle
import com.tanos.inami.model.ProgressBarStateStyles
import com.tanos.inami.model.ProgressBarStyle
import com.tanos.inami.model.Song
import com.tanos.inami.playback.audio.AndroidOutputRoute
import kotlin.math.abs
import kotlinx.coroutines.launch

internal class SkinModel(
    val state: PlayerUiState,
    val song: Song,
    val style: PlayerStyle,
    val accentColors: Triple<Color, Color, Color>,
    val audioQuality: AudioQuality?,
    val outputRoute: AndroidOutputRoute?,
    val showLyrics: Boolean,
    val lyricsLook: LyricsLook,
    val lyricsAvailable: Boolean,
    val currentLyricLine: LyricLine?,
    val lyricsFontScale: Float,
    val oneLineLyricsFontScale: Float,
    val showOneLineLyric: Boolean,
    val centerTrackInfo: Boolean,
    val actions: List<Pair<PlayerCustomAction, PlayerActionPosition>>,
    val overflowPosition: PlayerOverflowPosition?,
    val overflowFallbackInBottom: Boolean,
    val navigateUp: (() -> Unit)?,
    val artworkTapShowsLyrics: Boolean,
    val progressBarStyle: ProgressBarStyle,
    val progressBarStateStyles: ProgressBarStateStyles,
    val fluidProgress: Boolean,
    val showSectionSeparator: Boolean,
    val playShapeCorner: Dp,
    val playShapeWide: Boolean,
    val rateNote: PlaybackRate?,
    val timerNote: String?,
    val coverTurn: CoverTurn?,
) {
    fun at(position: PlayerActionPosition): List<PlayerCustomAction> =
        actions.filter { it.second == position }.map { it.first }

    val lyricsInRegion: Boolean get() = showLyrics

    fun isDimmed(action: PlayerCustomAction): Boolean =
        action == PlayerCustomAction.LYRICS && !lyricsAvailable && !showLyrics

    /** Side padding that keeps a centred header clear of the notes, given the room it needs without them. */
    fun headerSide(usual: Dp, button: Dp): Dp {
        val notes = playbackNotesWidth(rateNote, timerNote)
        return if (notes > 0.dp) (button + notes).coerceIn(usual, HeaderSideMax) else usual
    }
}

private val HeaderSideMax = 128.dp

internal class SkinCallbacks(
    val onAction: (PlayerCustomAction) -> Unit,
    val onLyricsLongPress: () -> Unit,
    val onOpenSongOptions: () -> Unit,
    val onOpenSpeed: () -> Unit,
    val onToggleLyrics: () -> Unit,
    val onOpenQueue: () -> Unit,
    val onPlayPause: () -> Unit,
    val onSkipNext: () -> Unit,
    val onSkipPrevious: () -> Unit,
    val onSeekFraction: (Float) -> Unit,
    val onHeroBottom: (Dp) -> Unit,
    val onShuffleLongPress: (() -> Unit)? = null,
) {
    fun longPressOf(action: PlayerCustomAction): (() -> Unit)? = when (action) {
        PlayerCustomAction.SHUFFLE -> onShuffleLongPress
        PlayerCustomAction.LYRICS -> onLyricsLongPress
        else -> null
    }
}

@Composable
internal fun SkinnedPortraitPlayer(
    model: SkinModel,
    callbacks: SkinCallbacks,
    rootCoordinates: () -> LayoutCoordinates?,
    lyricsPanel: @Composable (Modifier, Color, LyricsLook, Float) -> Unit,
    modifier: Modifier = Modifier,
    applySystemInsets: Boolean = true,
) {
    if (model.style.controlStyle == PlayerControlStyle.GLASS) {
        GlassPortrait(model, callbacks, rootCoordinates, lyricsPanel, modifier, applySystemInsets)
    } else if (model.style.plainLayout == PlainPlayerLayout.FROSTED_STACK) {
        FrostedStackPortrait(model, callbacks, rootCoordinates, lyricsPanel, modifier, applySystemInsets)
    } else {
        PlainPortrait(model, callbacks, rootCoordinates, lyricsPanel, modifier, applySystemInsets)
    }
}

@Composable
internal fun OneLineLyric(model: SkinModel, color: Color, modifier: Modifier = Modifier) {
    val line = model.currentLyricLine?.takeIf { it.text.isNotBlank() }
    val visible = model.showOneLineLyric && !model.showLyrics && model.lyricsAvailable
    if (!visible) return
    val base = MaterialTheme.typography.titleMedium
    val scale = model.oneLineLyricsFontScale
    val textStyle = remember(base, scale) {
        base.copy(
            fontSize = base.fontSize * scale,
            lineHeight = if (base.lineHeight.isSpecified) base.lineHeight * scale else base.lineHeight,
        )
    }
    val motion = InamiMotion.current
    AnimatedContent(
        targetState = line,
        transitionSpec = {
            (slideInVertically(motion.spatial()) { it } + fadeIn(motion.effects())) togetherWith (slideOutVertically(motion.spatial()) { -it } + fadeOut(motion.effects()))
        },
        contentKey = { it?.startMs },
        contentAlignment = Alignment.TopStart,
        label = "skinOneLineLyric",
        modifier = modifier.fillMaxWidth(),
    ) { shown ->
        Text(
            text = shown?.text ?: " ",
            style = textStyle,
            fontWeight = FontWeight.SemiBold,
            color = color,
            textAlign = if (model.centerTrackInfo) TextAlign.Center else TextAlign.Start,
            modifier = Modifier.fillMaxWidth().semantics { contentDescription = "Current lyric" },
        )
    }
}

@Composable
internal fun CoverRegion(
    model: SkinModel,
    callbacks: SkinCallbacks,
    rootCoordinates: () -> LayoutCoordinates?,
    lyricsPanel: @Composable (Modifier, Color, LyricsLook, Float) -> Unit,
    heroExtra: Dp,
    cardCorner: Dp,
    cardMaxSize: Dp,
    cardAlignment: Alignment,
    pausedScale: Float,
    compactHeader: (@Composable () -> Unit)?,
    modifier: Modifier,
) {
    val density = LocalDensity.current
    val haptic = LocalHapticController.current
    val scope = rememberCoroutineScope()
    val dragX = remember(model.song.id) { Animatable(0f) }
    val returnSpring = InamiMotion.current.tuned<Float>(dampingRatio = 0.7f, stiffness = Spring.StiffnessMediumLow)
    val swipeThreshold = with(density) { 88.dp.toPx() }
    val current by rememberUpdatedState(callbacks)
    val tapLyrics by rememberUpdatedState(model.artworkTapShowsLyrics && model.lyricsAvailable)
    val fullBleed = model.style.coverStyle == PlayerCoverStyle.FULL_BLEED
    Box(
        modifier
            .onGloballyPositioned { coordinates ->
                val root = rootCoordinates() ?: return@onGloballyPositioned
                if (!root.isAttached || !coordinates.isAttached) return@onGloballyPositioned
                val bottomPx = root.localPositionOf(coordinates, Offset(0f, coordinates.size.height.toFloat())).y
                current.onHeroBottom(with(density) { bottomPx.toDp() } + heroExtra)
            }
            .pointerInput(model.song.id, model.lyricsInRegion) {
                if (model.lyricsInRegion) return@pointerInput
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    var horizontal: Boolean? = null
                    var dx = 0f
                    var dy = 0f
                    while (true) {
                        val event = awaitPointerEvent()
                        val change = event.changes.firstOrNull { it.id == down.id } ?: break
                        if (!change.pressed) break
                        dx = change.position.x - down.position.x
                        dy = change.position.y - down.position.y
                        if (horizontal == null && (abs(dx) > viewConfiguration.touchSlop || abs(dy) > viewConfiguration.touchSlop)) {
                            horizontal = abs(dx) > abs(dy)
                            if (horizontal == false && dy > 0f) break
                        }
                        if (horizontal != null) {
                            change.consume()
                            if (horizontal == true) scope.launch { dragX.snapTo(dx) }
                        }
                    }
                    when {
                        horizontal == true && dx < -swipeThreshold -> { haptic.raindropSplashClean(); current.onSkipNext() }
                        horizontal == true && dx > swipeThreshold -> { haptic.raindropSplashClean(); current.onSkipPrevious() }
                        horizontal == false && dy < -swipeThreshold -> { haptic.quickClick(); current.onOpenQueue() }
                        horizontal == null && tapLyrics -> current.onToggleLyrics()
                    }
                    scope.launch { dragX.animateTo(0f, returnSpring) }
                }
            },
    ) {
        Crossfade(targetState = model.lyricsInRegion, animationSpec = InamiMotion.current.effects(), label = "skinCoverOrLyrics") { lyrics ->
            if (lyrics) {
                Column(Modifier.fillMaxSize()) {
                    compactHeader?.let {
                        it()
                        Spacer(Modifier.height(12.dp))
                    }
                    lyricsPanel(Modifier.fillMaxWidth().weight(1f), Color.Transparent, model.lyricsLook, model.lyricsFontScale)
                }
            } else if (!fullBleed) {
                BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = cardAlignment) {
                    val side = (minOf(maxWidth, maxHeight) - 6.dp).coerceIn(0.dp, cardMaxSize)
                    val playingScale by animateFloatAsState(
                        if (model.state.isPlaying) 1f else pausedScale,
                        InamiMotion.current.tuned(
                            dampingRatio = Spring.DampingRatioMediumBouncy,
                            stiffness = Spring.StiffnessMediumLow,
                        ),
                        label = "skinCardScale",
                    )
                    val shape = when (model.style.coverShape) {
                        com.tanos.inami.model.PlayerCoverShape.ROUNDED -> RoundedCornerShape(cardCorner)
                        com.tanos.inami.model.PlayerCoverShape.SQUARE -> androidx.compose.ui.graphics.RectangleShape
                        com.tanos.inami.model.PlayerCoverShape.CIRCLE -> androidx.compose.foundation.shape.CircleShape
                    }
                    ArtworkImage(
                        model = model.song.artworkUri,
                        contentDescription = "Album art for ${model.song.title}",
                        shape = if (model.coverTurn?.outline == true) androidx.compose.ui.graphics.RectangleShape else shape,
                        pictureModifier = model.coverTurn.picture(
                            if (model.style.coverShape == com.tanos.inami.model.PlayerCoverShape.CIRCLE) RoundCoverReach else null,
                        ),
                        crossfade = false,
                        retainPreviousCover = true,
                        coverOwner = model.song.id,
                        requestSizePx = with(density) { side.roundToPx() },
                        modifier = Modifier
                            .size(side)
                            .expandedPlayerArtwork()
                            .graphicsLayer {
                                scaleX = playingScale
                                scaleY = playingScale
                                translationX = dragX.value
                                rotationZ = dragX.value / 80f
                                shadowElevation = (if (model.state.isPlaying) 28.dp else 12.dp).toPx()
                                this.shape = model.coverTurn.turnedFrame(shape)
                                clip = true
                            },
                    )
                }
            } else {
                Box(Modifier.fillMaxSize())
            }
        }
    }
}
