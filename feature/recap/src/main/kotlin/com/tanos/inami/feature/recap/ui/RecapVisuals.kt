package com.tanos.inami.feature.recap.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.graphics.shapes.Morph
import androidx.graphics.shapes.RoundedPolygon
import com.tanos.inami.designsystem.component.InamiMorphShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFontFamilyResolver
import androidx.compose.ui.graphics.asComposePath
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.resolveAsTypeface
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.layout.layout
import kotlin.math.roundToInt
import com.tanos.inami.designsystem.R
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.tanos.inami.designsystem.InamiMotion
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.roundToLong
import kotlin.math.sin

private const val STAGGER_MS = 70L

@Stable
class Reveal internal constructor(val travel: Animatable<Float, *>, val opacity: Animatable<Float, *>)

@Composable
fun rememberReveal(order: Int): Reveal {
    val motion = InamiMotion.current
    val active = LocalChapterActive.current
    val reveal = remember { Reveal(Animatable(0f), Animatable(0f)) }
    LaunchedEffect(active) {
        if (!motion.enabled) {
            reveal.travel.snapTo(1f)
            reveal.opacity.snapTo(1f)
            return@LaunchedEffect
        }
        if (!active) return@LaunchedEffect
        reveal.travel.snapTo(0f)
        reveal.opacity.snapTo(0f)
        delay(order * STAGGER_MS)
        launch { reveal.opacity.animateTo(1f, motion.effects()) }
        if (motion.decorative) reveal.travel.animateTo(1f, motion.slowSpatial()) else reveal.travel.snapTo(1f)
    }
    return reveal
}

fun Modifier.reveal(reveal: Reveal, distance: Dp = 28.dp): Modifier = graphicsLayer {
    alpha = reveal.opacity.value.coerceIn(0f, 1f)
    translationY = (1f - reveal.travel.value) * distance.toPx()
}

@Composable
fun rememberSweep(order: Int, spatial: Boolean = true): State<Float> {
    val motion = InamiMotion.current
    val active = LocalChapterActive.current
    val value = remember { Animatable(0f) }
    LaunchedEffect(active) {
        if (!motion.enabled) {
            value.snapTo(1f)
            return@LaunchedEffect
        }
        if (!active) return@LaunchedEffect
        value.snapTo(0f)
        delay(order * STAGGER_MS)
        value.animateTo(1f, if (spatial && motion.decorative) motion.slowSpatial() else motion.slowEffects())
    }
    return value.asState()
}

@Composable
fun rememberCountUp(target: Long, order: Int = 0): Long {
    val progress by rememberSweep(order, spatial = false)
    return (target * progress.coerceIn(0f, 1f)).roundToLong()
}

@Composable
fun rememberAmbientPhase(periodMs: Int = 9_000): State<Float> {
    val motion = InamiMotion.current
    if (!motion.decorative || !LocalChapterActive.current) return remember { mutableStateOf(0f) }
    val transition = rememberInfiniteTransition(label = "recapAmbient")
    return transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(periodMs, easing = LinearEasing), RepeatMode.Restart),
        label = "recapAmbientPhase",
    )
}

@Composable
fun MonoLabel(
    text: String,
    color: Color,
    modifier: Modifier = Modifier,
    align: TextAlign = TextAlign.Start,
    maxLines: Int = Int.MAX_VALUE,
) {
    Text(
        text = text.uppercase(),
        style = MonoStyle,
        color = color,
        textAlign = align,
        maxLines = maxLines,
        overflow = TextOverflow.Ellipsis,
        modifier = modifier,
    )
}

val MonoStyle = TextStyle(fontFamily = FontFamily.Monospace, fontSize = 11.sp, lineHeight = 14.sp, letterSpacing = 1.4.sp)


