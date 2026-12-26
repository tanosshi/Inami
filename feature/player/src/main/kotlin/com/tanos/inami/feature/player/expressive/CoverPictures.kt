package com.tanos.inami.feature.player.expressive

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.GraphicsLayerScope
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import com.tanos.inami.app.LocalBackendUiPolicy
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.designsystem.component.ArtworkImage
import com.tanos.inami.designsystem.component.HERO_ARTWORK_REQUEST_PX
import com.tanos.inami.designsystem.theme.cardCorner
import com.tanos.inami.feature.player.PlayerPreviewTarget
import com.tanos.inami.feature.player.reportPlayerRegion
import com.tanos.inami.model.PlayerActionPosition
import com.tanos.inami.model.Song
import com.tanos.inami.model.visualNextSong
import com.tanos.inami.model.visualPreviousSong
import kotlin.math.abs
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
internal fun CookiePicture(modifier: Modifier) {
    val look = LocalLook.current
    val shape = rememberLookShape(look.style, look.playing, look.song.id, cover = look.model.coverTurn)
    BoxWithConstraints(modifier, contentAlignment = Alignment.Center) {
        val side = minOf(maxWidth, maxHeight) * (look.style.pictureSizePercent / 100f)
        LookCover(Modifier.size(side), reach = shape.reach) {
            this.shape = shape.current
            clip = true
            val scale = lerp(PausedCookieScale, 1f, look.playing.value)
            scaleX = scale
            scaleY = scale
            translationX = look.swipe.offset.value
        }
    }
}

/** The cover under a round arch that settles into a plain rounded card while paused. */
@Composable
internal fun ArchPicture(modifier: Modifier) {
    val look = LocalLook.current
    val corner = cardCorner(28.dp)
    BoxWithConstraints(modifier, contentAlignment = Alignment.Center) {
        val height = minOf(maxHeight, maxWidth * ArchRatio) * (look.style.pictureSizePercent / 100f)
        val width = minOf(height / ArchRatio, maxWidth)
        LookCover(Modifier.size(width, height)) {
            val foot = corner.toPx()
            val top = lerp(foot, size.width / 2f, look.playing.value).coerceAtLeast(0f)
            shape = RoundedCornerShape(topStart = top, topEnd = top, bottomEnd = foot, bottomStart = foot)
            clip = true
            translationX = look.swipe.offset.value
        }
    }
}

/** How many of the bottom row's buttons the arch's toolbar holds, around its two skip buttons. */
internal const val ArchToolbarActions = 2

@Composable
internal fun ArchToolbar() {
    val look = LocalLook.current
    val colors = LocalLookColors.current
    val height = look.controlHeight(80.dp)
    val actions = look.at(PlayerActionPosition.BOTTOM).take(ArchToolbarActions)
    val pill: @Composable (Modifier) -> Unit = { modifier ->
        // Round ends hold round buttons: every inner corner is the pill's own minus the padding.
        val padding = 8.dp
        val part = height - padding * 2
        val clear = colors.side.copy(container = colors.side.container.copy(alpha = 0f))
        LookSurface(colors.side, height / 2, modifier.height(height)) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = padding),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                val slot = Modifier.weight(1f).height(part)
                look.at(PlayerActionPosition.TRANSPORT_START).forEach { LookAction(it, slot, clear, startCorner = part / 2) }
                actions.getOrNull(0)?.let { LookAction(it, slot, clear, startCorner = part / 2) }
                SkipButton(false, { ButtonCorners(part / 2) }, clear, slot)
                SkipButton(true, { ButtonCorners(part / 2) }, clear, slot)
                actions.getOrNull(1)?.let { LookAction(it, slot, clear, startCorner = part / 2) }
                look.at(PlayerActionPosition.TRANSPORT_END).forEach { LookAction(it, slot, clear, startCorner = part / 2) }
            }
        }
    }
    val play: @Composable () -> Unit = {
        PlayButton(morphCorners(playing = 20.dp, paused = 40.dp), colors.accent, Modifier.size(height), glyph = 36.dp)
    }
    Row(
        Modifier.fillMaxWidth().reportPlayerRegion(PlayerPreviewTarget.CONTROLS),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (look.style.mirrored) play()
        pill(Modifier.weight(1f))
        if (!look.style.mirrored) play()
    }
}

