package com.tanos.inami.feature.recap.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.min
import androidx.compose.ui.unit.sp
import com.tanos.inami.feature.recap.deck.RecapChapter
import com.tanos.inami.feature.recap.deck.RecapFormat
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

@Composable
fun OpeningChapter(chapter: RecapChapter.Opening, serial: String) {
    val context = LocalChapter.current
    val tone = context.tone
    val scheme = tone.scheme
    val breathe = rememberAmbientPhase(periodMs = 7_000)
    val grow = rememberSweep(order = 2)
    val title = rememberReveal(0)
    val sub = rememberReveal(1)
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val yearSize = (maxWidth.value * 0.5f).coerceIn(120f, 300f).toInt()
        ContourText(
            text = chapter.year.toString(),
            style = displayStyle(yearSize, FontWeight.Bold, tracking = -0.04f),
            bands = listOf(scheme.primaryContainer, scheme.tertiary, scheme.secondaryContainer, scheme.primary),
            fill = tone.ground,
            band = 6.dp,
            breathe = breathe,
            progress = grow,
            modifier = Modifier
                .align(Alignment.BottomStart)
                .offset(x = (-10).dp, y = (yearSize * 0.18f).dp)
                .semantics { contentDescription = "${chapter.year}" },
        )
        Column(
            Modifier
                .fillMaxSize()
                .padding(context.insets)
                .padding(horizontal = ChapterGutter),
        ) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    MonoLabel("Inami", tone.ink)
                    MonoLabel("Listening record", tone.inkMuted)
                    MonoLabel("No. ${chapter.year}-$serial", tone.inkMuted)
                }
                Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    MonoLabel(if (chapter.inProgress) "In progress" else "Complete", tone.accent)
                    MonoLabel("Through ${RecapFormat.dayShort(chapter.through.toEpochDay())}", tone.inkMuted)
                }
            }
            Spacer(Modifier.height(48.dp))
            Text(
                text = if (chapter.inProgress) "Your ${chapter.year},\nso far." else "Your ${chapter.year},\nreplayed.",
                style = displayStyle(60, FontWeight.Medium, tracking = -0.03f),
                color = tone.ink,
                modifier = Modifier.reveal(title),
            )
            Spacer(Modifier.height(20.dp))
            Text(
                text = if (chapter.quiet) {
                    "A quiet year so far. Here is what there is."
                } else {
                    "Everything here comes from what you actually played, counted on this phone."
                },
                style = MaterialTheme.typography.bodyLarge,
                color = tone.inkMuted,
                modifier = Modifier.fillMaxWidth(0.8f).reveal(sub),
            )
        }
    }
}

