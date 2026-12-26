package com.tanos.inami.feature.player.expressive

import androidx.compose.animation.core.animateFloatAsState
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.designsystem.theme.cardCorner
import com.tanos.inami.feature.player.PlayerPreviewTarget
import com.tanos.inami.feature.player.reportPlayerRegion
import com.tanos.inami.model.LyricLinePosition
import kotlin.math.sin

/** Seconds between two marks and between two long ones, so a song of any length gets a readable scale. */
internal fun dialScale(durationMs: Long): Pair<Int, Int> =
    DialScales.firstOrNull { (step, _) -> durationMs / 1000L / step <= MostMarks } ?: DialScales.last()

/** The cover with one sharp corner; it stays whole, nothing is drawn over it. */
@Composable
internal fun DialPicture(modifier: Modifier) {
    val look = LocalLook.current
    val sharp = cardCorner(28.dp)
    BoxWithConstraints(modifier, contentAlignment = Alignment.Center) {
        val side = minOf(maxWidth, maxHeight) * (look.style.pictureSizePercent / 100f)
        LookCover(Modifier.size(side)) {
            shape = leafShape(size, sharp.toPx(), look.playing.value, bottomEnd = true, mirrored = look.style.mirrored)
            clip = true
            translationX = look.swipe.offset.value
        }
    }
}

/** Round with a single sharp corner at the bottom while playing, an even card while paused. */
internal fun leafShape(size: Size, sharp: Float, playing: Float, bottomEnd: Boolean, mirrored: Boolean): RoundedCornerShape {
    val round = lerp(sharp, size.minDimension / 2f, playing).coerceAtLeast(0f)
    val right = bottomEnd != mirrored
    return RoundedCornerShape(
        topStart = round,
        topEnd = round,
        bottomEnd = if (right) sharp else round,
        bottomStart = if (right) round else sharp,
    )
}

/** The big dial at the bottom edge, with time and buttons in its middle. */
@Composable
internal fun DialControls(bleeds: Boolean) {
    val look = LocalLook.current
    val seek = look.seek
    val colors = LocalLookColors.current
    val height = look.controlHeight(if (bleeds) DialHeight else DialFreeHeight)
    val held = animateFloatAsState(if (seek.dragging) 1f else 0f, InamiMotion.current.fastSpatial(), label = "dialHeld")
    val scale = remember(seek.durationMs) { dialScale(seek.durationMs) }
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        BesidePlayRow()
        BoxWithConstraints(
            Modifier.fillMaxWidth().then(if (bleeds) Modifier.pastTheEdges(PageEdge) else Modifier).height(height),
            contentAlignment = Alignment.TopCenter,
        ) {
            val ring = DialRing * look.controlScale.coerceIn(0.75f, 1f)
            val touch = remember(ring, bleeds) { DialTouch(ring, bleeds) }
            Box(
                Modifier
                    .fillMaxSize()
                    .reportPlayerRegion(PlayerPreviewTarget.PROGRESS)
                    .seekSemantics(seek)
                    .seekDrag(seek, touch)
                    .drawBehind {
                        val thick = ring.toPx()
                        val outer = dialRadius(size.width, thick, bleeds)
                        val center = Offset(size.width / 2f, outer)
                        val middle = outer - thick / 2f
                        val square = Size(middle * 2f, middle * 2f)
                        val from = Offset(center.x - middle, center.y - middle)
                        val now = -DialReach + DialReach * 2f * seek.shown
                        val below = if (bleeds) DialBelow.toPx() else 0f
                        clipRect(bottom = size.height + below) {
                            if (bleeds) {
                                drawArc(colors.card.container, 0f, 360f, false, from, square, style = Stroke(thick))
                                // Starts far below the edge, so the filled part never shows an end there.
                                drawArc(colors.accent.container, 90f, 180f + now, false, from, square, style = Stroke(thick))
                            } else {
                                val whole = Stroke(thick, cap = StrokeCap.Round)
                                drawArc(colors.card.container, -90f - DialReach, DialReach * 2f, false, from, square, style = whole)
                                drawArc(colors.accent.container, -90f - DialReach, (now + DialReach).coerceAtLeast(0.1f), false, from, square, style = whole)
                                // The end of the filled part is the needle's, not round.
                                drawArc(colors.card.container, -90f + now, (DialReach - now).coerceAtMost(DialCap), false, from, square, style = Stroke(thick))
                            }
                            val seconds = (seek.durationMs / 1000f).coerceAtLeast(1f)
                            var second = 0
                            while (second <= seconds) {
                                val degrees = -DialReach + DialReach * 2f * (second / seconds)
                                val long = second % scale.second == 0
                                val passed = degrees <= now
                                rotate(degrees, center) {
                                    drawLine(
                                        color = if (passed) colors.accent.ink else colors.card.ink.copy(alpha = AheadInk),
                                        start = Offset(center.x, thick * MarkTop),
                                        end = Offset(center.x, thick * if (long) LongMark else ShortMark),
                                        strokeWidth = (if (long) 6.dp else 4.dp).toPx(),
                                        cap = StrokeCap.Round,
                                    )
                                }
                                second += scale.first
                            }
                            rotate(now, center) {
                                val width = lerp(8.dp.toPx(), 14.dp.toPx(), held.value)
                                val gap = 5.dp.toPx()
                                drawLine(colors.page.container.copy(alpha = 1f), Offset(center.x, 0f), Offset(center.x, thick), width + gap * 2f)
                                drawLine(
                                    colors.pointer,
                                    Offset(center.x, width / 2f),
                                    Offset(center.x, thick + 10.dp.toPx() - width / 2f),
                                    width,
                                    StrokeCap.Round,
                                )
                            }
                        }
                    },
            )
            Column(
                Modifier.padding(top = ring + 18.dp).widthIn(max = maxWidth),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                ElapsedText(
                    seek,
                    MaterialTheme.typography.displaySmallEmphasized,
                    remaining = look.model.style.remainingTime,
                )
                DialButtons(height - ring)
            }
        }
    }
}

