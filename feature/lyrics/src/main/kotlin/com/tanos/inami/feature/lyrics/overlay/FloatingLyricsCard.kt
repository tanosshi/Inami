package com.tanos.inami.feature.lyrics.overlay

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.GraphicsLayerScope
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.layoutId
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.compose.ui.util.lerp
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.designsystem.LocalCustomFont
import com.tanos.inami.designsystem.appFontFamily
import com.tanos.inami.designsystem.customFontFamily
import com.tanos.inami.designsystem.delayedBy
import com.tanos.inami.model.AppFont
import com.tanos.inami.model.FloatingLyricAnimation
import com.tanos.inami.model.FloatingLyricsSettings
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

/**
 * The floating lyrics as they look on screen, shared by the real window and the preview.
 *
 * While the card changes size this composable keeps the larger of the two sizes, so the window around it is resized
 * once before and once after a change instead of on every frame.
 */
@Composable
fun FloatingLyricsCard(
    lines: List<FloatingLyricLine>,
    settings: FloatingLyricsSettings,
    modifier: Modifier = Modifier,
    shown: Boolean = true,
) {
    val motion = InamiMotion.current
    val colors = floatingLyricsColors(settings, MaterialTheme.colorScheme)
    val stage = remember { LyricStage(lines) }
    SideEffect { stage.sync(lines) }

    val still = settings.animation == FloatingLyricAnimation.NONE
    val presence by animateFloatAsState(
        targetValue = if (shown && stage.entered) 1f else 0f,
        animationSpec = if (still) snap() else motion.fastEffects(),
        label = "floatingLyricsPresence",
    )
    val scale by animateFloatAsState(
        targetValue = if (shown && stage.entered) 1f else 0.9f,
        animationSpec = if (still) snap() else motion.fastSpatial(),
        label = "floatingLyricsScale",
    )
    LaunchedEffect(stage) { stage.entered = true }

    val sideBias = settings.layout.side.bias
    val verticalBias = settings.layout.verticalDock.bias
    val padding = settings.paddingDp.dp
    Layout(
        modifier = modifier,
        content = {
            Box(
                Modifier
                    .graphicsLayer {
                        alpha = presence
                        scaleX = scale.coerceAtMost(1f)
                        scaleY = scale.coerceAtMost(1f)
                        transformOrigin = TransformOrigin(sideBias, verticalBias)
                    }
                    .clip(RoundedCornerShape(settings.cornerRadiusDp.dp))
                    .background(colors.card)
                    .padding(padding),
            ) {
                LyricLines(stage, settings, colors)
            }
        },
    ) { measurables, constraints ->
        val card = measurables.first().measure(Constraints(maxWidth = constraints.maxWidth))
        val inset = padding.roundToPx() * 2
        val size = IntSize(card.width, card.height)
        val target = stage.targetSize
        stage.reserved = if (stage.resizing) {
            IntSize(
                maxOf(stage.reserved.width, size.width, target.width + inset).coerceAtMost(constraints.maxWidth),
                maxOf(stage.reserved.height, size.height, target.height + inset),
            )
        } else {
            size
        }
        val reserved = stage.reserved
        layout(reserved.width, reserved.height) {
            card.place(
                ((reserved.width - card.width) * sideBias).roundToInt(),
                ((reserved.height - card.height) * verticalBias).roundToInt(),
            )
        }
    }
}

/** One line on stage. [travel] runs from ±1 (outside) to 0 (settled) and out to the opposite side. */
@Stable
private class LineSlot(first: FloatingLyricLine, enterFrom: Float) {
    val key = first.key
    var line by mutableStateOf(first)
    var leavesTo by mutableStateOf<Float?>(null)
    val travel = Animatable(enterFrom)
    val alpha = Animatable(if (enterFrom == 0f) 1f else 0f)
    val focus = Animatable(if (first.active) 1f else 0f)
    val top = Animatable(0f)
    var targetTop by mutableFloatStateOf(Float.NaN)
    var placed = false
}

@Stable
private class LyricStage(initial: List<FloatingLyricLine>) {
    val slots = mutableStateListOf<LineSlot>().apply { initial.forEach { add(LineSlot(it, enterFrom = 0f)) } }
    val size = Animatable(IntSize.Zero, IntSize.VectorConverter)
    var targetSize by mutableStateOf(IntSize.Zero)
    var sized by mutableStateOf(false)
    var entered by mutableStateOf(false)
    var reserved = IntSize.Zero

    val resizing: Boolean get() = sized && (size.isRunning || size.value != targetSize)

