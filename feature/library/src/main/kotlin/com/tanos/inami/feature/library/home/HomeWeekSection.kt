package com.tanos.inami.feature.library.home

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.designsystem.component.ArtworkImage
import com.tanos.inami.designsystem.component.InamiArtworkShapes
import com.tanos.inami.designsystem.component.RevealColumn
import com.tanos.inami.designsystem.component.pressScale
import com.tanos.inami.designsystem.component.rememberLastShown
import com.tanos.inami.designsystem.component.tabularFigures
import com.tanos.inami.designsystem.theme.cardCorner
import com.tanos.inami.designsystem.theme.cardShapes
import com.tanos.inami.feature.library.insight.InsightFormat
import com.tanos.inami.feature.library.insight.durationFigure
import java.time.format.TextStyle
import kotlin.math.abs

/** Listening time of the last seven days. A tapped day shows its own time and can be heard again. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun WeekSection(week: WeekUi, replaying: Boolean, onReplay: (WeekDayUi) -> Unit) {
    val motion = InamiMotion.current
    val haptic = LocalHapticController.current
    var picked by rememberSaveable { mutableStateOf<Long?>(null) }
    // A day that has moved out of the week is no longer picked.
    val day = week.days.firstOrNull { it.date.toEpochDay() == picked }
    RevealColumn(Modifier.fillMaxWidth().padding(horizontal = HomeEdgePadding), spacing = 16.dp) {
        AnimatedContent(day, transitionSpec = motion.crossfade(), contentKey = { it?.date }, label = "weekFigure") { shown ->
            Column(Modifier.fillMaxWidth()) {
                Text(
                    durationFigure(shown?.listenedMs ?: week.listenedMs),
                    style = MaterialTheme.typography.displayMediumEmphasized.tabularFigures(),
                    color = if (shown == null) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.tertiary,
                )
                Text(
                    if (shown == null) weekComparison(week.listenedMs, week.previousMs) else dayLine(shown),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        val longest = week.days.maxOf(WeekDayUi::listenedMs).coerceAtLeast(1L)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            week.days.forEachIndexed { index, item ->
                DayBar(
                    day = item,
                    fraction = item.listenedMs / longest.toFloat(),
                    today = index == week.days.lastIndex,
                    selected = item == day,
                    onClick = {
                        haptic.pillTabSwitch()
                        picked = if (item == day) null else item.date.toEpochDay()
                    },
                    modifier = Modifier.weight(1f),
                )
            }
        }
        val open = day?.takeIf { it.songIds.isNotEmpty() }
        val last = rememberLastShown(open)
        AnimatedVisibility(
            visible = open != null,
            enter = fadeIn(motion.effects()) + expandVertically(motion.spatial()),
            exit = fadeOut(motion.fastEffects()) + shrinkVertically(motion.spatial()),
        ) { if (last != null) ReplayRow(last, replaying) { onReplay(last) } }
    }
}

@Composable
private fun DayBar(day: WeekDayUi, fraction: Float, today: Boolean, selected: Boolean, onClick: () -> Unit, modifier: Modifier) {
    val motion = InamiMotion.current
    val colors = MaterialTheme.colorScheme
    val interaction = remember { MutableInteractionSource() }
    val arrange = LocalArrangeSection.current
    val height = animateFloatAsState(fraction, motion.spatial(), label = "dayHeight")
    val pick = animateFloatAsState(if (selected) 1f else 0f, motion.fastSpatial(), label = "dayPicked")
    val color by animateColorAsState(
        when {
            selected -> colors.tertiary
            today -> colors.primary
            else -> colors.secondaryContainer
        },
        motion.effects(),
        label = "dayColor",
    )
    val square = cardCorner(16.dp)
    val heard = day.listenedMs > 0L
    val spoken = "${InsightFormat.weekday(day.date.dayOfWeek)}, ${InsightFormat.duration(day.listenedMs)}"
    Column(
        modifier
            .pressScale(interaction)
            .combinedClickable(
                interactionSource = interaction,
                indication = null,
                enabled = heard,
                onLongClick = arrange,
                onClick = onClick,
            )
            .clearAndSetSemantics {
                contentDescription = spoken
                role = Role.Button
                this.selected = selected
                if (heard) onClick(label = "Show this day") { onClick(); true }
            },
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Box(
            Modifier.widthIn(max = 56.dp).fillMaxWidth().height(BarHeight).drawBehind {
                val least = if (heard) size.width.coerceAtMost(28.dp.toPx()) else 6.dp.toPx()
                val tall = lerp(least, size.height, height.value).coerceIn(least, size.height)
                val round = lerp(size.width / 2f, square.toPx(), pick.value).coerceAtLeast(0f)
                drawRoundRect(color, Offset(0f, size.height - tall), Size(size.width, tall), CornerRadius(round.coerceAtMost(tall / 2f)))
            },
        )
        Text(
            InsightFormat.weekday(day.date.dayOfWeek, TextStyle.NARROW),
            style = if (selected || today) MaterialTheme.typography.labelLargeEmphasized else MaterialTheme.typography.labelLarge,
            color = if (selected || today) colors.onSurface else colors.onSurfaceVariant,
        )
    }
}

@Composable
private fun ReplayRow(day: WeekDayUi, busy: Boolean, onReplay: () -> Unit) {
    Surface(
        shape = cardShapes.extraLarge,
        color = MaterialTheme.colorScheme.tertiaryContainer,
        contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
    ) {
        Row(
            Modifier.fillMaxWidth().padding(12.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                day.covers.forEach { song -> ArtworkImage(song.artworkUri, null, Modifier.size(52.dp), InamiArtworkShapes.compact) }
            }
            HomePlayButton(
                label = "Play ${InsightFormat.weekday(day.date.dayOfWeek)} again",
                container = MaterialTheme.colorScheme.tertiary,
                content = MaterialTheme.colorScheme.onTertiary,
                busy = busy,
                onClick = onReplay,
            )
        }
    }
}

private fun dayLine(day: WeekDayUi): String = when (val songs = day.songIds.size) {
    // Everything heard that day was streamed or has left the library.
    0 -> InsightFormat.date(day.date)
    1 -> "${InsightFormat.date(day.date)} · 1 song"
    else -> "${InsightFormat.date(day.date)} · $songs songs"
}

internal fun weekComparison(listenedMs: Long, previousMs: Long): String {
    if (previousMs < 60_000L) return "In the last seven days"
    val difference = listenedMs - previousMs
    if (abs(difference) < SAME_MS) return "About as much as the week before"
    return "${InsightFormat.duration(abs(difference))} ${if (difference > 0) "more" else "less"} than the week before"
}

private const val SAME_MS = 5 * 60_000L
private val BarHeight = 116.dp
