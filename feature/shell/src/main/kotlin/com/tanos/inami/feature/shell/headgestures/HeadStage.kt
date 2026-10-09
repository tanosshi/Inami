package com.tanos.inami.feature.shell.headgestures

import android.graphics.DashPathEffect
import android.graphics.Paint
import android.view.accessibility.AccessibilityManager
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.graphics.shapes.Morph
import androidx.graphics.shapes.RoundedPolygon
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.playback.headgesture.HeadAngles
import com.tanos.inami.playback.headgesture.HeadFrame
import com.tanos.inami.playback.headgesture.Quaternion
import com.tanos.inami.playback.headgesture.Vec3
import com.tanos.inami.playback.headgesture.angleBetween
import com.tanos.inami.playback.headgesture.toDegrees
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

enum class StageMood { SEARCHING, NEEDS_SYNC, LIVE, READY, ERROR }

enum class StageView { LIVE, FIT }

/**
 * The live head: a rotating avatar inside fixed Turn / Nod / Tilt orbit lines, over a MaterialShapes
 * backdrop that morphs with [mood]. Orientation lives in state read only while drawing, and a frame
 * loop slerps toward each sample; it runs only while RESUMED and sleeps once the head has settled.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun HeadStage(
    pose: StateFlow<StagePose>,
    angles: StateFlow<HeadAngles>,
    mood: StageMood,
    view: StageView,
    demonstrateNod: Boolean,
    fit: Quaternion?,
    triggerDegrees: () -> Float,
    onRecenter: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val motion = InamiMotion.current
    val haptic = LocalHapticController.current
    val colors = MaterialTheme.colorScheme
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val scope = rememberCoroutineScope()
    val renderer = remember { HeadRenderer() }
    val density = LocalDensity.current.density
    val geometry = remember(density) { StageGeometry(density) }
    val palette = remember { HeadPalette() }

    var displayed by remember { mutableStateOf(Quaternion.IDENTITY) }
    var target by remember { mutableStateOf(Quaternion.IDENTITY) }
    var shown by remember { mutableStateOf(Quaternion.IDENTITY) }
    var shownAngles by remember { mutableStateOf(HeadAngles.ZERO) }
    var lastSequence by remember { mutableLongStateOf(-1L) }
    val pulse = remember { mutableFloatStateOf(0f) }
    val clock = remember { mutableFloatStateOf(0f) }
    val cameraOffset = remember { Animatable(0f) }
    val viewBlend = remember { Animatable(if (view == StageView.FIT) 1f else 0f) }

    val currentMood by rememberUpdatedState(mood)
    val currentDemo by rememberUpdatedState(demonstrateNod)
    val decorative by rememberUpdatedState(motion.decorative)
    val snap by rememberUpdatedState(!motion.enabled)

    LaunchedEffect(view) {
        viewBlend.animateTo(if (view == StageView.FIT) 1f else 0f, motion.slowSpatial())
    }
    LaunchedEffect(lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            launch {
                pose.collect {
                    target = it.rotation
                    if (it.sequence != lastSequence) {
                        if (lastSequence >= 0) pulse.floatValue = 1f
                        lastSequence = it.sequence
                    }
                }
            }
            fun scripted() = currentMood == StageMood.SEARCHING || currentDemo
            var last = 0L
            while (true) {
                val settled = angleBetween(displayed, target).toDegrees() < SETTLE_DEGREES && pulse.floatValue < 0.01f
                if (settled && !scripted()) {
                    // Sleep until a new sample, a pulse or a scripted mood needs frames again.
                    snapshotFlow { Triple(target, pulse.floatValue, scripted()) }
                        .first { (t, p, s) -> s || p > 0.01f || angleBetween(displayed, t).toDegrees() >= SETTLE_DEGREES }
                    last = 0L
                }
                withFrameNanos { now ->
                    val dt = if (last == 0L) 0.016f else ((now - last) / 1e9f).coerceIn(0f, 0.1f)
                    last = now
                    clock.floatValue += dt
                    val blend = if (snap) 1.0 else (1 - exp(-dt / SMOOTHING_SECONDS)).toDouble()
                    displayed = Quaternion.slerp(displayed, target, blend)
                    pulse.floatValue *= exp(-dt / PULSE_SECONDS)
                    val t = clock.floatValue
                    shown = when {
                        currentDemo -> HeadFrame.compose(HeadAngles(0.0, demoNod(t), 0.0))
                        currentMood == StageMood.SEARCHING ->
                            HeadFrame.compose(HeadAngles(if (decorative) 28.0 * sin(t * 0.8) else 0.0, 0.0, 0.0))
                        else -> displayed
                    }
                    shownAngles = HeadFrame.decompose(shown)
                }
            }
        }
    }

    val description = rememberStageDescription(angles)
    Box(
        modifier = modifier
            .pointerInput(Unit) {
                detectTapGestures(onDoubleTap = {
                    haptic.quickClick()
                    onRecenter()
                })
            }
            .pointerInput(Unit) {
                detectHorizontalDragGestures(
                    onDragEnd = {
                        scope.launch {
                            cameraOffset.animateTo(0f, spring(dampingRatio = motion.damping(0.55f), stiffness = Spring.StiffnessLow))
                        }
                    },
                    onDragCancel = { scope.launch { cameraOffset.animateTo(0f, motion.spatial()) } },
                ) { change, amount ->
                    change.consume()
                    scope.launch { cameraOffset.snapTo((cameraOffset.value + amount / size.width * PI.toFloat()).coerceIn(-1.4f, 1.4f)) }
                }
            }
            .semantics {
                contentDescription = description
                liveRegion = LiveRegionMode.Polite
            },
    ) {
        StageBackdrop(
            mood = mood,
            color = when (mood) {
                StageMood.ERROR -> colors.errorContainer
                StageMood.READY -> colors.tertiaryContainer
                StageMood.NEEDS_SYNC -> colors.secondaryContainer
                else -> colors.primaryContainer
            },
            modifier = Modifier.matchParentSize(),
        )
        Canvas(Modifier.fillMaxSize()) {
            val minSide = min(size.width, size.height)
            val cx = size.width / 2f
            val cy = size.height / 2f
            val stageMood = currentMood
            val blend = viewBlend.value
            val yaw = lerp(LIVE_YAW, FIT_YAW, blend) + cameraOffset.value
            val pitch = lerp(LIVE_PITCH, FIT_PITCH, blend)
            val scale = minSide * 0.25f
            val head = shown
            geometry.paint(
                lineColor = colors.outlineVariant.toArgb(),
                trailColor = colors.primary.toArgb(),
                bandColor = colors.primary.copy(alpha = 0.22f).toArgb(),
                triggerDegrees = triggerDegrees(),
                broken = stageMood == StageMood.ERROR,
                marchPhase = if (decorative && stageMood != StageMood.ERROR) clock.floatValue * 18f else 0f,
            )
            val ringAlpha = 1f - blend
            drawIntoCanvas { canvas ->
                val native = canvas.nativeCanvas
                if (ringAlpha > 0.01f) {
                    geometry.projectRings(renderer, yaw, pitch, cx, cy, scale)
                    geometry.drawRings(native, shownAngles, front = false, alpha = ringAlpha * BACK_ALPHA)
                }
                palette.shadow = mix(colors.surfaceContainerHighest.toArgb(), colors.inverseSurface.toArgb(), 0.35f)
                palette.light = colors.primaryContainer.toArgb()
                palette.rim = colors.primary.toArgb()
                palette.feature = colors.onPrimaryContainer.toArgb()
                palette.bud = colors.tertiary.toArgb()
                palette.budGlow = colors.tertiaryContainer.toArgb()
                renderer.draw(
                    native, head.x.toFloat(), head.y.toFloat(), head.z.toFloat(), head.w.toFloat(),
                    yaw, pitch, cx, cy, scale, palette,
                    alpha = when {
                        blend > 0f -> lerp(1f, 0.5f, blend)
                        stageMood == StageMood.SEARCHING -> 0.55f
                        stageMood == StageMood.ERROR -> 0.42f
                        currentDemo -> 0.62f
                        else -> 1f
                    },
                    budPulse = pulse.floatValue,
                )
                if (ringAlpha > 0.01f) geometry.drawRings(native, shownAngles, front = true, alpha = ringAlpha)
                if (blend > 0.01f) {
                    geometry.drawFitDial(native, fit, renderer, yaw, pitch, cx, cy, scale, blend, colors.tertiary.toArgb(), colors.outline.toArgb())
                }
            }
        }
        if (view == StageView.LIVE) StageReadouts(angles, Modifier.matchParentSize())
    }
}

/**
 * The MaterialShapes polygon behind the head. It morphs between moods on an expressive spring and,
 * as decoration only, turns slowly while live and breathes while searching. Rotation and scale are
 * layer properties, so they never redraw the head.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun StageBackdrop(mood: StageMood, color: Color, modifier: Modifier) {
    val motion = InamiMotion.current
    val shapes = remember { BACKDROP_SHAPES.map { it.normalized() } }
    val morphs = remember { HashMap<Int, Morph>() }
    val progress = remember { Animatable(1f) }
    var from by remember { mutableIntStateOf(mood.ordinal) }
    var to by remember { mutableIntStateOf(mood.ordinal) }
    val animatedColor by animateColorAsState(color, motion.slowEffects(), label = "stageBackdropColor")
    val path = remember { Path() }
    LaunchedEffect(mood) {
        if (to == mood.ordinal) return@LaunchedEffect
        from = to
        to = mood.ordinal
        if (motion.decorative) {
            progress.snapTo(0f)
            progress.animateTo(1f, spring(dampingRatio = motion.damping(0.62f), stiffness = Spring.StiffnessLow))
        } else {
            progress.snapTo(1f)
        }
    }
    val spins = motion.decorative && mood == StageMood.LIVE
    val breathes = motion.decorative && mood == StageMood.SEARCHING
    val rotation = remember { Animatable(0f) }
    val breath = remember { Animatable(1f) }
    LaunchedEffect(spins) {
        if (!spins) return@LaunchedEffect
        while (true) {
            rotation.animateTo(rotation.value + 360f, tween(BACKDROP_TURN_MS, easing = LinearEasing))
            rotation.snapTo(rotation.value % 360f)
        }
    }
    LaunchedEffect(breathes) {
        if (!breathes) {
            breath.animateTo(1f, motion.spatial())
            return@LaunchedEffect
        }
        while (true) {
            breath.animateTo(1.05f, tween(1_400, easing = FastOutSlowInEasing))
            breath.animateTo(0.97f, tween(1_400, easing = FastOutSlowInEasing))
        }
    }
    Canvas(
        modifier.graphicsLayer {
            rotationZ = rotation.value
            scaleX = breath.value
            scaleY = breath.value
        },
    ) {
        val side = min(size.width, size.height) * 0.92f
        val morph = morphs.getOrPut(from * 10 + to) { Morph(shapes[from], shapes[to]) }
        path.rewind()
        val cubics = morph.asCubics(progress.value)
        cubics.firstOrNull()?.let { path.moveTo(it.anchor0X * side, it.anchor0Y * side) }
        for (cubic in cubics) {
            path.cubicTo(
                cubic.control0X * side, cubic.control0Y * side,
                cubic.control1X * side, cubic.control1Y * side,
                cubic.anchor1X * side, cubic.anchor1Y * side,
            )
        }
        path.close()
        translate((size.width - side) / 2f, (size.height - side) / 2f) {
            drawPath(path, animatedColor.copy(alpha = animatedColor.alpha * 0.6f))
        }
    }
}

/** One polite announcement every 2 s, and only while a screen reader runs. */
@Composable
private fun rememberStageDescription(angles: StateFlow<HeadAngles>): String {
    val context = LocalContext.current
    val manager = remember(context) { context.getSystemService(AccessibilityManager::class.java) }
    var text by remember { mutableStateOf("Live view of your head. Double-tap to face forward.") }
    LaunchedEffect(manager) {
        while (true) {
            delay(2_000)
            if (manager?.isTouchExplorationEnabled != true) continue
            val now = angles.value
            text = describe(now)
        }
    }
    return text
}

