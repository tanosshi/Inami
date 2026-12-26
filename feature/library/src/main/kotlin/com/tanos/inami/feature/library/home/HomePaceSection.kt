package com.tanos.inami.feature.library.home

import android.os.SystemClock
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import com.tanos.inami.data.PaceLibrary
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.designsystem.component.pressScale
import com.tanos.inami.designsystem.component.tabularFigures
import com.tanos.inami.designsystem.theme.cardShapes
import com.tanos.inami.model.HomeLayout
import kotlin.math.roundToInt

/** The tempo of someone's steps, from the times they tapped at. */
internal class TapTempo {
    private val taps = ArrayDeque<Long>()

    /** Beats a minute after this tap, or null until there are enough to tell. */
    fun tap(atMs: Long): Int? {
        if (taps.isNotEmpty() && atMs - taps.last() > PAUSE_MS) taps.clear()
        taps.addLast(atMs)
        if (taps.size > MOST_TAPS) taps.removeFirst()
        if (taps.size < FEWEST_TAPS) return null
        val beat = (taps.last() - taps.first()) / (taps.size - 1f)
        return if (beat <= 0f) null else (60_000f / beat).roundToInt().coerceIn(HomeLayout.PACE_RANGE)
    }

    private companion object {
        const val PAUSE_MS = 2_000L
        const val FEWEST_TAPS = 4
        const val MOST_TAPS = 9
    }
}

/** Pick a tempo on the scale, or tap the number in step, and get the songs that go with it. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun PaceSection(library: PaceLibrary, savedBpm: Int, starting: Boolean, onChange: (Int) -> Unit, onPlay: (Int) -> Unit) {
    val haptic = LocalHapticController.current
    val colors = MaterialTheme.colorScheme
    var bpm by remember { mutableIntStateOf(savedBpm) }
    var held by remember { mutableStateOf(false) }
    val taps = remember { TapTempo() }
    val count = remember(library, bpm) { library.count(bpm) }
    val interaction = remember { MutableInteractionSource() }
    val arrange = LocalArrangeSection.current
    Surface(
        modifier = Modifier.fillMaxWidth().padding(horizontal = HomeEdgePadding),
        shape = cardShapes.extraLarge,
        color = colors.primaryContainer,
        contentColor = colors.onPrimaryContainer,
    ) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(
                    Modifier
                        .weight(1f)
                        .pressScale(interaction, pressedScale = 0.97f)
                        .clip(cardShapes.medium)
                        .combinedClickable(
                            interactionSource = interaction,
                            indication = LocalIndication.current,
                            role = Role.Button,
                            onClickLabel = "Tap in step to set the tempo",
                            onLongClickLabel = ARRANGE_LABEL.takeIf { arrange != null },
                            onLongClick = arrange,
                        ) {
                            haptic.quickClick()
                            taps.tap(SystemClock.uptimeMillis())?.let {
                                bpm = it
                                onChange(it)
                            }
                        }
                        // Keeps the text clear of the rounded corners the ripple is cut to.
                        .padding(horizontal = 12.dp, vertical = 4.dp),
                ) {
                    Text("$bpm", style = MaterialTheme.typography.displayLargeEmphasized.tabularFigures())
                    Text(paceLine(count), style = MaterialTheme.typography.titleSmallEmphasized)
                }
                HomePlayButton(
                    label = "Play songs at $bpm beats a minute",
                    container = colors.primary,
                    content = colors.onPrimary,
                    size = 72.dp,
                    busy = starting,
                    enabled = count > 0,
                    onClick = { onPlay(bpm) },
                )
            }
            PaceScale(
                modifier = Modifier.padding(horizontal = 12.dp),
                bpm = bpm,
                held = held,
                onHold = { value ->
                    held = true
                    if (value != bpm) {
                        bpm = value
                        if (value % 5 == 0) haptic.microDialPrecision()
                    }
                },
                onRelease = {
                    held = false
                    onChange(bpm)
                },
            )
            Text(
                "Slide the scale, or tap the number in step with your feet",
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.padding(start = 12.dp, end = 12.dp, bottom = 8.dp),
            )
        }
    }
}

@Composable
private fun PaceScale(bpm: Int, held: Boolean, onHold: (Int) -> Unit, onRelease: () -> Unit, modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    val motion = InamiMotion.current
    val range = HomeLayout.PACE_RANGE
    val place = animateFloatAsState((bpm - range.first) / (range.last - range.first).toFloat(), motion.fastSpatial(), label = "pacePlace")
    val grip = animateFloatAsState(if (held) 1f else 0f, motion.fastSpatial(), label = "paceGrip")
    val hold by rememberUpdatedState(onHold)
    val release by rememberUpdatedState(onRelease)
    Box(
        modifier
            .fillMaxWidth()
            .height(56.dp)
            .semantics {
                contentDescription = "Tempo"
                stateDescription = "$bpm beats a minute"
                progressBarRangeInfo = ProgressBarRangeInfo(bpm.toFloat(), range.first.toFloat()..range.last.toFloat())
                setProgress { target ->
                    hold(target.roundToInt().coerceIn(range))
                    release()
                    true
                }
            }
            .pointerInput(Unit) {
                val edge = PaceNeedle.toPx() / 2f
                fun at(x: Float) = lerp(range.first.toFloat(), range.last.toFloat(), ((x - edge) / (size.width - edge * 2f)).coerceIn(0f, 1f)).roundToInt()
                detectHorizontalDragGestures(
                    onDragStart = { hold(at(it.x)) },
                    onDragEnd = { release() },
                    onDragCancel = { release() },
                ) { change, _ ->
                    change.consume()
                    hold(at(change.position.x))
                }
            }
            .pointerInput(Unit) {
                val edge = PaceNeedle.toPx() / 2f
                detectTapGestures { place ->
                    val part = ((place.x - edge) / (size.width - edge * 2f)).coerceIn(0f, 1f)
                    hold(lerp(range.first.toFloat(), range.last.toFloat(), part).roundToInt())
                    release()
                }
            }
            .drawBehind {
                val edge = PaceNeedle.toPx() / 2f
                val now = lerp(edge, size.width - edge, place.value)
                val clear = PaceNeedle.toPx()
                val middle = size.height / 2f
                for (mark in range step PACE_MARK) {
                    val x = lerp(edge, size.width - edge, (mark - range.first) / (range.last - range.first).toFloat())
                    if (x > now - clear && x < now + clear) continue
                    val half = size.height * if (mark % PACE_LONG_MARK == 0) 0.36f else 0.2f
                    drawLine(
                        color = if (x < now) colors.primary else colors.onPrimaryContainer.copy(alpha = AHEAD_ALPHA),
                        start = Offset(x, middle - half),
                        end = Offset(x, middle + half),
                        strokeWidth = 4.dp.toPx(),
                        cap = StrokeCap.Round,
                    )
                }
                val width = lerp(PaceNeedle.toPx(), PaceNeedle.toPx() * 0.6f, grip.value)
                val half = size.height / 2f - width / 2f
                drawLine(colors.tertiary, Offset(now, middle - half), Offset(now, middle + half), width, StrokeCap.Round)
            },
    )
}

private fun paceLine(count: Int): String = when (count) {
    0 -> "beats a minute, no songs"
    1 -> "beats a minute, 1 song"
    else -> "beats a minute, $count songs"
}

private val PaceNeedle = 14.dp
private const val PACE_MARK = 5
private const val PACE_LONG_MARK = 20
private const val AHEAD_ALPHA = 0.4f