@Composable
fun ContourText(
    text: String,
    style: TextStyle,
    bands: List<Color>,
    fill: Color,
    modifier: Modifier = Modifier,
    band: Dp = 7.dp,
    breathe: State<Float>? = null,
    progress: State<Float>? = null,
) {
    val density = LocalDensity.current
    val typeface by LocalFontFamilyResolver.current.resolveAsTypeface(
        style.fontFamily,
        style.fontWeight ?: FontWeight.Normal,
        style.fontStyle ?: FontStyle.Normal,
    )
    val textPx = with(density) { style.fontSize.toPx() }
    val tracking = if (style.letterSpacing.isSp && style.fontSize.value > 0f) style.letterSpacing.value / style.fontSize.value else 0f
    // Glyph outlines; TextLayoutResult.getPathForRange only gives selection boxes.
    val path = remember(text, typeface, textPx, tracking) {
        val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
            this.typeface = typeface
            textSize = textPx
            letterSpacing = tracking
        }
        android.graphics.Path().also { paint.getTextPath(text, 0, text.length, 0f, 0f, it) }.asComposePath()
    }
    val bounds = remember(path) { path.getBounds() }
    val bandPx = with(density) { band.toPx() }
    val pad = bandPx * bands.size + bandPx
    val width = with(density) { (bounds.width + pad * 2).toDp() }
    val height = with(density) { (bounds.height + pad * 2).toDp() }
    Canvas(modifier.wrapContentSize(unbounded = true).size(width, height)) {
        val wave = breathe?.value?.let { 1f + 0.14f * sin(it * 2f * PI.toFloat()) } ?: 1f
        val shown = progress?.value?.coerceIn(0f, 1f) ?: 1f
        translate(pad - bounds.left, pad - bounds.top) {
            bands.forEachIndexed { index, color ->
                val reach = (bands.size - index) * bandPx * 2f * wave * shown
                if (reach > 0f) drawPath(path, color, style = Stroke(width = reach, join = StrokeJoin.Round, cap = StrokeCap.Round))
            }
            drawPath(path, fill)
        }
    }
}

data class Marked(val text: AnnotatedString, val marks: List<IntRange>)

class MarkedBuilder {
    private val builder = AnnotatedString.Builder()
    private val marks = mutableListOf<IntRange>()

    fun plain(text: String) {
        builder.append(text)
    }

    fun mark(text: String, weight: FontWeight = FontWeight.Bold) {
        val start = builder.length
        builder.withStyle(SpanStyle(fontWeight = weight)) { append(text) }
        marks += start until builder.length
    }

    fun build() = Marked(builder.toAnnotatedString(), marks.toList())
}

fun marked(block: MarkedBuilder.() -> Unit): Marked = MarkedBuilder().apply(block).build()

@Composable
fun MarkedText(
    marked: Marked,
    style: TextStyle,
    ink: Color,
    block: Color,
    onBlock: Color,
    modifier: Modifier = Modifier,
    order: Int = 0,
    align: TextAlign = TextAlign.Start,
) {
    val wipe by rememberSweep(order, spatial = false)
    var layout by remember { mutableStateOf<TextLayoutResult?>(null) }
    val coloured = remember(marked, onBlock) {
        buildAnnotatedString {
            append(marked.text)
            marked.marks.forEach { addStyle(SpanStyle(color = onBlock), it.first, it.last + 1) }
        }
    }
    val padX = with(LocalDensity.current) { 5.dp.toPx() }
    Text(
        text = coloured,
        style = style,
        color = ink,
        textAlign = align,
        onTextLayout = { layout = it },
        modifier = modifier.drawBehind {
            val result = layout ?: return@drawBehind
            marked.marks.forEach { range -> drawMark(result, range, block, padX, wipe) }
        },
    )
}