private fun describe(angles: HeadAngles): String {
    val parts = buildList {
        if (abs(angles.tilt) >= 8) add("tilted ${abs(angles.tilt).roundToInt()} degrees ${if (angles.tilt > 0) "right" else "left"}")
        if (abs(angles.nod) >= 8) add("${abs(angles.nod).roundToInt()} degrees ${if (angles.nod > 0) "down" else "up"}")
        if (abs(angles.turn) >= 8) add("turned ${abs(angles.turn).roundToInt()} degrees ${if (angles.turn > 0) "right" else "left"}")
    }
    return if (parts.isEmpty()) "Head facing forward" else "Head " + parts.joinToString(", ")
}

@Composable
private fun StageReadouts(angles: StateFlow<HeadAngles>, modifier: Modifier) {
    val value by angles.collectAsStateWithLifecycle()
    val style = MaterialTheme.typography.labelLarge.merge(TextStyle(fontFeatureSettings = "tnum"))
    val color = MaterialTheme.colorScheme.onSurfaceVariant
    Box(modifier.padding(12.dp)) {
        Text(
            "Tilt ${value.tilt.roundToInt()}°",
            style = style,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.align(Alignment.TopCenter),
        )
        Text("Nod ${value.nod.roundToInt()}°", style = style, color = color, modifier = Modifier.align(Alignment.BottomStart))
        Text("Turn ${value.turn.roundToInt()}°", style = style, color = color, modifier = Modifier.align(Alignment.BottomEnd))
    }
}

