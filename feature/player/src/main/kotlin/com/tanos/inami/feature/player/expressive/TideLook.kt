package com.tanos.inami.feature.player.expressive

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitVerticalTouchSlopOrCancellation
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.FloatState
import androidx.compose.runtime.State
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import com.tanos.inami.designsystem.component.tabularFigures
import com.tanos.inami.designsystem.theme.cardCorner
import com.tanos.inami.feature.player.LocalPlayerDragLock
import com.tanos.inami.feature.player.PlayerPreviewTarget
import com.tanos.inami.feature.player.formatTime
import com.tanos.inami.feature.player.rememberEasedClock
import com.tanos.inami.feature.player.reportPlayerRegion
import com.tanos.inami.model.QualityBadgePosition
import kotlin.math.PI
import kotlin.math.sin

/** The water line of the page: how high it stands and how it moves, in the page's own pixels. */
internal class Tide(
    private val seek: LookSeek,
    private val playing: State<Float>,
    private val clock: FloatState,
    val fill: LookPair,
) {
    var page: LayoutCoordinates? = null
    var size: Size = Size.Zero

    /** The filled part of the page, seen from something standing at [origin]. Read while drawing. */
    fun fillInto(path: Path, origin: Offset, swing: Float, length: Float) {
        path.reset()
        if (size.isEmpty()) return
        val shown = seek.shown
        // The wave dies down at both ends of the song, where it would leave the page.
        val calm = (minOf(shown, 1f - shown) / 0.03f).coerceIn(0f, 1f) * playing.value.coerceIn(0f, 1f)
        val level = size.height * (1f - shown) - origin.y
        val phase = clock.floatValue / TideWavePeriod
        path.moveTo(-origin.x, size.height - origin.y)
        var x = 0f
        while (true) {
            val at = x.coerceAtMost(size.width)
            path.lineTo(at - origin.x, level + swing * calm * sin((at / length + phase) * 2f * PI.toFloat()))
            if (at >= size.width) break
            x += TideStep
        }
        path.lineTo(size.width - origin.x, size.height - origin.y)
        path.close()
    }
}

private val LocalTide = compositionLocalOf<Tide?> { null }

/** The page that fills from the bottom as the song plays. Sliding up or down anywhere on it seeks. */
@Composable
internal fun TidePage(content: @Composable () -> Unit) {
    val look = LocalLook.current
    val colors = LocalLookColors.current
    val focused = LocalWindowInfo.current.isWindowFocused
    val clock = rememberEasedClock(running = look.state.isPlaying && focused, wrapSeconds = TideWavePeriod)
    val tide = remember(look.seek, look.playing, clock, colors.accent) { Tide(look.seek, look.playing, clock, colors.accent) }
    val path = remember { Path() }
    Box(
        Modifier
            .fillMaxSize()
            .onGloballyPositioned { tide.page = it }
            .then(if (look.style.touchSeek) Modifier.tideDrag(look.seek) else Modifier)
            .drawBehind {
                tide.size = size
                tide.fillInto(path, Offset.Zero, TideSwing.toPx(), TideLength.toPx())
                drawPath(path, tide.fill.container)
            },
    ) {
        CompositionLocalProvider(LocalTide provides tide, content = content)
    }
}

@Composable
private fun Modifier.tideDrag(seek: LookSeek): Modifier {
    val lock = LocalPlayerDragLock.current
    return pointerInput(seek, lock) {
        if (!seek.enabled) return@pointerInput
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false)
            // From the first touch, or closing the player would win the race for a downward slide.
            lock?.hold()
            var finished = false
            var started = false
            try {
                val slop = awaitVerticalTouchSlopOrCancellation(down.id) { change, _ -> change.consume() } ?: return@awaitEachGesture
                started = true
                var last = slop.position.y
                var fraction = seek.shown
                seek.hold(fraction)
                while (true) {
                    val change = awaitPointerEvent().changes.firstOrNull { it.id == slop.id } ?: break
                    if (!change.pressed) {
                        finished = true
                        break
                    }
                    fraction = (fraction + (last - change.position.y) / size.height).coerceIn(0f, 1f)
                    last = change.position.y
                    seek.hold(fraction)
                    change.consume()
                }
            } finally {
                lock?.release()
                if (started) if (finished) seek.release() else seek.cancel()
            }
        }
    }
}

