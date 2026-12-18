package com.tanos.inami.feature.recap.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.min
import androidx.compose.ui.unit.sp
import androidx.graphics.shapes.Morph
import com.tanos.inami.designsystem.component.InamiMorphShape
import com.tanos.inami.feature.recap.deck.RecapChapter
import com.tanos.inami.feature.recap.deck.RecapFormat
import com.tanos.inami.model.RecapArtwork

@Composable
fun SeasonsChapter(chapter: RecapChapter.Seasons) {
    val context = LocalChapter.current
    val tone = context.tone
    val heading = rememberReveal(0)
    val eras = rememberReveal(6)
    val grow by rememberSweep(order = 2)
    val max = remember(chapter.months) { chapter.months.maxOf { it.msPlayed }.coerceAtLeast(1L).toFloat() }
    ChapterSpread(
        top = {
            Column(Modifier.reveal(heading)) {
                FitLine(RecapFormat.month(chapter.peakMonth), displayStyle(104, FontWeight.Medium, tracking = -0.04f), tone.accent, minSize = 48)
                Text("was your loudest month.", style = headlineStyle(32), color = tone.ink)
            }
        },
        bottom = {
            Row(
                Modifier.fillMaxWidth().height(240.dp).semantics {
                    contentDescription = "Listening per month, highest in ${RecapFormat.month(chapter.peakMonth)}"
                },
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalAlignment = Alignment.Bottom,
            ) {
                chapter.months.forEach { month ->
                    val share = month.msPlayed / max
                    val peak = month.month == chapter.peakMonth
                    Column(Modifier.weight(1f).fillMaxHeight(), horizontalAlignment = Alignment.CenterHorizontally) {
                        BoxWithConstraints(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.BottomCenter) {
                            val column = maxHeight * (share * grow.coerceIn(0f, 1.15f)).coerceAtLeast(0f)
                            Box(
                                Modifier
                                    .fillMaxWidth()
                                    .height(column)
                                    .clip(RoundedCornerShape(topStart = 8.dp, topEnd = 8.dp))
                                    .background(if (peak) tone.accent else tone.shape),
                                contentAlignment = Alignment.TopCenter,
                            ) {
                                val lead = month.leadArtist
                                if (lead != null && share > 0.35f) {
                                    VerticalText(
                                        text = lead,
                                        style = MonoStyle.copy(fontSize = 10.sp),
                                        color = if (peak) tone.onAccent else tone.ink,
                                        modifier = Modifier.padding(top = 6.dp).height(column - 12.dp),
                                    )
                                }
                            }
                        }
                        Spacer(Modifier.height(6.dp))
                        MonoLabel(RecapFormat.monthInitial(month.month), if (peak) tone.accent else tone.inkMuted)
                    }
                }
            }
            Column(Modifier.reveal(eras), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                when {
                    chapter.eras.size == 1 -> Text(
                        text = "${chapter.eras.first().artist} led every month with a clear favourite.",
                        style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Medium),
                        color = tone.ink,
                    )
                    chapter.eras.size > 1 -> {
                        MonoLabel("Who led each stretch", tone.inkMuted)
                        chapter.eras.sortedByDescending { it.toMonth - it.fromMonth }.take(4).sortedBy { it.fromMonth }.forEach { era ->
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                MonoLabel(RecapFormat.era(era), tone.inkMuted, Modifier.width(104.dp))
                                Text(
                                    text = era.artist,
                                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                    color = tone.ink,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                }
            }
        },
    )
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun ArtistChapter(chapter: RecapChapter.Artist, artwork: RecapArtwork) {
    val context = LocalChapter.current
    val tone = context.tone
    val scheme = tone.scheme
    val detail = chapter.detail
    val morph = remember { Morph(MaterialShapes.Circle, MaterialShapes.Cookie12Sided) }
    val settle by rememberSweep(order = 1)
    val name = rememberReveal(2)
    val card = rememberReveal(4)
    val line = rememberReveal(7)
    ChapterSpread(
        top = {
            BoxWithConstraints(Modifier.fillMaxWidth()) {
                val stage = context.stageHeight.takeIf { it != Dp.Unspecified }?.times(0.4f) ?: 300.dp
                val art = min(min(maxWidth * 0.78f, stage), 340.dp)
                Row(verticalAlignment = Alignment.Bottom) {
                    RecapArt(
                        model = artwork.artist(detail.name),
                        name = detail.name,
                        size = art,
                        shape = InamiMorphShape(morph, settle.coerceIn(0f, 1f)),
                        modifier = Modifier.graphicsLayer {
                            val s = 0.82f + 0.18f * settle
                            scaleX = s
                            scaleY = s
                        },
                    )
                    Spacer(Modifier.weight(1f))
                    VerticalText(
                        text = "No. 1 artist · ${context.year}",
                        style = MonoStyle,
                        color = tone.inkMuted,
                        modifier = Modifier.height(art),
                    )
                }
            }
            ArtistName(detail.name, Modifier.reveal(name))
        },
        bottom = {
            RecapBlock(
                color = scheme.surfaceContainerHigh,
                shape = RoundedCornerShape(topStart = 16.dp, topEnd = 48.dp, bottomEnd = 16.dp, bottomStart = 16.dp),
                modifier = Modifier.fillMaxWidth().reveal(card, distance = 40.dp),
                padding = 20.dp,
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    StatCell("Plays", RecapFormat.count(detail.plays), Modifier.weight(1f), highlight = true)
                    StatCell("Time", RecapFormat.hoursShort(detail.msPlayed), Modifier.weight(1f))
                }
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    StatCell("Songs", RecapFormat.count(detail.songCount), Modifier.weight(1f))
                    StatCell("Months", "${detail.activeMonths}/${chapter.monthsInRange}", Modifier.weight(1f))
                }
            }
            Column(Modifier.reveal(line), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                MarkedText(
                    marked = marked {
                        mark(RecapFormat.percent(chapter.shareOfTime))
                        plain(" of everything you played, since ${RecapFormat.daySec(detail.firstPlayedSec)}.")
                    },
                    style = MaterialTheme.typography.titleLarge,
                    ink = tone.ink,
                    block = tone.accent,
                    onBlock = tone.onAccent,
                    order = 8,
                )
                detail.topSongTitle?.let { title ->
                    Text(
                        text = "Most played: “$title”, ${RecapFormat.plural(detail.topSongPlays, "time", "times")}.",
                        style = MaterialTheme.typography.bodyLarge,
                        color = tone.inkMuted,
                    )
                }
            }
        },
    )
}

@Composable
private fun ArtistName(name: String, modifier: Modifier = Modifier) {
    val tone = LocalChapter.current.tone
    val style = displayStyle(84, FontWeight.Medium, tracking = -0.04f)
    val words = remember(name) { name.trim().split(Regex("\\s+")).size }
    if (words == 1) {
        FitLine(name, style, tone.ink, modifier.fillMaxWidth(), minSize = 32)
    } else {
        BasicText(
            text = name,
            style = style.copy(color = tone.ink),
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            autoSize = TextAutoSize.StepBased(minFontSize = 28.sp, maxFontSize = style.fontSize, stepSize = 2.sp),
            modifier = modifier.fillMaxWidth(),
        )
    }
}

@Composable
private fun StatCell(label: String, value: String, modifier: Modifier = Modifier, highlight: Boolean = false) {
    val tone = LocalChapter.current.tone
    val scheme = tone.scheme
    Column(modifier, verticalArrangement = Arrangement.spacedBy(2.dp)) {
        MonoLabel(label, scheme.onSurfaceVariant)
        FitLine(
            text = value,
            style = displayStyle(36, FontWeight.Medium, tracking = -0.02f),
            color = if (highlight) scheme.primary else scheme.onSurface,
            minSize = 16,
        )
    }
}

@Composable
fun SongsChapter(chapter: RecapChapter.Songs, artwork: RecapArtwork) {
    val context = LocalChapter.current
    val tone = context.tone
    val heading = rememberReveal(0)
    val hero = rememberReveal(1)
    val top = chapter.songs.first()
    ChapterSpread(
        topGap = 24.dp,
        bottomGap = 14.dp,
        top = {
            Text(
                text = "The ones you kept coming back to.",
                style = headlineStyle(36),
                color = tone.ink,
                modifier = Modifier.reveal(heading),
            )
            Row(
                Modifier.fillMaxWidth().reveal(hero, distance = 40.dp).semantics(mergeDescendants = true) {},
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(18.dp),
            ) {
                RecapArt(
                    model = artwork.song(top.songId),
                    name = top.title,
                    size = 136.dp,
                    shape = RoundedCornerShape(topStart = 4.dp, topEnd = 48.dp, bottomEnd = 4.dp, bottomStart = 4.dp),
                    fallbackModel = artwork.songFallback(top.songId),
                )
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    MonoLabel("No. 1", tone.accent)
                    Text(
                        text = top.title,
                        style = headlineStyle(28),
                        color = tone.ink,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(top.artist, style = MaterialTheme.typography.bodyLarge, color = tone.inkMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(
                        text = RecapFormat.plural(top.plays, "play", "plays"),
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        color = tone.accent,
                    )
                }
            }
        },
        bottom = {
            chapter.songs.drop(1).forEachIndexed { offset, song ->
                val index = offset + 1
                val row = rememberReveal(index + 2)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .reveal(row, distance = 40.dp)
                        .semantics(mergeDescendants = true) {},
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(Modifier.width(48.dp), contentAlignment = Alignment.CenterStart) {
                        Text(
                            text = "${index + 1}",
                            style = displayStyle(44, FontWeight.Bold).copy(drawStyle = Stroke(width = 3f)),
                            color = tone.ink,
                        )
                    }
                    RecapArt(artwork.song(song.songId), song.title, 52.dp, RoundedCornerShape(8.dp), fallbackModel = artwork.songFallback(song.songId))
                    Spacer(Modifier.width(14.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            text = song.title,
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                            color = tone.ink,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = song.artist,
                            style = MaterialTheme.typography.bodyMedium,
                            color = tone.inkMuted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Spacer(Modifier.width(12.dp))
                    MonoLabel(RecapFormat.count(song.plays), tone.inkMuted)
                }
            }
        },
    )
}

@Composable
fun RepeatChapter(chapter: RecapChapter.Repeat, artwork: RecapArtwork) {
    val context = LocalChapter.current
    val tone = context.tone
    val day = chapter.day
    val echoes = day.plays.coerceIn(2, MAX_ECHOES)
    val tail = rememberReveal(echoes + 1)
    val style = displayStyle(56, FontWeight.Normal, tracking = -0.02f).copy(fontFamily = EditorialSerif)
    ChapterSpread(
        top = {
            Column(Modifier.semantics(mergeDescendants = true) { contentDescription = "${day.title}, ${day.plays} times" }) {
                for (i in 0 until echoes) {
                    val last = i == echoes - 1
                    val grow = rememberSweep(order = i + 1)
                    val fraction = if (last) 1f else ECHO_MIN + (1f - ECHO_MIN) * i / (echoes - 1)
                    FitLine(
                        text = day.title,
                        style = if (last) style.copy(fontWeight = FontWeight.Bold) else style,
                        color = if (last) tone.accent else tone.ink,
                        minSize = 24,
                        modifier = Modifier.fillMaxWidth().echoSlice(fraction) { grow.value },
                    )
                }
            }
        },
        bottom = {
            Row(
                Modifier.reveal(tail),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                RecapArt(
                    artwork.song(day.songId),
                    day.title,
                    72.dp,
                    fallbackModel = artwork.songFallback(day.songId),
                    shape = RoundedCornerShape(topStart = 32.dp, bottomEnd = 32.dp, topEnd = 4.dp, bottomStart = 4.dp),
                )
                MonoLabel(day.artist, tone.inkMuted, Modifier.widthIn(max = 240.dp))
            }
            MarkedText(
                marked = marked {
                    plain("On ${RecapFormat.day(day.epochDay)} you played it ")
                    mark(RecapFormat.plural(day.plays, "time", "times"))
                    plain(", start to finish.")
                },
                style = headlineStyle(28, FontWeight.Normal),
                ink = tone.ink,
                block = tone.accent,
                onBlock = tone.onAccent,
                order = echoes + 1,
            )
        },
    )
}

private const val MAX_ECHOES = 7
private const val ECHO_MIN = 0.42f