private fun DrawScope.drawMark(layout: TextLayoutResult, range: IntRange, color: Color, padX: Float, wipe: Float) {
    if (range.isEmpty()) return
    val firstLine = layout.getLineForOffset(range.first)
    val lastLine = layout.getLineForOffset(range.last)
    for (line in firstLine..lastLine) {
        val start = if (line == firstLine) range.first else layout.getLineStart(line)
        val end = if (line == lastLine) range.last + 1 else layout.getLineEnd(line, visibleEnd = true)
        val left = layout.getHorizontalPosition(start, usePrimaryDirection = true)
        val right = layout.getHorizontalPosition(end, usePrimaryDirection = true)
        val x = minOf(left, right) - padX
        val w = (kotlin.math.abs(right - left) + padX * 2) * wipe.coerceIn(0f, 1f)
        val top = layout.getLineTop(line)
        drawRect(color, Offset(x, top), Size(w, layout.getLineBottom(line) - top))
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
object RecapShapes {
    val ring: List<Shape> by lazy {
        listOf(
            MaterialShapes.Cookie9Sided, MaterialShapes.Sunny, MaterialShapes.Clover4Leaf, MaterialShapes.Pill,
            MaterialShapes.Flower, MaterialShapes.Gem, MaterialShapes.SoftBurst, MaterialShapes.Puffy,
        ).map { it.asShape() }
    }
    val cookie: Shape by lazy { MaterialShapes.Cookie12Sided.asShape() }
    val sunny: Shape by lazy { MaterialShapes.VerySunny.asShape() }
    val flower: Shape by lazy { MaterialShapes.Flower.asShape() }
    val arch: Shape by lazy { MaterialShapes.Arch.asShape() }
    val burst: Shape by lazy { MaterialShapes.SoftBurst.asShape() }
}

fun DrawScope.shapeRing(
    count: Int,
    filled: Int,
    radius: Float,
    token: Float,
    color: Color,
    outline: Color,
    rotation: Float,
    reveal: Float,
) {
    if (count <= 0) return
    val shapes = RecapShapes.ring
    val tokenSize = Size(token, token)
    for (i in 0 until count) {
        if (i.toFloat() / count > reveal) break
        val angle = rotation + i * (2f * PI.toFloat() / count)
        val cx = center.x + cos(angle) * radius - token / 2f
        val cy = center.y + sin(angle) * radius - token / 2f
        val outlineShape = shapes[i % shapes.size].createOutline(tokenSize, layoutDirection, this)
        translate(cx, cy) {
            rotate(Math.toDegrees(angle.toDouble()).toFloat() + 90f, pivot = Offset(token / 2f, token / 2f)) {
                if (i < filled) drawOutline(outlineShape, color) else drawOutline(outlineShape, outline, style = Stroke(1.5.dp.toPx()))
            }
        }
    }
}

val EditorialSerif = FontFamily.Serif

/** The recap's own display face, fixed so every year looks like the same publication whatever the app font is. */
val RecapDisplay = FontFamily(
    Font(R.font.google_sans_flex_regular, FontWeight.Normal),
    Font(R.font.google_sans_flex_medium, FontWeight.Medium),
    Font(R.font.google_sans_flex_semibold, FontWeight.SemiBold),
    Font(R.font.google_sans_flex_bold, FontWeight.Bold),
)

@Composable
fun displayStyle(size: Int, weight: FontWeight = FontWeight.Bold, tracking: Float = -0.02f): TextStyle =
    MaterialTheme.typography.displayLarge.copy(
        fontFamily = RecapDisplay,
        fontSize = size.sp,
        lineHeight = 0.92.em,
        fontWeight = weight,
        letterSpacing = (size * tracking).sp,
    )

@Composable
fun headlineStyle(size: Int = 40, weight: FontWeight = FontWeight.Medium): TextStyle =
    MaterialTheme.typography.displaySmall.copy(
        fontFamily = RecapDisplay,
        fontSize = size.sp,
        lineHeight = 1.05.em,
        fontWeight = weight,
        letterSpacing = (size * -0.015f).sp,
    )

/**
 * One line of display type that shrinks to fit instead of wrapping, so a long name never breaks
 * mid-word the way a wrapped auto-sized line does.
 */
@Composable
fun FitLine(
    text: String,
    style: TextStyle,
    color: Color,
    modifier: Modifier = Modifier,
    minSize: Int = 28,
) {
    BasicText(
        text = text,
        style = style.copy(color = color),
        maxLines = 1,
        softWrap = false,
        overflow = TextOverflow.Ellipsis,
        autoSize = TextAutoSize.StepBased(minFontSize = minSize.sp, maxFontSize = style.fontSize, stepSize = 2.sp),
        modifier = modifier,
    )
}

/**
 * Keeps only the lower [fraction] of the content's height, so stacked copies of a line read as a
 * cut-off cascade. [grow] wipes the slice in from its bottom edge and is read during draw only.
 */
fun Modifier.echoSlice(fraction: Float, grow: () -> Float): Modifier = this
    .clipToBounds()
    .layout { measurable, constraints ->
        val placeable = measurable.measure(constraints)
        val height = (placeable.height * fraction.coerceIn(0f, 1f)).roundToInt()
        layout(placeable.width, height) { placeable.place(0, height - placeable.height) }
    }
    .drawWithContent {
        clipRect(top = size.height * (1f - grow().coerceIn(0f, 1f))) { this@drawWithContent.drawContent() }
    }

private fun RoundedPolygon.asShape(): Shape = InamiMorphShape(Morph(this, this), 0f)
