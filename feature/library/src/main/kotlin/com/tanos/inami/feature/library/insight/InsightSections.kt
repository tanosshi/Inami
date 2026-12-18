package com.tanos.inami.feature.library.insight

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.EmojiEvents
import androidx.compose.material.icons.rounded.Event
import androidx.compose.material.icons.rounded.Explore
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.LocalFireDepartment
import androidx.compose.material.icons.rounded.People
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material.icons.rounded.Today
import androidx.compose.material3.CircularWavyProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ProgressIndicatorDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.graphics.shapes.RoundedPolygon
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.designsystem.component.tabularFigures
import com.tanos.inami.feature.library.home.segmentShape
import com.tanos.inami.model.InsightRange
import com.tanos.inami.model.ListeningInsight
import java.time.DayOfWeek
import java.time.format.TextStyle

private val LeadTileShape = RoundedCornerShape(32.dp)
private val TileShape = RoundedCornerShape(20.dp)
private val CardShape = RoundedCornerShape(28.dp)
private val BadgeSize = 40.dp
internal val SectionGap = 12.dp
internal val SegmentGap = 2.dp

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun InsightSectionTitle(text: String, modifier: Modifier = Modifier) {
    Text(
        text = text,
        style = MaterialTheme.typography.titleLargeEmphasized,
        color = MaterialTheme.colorScheme.onSurface,
        modifier = modifier
            .fillMaxWidth()
            .padding(start = 4.dp, end = 4.dp, top = 16.dp, bottom = 4.dp)
            .semantics { heading() },
    )
}

/**
 * Bento of what neither reference shows together: completion as a wavy ring on the lead tile, discovery and
 * active days stacked beside it.
 */