/** Ghost demonstration of one nod: a ~25° bump every 2.4 s. */
private fun demoNod(seconds: Float): Double {
    val phase = seconds % 2.4f
    return if (phase < 0.7f) 25.0 * sin(PI * phase / 0.7) else 0.0
}

private fun lerp(a: Float, b: Float, t: Float) = a + (b - a) * t

/** Orbit lines, arrowheads, trails and the fit dial, drawn with preallocated paths and paints. */
private class StageGeometry(private val density: Float) {
    private val rings = arrayOf(
        Ring(RingKind.TILT, spanDegrees = 80f),
        Ring(RingKind.NOD, spanDegrees = 80f),
        Ring(RingKind.TURN, spanDegrees = 150f),
    )
    private val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND }
    private val arrowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val trailPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND }
    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val path = android.graphics.Path()
    private val dash = 5f * density
    private val gap = 4.5f * density
    private val marchEffects = Array(MARCH_STEPS) { step ->
        DashPathEffect(floatArrayOf(dash, gap), (dash + gap) * (MARCH_STEPS - step) / MARCH_STEPS)
    }
    private val brokenEffect = DashPathEffect(floatArrayOf(2f * density, 8f * density), 0f)
    private val fitPoint = FloatArray(3)
    private var broken = false
    private var marchStep = 0
    private var lineColor = 0
    private var trailColor = 0
    private var bandColor = 0
    private var triggerDegrees = 0f
    private val bandPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND }

    fun paint(lineColor: Int, trailColor: Int, bandColor: Int, triggerDegrees: Float, broken: Boolean, marchPhase: Float) {
        this.lineColor = lineColor
        this.trailColor = trailColor
        this.bandColor = bandColor
        this.triggerDegrees = triggerDegrees
        this.broken = broken
        marchStep = ((marchPhase.toInt() % MARCH_STEPS) + MARCH_STEPS) % MARCH_STEPS
    }

    fun projectRings(renderer: HeadRenderer, yaw: Float, pitch: Float, cx: Float, cy: Float, scale: Float) {
        for (ring in rings) ring.project(renderer, yaw, pitch, cx, cy, scale)
    }

    fun drawRings(canvas: android.graphics.Canvas, angles: HeadAngles, front: Boolean, alpha: Float) {
        val alphaByte = (alpha * 255).toInt().coerceIn(0, 255)
        for (ring in rings) {
            val emphasis = ring.kind == RingKind.TILT
            linePaint.strokeWidth = density * if (emphasis) 2f else 1.4f
            linePaint.color = lineColor
            linePaint.alpha = alphaByte
            linePaint.pathEffect = if (broken) brokenEffect else marchEffects[marchStep]
            if (ring.kind != RingKind.TURN) {
                bandPaint.strokeWidth = density * 10f
                bandPaint.color = bandColor
                bandPaint.alpha = (android.graphics.Color.alpha(bandColor) * alpha).toInt()
                val start = ring.indexOf(triggerDegrees)
                ring.buildPath(path, front, start, Ring.POINTS - 1)
                canvas.drawPath(path, bandPaint)
                if (ring.kind == RingKind.TILT) {
                    ring.buildPath(path, front, 0, ring.indexOf(-triggerDegrees))
                    canvas.drawPath(path, bandPaint)
                }
            }
            ring.buildPath(path, front, 0, Ring.POINTS - 1)
            canvas.drawPath(path, linePaint)
            arrowPaint.strokeWidth = linePaint.strokeWidth
            arrowPaint.color = lineColor
            arrowPaint.alpha = alphaByte
            ring.drawArrowhead(canvas, path, arrowPaint, front, tip = 0, previous = 2, size = 6f * density)
            ring.drawArrowhead(canvas, path, arrowPaint, front, tip = Ring.POINTS - 1, previous = Ring.POINTS - 3, size = 6f * density)

            val value = when (ring.kind) {
                RingKind.TILT -> angles.tilt
                RingKind.NOD -> angles.nod
                RingKind.TURN -> angles.turn
            }.toFloat().coerceIn(-ring.spanDegrees, ring.spanDegrees)
            val zero = ring.indexOf(0f)
            val current = ring.indexOf(value)
            trailPaint.strokeWidth = density * if (emphasis) 3.5f else 2.5f
            trailPaint.color = trailColor
            trailPaint.alpha = alphaByte
            ring.buildPath(path, front, min(zero, current), maxOf(zero, current))
            canvas.drawPath(path, trailPaint)
            if (ring.isFront(current) == front) {
                fillPaint.color = trailColor
                fillPaint.alpha = alphaByte
                canvas.drawCircle(ring.x(current), ring.y(current), density * if (emphasis) 5f else 4f, fillPaint)
            }
        }
    }

    /** Side-view dial at the ear: the pointer is how the bud sits in the head frame. */
    fun drawFitDial(
        canvas: android.graphics.Canvas,
        fit: Quaternion?,
        renderer: HeadRenderer,
        yaw: Float, pitch: Float, cx: Float, cy: Float, scale: Float,
        alpha: Float,
        budColor: Int,
        outlineColor: Int,
    ) {
        renderer.projectFixed(0.8f, -0.06f, 0.02f, yaw, pitch, cx, cy, scale, fitPoint, 0)
        val x = fitPoint[0]
        val y = fitPoint[1]
        val radius = scale * 0.55f
        linePaint.pathEffect = marchEffects[0]
        linePaint.color = outlineColor
        linePaint.alpha = (alpha * 200).toInt()
        linePaint.strokeWidth = density * 1.4f
        canvas.drawCircle(x, y, radius, linePaint)
        if (fit == null) return
        val axis = fit.rotate(Vec3.UNIT_X)
        val dial = atan2(axis.y, -axis.z).toFloat()
        trailPaint.color = budColor
        trailPaint.alpha = (alpha * 255).toInt()
        trailPaint.strokeWidth = density * 4f
        canvas.drawLine(x, y, x + cos(dial) * radius, y - sin(dial) * radius, trailPaint)
        fillPaint.color = budColor
        fillPaint.alpha = (alpha * 255).toInt()
        canvas.drawCircle(x, y, radius * 0.18f, fillPaint)
    }

    private enum class RingKind { TILT, NOD, TURN }

    private class Ring(val kind: RingKind, val spanDegrees: Float) {
        private val points = FloatArray(POINTS * 3)
        private val sines = FloatArray(POINTS) { sin(theta(it)).toFloat() }
        private val cosines = FloatArray(POINTS) { cos(theta(it)).toFloat() }

        private fun theta(i: Int) = Math.toRadians((-spanDegrees + 2 * spanDegrees * i / (POINTS - 1)).toDouble())

        fun indexOf(degrees: Float): Int =
            (((degrees + spanDegrees) / (2 * spanDegrees)) * (POINTS - 1)).roundToInt().coerceIn(0, POINTS - 1)

        fun project(renderer: HeadRenderer, yaw: Float, pitch: Float, cx: Float, cy: Float, scale: Float) {
            for (i in 0 until POINTS) {
                val s = sines[i]
                val c = cosines[i]
                when (kind) {
                    RingKind.TILT -> renderer.projectFixed(RADIUS * s, CENTER_Y + RADIUS * c, 0f, yaw, pitch, cx, cy, scale, points, i * 3)
                    RingKind.NOD -> renderer.projectFixed(0f, CENTER_Y + RADIUS * c, -RADIUS * s, yaw, pitch, cx, cy, scale, points, i * 3)
                    RingKind.TURN -> renderer.projectFixed(TURN_RADIUS * s, EYE_Y, -TURN_RADIUS * c, yaw, pitch, cx, cy, scale, points, i * 3)
                }
            }
        }

        fun x(i: Int) = points[i * 3]
        fun y(i: Int) = points[i * 3 + 1]
        fun isFront(i: Int) = points[i * 3 + 2] <= 0f

        fun buildPath(path: android.graphics.Path, front: Boolean, from: Int, to: Int) {
            path.rewind()
            var open = false
            for (i in from..to) {
                if (isFront(i) == front) {
                    if (open) path.lineTo(x(i), y(i)) else path.moveTo(x(i), y(i))
                    open = true
                } else {
                    open = false
                }
            }
        }

        fun drawArrowhead(
            canvas: android.graphics.Canvas,
            path: android.graphics.Path,
            paint: Paint,
            front: Boolean,
            tip: Int,
            previous: Int,
            size: Float,
        ) {
            if (isFront(tip) != front) return
            val dx = x(tip) - x(previous)
            val dy = y(tip) - y(previous)
            val length = kotlin.math.sqrt(dx * dx + dy * dy).coerceAtLeast(0.001f)
            val ux = dx / length
            val uy = dy / length
            path.rewind()
            path.moveTo(x(tip) - ux * size - uy * size * 0.6f, y(tip) - uy * size + ux * size * 0.6f)
            path.lineTo(x(tip), y(tip))
            path.lineTo(x(tip) - ux * size + uy * size * 0.6f, y(tip) - uy * size - ux * size * 0.6f)
            canvas.drawPath(path, paint)
        }

        companion object {
            const val POINTS = 73
            const val RADIUS = 1.5f
            const val TURN_RADIUS = 1.32f
            const val CENTER_Y = 0.1f
            const val EYE_Y = 0.16f
        }
    }

    private companion object {
        const val MARCH_STEPS = 12
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
private val BACKDROP_SHAPES: List<RoundedPolygon>
    get() = listOf(
        MaterialShapes.SoftBurst,
        MaterialShapes.Cookie9Sided,
        MaterialShapes.Cookie12Sided,
        MaterialShapes.Sunny,
        MaterialShapes.Puffy,
    )

private const val BACKDROP_TURN_MS = 60_000
private const val SETTLE_DEGREES = 0.2
private const val SMOOTHING_SECONDS = 0.07f
private const val PULSE_SECONDS = 0.25f
private const val LIVE_YAW = -0.42f
private const val LIVE_PITCH = -0.2f
private const val FIT_YAW = 1.5707964f
private const val FIT_PITCH = -0.05f
private const val BACK_ALPHA = 0.35f
