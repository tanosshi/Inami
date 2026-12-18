package com.tanos.inami.feature.recap.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.Equalizer
import androidx.compose.material.icons.rounded.Grain
import androidx.compose.material.icons.rounded.RepeatOne
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.min
import com.tanos.inami.feature.recap.deck.HabitNote
import com.tanos.inami.feature.recap.deck.RecapChapter
import com.tanos.inami.feature.recap.deck.RecapFormat
import com.tanos.inami.model.RecapArtwork
import kotlin.math.roundToInt

@Composable
fun AlmostChapter(chapter: RecapChapter.Almost, artwork: RecapArtwork) {
    val context = LocalChapter.current
    val tone = context.tone
    val heading = rememberReveal(0)
    ChapterSpread(
        top = {
            Column(Modifier.reveal(heading), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Text("Songs you kept reaching for.", style = headlineStyle(44), color = tone.ink)
                Text(
                    text = "Started often, finished now and then. Something about them kept pulling you back.",
                    style = MaterialTheme.typography.bodyLarge,
                    color = tone.inkMuted,
                )
            }
        },
        bottom = {
            chapter.songs.forEachIndexed { index, song ->
                val row = rememberReveal(index * 2 + 2)
                val dots = rememberSweep(order = index * 2 + 3, spatial = false)
                Column(
                    Modifier.fillMaxWidth().reveal(row).semantics(mergeDescendants = true) {},
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        RecapArt(artwork.song(song.songId), song.title, 52.dp, RoundedCornerShape(16.dp), fallbackModel = artwork.songFallback(song.songId))
                        Spacer(Modifier.width(14.dp))
                        Column(Modifier.weight(1f)) {
                            Text(
                                text = song.title,
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                color = tone.ink,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(song.artist, style = MaterialTheme.typography.bodyMedium, color = tone.inkMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        Spacer(Modifier.width(12.dp))
                        MonoLabel("${song.plays}/${song.starts}", tone.ink)
                    }
                    Attempts(starts = song.starts, finished = song.plays, reveal = { dots.value })
                }
            }
        },
    )
}

@Composable
private fun Attempts(starts: Int, finished: Int, reveal: () -> Float) {
    val tone = LocalChapter.current.tone
    val shown = starts.coerceIn(1, MAX_ATTEMPTS)
    val filled = if (starts <= MAX_ATTEMPTS) finished else (finished.toFloat() / starts * shown).roundToInt()
    Canvas(
        Modifier.fillMaxWidth().height(10.dp).semantics { contentDescription = "Finished $finished of $starts starts" },
    ) {
        val gap = 4.dp.toPx()
        val w = (size.width - gap * (shown - 1)) / shown
        val r = CornerRadius(size.height / 2f)
        val visible = reveal().coerceIn(0f, 1f)
        for (i in 0 until shown) {
            if (i.toFloat() / shown > visible) break
            drawRoundRect(
                color = if (i < filled) tone.accent else tone.inkMuted.copy(alpha = 0.3f),
                topLeft = Offset(i * (w + gap), 0f),
                size = Size(w, size.height),
                cornerRadius = r,
            )
        }
    }
}

private const val MAX_ATTEMPTS = 16

@Composable
fun DiscoveriesChapter(chapter: RecapChapter.Discoveries, year: Int) {
    val context = LocalChapter.current
    val tone = context.tone
    val found = chapter.discoveries
    val count = rememberCountUp(found.newArtistCount.toLong(), order = 1)
    val grid = rememberSweep(order = 2, spatial = false)
    val head = rememberReveal(0)
    val list = rememberReveal(5)
    val filled = (GRID_CELLS * found.newArtistCount.toFloat() / found.artistCount.coerceAtLeast(1)).roundToInt().coerceIn(1, GRID_CELLS)
    ChapterSpread(
        top = {
            Column(Modifier.reveal(head)) {
                FitLine(RecapFormat.count(count), displayStyle(160, FontWeight.Medium, tracking = -0.05f), tone.accent, minSize = 64)
                Text(
                    text = if (found.newArtistCount == 1) "artist new to you" else "artists new to you",
                    style = headlineStyle(32),
                    color = tone.ink,
                )
                Spacer(Modifier.height(6.dp))
                MonoLabel("Out of ${RecapFormat.count(found.artistCount)} you played in $year", tone.inkMuted)
                if (found.newSongCount > 0) {
                    Spacer(Modifier.height(4.dp))
                    MonoLabel("Plus ${RecapFormat.plural(found.newSongCount, "song", "songs")} you finished for the first time", tone.inkMuted)
                }
            }
            DiscoveryGrid(
                filled = filled,
                reveal = { grid.value },
                modifier = Modifier.fillMaxWidth().aspectRatio(GRID_COLUMNS / GRID_ROWS.toFloat()).semantics {
                    contentDescription = "${found.newArtistCount} of ${found.artistCount} artists were new this year"
                },
            )
        },
        bottom = {
            Column(Modifier.reveal(list), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (found.newSongShareOfTime >= MIN_NEW_SHARE) {
                    MarkedText(
                        marked = marked {
                            mark(RecapFormat.percent(found.newSongShareOfTime))
                            plain(" of your listening was music you had never played before $year.")
                        },
                        style = MaterialTheme.typography.titleLarge,
                        ink = tone.ink,
                        block = tone.accent,
                        onBlock = tone.onAccent,
                        order = 4,
                    )
                    Spacer(Modifier.height(4.dp))
                }
                found.newArtists.forEach { artist ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = artist.name,
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                            color = tone.ink,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        MonoLabel("Since ${RecapFormat.dayShort(RecapFormat.localDate(artist.firstPlayedSec).toEpochDay())}", tone.inkMuted)
                    }
                }
            }
        },
    )
}

/** Every cell is a share of the artists played; new ones become solid shapes, the rest stay small dots. */
@Composable
private fun DiscoveryGrid(filled: Int, reveal: () -> Float, modifier: Modifier) {
    val tone = LocalChapter.current.tone
    val shapes = RecapShapes.ring
    Canvas(modifier) {
        val cell = size.width / GRID_COLUMNS
        val token = cell * 0.78f
        val dot = cell * 0.09f
        val visible = reveal().coerceIn(0f, 1f)
        for (i in 0 until GRID_CELLS) {
            val col = i % GRID_COLUMNS
            val row = i / GRID_COLUMNS
            val cx = col * cell + cell / 2f
            val cy = row * cell + cell / 2f
            if (i < filled) {
                val grow = ((visible * GRID_CELLS - i) / 3f).coerceIn(0f, 1f)
                if (grow <= 0f) continue
                val s = token * grow
                val outline = shapes[i % shapes.size].createOutline(Size(s, s), layoutDirection, this)
                translate(cx - s / 2f, cy - s / 2f) { drawOutline(outline, tone.accent) }
            } else {
                drawCircle(tone.inkMuted.copy(alpha = 0.45f), dot, Offset(cx, cy))
            }
        }
    }
}

private const val GRID_COLUMNS = 8
private const val GRID_ROWS = 5
private const val GRID_CELLS = GRID_COLUMNS * GRID_ROWS
private const val MIN_NEW_SHARE = 0.05f

@Composable
fun CollectionChapter(chapter: RecapChapter.Collection, artwork: RecapArtwork) {
    val context = LocalChapter.current
    val tone = context.tone
    val heading = rememberReveal(0)
    val genres = rememberReveal(6)
    val smallShapes: List<Shape> = listOf(CircleShape, RecapShapes.cookie, RectangleShape)
    ChapterSpread(
        top = {
            if (chapter.albums.size >= 2) {
                Text("Records you lived inside.", style = headlineStyle(40), color = tone.ink, modifier = Modifier.reveal(heading))
                val lead = chapter.albums.first()
                val hero = rememberReveal(1)
                BoxWithConstraints(Modifier.fillMaxWidth().reveal(hero, distance = 40.dp)) {
                    val cap = context.stageHeight.takeIf { it != Dp.Unspecified }?.times(0.22f) ?: 200.dp
                    val art = min(maxWidth * 0.56f, cap)
                    Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                        RecapArt(
                            artwork.album(lead.name, lead.artist),
                            lead.name,
                            art,
                            RoundedCornerShape(topStart = 48.dp, topEnd = 4.dp, bottomEnd = 4.dp, bottomStart = 4.dp),
                        )
                        AlbumCaption(lead.name, lead.artist, lead.playCount, Modifier.weight(1f), lead = true)
                    }
                }
                val rest = chapter.albums.drop(1)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    rest.forEachIndexed { index, album ->
                        val tile = rememberReveal(index + 2)
                        Column(Modifier.weight(1f).reveal(tile), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            BoxWithConstraints(Modifier.fillMaxWidth()) {
                                RecapArt(artwork.album(album.name, album.artist), album.name, min(maxWidth, 96.dp), smallShapes[index % smallShapes.size])
                            }
                            AlbumCaption(album.name, album.artist, album.playCount)
                        }
                    }
                    repeat(MAX_SMALL_ALBUMS - rest.size) { Spacer(Modifier.weight(1f)) }
                }
            } else {
                Text("What you were into.", style = headlineStyle(40), color = tone.ink, modifier = Modifier.reveal(heading))
            }
        },
        bottom = {
            if (chapter.genres.isNotEmpty()) {
                Column(Modifier.reveal(genres), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    MonoLabel(if (chapter.genres.size == 1) "Your genre" else "Your genres", tone.inkMuted)
                    Spacer(Modifier.height(6.dp))
                    chapter.genres.forEachIndexed { index, genre ->
                        val (size, color) = when (index) {
                            0 -> 60 to tone.accent
                            1 -> 36 to tone.ink
                            else -> 26 to tone.inkMuted
                        }
                        FitLine(genre.genre, displayStyle(size, FontWeight.Medium, tracking = -0.03f), color, minSize = 20)
                    }
                    Spacer(Modifier.height(8.dp))
                    MonoLabel("Genres come from songs still in your library", tone.inkMuted)
                }
            }
        },
    )
}