@Composable
private fun DialButtons(room: Dp) {
    val colors = LocalLookColors.current
    val play = (room * 0.52f).coerceIn(MinTouch, 104.dp)
    val side = (play * 0.76f).coerceAtLeast(MinTouch)
    val skip = morphCorners(playing = side / 2, paused = 24.dp)
    Row(
        Modifier.reportPlayerRegion(PlayerPreviewTarget.CONTROLS),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        SkipButton(false, skip, colors.side, Modifier.size(side))
        PlayButton(
            corners = morphCorners(playing = 32.dp, paused = play / 2),
            colors = colors.accent,
            modifier = Modifier.width(play * 1.2f).height(play),
            glyph = glyphFor(play),
        )
        SkipButton(true, skip, colors.side, Modifier.size(side))
    }
}

/** The dial's own texts, which other layouts keep beside their bar. */
@Composable
internal fun DialDetails() {
    val look = LocalLook.current
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        LookDetails(TitleStep.LARGE)
        LyricLine(LyricLinePosition.ABOVE_PROGRESS)
        if (look.hasUnderProgress) UnderProgress()
    }
}

/** Past the edges of the screen where the dial reaches the bottom; elsewhere the whole arc fits its place. */
private fun dialRadius(width: Float, ring: Float, bleeds: Boolean): Float =
    if (bleeds) width * DialRadius else (width - ring) / 2f / sin(Math.toRadians(DialReach.toDouble())).toFloat() + ring / 2f

/** A touch on the ring goes to that place; from there the turn follows the finger, finer the further out it is. */
private class DialTouch(private val ring: Dp, private val bleeds: Boolean) : SeekTouch {
    private fun PointerInputScope.radius() = dialRadius(size.width.toFloat(), ring.toPx(), bleeds)
    private fun PointerInputScope.center() = Offset(size.width / 2f, radius())

    override fun PointerInputScope.begin(at: Offset): Float? {
        val center = center()
        val away = (at - center).getDistance()
        if (away < radius() - ring.toPx() || away > radius() + DialSlack.toPx()) return null
        val degrees = turnBetween(center, Offset(center.x, 0f), at)
        return ((degrees + DialReach) / (DialReach * 2f)).coerceIn(0f, 1f)
    }

    override fun PointerInputScope.move(from: Offset, to: Offset, fraction: Float): Float {
        val center = center()
        val outside = (((to - center).getDistance() - radius()) / DialFine.toPx()).coerceAtLeast(0f)
        return fraction + turnBetween(center, from, to) / (DialReach * 2f) / (1f + outside)
    }
}

/** For layouts without room next to play: the buttons set to stand there get a row of their own. */
@Composable
internal fun BesidePlayRow(modifier: Modifier = Modifier) {
    val look = LocalLook.current
    val actions = look.besidePlay
    if (actions.isEmpty()) return
    Row(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        actions.forEach { LookAction(it, Modifier.weight(1f).height(look.controlHeight(56.dp)), startCorner = 20.dp) }
    }
}

private val DialScales = listOf(5 to 30, 10 to 60, 15 to 60, 30 to 120, 60 to 300, 120 to 600, 300 to 1800, 600 to 3600)
private val DialHeight = 288.dp
private val DialFreeHeight = 260.dp
private val DialRing = 84.dp
private val DialBelow = 240.dp
private val DialSlack = 24.dp
private val DialFine = 72.dp
private const val DialRadius = 0.62f
private const val DialReach = 58f
private const val DialCap = 24f
private const val MostMarks = 40
private const val MarkTop = 0.2f
private const val LongMark = 0.58f
private const val ShortMark = 0.42f
private const val AheadInk = 0.5f
