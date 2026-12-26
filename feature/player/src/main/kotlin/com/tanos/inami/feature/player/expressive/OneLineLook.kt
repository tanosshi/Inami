package com.tanos.inami.feature.player.expressive

import android.view.accessibility.AccessibilityManager
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventTimeoutCancellationException
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import com.tanos.inami.app.LocalBackendUiPolicy
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.feature.player.PlayerPreviewTarget
import com.tanos.inami.feature.player.rememberEasedClock
import com.tanos.inami.feature.player.reportPlayerRegion
import com.tanos.inami.model.LyricLinePosition
import com.tanos.inami.model.PlayerActionPosition
import com.tanos.inami.model.QualityBadgePosition
import kotlin.math.PI
import kotlin.math.sin
import kotlinx.coroutines.delay

/** Set by the look editor while it is about the buttons, which the quiet page would hide. */
internal val LocalQuietButtonsShown = staticCompositionLocalOf { false }

/** The buttons of the quiet page: called up by holding it, gone again a moment after the last touch. */
@Stable
private class QuietButtons {
    var called by mutableStateOf(false)
        private set
    var touches by mutableIntStateOf(0)
        private set

    fun call() {
        called = true
        touches++
    }

    fun touched() {
        if (called) touches++
    }

    fun dismiss() {
        called = false
    }
}

private val LocalQuietPage = compositionLocalOf<Boolean?> { null }

/**
 * A page that is its own play button: a tap plays or pauses. No button shows, playing or paused, until the page is held.
 * With the buttons set to stay, holding opens the song's menu instead.
 */
@Composable
internal fun OneLinePage(content: @Composable () -> Unit) {
    val look = LocalLook.current
    val lyrics = look.model.showLyrics
    val hides = look.style.hideButtons
    val buttons = remember { QuietButtons() }
    val exploring = rememberTouchExploration()
    val shown = !hides || lyrics || buttons.called || exploring || LocalQuietButtonsShown.current
    LaunchedEffect(buttons.touches) {
        delay(ButtonsStayMs)
        buttons.dismiss()
    }
    val callbacks by rememberUpdatedState(look.callbacks)
    val haptic = LocalHapticController.current
    val canPlay = LocalBackendUiPolicy.current.playback
    val hold = {
        haptic.quickClick()
        if (hides) buttons.call() else callbacks.onOpenSongOptions()
    }
    val currentHold by rememberUpdatedState(hold)
    val taps = if (lyrics) {
        Modifier
    } else {
        Modifier
            .semantics {
                if (canPlay) onClick("Play or pause") { callbacks.onPlayPause(); true }
                onLongClick(if (hides) "Show the buttons" else "Song options") { currentHold(); true }
            }
            .pointerInput(buttons) {
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                    buttons.touched()
                }
            }
            .pointerInput(canPlay) {
                awaitEachGesture {
                    val down = awaitFirstDown()
                    var held = false
                    val up = try {
                        withTimeout(viewConfiguration.longPressTimeoutMillis) { waitForUpOrCancellation() }
                    } catch (_: PointerEventTimeoutCancellationException) {
                        held = true
                        null
                    }
                    if (held) {
                        currentHold()
                        while (true) {
                            val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                            change.consume()
                            if (!change.pressed) break
                        }
                    } else if (up != null && canPlay) {
                        up.consume()
                        haptic.quickClick()
                        callbacks.onPlayPause()
                    }
                }
            }
    }
    Box(Modifier.fillMaxSize().then(taps)) {
        CompositionLocalProvider(LocalQuietPage provides shown, content = content)
    }
}

@Composable
private fun rememberTouchExploration(): Boolean {
    val context = LocalContext.current
    val manager = remember(context) { context.getSystemService(AccessibilityManager::class.java) }
    var exploring by remember(manager) { mutableStateOf(manager?.isTouchExplorationEnabled == true) }
    DisposableEffect(manager) {
        val listener = AccessibilityManager.TouchExplorationStateChangeListener { exploring = it }
        manager?.addTouchExplorationStateChangeListener(listener)
        onDispose { manager?.removeTouchExplorationStateChangeListener(listener) }
    }
    return exploring
}

/** Fades with the page's buttons. Hidden ones keep their room but aren't placed, so the page gets the touches there. */
@Composable
internal fun Modifier.quietly(): Modifier {
    val shown = LocalQuietPage.current ?: return this
    val alpha = animateFloatAsState(if (shown) 1f else 0f, InamiMotion.current.effects(), label = "quietButtons")
    val placed by remember(alpha) { derivedStateOf { alpha.value > 0f } }
    return layout { measurable, constraints ->
        val placeable = measurable.measure(constraints)
        layout(placeable.width, placeable.height) {
            if (placed) placeable.placeWithLayer(0, 0) { this.alpha = alpha.value }
        }
    }
}