@Composable
private fun AlbumCaption(name: String, artist: String, plays: Int, modifier: Modifier = Modifier, lead: Boolean = false) {
    val tone = LocalChapter.current.tone
    Column(modifier, verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
            text = name,
            style = if (lead) headlineStyle(24) else MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
            color = tone.ink,
            maxLines = if (lead) 3 else 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            text = "$artist · ${RecapFormat.plural(plays, "play", "plays")}".uppercase(),
            style = MonoStyle,
            color = tone.inkMuted,
            maxLines = if (lead) 2 else 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

private const val MAX_SMALL_ALBUMS = 3

@Composable
fun SourcesChapter(chapter: RecapChapter.Sources) {
    val context = LocalChapter.current
    val tone = context.tone
    val sources = chapter.sources
    val total = sources.totalMs.coerceAtLeast(1L).toFloat()
    val parts = listOf(
        SourcePart("Your own files", sources.localMs, tone.accent),
        SourcePart("Streamed", sources.streamMs, tone.scheme.secondary),
        SourcePart("Other devices", sources.remoteMs, tone.ink),
        SourcePart("Outside your library", sources.outsideLibraryMs, tone.scheme.outline),
        SourcePart("Other players", sources.elsewhereMs, tone.scheme.tertiary),
    ).filter { it.ms > 0 }
    val (yearUnits, unit) = RecapFormat.listeningUnits(chapter.yearMs)
    val units = RecapFormat.apportion(parts.map { it.ms }, yearUnits)
    val percents = RecapFormat.apportion(parts.map { it.ms }, 100L)
    val leadIndex = parts.indices.maxBy { parts[it].ms }
    val lead = parts[leadIndex]
    val grow = rememberSweep(order = 2)
    val heading = rememberReveal(0)
    val legend = rememberReveal(4)
    ChapterSpread(
        top = {
            Column(Modifier.reveal(heading)) {
                FitLine("${percents[leadIndex]}%", displayStyle(160, FontWeight.Medium, tracking = -0.05f), lead.color, minSize = 64)
                Text(
                    text = when (lead.label) {
                        "Your own files" -> if (parts.size == 1) "Every minute came from your own files." else "Mostly from your own files."
                        "Streamed" -> "Mostly streamed."
                        "Other devices" -> "Mostly from your other devices."
                        "Other players" -> "Mostly away from Inami."
                        else -> "Mostly songs that are no longer in your library."
                    },
                    style = headlineStyle(36),
                    color = tone.ink,
                )
            }
        },
        bottom = {
            Canvas(
                Modifier.fillMaxWidth().height(112.dp).semantics {
                    contentDescription = parts.indices.joinToString { "${parts[it].label} ${percents[it]}%" }
                },
            ) {
                val gap = 4.dp.toPx()
                val usable = size.width - gap * (parts.size - 1)
                val outer = 48.dp.toPx()
                val inner = 8.dp.toPx()
                val shown = grow.value.coerceIn(0f, 1f)
                var x = 0f
                parts.forEachIndexed { index, part ->
                    val w = usable * (part.ms / total) * shown
                    if (w <= 0f) return@forEachIndexed
                    val start = if (index == 0) outer else inner
                    val end = if (index == parts.lastIndex) outer else inner
                    val path = androidx.compose.ui.graphics.Path().apply {
                        addRoundRect(
                            androidx.compose.ui.geometry.RoundRect(
                                left = x, top = 0f, right = x + w, bottom = size.height,
                                topLeftCornerRadius = CornerRadius(start.coerceAtMost(w / 2f)),
                                bottomLeftCornerRadius = CornerRadius(start.coerceAtMost(w / 2f)),
                                topRightCornerRadius = CornerRadius(end.coerceAtMost(w / 2f)),
                                bottomRightCornerRadius = CornerRadius(end.coerceAtMost(w / 2f)),
                            ),
                        )
                    }
                    drawPath(path, part.color)
                    x += w + gap
                }
            }
            Column(Modifier.reveal(legend), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                parts.forEachIndexed { index, part ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(12.dp).clip(RoundedCornerShape(4.dp)).background(part.color))
                        Spacer(Modifier.width(10.dp))
                        Text(part.label, style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold), color = tone.ink, modifier = Modifier.weight(1f))
                        val amount = if (units[index] == 0L) "<1 $unit" else "${RecapFormat.count(units[index])} $unit"
                        MonoLabel("$amount · ${if (percents[index] == 0L) "<1" else percents[index]}%", tone.inkMuted)
                    }
                }
                Spacer(Modifier.height(4.dp))
                MonoLabel(
                    if (sources.fromTelemetry) {
                        "Measured as you listened"
                    } else {
                        "From your play history. Outside your library: removed files and songs from Taildrive or another device"
                    },
                    tone.inkMuted,
                )
                if (sources.elsewhereMs > 0L) {
                    MonoLabel("Other players: Last.fm scrobbles, timed by the gap to the next one", tone.inkMuted)
                }
            }
        },
    )
}