@Composable
fun TimeChapter(chapter: RecapChapter.Time) {
    val context = LocalChapter.current
    val tone = context.tone
    val scheme = tone.scheme
    val amount = RecapFormat.listening(chapter.msPlayed)
    val unitValue = remember(chapter.msPlayed) {
        val hours = chapter.msPlayed / 3_600_000L
        if (hours >= 2) hours else (chapter.msPlayed / 60_000L).coerceAtLeast(1L)
    }
    val shownValue = rememberCountUp(unitValue, order = 0)
    val unit = rememberReveal(1)
    val tiles = rememberReveal(3)
    val first = rememberReveal(6)
    val days = RecapFormat.fullDays(chapter.msPlayed)
    val heroSize = context.stageHeight.takeIf { it != Dp.Unspecified }?.let { (it.value * 0.19f).toInt().coerceIn(96, 200) } ?: 160
    ChapterSpread(
        top = {
            Column(Modifier.semantics(mergeDescendants = true) {}) {
                FitLine(
                    text = RecapFormat.count(shownValue),
                    style = displayStyle(heroSize, FontWeight.Medium, tracking = -0.05f),
                    color = tone.accent,
                    minSize = 72,
                    modifier = Modifier.semantics { contentDescription = "${amount.value} ${amount.unit}" },
                )
                Text(
                    text = "${amount.unit} of music",
                    style = headlineStyle(36),
                    color = tone.ink,
                    modifier = Modifier.reveal(unit),
                )
                if (days >= 1f) {
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = "That's ${RecapFormat.plural(days.toInt(), "full day", "full days")} of sound, back to back.",
                        style = MaterialTheme.typography.bodyLarge,
                        color = tone.inkMuted,
                        modifier = Modifier.reveal(unit),
                    )
                }
                chapter.versusLastYear?.let { versus ->
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = RecapFormat.versusLastYear(versus),
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        color = tone.ink,
                        modifier = Modifier.reveal(unit),
                    )
                }
                if (chapter.elsewhereMs > 0L) {
                    Spacer(Modifier.height(8.dp))
                    MonoLabel(
                        "Includes ${RecapFormat.listeningText(chapter.elsewhereMs)} scrobbled from other players",
                        tone.inkMuted,
                        modifier = Modifier.reveal(unit),
                    )
                }
            }
        },
        bottom = {
            Row(
                Modifier.fillMaxWidth().reveal(tiles, distance = 40.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                TimeTile(
                    value = RecapFormat.count(chapter.songs),
                    label = if (chapter.songs == 1) "song" else "songs",
                    color = tone.accent,
                    ink = tone.onAccent,
                    shape = RoundedCornerShape(topStart = 48.dp, topEnd = 16.dp, bottomEnd = 16.dp, bottomStart = 16.dp),
                    modifier = Modifier.weight(1f),
                )
                TimeTile(
                    value = RecapFormat.count(chapter.artists),
                    label = if (chapter.artists == 1) "artist" else "artists",
                    color = scheme.surfaceContainerHigh,
                    ink = scheme.onSurface,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.weight(1f),
                )
                TimeTile(
                    value = chapter.completion?.let { RecapFormat.percent(it.rate) } ?: RecapFormat.count(chapter.plays),
                    label = if (chapter.completion != null) "finished" else "plays",
                    color = scheme.surfaceContainerHigh,
                    ink = scheme.onSurface,
                    shape = RectangleShape,
                    modifier = Modifier.weight(1f),
                )
            }
            chapter.days?.takeIf { it.activeDays > 1 }?.let { range ->
                MarkedText(
                    marked = marked {
                        plain("You pressed play on ")
                        mark("${RecapFormat.count(range.activeDays)} of ${RecapFormat.count(range.daysInRange)} days")
                        if (range.longestStreak >= 3) {
                            plain(", once ${range.longestStreak} days in a row from ${RecapFormat.dayShort(range.streakStartEpochDay)}")
                        }
                        plain(".")
                    },
                    style = MaterialTheme.typography.titleLarge,
                    ink = tone.ink,
                    block = scheme.primaryContainer,
                    onBlock = scheme.onPrimaryContainer,
                    order = 4,
                )
            }
            val moments = listOfNotNull(
                chapter.firstPlay?.let { "First song of the year" to it },
                chapter.lastPlay?.let { "And the last" to it },
            )
            if (moments.isNotEmpty()) {
                Column(Modifier.reveal(first), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    HorizontalDivider(color = scheme.outlineVariant)
                    moments.forEach { (label, moment) ->
                        MonoLabel(label, tone.inkMuted)
                        Text(
                            text = "“${moment.title}” by ${moment.artist}, " +
                                "${RecapFormat.daySec(moment.playedAtSec)} at ${RecapFormat.clock(moment.playedAtSec, context.is24Hour)}.",
                            style = MaterialTheme.typography.titleLarge.copy(fontFamily = EditorialSerif, fontStyle = FontStyle.Italic),
                            color = tone.ink,
                        )
                    }
                }
            }
        },
    )
}

@Composable
private fun TimeTile(value: String, label: String, color: Color, ink: Color, shape: Shape, modifier: Modifier = Modifier) {
    RecapBlock(color = color, shape = shape, modifier = modifier.heightIn(min = 104.dp), padding = 14.dp) {
        Spacer(Modifier.height(18.dp))
        FitLine(value, displayStyle(40, FontWeight.Medium, tracking = -0.03f), ink, minSize = 18)
        MonoLabel(label, ink)
    }
}

@Composable
fun ClockChapter(chapter: RecapChapter.Clock) {
    val context = LocalChapter.current
    val tone = context.tone
    val sweep by rememberSweep(order = 2)
    val heading = rememberReveal(0)
    val week = rememberReveal(6)
    val first = chapter.dayPart.hours.first
    val last = chapter.dayPart.hours.last + 1
    ChapterColumn(arrangement = Arrangement.spacedBy(16.dp)) {
        MarkedText(
            marked = marked {
                plain("You listened most ")
                mark(chapter.dayPart.phrase)
                plain(".")
            },
            style = headlineStyle(40),
            ink = tone.ink,
            block = tone.accent,
            onBlock = tone.onAccent,
            order = 1,
        )
        Text(
            text = "${RecapFormat.percent(chapter.dayPartShare)} of your listening fell between " +
                "${RecapFormat.hour(first, context.is24Hour)} and ${RecapFormat.hour(last % 24, context.is24Hour)}. " +
                "The single busiest hour began at ${RecapFormat.hour(chapter.peakHour, context.is24Hour)}.",
            style = MaterialTheme.typography.bodyLarge,
            color = tone.inkMuted,
            modifier = Modifier.reveal(heading),
        )
        BoxWithConstraints(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            val dial = min(maxWidth, 340.dp)
            ListeningDial(
                hourMs = chapter.hourMs,
                peakHour = chapter.peakHour,
                is24Hour = context.is24Hour,
                sweep = sweep,
                modifier = Modifier.width(dial).aspectRatio(1f).semantics {
                    contentDescription = "Listening by hour. Peak at ${RecapFormat.hour(chapter.peakHour, context.is24Hour)}."
                },
            )
        }
        Column(Modifier.reveal(week), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            WeekStrip(chapter.weekdayMs, chapter.topWeekday.value - 1)
            Text(
                text = "${RecapFormat.weekday(chapter.topWeekday)}s were your busiest day" +
                    (if (chapter.weekendShare >= WEEKEND_HEAVY) ", and weekends held ${RecapFormat.percent(chapter.weekendShare)} of it all." else "."),
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                color = tone.ink,
            )
        }
    }
}

