package com.tanos.inami.feature.player.expressive

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.feature.player.LocalPlaybackWaveform
import com.tanos.inami.feature.player.PlayerPreviewTarget
import com.tanos.inami.feature.player.blocksPlayerDrag
import com.tanos.inami.feature.player.reportPlayerRegion
import com.tanos.inami.model.LyricLinePosition
import com.tanos.inami.model.PlayerActionPosition
import com.tanos.inami.playback.analysis.placeholderWaveform

/** Loudness of [count] equal parts of a song, 0..1, scaled so the loudest part reaches the top. */
internal fun soundBars(amplitudes: FloatArray, count: Int): FloatArray {
    if (amplitudes.isEmpty() || count <= 0) return FloatArray(count.coerceAtLeast(0))
    val bars = FloatArray(count) { bar ->
        val from = (bar.toLong() * amplitudes.size / count).toInt().coerceAtMost(amplitudes.lastIndex)
        val to = ((bar + 1L) * amplitudes.size / count).toInt().coerceIn(from + 1, amplitudes.size)
        var sum = 0f
        for (index in from until to) sum += amplitudes[index]
        sum / (to - from)
    }
    val loudest = bars.max()
    if (loudest > 0f) for (index in bars.indices) bars[index] = (bars[index] / loudest).coerceIn(0f, 1f)
    return bars
}

/** Bars that grow from one song's heights into the next one's instead of jumping. */
private class MovingBars(first: FloatArray) {
    private var from = first
    private var to by mutableStateOf(first)
    private val mix = Animatable(1f)

    val size: Int get() = to.size

    operator fun get(index: Int): Float = lerp(from[index], to[index], mix.value)

    suspend fun moveTo(next: FloatArray, spec: FiniteAnimationSpec<Float>) {
        if (next === to) return
        // Both ends hold the same heights while the mix restarts, so no frame shows a wrong blend.
        val start = if (next.size == size) FloatArray(size) { get(it) } else next
        from = start
        to = start
        mix.snapTo(0f)
        to = next
        mix.animateTo(1f, spec)
    }
}

/** The song itself as tall bars. They shrink to dots while paused, so the page visibly falls silent. */
@Composable
internal fun SoundBarsPicture(modifier: Modifier) {
    val look = LocalLook.current
    val seek = look.seek
    val colors = LocalLookColors.current
    val waveform = LocalPlaybackWaveform.current
    val count = look.style.barCount
    val heard = remember(waveform, count) {
        // A half-read song would be scaled against its own quiet intro, so it keeps the stand-in until it is complete.
        soundBars(waveform?.takeIf { it.complete }?.amplitudes ?: placeholderWaveform(), count)
    }
    val bars = remember { MovingBars(heard) }
    val motion = InamiMotion.current
    LaunchedEffect(heard) { bars.moveTo(heard, motion.spatial()) }
    Box(
        modifier
            .reportPlayerRegion(PlayerPreviewTarget.PROGRESS)
            .blocksPlayerDrag()
            .seekSemantics(seek)
            .pointerInput(seek) {
                if (!seek.enabled) return@pointerInput
                awaitEachGesture {
                    val down = awaitFirstDown()
                    down.consume()
                    var finished = false
                    try {
                        seek.hold(down.position.x / size.width)
                        while (true) {
                            val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                            if (!change.pressed) {
                                finished = true
                                break
                            }
                            change.consume()
                            seek.hold(change.position.x / size.width)
                        }
                    } finally {
                        if (finished) seek.release() else seek.cancel()
                    }
                }
            }
            .drawBehind {
                val slot = size.width / bars.size
                val width = slot * BarShare
                val current = (seek.shown * bars.size).toInt().coerceIn(0, bars.size - 1)
                val tallest = size.height.coerceAtMost(TallestBar.toPx())
                val awake = look.playing.value.coerceAtLeast(0f)
                for (index in 0 until bars.size) {
                    val loud = lerp(QuietestBar, 1f, bars[index]) * tallest
                    val height = lerp(width, loud, awake).coerceIn(minOf(width, size.height), size.height)
                    drawRoundRect(
                        color = when {
                            index == current -> colors.selected.container
                            index < current -> colors.accent.container
                            else -> colors.card.container
                        },
                        topLeft = Offset(slot * index + (slot - width) / 2f, (size.height - height) / 2f),
                        size = Size(width, height),
                        cornerRadius = CornerRadius(width / 2f),
                    )
                }
            },
    )
}

@Composable
internal fun BarTimes() {
    val look = LocalLook.current
    val colors = LocalLookColors.current
    val elapsed: @Composable () -> Unit = {
        LookSurface(colors.selected, 20.dp, Modifier.height(40.dp).widthIn(min = 84.dp)) {
            ElapsedText(look.seek, MaterialTheme.typography.titleMediumEmphasized, Modifier.padding(horizontal = 16.dp))
        }
    }
    val total: @Composable () -> Unit = {
        TotalText(look.seek, look.model.style.remainingTime, MaterialTheme.typography.titleMedium)
    }
    Column(Modifier.fillMaxWidth()) {
        LyricLine(LyricLinePosition.ABOVE_PROGRESS)
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            if (look.style.mirrored) total() else elapsed()
            Box(Modifier.weight(1f), contentAlignment = Alignment.Center) { UnderProgress() }
            if (look.style.mirrored) elapsed() else total()
        }
    }
}

/** Play takes a whole row; the buttons set beside the title stand between the two skip buttons. */
@Composable
internal fun SoundBarsControls() {
    val look = LocalLook.current
    val colors = LocalLookColors.current
    val row = look.controlHeight(92.dp)
    val skip = morphCorners(playing = 28.dp, paused = 46.dp)
    Column(
        Modifier.fillMaxWidth().reportPlayerRegion(PlayerPreviewTarget.CONTROLS),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        PlayButton(
            corners = morphCorners(playing = 36.dp, paused = 60.dp),
            colors = colors.accent,
            modifier = Modifier.fillMaxWidth().height(look.controlHeight(120.dp)),
            glyph = 48.dp,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SkipButton(false, skip, colors.side, Modifier.weight(1f).height(row))
            (look.at(PlayerActionPosition.TRANSPORT_START) + look.besideTitle + look.at(PlayerActionPosition.TRANSPORT_END))
                .forEachIndexed { index, action ->
                    LookAction(
                        action = action,
                        modifier = Modifier.weight(1f).height(row),
                        colors = if (index == 0) colors.highlight else colors.tile,
                        startCorner = if (index == 0) RoundCorner else 28.dp,
                        glyph = 28.dp,
                    )
                }
            SkipButton(true, skip, colors.side, Modifier.weight(1f).height(row))
        }
    }
}

private val TallestBar = 420.dp
private const val BarShare = 0.77f
private const val QuietestBar = 0.14f