private data class SourcePart(val label: String, val ms: Long, val color: Color)

@Composable
fun HabitsChapter(chapter: RecapChapter.Habits) {
    val context = LocalChapter.current
    val tone = context.tone
    val heading = rememberReveal(0)
    val notes = chapter.notes
    ChapterSpread(
        top = {
            Text("Little rituals.", style = displayStyle(64, FontWeight.Medium, tracking = -0.03f), color = tone.ink, modifier = Modifier.reveal(heading))
        },
        bottom = {
            notes.chunked(2).forEachIndexed { rowIndex, pair ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    pair.forEachIndexed { col, note ->
                        val index = rowIndex * 2 + col
                        val tile = rememberReveal(index + 1)
                        HabitTile(note, index, Modifier.weight(1f).reveal(tile, distance = 40.dp))
                    }
                }
            }
            MonoLabel("From Inami's on-device activity log", tone.inkMuted)
        },
        bottomGap = 8.dp,
    )
}

@Composable
private fun HabitTile(note: HabitNote, index: Int, modifier: Modifier = Modifier) {
    val tone = LocalChapter.current.tone
    val scheme = tone.scheme
    val lead = index == 0
    val face = remember(note) { note.face() }
    val container = if (lead) tone.accent else scheme.surfaceContainerHigh
    val ink = if (lead) tone.onAccent else scheme.onSurface
    val muted = if (lead) tone.onAccent else scheme.onSurfaceVariant
    RecapBlock(
        color = container,
        shape = HabitShapes[index % HabitShapes.size],
        modifier = modifier.heightIn(min = 188.dp).semantics(mergeDescendants = true) {},
        padding = 16.dp,
    ) {
        Box(
            Modifier.size(40.dp).clip(RecapShapes.ring[index % RecapShapes.ring.size]).background(if (lead) tone.onAccent else scheme.secondaryContainer),
            contentAlignment = Alignment.Center,
        ) {
            Icon(face.icon, contentDescription = null, tint = if (lead) tone.accent else scheme.onSecondaryContainer, modifier = Modifier.size(20.dp))
        }
        Spacer(Modifier.height(10.dp))
        FitLine(face.value, displayStyle(52, FontWeight.Medium, tracking = -0.03f), ink, minSize = 20)
        MonoLabel(face.label, ink)
        Text(
            text = face.detail,
            style = MaterialTheme.typography.bodyMedium,
            color = muted,
            minLines = 2,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

private val HabitShapes: List<Shape> = listOf(
    RoundedCornerShape(topStart = 48.dp, topEnd = 16.dp, bottomEnd = 16.dp, bottomStart = 16.dp),
    RoundedCornerShape(16.dp),
    RoundedCornerShape(4.dp),
    RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp, bottomEnd = 48.dp, bottomStart = 16.dp),
)

private data class HabitFace(val icon: ImageVector, val value: String, val label: String, val detail: String)

private fun HabitNote.face(): HabitFace = when (this) {
    is HabitNote.SleepTimer -> HabitFace(
        Icons.Rounded.Bedtime,
        RecapFormat.count(count),
        if (count == 1) "sleep timer" else "sleep timers",
        listOfNotNull(genre?.let { "Usually during $it" }, minutes?.let { RecapFormat.plural(it, "minute", "minutes") })
            .joinToString(" · ")
            .ifEmpty { "Music to fall asleep to." },
    )
    is HabitNote.Ambience -> RecapFormat.listening(ms).let { amount ->
        HabitFace(Icons.Rounded.Grain, amount.value, "${amount.unit} of ambience", sound?.let { "Mostly $it." } ?: "Sound to sit inside.")
    }
    is HabitNote.Shuffle -> HabitFace(Icons.Rounded.Shuffle, RecapFormat.count(count), "shuffles", "You let shuffle decide.")
    is HabitNote.RepeatOne -> HabitFace(Icons.Rounded.RepeatOne, RecapFormat.count(count), "on repeat-one", "One song, again and again.")
    is HabitNote.Equalizer -> HabitFace(Icons.Rounded.Equalizer, preset, "your sound", "Picked ${RecapFormat.plural(count, "time", "times")}.")
}