/** A small cover up in the corner and the title as large as it fits at the foot of the page. */
@Composable
internal fun OneLinePicture(modifier: Modifier) {
    val look = LocalLook.current
    val mirrored = look.style.mirrored
    val shape = rememberLookShape(look.style, look.playing, look.song.id, pausedCorner = 0.28f, cover = look.model.coverTurn)
    val title = remember(look.song.title) { AnnotatedString(look.song.title.ifBlank { "Unknown song" }) }
    val sizes = remember(look.hugePercent) { hugeSizes(OneLineSize, look.hugePercent) }
    BoxWithConstraints(modifier) {
        val cover = (OneLineCover * (look.style.pictureSizePercent / 100f)).coerceAtMost(maxHeight * 0.4f)
        LookCover(Modifier.align(if (mirrored) Alignment.TopEnd else Alignment.TopStart).size(cover), reach = shape.reach) {
            this.shape = shape.current
            clip = true
            translationX = look.swipe.offset.value
        }
        val room = Constraints(
            maxWidth = constraints.maxWidth,
            maxHeight = (constraints.maxHeight - with(LocalDensity.current) { (cover + 16.dp).roundToPx() }).coerceAtLeast(1),
        )
        val centered = look.model.centerTrackInfo
        Text(
            text = title,
            style = rememberFittingStyle(title, MaterialTheme.typography.displayLargeEmphasized, sizes, room),
            color = LocalContentColor.current,
            textAlign = if (centered) TextAlign.Center else TextAlign.Start,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .align(Alignment.BottomStart)
                .fillMaxWidth()
                .reportPlayerRegion(PlayerPreviewTarget.DETAILS)
                .graphicsLayer { translationX = look.swipe.offset.value * 0.5f }
                .semantics { heading() },
        )
    }
}

@Composable
internal fun OneLineArtist() {
    val look = LocalLook.current
    val centered = look.model.centerTrackInfo
    Row(
        Modifier.fillMaxWidth().reportPlayerRegion(PlayerPreviewTarget.DETAILS),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f), horizontalAlignment = if (centered) Alignment.CenterHorizontally else Alignment.Start) {
            LyricLine(LyricLinePosition.ABOVE_TITLE)
            LookArtist(look.song, style = MaterialTheme.typography.headlineSmall)
            look.slots.qualityBadge(QualityBadgePosition.TRACK_INFO)
        }
        Row(Modifier.quietly(), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            TrailingExtras()
            (look.at(PlayerActionPosition.TRACK_INFO_START) + look.at(PlayerActionPosition.TRACK_INFO)).forEach { TitleAction(it, 56.dp) }
        }
    }
}

/** The one line: a thick wave that lies flat while paused. */
@Composable
internal fun OneLineProgress() {
    val look = LocalLook.current
    val seek = look.seek
    val colors = LocalLookColors.current
    val rest = LocalContentColor.current.copy(alpha = LineRestInk)
    val focused = LocalWindowInfo.current.isWindowFocused
    val clock = rememberEasedClock(running = look.state.isPlaying && focused, wrapSeconds = LinePeriod)
    val path = remember { Path() }
    Column(Modifier.fillMaxWidth().reportPlayerRegion(PlayerPreviewTarget.PROGRESS)) {
        LyricLine(LyricLinePosition.ABOVE_PROGRESS)
        Box(
            Modifier
                .fillMaxWidth()
                .height(LineTouch)
                .seekSemantics(seek)
                .seekDrag(seek, LineSeek)
                .drawBehind {
                    val stroke = LineStroke.toPx()
                    val swing = LineSwing.toPx() * look.playing.value.coerceIn(0f, 1f)
                    val length = LineWave.toPx()
                    val from = stroke / 2f
                    val until = size.width - stroke / 2f
                    val now = from + (until - from) * seek.shown
                    val y = size.height / 2f
                    val gap = stroke * 1.5f
                    if (now + gap < until) drawLine(rest, Offset(now + gap, y), Offset(until, y), stroke, StrokeCap.Round)
                    path.rewind()
                    val step = LineStep.toPx()
                    var x = from
                    path.moveTo(x, y)
                    while (x < now) {
                        x = (x + step).coerceAtMost(now)
                        val calm = (minOf(x - from, now - x) / length * 2f).coerceIn(0f, 1f)
                        path.lineTo(x, y + swing * calm * sin((x / length - clock.floatValue / LinePeriod) * 2f * PI.toFloat()))
                    }
                    if (now - from < 1f) {
                        drawCircle(colors.barColor, stroke / 2f, Offset(from, y))
                    } else {
                        drawPath(path, colors.barColor, style = Stroke(stroke, cap = StrokeCap.Round, join = StrokeJoin.Round))
                    }
                },
        )
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            ElapsedText(seek, MaterialTheme.typography.titleLargeEmphasized)
            Box(Modifier.weight(1f).padding(horizontal = 8.dp), contentAlignment = Alignment.Center) { UnderProgress() }
            // Without buttons this is what tells a paused song from a playing one.
            Crossfade(
                targetState = look.style.hideButtons && !look.state.isPlaying && !look.state.isBuffering,
                animationSpec = InamiMotion.current.fastEffects(),
                label = "pausedOrTotal",
            ) { paused ->
                Box(contentAlignment = Alignment.CenterEnd) {
                    if (paused) {
                        Text("Paused", style = MaterialTheme.typography.titleLarge, maxLines = 1)
                    } else {
                        TotalText(seek, look.model.style.remainingTime, MaterialTheme.typography.titleLarge)
                    }
                }
            }
        }
    }
}

private object LineSeek : SeekTouch {
    override fun PointerInputScope.begin(at: Offset): Float = (at.x / size.width).coerceIn(0f, 1f)
    override fun PointerInputScope.move(from: Offset, to: Offset, fraction: Float): Float = to.x / size.width
}

private val OneLineCover = 112.dp
private val LineTouch = 56.dp
private val LineStroke = 12.dp
private val LineSwing = 9.dp
private val LineWave = 48.dp
private val LineStep = 2.dp
private const val LinePeriod = 1.8f
private const val LineRestInk = 0.2f
private const val OneLineSize = 92
private const val ButtonsStayMs = 4_000L
