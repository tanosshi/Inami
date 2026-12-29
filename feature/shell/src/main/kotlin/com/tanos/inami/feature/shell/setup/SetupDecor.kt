package com.tanos.inami.feature.shell.setup

import androidx.compose.runtime.derivedStateOf
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.graphics.shapes.Morph
import androidx.graphics.shapes.RoundedPolygon
import com.tanos.inami.designsystem.InamiMotion
import kotlin.math.PI
import kotlin.math.sin
import kotlin.random.Random
import kotlinx.coroutines.launch

internal fun Path.setMorph(morph: Morph, progress: Float, width: Float, height: Float) {
    reset()
    val cubics = morph.asCubics(progress)
    cubics.firstOrNull()?.let { moveTo(it.anchor0X * width, it.anchor0Y * height) }
    cubics.forEach { cubic ->
        cubicTo(
            cubic.control0X * width,
            cubic.control0Y * height,
            cubic.control1X * width,
            cubic.control1Y * height,
            cubic.anchor1X * width,
            cubic.anchor1Y * height,
        )
    }
    close()
}

internal class MorphShape(private val morph: Morph, private val progress: Float) : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline =
        Outline.Generic(Path().apply { setMorph(morph, progress, size.width, size.height) })

    override fun equals(other: Any?): Boolean = other is MorphShape && other.morph === morph && other.progress == progress

    override fun hashCode(): Int = 31 * morph.hashCode() + progress.hashCode()
}

/** One shape that morphs to whatever polygon it is given next; morphs are cached per pair of shapes. */
internal class MorphSlot(initial: RoundedPolygon) {
    var from: RoundedPolygon = initial
    var to: RoundedPolygon = initial
    val progress = Animatable(1f)
    private val morphs = HashMap<Pair<RoundedPolygon, RoundedPolygon>, Morph>()
    private val path = Path()
    private var cachedProgress = -1f
    private var cachedSize = -1f
    private var cachedMorph: Morph? = null

    fun morph(): Morph = morphs.getOrPut(from to to) { Morph(from, to) }

    fun path(size: Float): Path {
        val morph = morph()
        val value = progress.value
        if (morph !== cachedMorph || value != cachedProgress || size != cachedSize) {
            path.setMorph(morph, value, size, size)
            cachedMorph = morph
            cachedProgress = value
            cachedSize = size
        }
        return path
    }
}

private class SlotPlacement(val x: Float, val y: Float, val scale: Float)

private fun placement(page: SetupPage, slot: Int): SlotPlacement {
    val wave = sin(page.ordinal * 1.7f + slot * 2.3f)
    // The welcome page has shapes of its own; these grow in with the page after it.
    val scale = if (page == SetupPage.WELCOME) 0f else 1f
    return when (slot) {
        0 -> SlotPlacement(1.02f + wave * 0.04f, 0.04f + wave * 0.03f, 0.56f * scale)
        1 -> SlotPlacement(-0.12f - wave * 0.03f, 0.48f + wave * 0.1f, 0.4f * scale)
        else -> SlotPlacement(0.96f + wave * 0.05f, 1.0f - wave * 0.02f, 0.38f * scale)
    }
}

/**
 * Three soft shapes behind every setup page. They drift to new spots and morph into the next page's shapes
 * on a spatial spring, and turn slowly while motion is on. Everything is read in the draw phase, so the
 * page above never recomposes for it.
 */
@Composable
internal fun SetupBackdrop(page: SetupPage, modifier: Modifier = Modifier) {
    val motion = InamiMotion.current
    val colors = MaterialTheme.colorScheme
    val tints = listOf(colors.primaryContainer, colors.tertiaryContainer, colors.secondaryContainer)
    val slots = remember { page.backdrop.map(::MorphSlot) }

    LaunchedEffect(page) {
        page.backdrop.forEachIndexed { index, target ->
            val slot = slots[index]
            if (slot.to === target) return@forEachIndexed
            slot.from = slot.to
            slot.to = target
            launch {
                if (motion.enabled) {
                    slot.progress.snapTo(0f)
                    slot.progress.animateTo(1f, motion.slowSpatial())
                } else {
                    slot.progress.snapTo(1f)
                }
            }
        }
    }

    val placements = List(slots.size) { index ->
        val target = placement(page, index)
        Triple(
            animateFloatAsState(target.x, motion.slowSpatial(), label = "backdropX$index"),
            animateFloatAsState(target.y, motion.slowSpatial(), label = "backdropY$index"),
            animateFloatAsState(target.scale, motion.slowSpatial(), label = "backdropScale$index"),
        )
    }
    val visible by remember { derivedStateOf { placements.any { (_, _, scale) -> scale.value > 0f } } }
    val spin = rememberSpin(motion.decorative && visible, periodMs = 90_000)

    Canvas(modifier.fillMaxSize()) {
        slots.forEachIndexed { index, slot ->
            val (x, y, scale) = placements[index]
            val shapeSize = size.minDimension * scale.value
            if (shapeSize <= 0f) return@forEachIndexed
            val direction = if (index % 2 == 0) 1f else -1f
            translate(size.width * x.value - shapeSize / 2f, size.height * y.value - shapeSize / 2f) {
                rotate(spin.value * direction + index * 40f, pivot = Offset(shapeSize / 2f, shapeSize / 2f)) {
                    drawPath(slot.path(shapeSize), tints[index].copy(alpha = 0.32f))
                }
            }
        }
    }
}

