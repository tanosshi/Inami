package com.tanos.inami.feature.library.insight

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.NightsStay
import androidx.compose.material.icons.rounded.WbSunny
import androidx.compose.material.icons.rounded.WbTwilight
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.compose.ui.util.lerp
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.designsystem.component.MorphingShapeBadge
import com.tanos.inami.designsystem.component.tabularFigures
import com.tanos.inami.designsystem.theme.cardShape
import com.tanos.inami.model.InsightRange
import com.tanos.inami.model.ListeningInsight

/** The activity card breaks the page's symmetric corners: the one deliberate tension on the screen. */
private val ActivityShape: Shape
    @Composable @ReadOnlyComposable get() = cardShape(topStart = 48.dp, topEnd = 20.dp, bottomEnd = 48.dp, bottomStart = 20.dp)
private val StripHeight = 56.dp
private val StripOuter = 28.dp
private val StripInner = 8.dp
private val StripSelectedInner = 20.dp

/**
 * The page's hero, on the plain surface like Rhythm's: the total at display size, a sentence against the same
 * stretch of the previous period with an arrow that turns with the trend, and the day split into four parts.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun InsightHero(insight: ListeningInsight, busy: Boolean, modifier: Modifier = Modifier) {
    val motion = InamiMotion.current
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(top = 8.dp, bottom = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(Modifier.height(24.dp), contentAlignment = Alignment.Center) {
            Text(
                text = InsightFormat.span(insight),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
        }
        HeroTime(insight)
        HeroComparison(insight)
        Box(Modifier.height(24.dp), contentAlignment = Alignment.Center) {
            androidx.compose.animation.AnimatedVisibility(
                visible = busy,
                enter = fadeIn(motion.fastEffects()) + scaleIn(motion.fastSpatial()),
                exit = fadeOut(motion.fastEffects()) + scaleOut(motion.fastSpatial()),
            ) {
                LoadingIndicator(Modifier.size(24.dp).semantics { contentDescription = "Updating listening insight" })
            }
        }
        DayPartStrip(insight)
    }
}

/** "3 h 12 min" with the units a step smaller than the figures. */
internal fun durationFigure(ms: Long): AnnotatedString = buildAnnotatedString {
    InsightFormat.durationParts(ms).forEachIndexed { index, (figure, unit) ->
        if (index > 0) append(' ')
        append(figure)
        withStyle(SpanStyle(fontSize = 0.42.em, letterSpacing = 0.sp)) { append(" $unit") }
    }
}