    fun sync(lines: List<FloatingLyricLine>) {
        if (lines.isEmpty()) return
        val showing = slots.filter { it.leavesTo == null }
        val previousFirst = showing.minOfOrNull { it.key }
        val stepBack = previousFirst != null && lines.first().key < previousFirst &&
            previousFirst - lines.first().key < SAME_SONG_KEYS
        val direction = if (stepBack) -1f else 1f
        val keys = lines.mapTo(HashSet()) { it.key }
        showing.forEach { if (it.key !in keys) it.leavesTo = -direction }
        lines.forEach { line ->
            val slot = slots.find { it.key == line.key }
            if (slot == null) {
                slots += LineSlot(line, enterFrom = direction)
            } else {
                slot.line = line
                slot.leavesTo = null
            }
        }
    }

    private companion object {
        const val SAME_SONG_KEYS = 50_000L
    }
}

@Composable
private fun LyricLines(stage: LyricStage, settings: FloatingLyricsSettings, colors: FloatingLyricsColors) {
    val motion = InamiMotion.current
    val animation = settings.animation
    val still = animation == FloatingLyricAnimation.NONE
    val sizeSpec by rememberUpdatedState<FiniteAnimationSpec<IntSize>>(if (still) snap() else motion.spatial())
    LaunchedEffect(stage) {
        snapshotFlow { stage.targetSize }.collectLatest { target ->
            when {
                target == IntSize.Zero -> Unit
                !stage.sized -> {
                    stage.size.snapTo(target)
                    stage.sized = true
                }
                else -> stage.size.animateTo(target, sizeSpec)
            }
        }
    }

    val bias = settings.layout.textBias
    val otherScale = settings.layout.otherSizePercent / 100f
    val otherOpacity = settings.layout.otherOpacityPercent / 100f
    Layout(
        content = {
            stage.slots.forEach { slot ->
                key(slot.key) { LyricSlot(stage, slot, settings, colors) }
            }
        },
    ) { measurables, constraints ->
        val gap = LINE_GAP.roundToPx()
        val placed = measurables.map { (it.layoutId as LineSlot) to it.measure(Constraints(maxWidth = constraints.maxWidth)) }
        var width = 0
        var bottom = 0
        placed.filter { it.first.leavesTo == null }.sortedBy { it.first.key }.forEach { (slot, line) ->
            val scale = if (slot.line.active) 1f else otherScale
            slot.targetTop = bottom.toFloat()
            bottom += (line.height * scale).roundToInt() + gap
            width = max(width, (line.width * scale).roundToInt())
        }
        if (width > 0) stage.targetSize = IntSize(width, bottom - gap)
        val size = if (stage.sized) stage.size.value else stage.targetSize
        layout(size.width.coerceIn(0, constraints.maxWidth), size.height.coerceAtLeast(0)) {
            placed.forEach { (slot, line) ->
                val top = if (slot.placed) slot.top.value else slot.targetTop.takeUnless(Float::isNaN) ?: 0f
                line.placeWithLayer(((size.width - line.width) * bias).roundToInt(), top.roundToInt()) {
                    val scale = lerp(otherScale, 1f, slot.focus.value)
                    alpha = (slot.alpha.value * lerp(otherOpacity, 1f, slot.focus.value)).coerceIn(0f, 1f)
                    transformOrigin = TransformOrigin(bias, 0f)
                    moveLine(animation, slot, line.height * scale, gap, scale)
                }
            }
        }
    }
}

private fun GraphicsLayerScope.moveLine(
    animation: FloatingLyricAnimation,
    slot: LineSlot,
    height: Float,
    gap: Int,
    restScale: Float,
) {
    val travel = slot.travel.value
    val leaving = slot.leavesTo != null
    val factor = when (animation) {
        FloatingLyricAnimation.MORPH -> if (leaving) 1f + 0.18f * abs(travel) else 1f - 0.18f * abs(travel)
        FloatingLyricAnimation.APPEAR -> if (leaving) 1f else 1f - 0.4f * abs(travel)
        else -> 1f
    }
    scaleX = restScale * factor
    scaleY = restScale * factor
    // The layer scales from its top edge; this keeps a growing or shrinking line centred on its own row.
    translationY = height * (1f - factor) / 2f +
        if (animation == FloatingLyricAnimation.CAROUSEL) travel * (height + gap) else 0f
}