@Composable
private fun rememberSpin(enabled: Boolean, periodMs: Int): State<Float> {
    if (!enabled) return remember { mutableFloatStateOf(0f) }
    val transition = rememberInfiniteTransition(label = "setupSpin")
    return transition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(tween(periodMs, easing = LinearEasing), RepeatMode.Restart),
        label = "setupSpinAngle",
    )
}

/**
 * A page's hero: an expressive shape that morphs in from a circle when the page opens and then turns slowly
 * behind its content, which stays upright.
 */
@Composable
internal fun SetupHeroShape(
    shape: RoundedPolygon,
    size: Dp,
    container: Color,
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit,
) {
    val motion = InamiMotion.current
    val morph = remember(shape) { Morph(MaterialShapes.Circle, shape) }
    val progress = remember(shape) { Animatable(if (motion.enabled) 0f else 1f) }
    val entrance = remember { Animatable(if (motion.enabled) 0.6f else 1f) }
    LaunchedEffect(shape) {
        launch { entrance.animateTo(1f, motion.spatial()) }
        progress.animateTo(1f, motion.slowSpatial())
    }
    val spin = rememberSpin(motion.decorative, periodMs = 24_000)
    Box(
        modifier = modifier
            .size(size)
            .graphicsLayer {
                scaleX = entrance.value
                scaleY = entrance.value
            },
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier
                .matchParentSize()
                .graphicsLayer {
                    rotationZ = spin.value
                    this.shape = MorphShape(morph, progress.value.coerceIn(0f, 1f))
                    clip = true
                }
                .background(container),
        )
        content()
    }
}

private class ConfettiField(count: Int, random: Random) {
    val x = FloatArray(count) { random.nextFloat() }
    val delay = FloatArray(count) { random.nextFloat() * 1.4f }
    val fall = FloatArray(count) { 0.22f + random.nextFloat() * 0.3f }
    val sway = FloatArray(count) { 0.015f + random.nextFloat() * 0.04f }
    val swaySpeed = FloatArray(count) { 2f + random.nextFloat() * 4f }
    val phase = FloatArray(count) { random.nextFloat() * 2f * PI.toFloat() }
    val spin = FloatArray(count) { (random.nextFloat() - 0.5f) * 720f }
    val width = FloatArray(count) { 6f + random.nextFloat() * 6f }
    val height = FloatArray(count) { 10f + random.nextFloat() * 10f }
    val color = IntArray(count) { random.nextInt(CONFETTI_COLORS) }
    val round = BooleanArray(count) { random.nextFloat() < 0.3f }
}

private const val CONFETTI_COLORS = 6
private const val CONFETTI_SECONDS = 5.2f

/** Confetti that rains once over the page; it stops drawing and frees its frame loop when it lands. */
@Composable
internal fun ConfettiRain(modifier: Modifier = Modifier) {
    val motion = InamiMotion.current
    if (!motion.decorative) return
    val colors = MaterialTheme.colorScheme
    val palette = listOf(colors.primary, colors.secondary, colors.tertiary, colors.primaryContainer, colors.tertiaryContainer, colors.inversePrimary)
    val field = remember { ConfettiField(count = 150, random = Random(System.nanoTime())) }
    val time = remember { mutableFloatStateOf(0f) }
    var finished by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        val start = withFrameNanos { it }
        while (time.floatValue < CONFETTI_SECONDS) {
            withFrameNanos { now -> time.floatValue = (now - start) / 1_000_000_000f }
        }
        finished = true
    }
    if (finished) return
    Canvas(modifier.fillMaxSize()) {
        val t = time.floatValue
        for (index in field.x.indices) {
            val local = t - field.delay[index]
            if (local <= 0f) continue
            val y = -0.05f + field.fall[index] * local
            if (y > 1.05f) continue
            val x = field.x[index] + sin(local * field.swaySpeed[index] + field.phase[index]) * field.sway[index]
            val alpha = ((CONFETTI_SECONDS - t) / 0.8f).coerceIn(0f, 1f)
            val w = field.width[index] * density / 2.5f
            val h = (if (field.round[index]) field.width[index] else field.height[index]) * density / 2.5f
            val color = palette[field.color[index]].copy(alpha = alpha)
            translate(x * size.width, y * size.height) {
                rotate(field.spin[index] * local, pivot = Offset.Zero) {
                    if (field.round[index]) {
                        drawCircle(color, radius = w / 2f, center = Offset.Zero)
                    } else {
                        drawRect(color, topLeft = Offset(-w / 2f, -h / 2f), size = Size(w, h))
                    }
                }
            }
        }
    }
}