/** Gives the content the page's own margins back on both sides. */
internal fun Modifier.pastTheEdges(edge: Dp): Modifier = layout { measurable, constraints ->
    val extra = edge.roundToPx()
    val placeable = measurable.measure(constraints.copy(minWidth = constraints.minWidth + extra * 2, maxWidth = constraints.maxWidth + extra * 2))
    layout(placeable.width - extra * 2, placeable.height) { placeable.place(-extra, 0) }
}

private class CarouselSlot(val offset: Int, val song: Song, val key: Any)

/** The covers follow the finger one to one; letting go past the threshold carries the next one into the middle. */
@Composable
internal fun CarouselPicture(modifier: Modifier) {
    val look = LocalLook.current
    val previous = look.state.playback.visualPreviousSong()
    val next = look.state.playback.visualNextSong()
    val slots = remember(previous, look.song, next) {
        val songs = listOf(-1 to previous, 0 to look.song, 1 to next).mapNotNull { (offset, song) -> song?.let { offset to it } }
        // A cover keeps its picture while it moves between slots; the same song twice needs a key of its own.
        val ids = songs.map { it.second.id }
        songs.map { (offset, song) -> CarouselSlot(offset, song, if (ids.count { it == song.id } > 1) "slot$offset" else song.id) }
    }
    val haptic = LocalHapticController.current
    val scope = rememberCoroutineScope()
    val offset = look.swipe.offset
    val motion = InamiMotion.current
    val canSkip = LocalBackendUiPolicy.current.playback
    val centreCorner = cardCorner(48.dp)
    val sideCorner = cardCorner(28.dp)
    Column(modifier, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(
            text = next?.let { "Up next: ${it.title}" } ?: "Last song in the queue",
            style = MaterialTheme.typography.labelLargeEmphasized,
            color = LocalContentColor.current.copy(alpha = 0.78f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.align(Alignment.CenterHorizontally),
        )
        BoxWithConstraints(Modifier.weight(1f).fillMaxWidth().then(if (look.wide) Modifier.clipToBounds() else Modifier.pastTheEdges(CarouselEdge)), contentAlignment = Alignment.Center) {
            val percent = look.style.pictureSizePercent / 100f
            val width = minOf(maxWidth - (CarouselPeek + CarouselGap) * 2, maxHeight * CarouselMaxRatio) * percent
            val height = minOf(maxHeight, width * CarouselRatio)
            val step = with(LocalDensity.current) { (width + CarouselGap).toPx() }
            fun settle(direction: Int) {
                scope.launch {
                    if (direction == 0) {
                        offset.animateTo(0f, motion.spatial())
                        return@launch
                    }
                    haptic.raindropSplashClean()
                    offset.animateTo(-direction * step, motion.fastSpatial())
                    if (direction > 0) look.callbacks.onSkipNext() else look.callbacks.onSkipPrevious()
                    // The new song brings its own offset; this only runs on when the skip didn't happen.
                    delay(SkipPatienceMs)
                    offset.animateTo(0f, motion.spatial())
                }
            }
            val drag = rememberDraggableState { delta ->
                val reachable = if (offset.value + delta < 0f) next != null else previous != null
                scope.launch { offset.snapTo((offset.value + if (reachable) delta else delta * 0.25f).coerceIn(-step, step)) }
            }
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(height)
                    .draggable(
                        state = drag,
                        orientation = Orientation.Horizontal,
                        enabled = canSkip,
                        onDragStopped = { velocity ->
                            val aim = offset.value + velocity * FlingReach
                            settle(
                                when {
                                    aim < -step / 3f && next != null -> 1
                                    aim > step / 3f && previous != null -> -1
                                    else -> 0
                                },
                            )
                        },
                    )
                    .lookGestures(look.model, look.callbacks, look.swipe, sideways = false),
                contentAlignment = Alignment.Center,
            ) {
                slots.forEach { slot ->
                    key(slot.key) {
                        val layer: GraphicsLayerScope.() -> Unit = {
                            val position = slot.offset + offset.value / step
                            val away = abs(position).coerceAtMost(1f)
                            translationX = position * step
                            val calm = lerp(PausedCarouselHeight, 1f, look.playing.value)
                            val centre = lerp(sideCorner.toPx(), centreCorner.toPx(), look.playing.value)
                            shape = InsetRounded(
                                inset = (1f - lerp(calm, SideCarouselHeight, away)).coerceAtLeast(0f) * size.height / 2f,
                                corner = lerp(centre, sideCorner.toPx(), away).coerceAtLeast(0f),
                            )
                            clip = true
                        }
                        if (slot.offset == 0) {
                            LookCover(Modifier.size(width, height), layer = layer)
                        } else {
                            SideCover(slot, width, height, canSkip, { settle(slot.offset) }, layer)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SideCover(
    slot: CarouselSlot,
    width: Dp,
    height: Dp,
    enabled: Boolean,
    onClick: () -> Unit,
    layer: GraphicsLayerScope.() -> Unit,
) {
    ArtworkImage(
        model = slot.song.artworkUri,
        contentDescription = null,
        shape = RectangleShape,
        crossfade = false,
        requestSizePx = HERO_ARTWORK_REQUEST_PX,
        modifier = Modifier
            .size(width, height)
            .graphicsLayer(layer)
            .clickable(
                enabled = enabled,
                role = Role.Button,
                onClickLabel = if (slot.offset > 0) "Play next: ${slot.song.title}" else "Play previous: ${slot.song.title}",
                onClick = onClick,
            ),
    )
}

/** One play button as big as the page allows. Swiping it skips. */
@Composable
internal fun BigButtonPicture(modifier: Modifier) {
    val look = LocalLook.current
    val colors = LocalLookColors.current
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val press = animateFloatAsState(if (pressed) 1f else 0f, InamiMotion.current.fastSpatial(), label = "bigPress")
    val shaped = remember(look.playing) { derivedStateOf { look.playing.value * (1f - PressMorph * press.value) } }
    val shape = rememberLookShape(look.style, shaped, look.song.id, pausedCorner = BigPausedCorner)
    val enabled = LocalBackendUiPolicy.current.playback
    BoxWithConstraints(modifier.reportPlayerRegion(PlayerPreviewTarget.CONTROLS), contentAlignment = Alignment.Center) {
        val side = minOf(maxWidth, maxHeight) * (look.style.pictureSizePercent / 100f)
        val label = if (look.state.isPlaying) "Pause" else "Play"
        Box(
            Modifier
                .size(side)
                .graphicsLayer {
                    this.shape = shape.current
                    clip = true
                    translationX = look.swipe.offset.value * BigButtonFollow
                }
                .background(colors.accent.container.copy(alpha = if (enabled) 1f else 0.5f))
                .clickable(interaction, LocalIndication.current, enabled = enabled, role = Role.Button, onClick = look.callbacks.onPlayPause)
                .semantics { contentDescription = label },
            contentAlignment = Alignment.Center,
        ) {
            CompositionLocalProvider(LocalContentColor provides colors.accent.ink) { PlayGlyph(side * 0.34f) }
        }
    }
}

@Composable
internal fun BigButtonSkips() = LookTransport(BigButtonTransport)

private val BigButtonTransport =
    TransportDesign(96.dp, 1f, 0f, playPlaying = 0.dp, playPaused = 0.dp, sidePlaying = 48.dp, sidePaused = 28.dp)

private const val PausedCookieScale = 0.91f
private const val ArchRatio = 440f / 300f
private const val CarouselRatio = 404f / 300f
private const val CarouselMaxRatio = 0.92f
private val CarouselEdge = 24.dp
private val CarouselPeek = 40.dp
private val CarouselGap = 8.dp
private const val SideCarouselHeight = 0.92f
private const val PausedCarouselHeight = 0.86f
private const val SkipPatienceMs = 1_500L
private const val FlingReach = 0.15f
private const val BigButtonFollow = 0.4f
private const val PressMorph = 0.45f
private const val BigPausedCorner = 0.33f