private const val WEEKEND_HEAVY = 0.4f

@Composable
private fun ListeningDial(hourMs: List<Long>, peakHour: Int, is24Hour: Boolean, sweep: Float, modifier: Modifier) {
    val tone = LocalChapter.current.tone
    val measurer = rememberTextMeasurer()
    val max = remember(hourMs) { hourMs.max().coerceAtLeast(1L).toFloat() }
    val labelStyle = MonoStyle.copy(color = tone.inkMuted)
    val peakStyle = MonoStyle.copy(color = tone.ink, fontWeight = FontWeight.Bold)
    Canvas(modifier) {
        val gap = 6.dp.toPx()
        val labels = listOf(0, 6, 12, 18).associateWith { measurer.measure(RecapFormat.hour(it, is24Hour), labelStyle) }
        val labelRoom = labels.values.maxOf { maxOf(it.size.width, it.size.height) } + gap
        val ring = size.minDimension / 2f - labelRoom
        val inner = ring * 0.40f
        val outer = ring * 0.93f
        val hair = 1.dp.toPx()
        drawCircle(tone.inkMuted.copy(alpha = 0.5f), ring, style = Stroke(hair))
        val shown = sweep.coerceIn(0f, 1.2f)
        for (hour in 0 until 24) {
            val angle = (hour / 24f) * 2f * PI.toFloat() - PI.toFloat() / 2f
            val tickA = Offset(center.x + cos(angle) * ring, center.y + sin(angle) * ring)
            val tickB = Offset(center.x + cos(angle) * (ring + gap * 0.7f), center.y + sin(angle) * (ring + gap * 0.7f))
            drawLine(tone.inkMuted, tickA, tickB, hair)
            if (hour / 24f > shown) continue
            val length = (hourMs[hour] / max) * (outer - inner)
            if (length <= 0f) continue
            val from = Offset(center.x + cos(angle) * inner, center.y + sin(angle) * inner)
            val to = Offset(center.x + cos(angle) * (inner + length), center.y + sin(angle) * (inner + length))
            drawLine(if (hour == peakHour) tone.ink else tone.shape, from, to, ring * 0.085f, StrokeCap.Round)
        }
        labels.forEach { (hour, text) ->
            val w = text.size.width.toFloat()
            val h = text.size.height.toFloat()
            val edge = ring + gap
            val topLeft = when (hour) {
                0 -> Offset(center.x - w / 2f, center.y - edge - h)
                6 -> Offset(center.x + edge, center.y - h / 2f)
                12 -> Offset(center.x - w / 2f, center.y + edge)
                else -> Offset(center.x - edge - w, center.y - h / 2f)
            }
            drawText(text, topLeft = topLeft)
        }
        if (shown >= 1f) {
            val text = measurer.measure(RecapFormat.hour(peakHour, is24Hour), peakStyle.copy(fontSize = 13.sp))
            drawText(text, topLeft = Offset(center.x - text.size.width / 2f, center.y - text.size.height / 2f))
        }
    }
}

@Composable
private fun WeekStrip(weekdayMs: List<Long>, topIndex: Int) {
    val tone = LocalChapter.current.tone
    val max = weekdayMs.max().coerceAtLeast(1L).toFloat()
    val grow by rememberSweep(order = 7)
    Row(Modifier.fillMaxWidth().height(72.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        weekdayMs.forEachIndexed { index, ms ->
            Column(Modifier.weight(1f).fillMaxHeight(), horizontalAlignment = Alignment.CenterHorizontally) {
                Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.BottomCenter) {
                    Canvas(Modifier.fillMaxSize()) {
                        val h = size.height * (ms / max) * grow.coerceIn(0f, 1.1f)
                        val r = minOf(size.width / 2f, 8.dp.toPx())
                        drawRoundRect(
                            if (index == topIndex) tone.ink else tone.shape,
                            topLeft = Offset(0f, size.height - h),
                            size = Size(size.width, h),
                            cornerRadius = CornerRadius(r, r),
                        )
                    }
                }
                Spacer(Modifier.height(4.dp))
                MonoLabel(RecapFormat.weekdayInitial(java.time.DayOfWeek.of(index + 1)), if (index == topIndex) tone.ink else tone.inkMuted)
            }
        }
    }
}