/** The editorial number: figures at display size, units a step down, counting to the new total on the effects spring. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun HeroTime(insight: ListeningInsight) {
    val motion = InamiMotion.current
    val target = insight.totals.listenedMs.toFloat()
    val shown = remember { Animatable(target) }
    LaunchedEffect(target) { shown.animateTo(target, motion.slowEffects()) }
    val style = MaterialTheme.typography.displayLargeEmphasized
    val text = durationFigure(shown.value.toLong())
    val spoken = "${InsightFormat.duration(insight.totals.listenedMs)} listened, ${insight.range.current.lowercase()}"
    Text(
        text = text,
        style = style.tabularFigures(),
        color = MaterialTheme.colorScheme.onSurface,
        textAlign = TextAlign.Center,
        maxLines = 1,
        autoSize = TextAutoSize.StepBased(minFontSize = 32.sp, maxFontSize = style.fontSize),
        modifier = Modifier
            .padding(vertical = 4.dp)
            .clearAndSetSemantics { contentDescription = spoken },
    )
}

/** Arrow up or down for the trend; it softens into a cookie when there is nothing to compare. */
@Composable
private fun HeroComparison(insight: ListeningInsight) {
    val motion = InamiMotion.current
    val colors = MaterialTheme.colorScheme
    val comparison = remember(insight) { InsightFormat.comparison(insight) }
    val direction = comparison.direction
    val tint by animateColorAsState(
        when (direction) {
            TrendDirection.UP -> colors.primary
            TrendDirection.DOWN -> colors.tertiary
            TrendDirection.FLAT, TrendDirection.NONE -> colors.secondary
        },
        motion.effects(),
        label = "trendTint",
    )
    Row(
        modifier = Modifier.semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        MorphingShapeBadge(
            from = MaterialShapes.Arrow,
            to = MaterialShapes.Cookie4Sided,
            morphed = direction == TrendDirection.FLAT || direction == TrendDirection.NONE,
            color = tint,
            rotation = if (direction == TrendDirection.DOWN) 180f else 0f,
            modifier = Modifier.size(20.dp),
        )
        Text(
            text = comparison.text,
            style = MaterialTheme.typography.bodyLarge,
            color = colors.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
    }
}

private fun dayPartIcon(index: Int): ImageVector = when (index) {
    0 -> Icons.Rounded.Bedtime
    1 -> Icons.Rounded.WbTwilight
    2 -> Icons.Rounded.WbSunny
    else -> Icons.Rounded.NightsStay
}

/**
 * Four connected segments sized by share. The busiest part is primary; the others step down through the tonal
 * containers. Selecting a segment rounds its inner corners and reads it out underneath.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun DayPartStrip(insight: ListeningInsight) {
    val parts = remember(insight) { InsightFormat.dayParts(insight) }
    if (parts.all { it.listenedMs <= 0L }) return
    val colors = MaterialTheme.colorScheme
    val haptic = LocalHapticController.current
    val peak = remember(parts) { parts.indices.maxBy { parts[it].listenedMs } }
    val rankOf = remember(parts) {
        parts.indices.sortedByDescending { parts[it].listenedMs }.withIndex().associate { (rank, index) -> index to rank }
    }
    var selected by rememberSaveable(insight.range) { mutableStateOf<Int?>(null) }
    val focus = selected ?: peak
    val tones = listOf(
        colors.primary to colors.onPrimary,
        colors.tertiaryContainer to colors.onTertiaryContainer,
        colors.secondaryContainer to colors.onSecondaryContainer,
        colors.surfaceContainerHighest to colors.onSurfaceVariant,
    )
    Column(Modifier.fillMaxWidth().padding(top = 12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(StripHeight)
                .selectableGroup(),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            parts.forEachIndexed { index, part ->
                val (container, content) = tones[rankOf.getValue(index)]
                DayPartSegment(
                    part = part,
                    icon = dayPartIcon(index),
                    first = index == 0,
                    last = index == parts.lastIndex,
                    selected = index == focus,
                    container = container,
                    content = content,
                    onClick = {
                        haptic.quickClick()
                        selected = if (index == selected) null else index
                    },
                )
            }
        }
        Spacer(Modifier.height(12.dp))
        val part = parts[focus]
        Text(
            text = if (focus == peak && selected == null) {
                "Mostly in the ${part.label.lowercase()} \u00b7 ${InsightFormat.percent(part.share)}"
            } else {
                "${part.label} \u00b7 ${InsightFormat.percent(part.share)} \u00b7 ${InsightFormat.duration(part.listenedMs)}"
            },
            style = MaterialTheme.typography.titleSmallEmphasized.tabularFigures(),
            color = colors.onSurface,
            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
        )
    }
}

@Composable
private fun androidx.compose.foundation.layout.RowScope.DayPartSegment(
    part: DayPart,
    icon: ImageVector,
    first: Boolean,
    last: Boolean,
    selected: Boolean,
    container: Color,
    content: Color,
    onClick: () -> Unit,
) {
    val motion = InamiMotion.current
    val weight by animateFloatAsState(part.share.coerceAtLeast(0.07f), motion.spatial(), label = "dayPartWeight")
    val inner by animateDpAsState(if (selected) StripSelectedInner else StripInner, motion.fastSpatial(), label = "dayPartCorner")
    val fill by animateColorAsState(container, motion.effects(), label = "dayPartFill")
    val shape = cardShape(
        topStart = if (first) StripOuter else inner,
        bottomStart = if (first) StripOuter else inner,
        topEnd = if (last) StripOuter else inner,
        bottomEnd = if (last) StripOuter else inner,
    )
    Surface(
        color = fill,
        contentColor = content,
        shape = shape,
        modifier = Modifier
            .weight(weight)
            .fillMaxHeight()
            .selectable(selected = selected, role = Role.Tab, onClick = onClick)
            .semantics { contentDescription = "${part.label}, ${InsightFormat.percent(part.share)}, ${InsightFormat.duration(part.listenedMs)}" },
    ) {
        Box(contentAlignment = Alignment.Center) {
            if (part.share >= 0.14f) Icon(icon, contentDescription = null, modifier = Modifier.size(20.dp))
        }
    }
}

/** Day, month or year bars for the range, in the page's one asymmetric card. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun InsightActivity(insight: ListeningInsight, modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    val bars = remember(insight) { InsightFormat.bars(insight) }
    if (bars.isEmpty()) return
    var selected by rememberSaveable(insight.range) { mutableStateOf<Int?>(null) }
    Surface(color = colors.surfaceContainer, shape = ActivityShape, modifier = modifier.fillMaxWidth()) {
        Column(Modifier.padding(start = 24.dp, end = 24.dp, top = 20.dp, bottom = 20.dp)) {
            Text(
                text = when (insight.range) {
                    InsightRange.WEEK, InsightRange.MONTH -> "Day by day"
                    InsightRange.YEAR -> "Month by month"
                    InsightRange.ALL_TIME -> if (bars.size > 1 && bars.first().label.length == 4) "Year by year" else "Month by month"
                },
                style = MaterialTheme.typography.titleMediumEmphasized,
            )
            Text(
                text = activityCaption(insight, bars, selected),
                style = MaterialTheme.typography.bodyMedium.tabularFigures(),
                color = colors.onSurfaceVariant,
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
            )
            Spacer(Modifier.height(16.dp))
            InsightBars(
                bars = bars,
                selected = selected,
                onSelect = { selected = it },
                highlight = colors.primary,
                bar = colors.secondary.copy(alpha = 0.45f),
                track = colors.onSurface.copy(alpha = 0.08f),
            )
        }
    }
}

private fun activityCaption(insight: ListeningInsight, bars: List<InsightBar>, selected: Int?): String {
    selected?.let { bars.getOrNull(it) }?.let { bar ->
        return "${bar.description} \u00b7 ${InsightFormat.duration(bar.listenedMs)}"
    }
    val totals = insight.totals
    return buildList {
        add("${InsightFormat.count(totals.plays)} ${if (totals.plays == 1) "play" else "plays"}")
        add("${InsightFormat.count(totals.songs)} ${if (totals.songs == 1) "song" else "songs"}")
        add("${InsightFormat.count(totals.artists)} ${if (totals.artists == 1) "artist" else "artists"}")
    }.joinToString(" \u00b7 ")
}

/**
 * Activity bars drawn in one canvas. Heights spring from their previous values on the spatial spring, so a
 * refresh grows only the bars that changed; the highlighted bar morphs from round to square ends.
 * Tap or drag across the bars to read one.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun InsightBars(
    bars: List<InsightBar>,
    selected: Int?,
    onSelect: (Int?) -> Unit,
    highlight: Color,
    bar: Color,
    track: Color,
) {
    val motion = InamiMotion.current
    val haptic = LocalHapticController.current
    val peak = remember(bars) { bars.indices.maxByOrNull { bars[it].listenedMs }?.takeIf { bars[it].listenedMs > 0L } }
    val focus = selected ?: peak
    val currentSelected by rememberUpdatedState(selected)
    val currentOnSelect by rememberUpdatedState(onSelect)
    val heights = remember { BarHeights() }
    val grow = remember { Animatable(1f) }
    val morph = remember { Animatable(1f) }
    var morphFrom by remember { mutableStateOf<Int?>(null) }
    var morphTo by remember { mutableStateOf(focus) }
    LaunchedEffect(bars) {
        val max = bars.maxOf { it.listenedMs }.coerceAtLeast(1L).toFloat()
        heights.retarget(FloatArray(bars.size) { bars[it].listenedMs / max }, grow.value)
        grow.snapTo(0f)
        grow.animateTo(1f, motion.slowSpatial())
    }
    LaunchedEffect(focus) {
        if (focus == morphTo) return@LaunchedEffect
        morphFrom = morphTo
        morphTo = focus
        morph.snapTo(0f)
        morph.animateTo(1f, motion.fastSpatial())
    }
    val busiest = peak?.let { "Busiest: ${bars[it].description}, ${InsightFormat.duration(bars[it].listenedMs)}" } ?: "No listening yet"
    Column {
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(96.dp)
                .semantics { contentDescription = busiest }
                .pointerInput(bars.size) {
                    fun indexAt(x: Float): Int = (x / size.width * bars.size).toInt().coerceIn(0, bars.lastIndex)
                    detectTapGestures { offset ->
                        val index = indexAt(offset.x)
                        haptic.quickClick()
                        currentOnSelect(if (index == currentSelected) null else index)
                    }
                }
                .pointerInput(bars.size) {
                    fun indexAt(x: Float): Int = (x / size.width * bars.size).toInt().coerceIn(0, bars.lastIndex)
                    var last = -1
                    detectHorizontalDragGestures(onDragEnd = { last = -1 }) { change, _ ->
                        val index = indexAt(change.position.x)
                        if (index != last) {
                            last = index
                            haptic.quickClick()
                            currentOnSelect(index)
                        }
                    }
                },
        ) {
            val count = bars.size
            val gap = minOf(6.dp.toPx(), size.width / count * 0.35f)
            val width = (size.width - gap * (count - 1)) / count
            val headroom = size.height * 0.92f
            val stub = 4.dp.toPx()
            val square = 4.dp.toPx()
            val progress = grow.value
            for (index in 0 until count) {
                val x = index * (width + gap)
                val item = bars[index]
                val fraction = heights.at(index, progress)
                val emphasis = when (index) {
                    morphTo -> morph.value
                    morphFrom -> 1f - morph.value
                    else -> 0f
                }
                val radius = lerp(width / 2f, minOf(square, width / 2f), emphasis.coerceIn(0f, 1f))
                if (item.future || item.listenedMs <= 0L) {
                    drawRoundRect(track, Offset(x, size.height - stub), Size(width, stub), CornerRadius(width / 2f))
                    continue
                }
                val height = maxOf(stub, headroom * fraction)
                drawRoundRect(
                    color = if (index == focus) highlight else bar,
                    topLeft = Offset(x, size.height - height),
                    size = Size(width, height),
                    cornerRadius = CornerRadius(radius),
                )
            }
        }
        Spacer(Modifier.height(6.dp))
        Row(Modifier.fillMaxWidth().clearAndSetSemantics { }) {
            bars.forEachIndexed { index, item ->
                Text(
                    text = item.label,
                    style = if (index == focus) MaterialTheme.typography.labelSmallEmphasized else MaterialTheme.typography.labelSmall,
                    color = if (index == focus) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    softWrap = false,
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

/** Bar fractions mid-flight: retargeting starts from where the bars are drawn now, so an interrupted spring never jumps. */
private class BarHeights {
    private var from = FloatArray(0)
    private var to = FloatArray(0)

    fun retarget(target: FloatArray, progress: Float) {
        from = if (to.size == target.size) FloatArray(target.size) { at(it, progress) } else FloatArray(target.size)
        to = target
    }

    fun at(index: Int, progress: Float): Float {
        val end = to.getOrElse(index) { 0f }
        val start = from.getOrElse(index) { 0f }
        return start + (end - start) * progress
    }
}