@Composable
internal fun InsightMetrics(insight: ListeningInsight, modifier: Modifier = Modifier) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(IntrinsicSize.Min),
        horizontalArrangement = Arrangement.spacedBy(SectionGap),
    ) {
        CompletionTile(insight, Modifier.weight(1f).fillMaxHeight())
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(SectionGap)) {
            DiscoveryTile(insight, Modifier.fillMaxWidth())
            ActiveDaysTile(insight, Modifier.fillMaxWidth())
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun CompletionTile(insight: ListeningInsight, modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    val totals = insight.totals
    val rate = totals.completionRate
    val shown by animateFloatAsState(rate ?: 0f, ProgressIndicatorDefaults.ProgressAnimationSpec, label = "completion")
    Surface(color = colors.secondaryContainer, contentColor = colors.onSecondaryContainer, shape = LeadTileShape, modifier = modifier) {
        Column(
            modifier = Modifier
                .padding(20.dp)
                .semantics(mergeDescendants = true) { },
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            Box(Modifier.size(96.dp), contentAlignment = Alignment.Center) {
                CircularWavyProgressIndicator(
                    progress = { shown },
                    color = colors.onSecondaryContainer,
                    trackColor = colors.onSecondaryContainer.copy(alpha = 0.16f),
                    modifier = Modifier.size(96.dp).clearAndSetSemantics { },
                )
                Text(
                    text = rate?.let(InsightFormat::percent) ?: "\u2014",
                    style = MaterialTheme.typography.titleLargeEmphasized.tabularFigures(),
                )
            }
            Spacer(Modifier.height(16.dp))
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text("Finished", style = MaterialTheme.typography.labelLargeEmphasized)
                Text(
                    text = if (rate == null) "Nothing started yet" else "of ${InsightFormat.count(totals.starts)} songs you started",
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        }
    }
}

private data class TileText(val icon: ImageVector, val label: String, val value: String, val support: String)

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun DiscoveryTile(insight: ListeningInsight, modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    val discovery = insight.discovery
    val (icon, label, value, support) = if (discovery != null) {
        TileText(
            Icons.Rounded.Explore,
            "New to you",
            InsightFormat.count(discovery.newSongs),
            when {
                discovery.newSongs == 0 -> "Only songs you knew"
                else -> insight.discoveryRate?.let { "first listens \u00b7 ${InsightFormat.percent(it)}" } ?: "first listens"
            },
        )
    } else {
        TileText(Icons.Rounded.People, "Artists", InsightFormat.count(insight.totals.artists), "different artists heard")
    }
    Surface(color = colors.tertiaryContainer, contentColor = colors.onTertiaryContainer, shape = TileShape, modifier = modifier) {
        Column(Modifier.padding(16.dp).semantics(mergeDescendants = true) { }, verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Icon(icon, contentDescription = null, modifier = Modifier.size(18.dp))
                Text(label, style = MaterialTheme.typography.labelLargeEmphasized)
            }
            Text(value, style = MaterialTheme.typography.headlineMediumEmphasized.tabularFigures(), maxLines = 1)
            Text(support, style = MaterialTheme.typography.bodySmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun ActiveDaysTile(insight: ListeningInsight, modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    val allTime = insight.range == InsightRange.ALL_TIME
    val covered = insight.daysCovered.coerceAtLeast(1)
    val share = (insight.activeDays.toFloat() / covered).coerceIn(0f, 1f)
    val shown by animateFloatAsState(share, ProgressIndicatorDefaults.ProgressAnimationSpec, label = "activeDays")
    Surface(color = colors.surfaceContainerHigh, shape = TileShape, modifier = modifier) {
        Column(Modifier.padding(16.dp).semantics(mergeDescendants = true) { }, verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Icon(Icons.Rounded.Today, contentDescription = null, tint = colors.primary, modifier = Modifier.size(18.dp))
                Text("Active days", style = MaterialTheme.typography.labelLargeEmphasized, color = colors.onSurfaceVariant)
            }
            Text(
                text = if (allTime) InsightFormat.count(insight.activeDays) else "${insight.activeDays} of $covered",
                style = MaterialTheme.typography.headlineMediumEmphasized.tabularFigures(),
                maxLines = 1,
            )
            Spacer(Modifier.height(6.dp))
            LinearWavyProgressIndicator(
                progress = { shown },
                trackColor = colors.surfaceContainerHighest,
                modifier = Modifier.fillMaxWidth().clearAndSetSemantics { },
            )
        }
    }
}

/** When the listening happens: a 24-hour strip and a week strip, each with its peak in primary. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun InsightRhythm(insight: ListeningInsight, modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    val peakHour = insight.peakHour
    val peakDay = insight.peakWeekday
    val weekTotal = insight.weekdayMs.sum()
    val weekendShare = if (weekTotal > 0L) (insight.weekdayMs[5] + insight.weekdayMs[6]).toFloat() / weekTotal else null
    Surface(color = colors.surfaceContainer, shape = CardShape, modifier = modifier.fillMaxWidth()) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = peakHour?.let { "Around ${InsightFormat.hour(it)}" } ?: "Your clock fills in as you play",
                    style = MaterialTheme.typography.headlineSmallEmphasized,
                )
                Text("is when you listen most", style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
            }
            StripChart(
                values = insight.hourMs,
                peak = peakHour,
                labels = List(24) { if (it % 6 == 0) InsightFormat.hour(it) else "" },
                description = peakHour?.let { "Busiest hour ${InsightFormat.hour(it)}" } ?: "No hourly data",
                height = 64,
            )
            StripChart(
                values = insight.weekdayMs,
                peak = peakDay?.let { it.value - 1 },
                labels = DayOfWeek.entries.map { InsightFormat.weekday(it, TextStyle.NARROW) },
                description = peakDay?.let { "Busiest weekday ${InsightFormat.weekday(it)}" } ?: "No weekday data",
                height = 40,
            )
            if (peakDay != null) {
                val weekend = weekendShare?.let { " \u00b7 ${InsightFormat.percent(it)} on weekends" }.orEmpty()
                Text(
                    "${InsightFormat.weekday(peakDay)}s are your busiest day$weekend",
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.onSurfaceVariant,
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun StripChart(values: List<Long>, peak: Int?, labels: List<String>, description: String, height: Int) {
    val colors = MaterialTheme.colorScheme
    val highlight = colors.primary
    val bar = colors.secondary.copy(alpha = 0.45f)
    val track = colors.onSurface.copy(alpha = 0.08f)
    val max = remember(values) { values.maxOrNull()?.coerceAtLeast(1L)?.toFloat() ?: 1f }
    Column {
        Canvas(
            Modifier
                .fillMaxWidth()
                .height(height.dp)
                .semantics { contentDescription = description },
        ) {
            val count = values.size
            val gap = minOf(4.dp.toPx(), size.width / count * 0.3f)
            val width = (size.width - gap * (count - 1)) / count
            val stub = 3.dp.toPx()
            values.forEachIndexed { index, value ->
                val x = index * (width + gap)
                val h = if (value <= 0L) stub else maxOf(stub, size.height * value / max)
                drawRoundRect(
                    color = when {
                        value <= 0L -> track
                        index == peak -> highlight
                        else -> bar
                    },
                    topLeft = Offset(x, size.height - h),
                    size = Size(width, h),
                    cornerRadius = CornerRadius(if (index == peak) minOf(4.dp.toPx(), width / 2f) else width / 2f),
                )
            }
        }
        Spacer(Modifier.height(4.dp))
        Row(Modifier.fillMaxWidth().clearAndSetSemantics { }) {
            labels.forEachIndexed { index, label ->
                Text(
                    text = label,
                    style = if (index == peak) MaterialTheme.typography.labelSmallEmphasized else MaterialTheme.typography.labelSmall,
                    color = if (index == peak) colors.primary else colors.onSurfaceVariant,
                    textAlign = if (labels.size > 12) TextAlign.Start else TextAlign.Center,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Visible,
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

private class Habit(
    val icon: ImageVector,
    val polygon: RoundedPolygon,
    val label: String,
    val value: String,
    val highlight: Boolean = false,
)

/** Streaks and sessions, each behind its own Material shape; a streak keeps counting through today until the day is over. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun InsightHabits(insight: ListeningInsight, modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    val habits = remember(insight) {
        buildList {
            add(Habit(Icons.Rounded.LocalFireDepartment, MaterialShapes.Cookie9Sided, "Current streak", days(insight.currentStreak), insight.currentStreak > 1))
            add(Habit(Icons.Rounded.EmojiEvents, MaterialShapes.Sunny, "Longest streak", days(insight.longestStreak)))
            add(Habit(Icons.Rounded.Headphones, MaterialShapes.Clover4Leaf, "Sessions", InsightFormat.count(insight.sessions)))
            if (insight.sessions > 0) add(Habit(Icons.Rounded.Timer, MaterialShapes.Pill, "Average session", InsightFormat.duration(insight.averageSessionMs)))
            insight.busiestDay?.let {
                add(Habit(Icons.Rounded.Event, MaterialShapes.Pentagon, "Biggest day", "${InsightFormat.date(it.date)} \u00b7 ${InsightFormat.duration(it.listenedMs)}"))
            }
        }
    }
    val tones = listOf(
        colors.tertiaryContainer to colors.onTertiaryContainer,
        colors.primaryContainer to colors.onPrimaryContainer,
        colors.secondaryContainer to colors.onSecondaryContainer,
    )
    Column(modifier, verticalArrangement = Arrangement.spacedBy(SegmentGap)) {
        habits.forEachIndexed { index, habit ->
            val (container, content) = tones[index % tones.size]
            Surface(
                color = colors.surfaceContainer,
                shape = segmentShape(index == 0, index == habits.lastIndex),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier
                        .heightIn(min = 64.dp)
                        .padding(horizontal = 16.dp, vertical = 12.dp)
                        .semantics(mergeDescendants = true) { },
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    ShapedIcon(habit.icon, habit.polygon.toShape(), container, content)
                    Spacer(Modifier.width(16.dp))
                    Text(habit.label, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                    Text(
                        habit.value,
                        style = MaterialTheme.typography.titleMediumEmphasized.tabularFigures(),
                        color = if (habit.highlight) colors.primary else colors.onSurface,
                        textAlign = TextAlign.End,
                    )
                }
            }
        }
    }
}

@Composable
private fun ShapedIcon(icon: ImageVector, shape: Shape, container: Color, content: Color) {
    Box(
        Modifier
            .size(BadgeSize)
            .background(container, shape),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, contentDescription = null, tint = content, modifier = Modifier.size(20.dp))
    }
}

private fun days(count: Int): String = if (count == 1) "1 day" else "${InsightFormat.count(count)} days"

/** Where to go next: the year story leads, raw history follows. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun InsightLinks(onOpenRecap: () -> Unit, onOpenHistory: () -> Unit, modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    val cookie = MaterialShapes.Cookie12Sided.toShape()
    val circle = MaterialShapes.Circle.toShape()
    Column(modifier, verticalArrangement = Arrangement.spacedBy(SegmentGap)) {
        LinkRow(
            icon = Icons.Rounded.AutoAwesome,
            badge = cookie,
            badgeColors = colors.primary to colors.onPrimary,
            container = colors.surfaceContainerHigh,
            title = "Year in review",
            subtitle = "Your year in music, as a story",
            shape = segmentShape(true, false),
            onClick = onOpenRecap,
        )
        LinkRow(
            icon = Icons.Rounded.History,
            badge = circle,
            badgeColors = colors.secondaryContainer to colors.onSecondaryContainer,
            container = colors.surfaceContainer,
            title = "Listening history",
            subtitle = "Every play, newest first",
            shape = segmentShape(false, true),
            onClick = onOpenHistory,
        )
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun LinkRow(
    icon: ImageVector,
    badge: Shape,
    badgeColors: Pair<Color, Color>,
    container: Color,
    title: String,
    subtitle: String,
    shape: Shape,
    onClick: () -> Unit,
) {
    val haptic = LocalHapticController.current
    Surface(
        onClick = { haptic.quickClick(); onClick() },
        color = container,
        shape = shape,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.heightIn(min = 72.dp).padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ShapedIcon(icon, badge, badgeColors.first, badgeColors.second)
            Spacer(Modifier.width(16.dp))
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleMediumEmphasized)
                Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