/** Repaints whatever lies under the water line in the fill's own ink. Outside a [TidePage] it does nothing. */
@Composable
internal fun Modifier.tideInk(): Modifier {
    val tide = LocalTide.current ?: return this
    val plain = rememberGraphicsLayer()
    val tinted = rememberGraphicsLayer()
    val path = remember { Path() }
    var origin by remember { mutableStateOf(Offset.Zero) }
    return onGloballyPositioned { own ->
        tide.page?.takeIf { it.isAttached && own.isAttached }?.let { origin = it.localPositionOf(own, Offset.Zero) }
    }
        .drawWithContent {
            plain.record { this@drawWithContent.drawContent() }
            tinted.colorFilter = ColorFilter.tint(tide.fill.ink)
            tinted.record { drawLayer(plain) }
            tide.fillInto(path, origin, TideSwing.toPx(), TideLength.toPx())
            clipPath(path, ClipOp.Difference) { drawLayer(plain) }
            clipPath(path) { drawLayer(tinted) }
        }
        // Keeps the content in a layer of its own, so the moving line repaints without drawing the text again.
        .graphicsLayer { }
}

/** Elapsed time across the page and the cover in the corner. */
@Composable
internal fun TidePicture(modifier: Modifier) {
    val look = LocalLook.current
    val mirrored = look.style.mirrored
    val corner = cardCorner(20.dp)
    BoxWithConstraints(modifier) {
        val base = MaterialTheme.typography.displayLargeEmphasized.tabularFigures()
        val sizes = remember(look.style.textSizePercent) { hugeSizes(TideTime, look.style.textSizePercent) }
        // Fitted once to the longest time of the song, or the size would change as the digits do.
        val widest = remember(look.state.durationMs) { AnnotatedString(formatTime(look.state.durationMs).map { if (it.isDigit()) '8' else it }.joinToString("")) }
        val room = Constraints(maxWidth = constraints.maxWidth, maxHeight = (constraints.maxHeight * 0.6f).toInt())
        val fitted = rememberFittingStyle(widest, base, sizes, room)
        if (maxHeight > 200.dp) {
            LookCover(Modifier.align(if (mirrored) Alignment.TopStart else Alignment.TopEnd).size(88.dp)) {
                shape = RoundedCornerShape(corner.toPx())
                clip = true
                translationX = look.swipe.offset.value
            }
        }
        Column(
            Modifier.align(if (mirrored) Alignment.BottomEnd else Alignment.BottomStart).tideInk().reportPlayerRegion(PlayerPreviewTarget.PROGRESS),
            horizontalAlignment = if (mirrored) Alignment.End else Alignment.Start,
        ) {
            ElapsedText(look.seek, fitted, Modifier.seekSemantics(look.seek), remaining = look.model.style.remainingTime)
            Text(
                text = "of ${formatTime(look.state.durationMs)}",
                style = MaterialTheme.typography.titleMedium.tabularFigures(),
                color = LocalContentColor.current.copy(alpha = 0.78f),
            )
        }
    }
}

@Composable
internal fun TideDetails() {
    val look = LocalLook.current
    val centered = look.model.centerTrackInfo
    // Buttons keep their own colours: tinting one would paint its container and icon alike.
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(
            Modifier.weight(1f).tideInk().reportPlayerRegion(PlayerPreviewTarget.DETAILS),
            verticalArrangement = Arrangement.spacedBy(2.dp),
            horizontalAlignment = if (centered) Alignment.CenterHorizontally else Alignment.Start,
        ) {
            LyricLine(look.model.style.lyricLinePosition)
            LookTitle(look.song, look.model.style, if (look.controlScale < 0.8f) TitleStep.LARGE else TitleStep.HUGE, centered = centered)
            LookArtist(look.song, Modifier.padding(bottom = 4.dp), MaterialTheme.typography.titleLarge)
            look.slots.qualityBadge(QualityBadgePosition.TRACK_INFO)
            if (look.style.touchSeek && !look.model.showLyrics) UnderProgress()
        }
        TrailingExtras()
    }
}

/** Colours that stand out on the page and on the fill alike, since the line moves right through them. */
@Composable
internal fun TideControls() {
    val look = LocalLook.current
    val colors = LocalLookColors.current
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        val scheme = MaterialTheme.colorScheme
        val play = if (colors.selected == colors.accent) LookPair(scheme.surface, scheme.onSurface) else colors.selected
        LookTransport(TideTransport, accent = play, side = colors.highlight)
        val beside = look.besideTitle
        if (beside.isNotEmpty()) LooseRow(beside)
    }
}

private val TideTransport = TransportDesign(120.dp, 100f, 148f, playPlaying = 36.dp, playPaused = 60.dp)
private val TideSwing = 9.dp
private val TideLength = 103.dp
private const val TideWavePeriod = 2.4f
private const val TideStep = 8f
private const val TideTime = 96