@Composable
private fun LyricSlot(
    stage: LyricStage,
    slot: LineSlot,
    settings: FloatingLyricsSettings,
    colors: FloatingLyricsColors,
) {
    val motion = InamiMotion.current
    val animation = settings.animation
    val still = animation == FloatingLyricAnimation.NONE
    val wipes = animation == FloatingLyricAnimation.BLOCKY
    val moveSpec by rememberUpdatedState<FiniteAnimationSpec<Float>>(if (still) snap() else motion.spatial())

    LaunchedEffect(slot, slot.leavesTo) {
        val leavesTo = slot.leavesTo
        val travelSpec: FiniteAnimationSpec<Float> = when (animation) {
            FloatingLyricAnimation.NONE -> snap()
            FloatingLyricAnimation.APPEAR -> motion.fastSpatial()
            FloatingLyricAnimation.BLOCKY -> motion.slowEffects()
            else -> motion.spatial()
        }
        if (leavesTo != null) {
            coroutineScope {
                launch { slot.travel.animateTo(leavesTo, travelSpec) }
                if (!wipes) launch { slot.alpha.animateTo(0f, if (still) snap() else motion.fastEffects()) }
            }
            stage.slots.remove(slot)
        } else {
            launch { slot.travel.animateTo(0f, travelSpec) }
            launch {
                val fade: FiniteAnimationSpec<Float> = when (animation) {
                    FloatingLyricAnimation.NONE, FloatingLyricAnimation.BLOCKY -> snap()
                    FloatingLyricAnimation.CAROUSEL -> motion.effects()
                    // The old line shares the row, so it clears first and the two never read as one smudge.
                    else -> motion.effects<Float>().delayedBy(CROSSFADE_GAP_MS)
                }
                slot.alpha.animateTo(1f, fade)
            }
        }
    }
    LaunchedEffect(slot, slot.line.active) { slot.focus.animateTo(if (slot.line.active) 1f else 0f, if (still) snap() else motion.effects()) }
    LaunchedEffect(slot) {
        snapshotFlow { slot.targetTop }.collectLatest { target ->
            when {
                target.isNaN() -> Unit
                !slot.placed -> {
                    slot.top.snapTo(target)
                    slot.placed = true
                }
                else -> slot.top.animateTo(target, moveSpec)
            }
        }
    }

    val bias = settings.layout.textBias
    val customFont = LocalCustomFont.current
    val family = remember(settings.font, customFont) {
        customFont?.takeIf { settings.font == AppFont.CUSTOM }?.let(::customFontFamily)
    } ?: appFontFamily(settings.font)
    val style = TextStyle(
        fontFamily = family,
        fontWeight = FontWeight.Bold,
        fontSize = settings.fontSizeSp.sp,
        lineHeight = 1.3.em,
        textAlign = when (bias) {
            0f -> TextAlign.Left
            1f -> TextAlign.Right
            else -> TextAlign.Center
        },
    )
    val ink = { lerp(colors.otherText, colors.text, slot.focus.value.coerceIn(0f, 1f)) }
    Column(
        modifier = Modifier
            .layoutId(slot)
            .then(if (wipes) Modifier.wipe(slot) else Modifier),
        horizontalAlignment = when (bias) {
            0f -> Alignment.Start
            1f -> Alignment.End
            else -> Alignment.CenterHorizontally
        },
    ) {
        OutlinedLyric(slot.line.text, style, colors.outline, ink)
        slot.line.translation?.let { translation ->
            OutlinedLyric(
                text = translation,
                style = style.copy(fontWeight = FontWeight.Medium, fontSize = style.fontSize * TRANSLATION_SCALE),
                outline = colors.outline,
                ink = ink,
            )
        }
    }
}

/** Lines are uncovered from their start and covered again from the same side, like a block sliding past. */
private fun Modifier.wipe(slot: LineSlot): Modifier = drawWithContent {
    val hidden = abs(slot.travel.value).coerceIn(0f, 1f) * size.width
    if (slot.leavesTo != null) {
        clipRect(left = hidden) { this@drawWithContent.drawContent() }
    } else {
        clipRect(right = size.width - hidden) { this@drawWithContent.drawContent() }
    }
}

@Composable
private fun OutlinedLyric(text: String, style: TextStyle, outline: Color?, ink: () -> Color) {
    Box {
        if (outline != null) {
            val width = with(LocalDensity.current) { OUTLINE_WIDTH.toPx() }
            BasicText(
                text = text,
                style = style.copy(color = outline, drawStyle = Stroke(width = width, join = StrokeJoin.Round)),
                maxLines = MAX_ROWS,
                overflow = TextOverflow.Ellipsis,
            )
        }
        BasicText(text = text, style = style, maxLines = MAX_ROWS, overflow = TextOverflow.Ellipsis, color = ink)
    }
}

private val LINE_GAP = 4.dp
private val OUTLINE_WIDTH = 3.dp
private const val MAX_ROWS = 3
private const val TRANSLATION_SCALE = 0.8f
private const val CROSSFADE_GAP_MS = 60
