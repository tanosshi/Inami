package com.tanos.inami.feature.recap.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Replay
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ButtonGroupDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.ToggleButton
import androidx.compose.material3.ToggleButtonDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.feature.recap.RecapUiState
import com.tanos.inami.feature.recap.deck.RecapDeckBuilder
import com.tanos.inami.feature.recap.deck.RecapFormat
import com.tanos.inami.model.RecapStory

fun recapFacts(story: RecapStory, is24Hour: Boolean): List<Pair<String, String>> = buildList {
    story.rhythm?.let { RecapDeckBuilder.clock(it.hourMs, it.weekdayMs) }?.let {
        add("Peak hour" to RecapFormat.hour(it.peakHour, is24Hour))
    }
    RecapDeckBuilder.seasons(story.months)?.let { add("Loudest month" to RecapFormat.month(it.peakMonth)) }
    story.days?.let {
        add("Active days" to RecapFormat.count(it.activeDays))
        if (it.longestStreak >= 3) add("Longest run" to RecapFormat.plural(it.longestStreak, "day", "days"))
    }
    story.discoveries?.let {
        add("New artists" to RecapFormat.count(it.newArtistCount))
        if (it.newSongCount > 0) add("New songs" to RecapFormat.count(it.newSongCount))
    }
    story.completion?.let { add("Finished" to RecapFormat.percent(it.rate)) }
    story.versusLastYear?.let { add("vs ${it.previousYear}" to RecapFormat.signedListening(it.differenceMs)) }
    story.lastPlay?.let { add("Last song" to it.title) }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun SummaryChapter(
    ready: RecapUiState.Ready,
    onSelectYear: (Int) -> Unit,
    onReplay: () -> Unit,
    onSharePoster: () -> Unit,
) {
    val context = LocalChapter.current
    val tone = context.tone
    val story = ready.deck.story
    val totals = story.recap.totals
    val haptic = LocalHapticController.current
    val amount = RecapFormat.listening(story.listeningMs)
    val facts = remember(story, context.is24Hour) { recapFacts(story, context.is24Hour) }
    val head = rememberReveal(0)
    val card = rememberReveal(1)
    val actions = rememberReveal(4)
    val scheme = tone.scheme
    val leadArtist = story.recap.topArtists.firstOrNull { it.playCount > 0 }
    ChapterColumn(arrangement = Arrangement.spacedBy(20.dp)) {
        Row(Modifier.fillMaxWidth().reveal(head), verticalAlignment = Alignment.Bottom) {
            Text(
                text = if (story.inProgress) "${story.year},\nso far." else "${story.year},\nin short.",
                style = displayStyle(56, FontWeight.Medium, tracking = -0.03f),
                color = tone.ink,
                modifier = Modifier.weight(1f),
            )
            MonoLabel("No. ${story.year}-${ready.serial}", tone.inkMuted)
        }
        RecapBlock(
            color = scheme.surfaceContainerHigh,
            shape = RoundedCornerShape(32.dp),
            modifier = Modifier.fillMaxWidth().reveal(card, distance = 48.dp),
            padding = 16.dp,
        ) {
            Row(verticalAlignment = Alignment.Bottom, modifier = Modifier.padding(horizontal = 4.dp)) {
                Text(amount.value, style = displayStyle(88, FontWeight.Medium, tracking = -0.05f), color = scheme.primary)
                Spacer(Modifier.width(10.dp))
                Text(amount.unit, style = headlineStyle(28), color = scheme.onSurface, modifier = Modifier.padding(bottom = 12.dp))
            }
            Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                listOf(
                    RecapFormat.count(totals.plays) to "plays",
                    RecapFormat.count(totals.songs) to "songs",
                    RecapFormat.count(totals.artists) to "artists",
                ).forEach { (value, label) ->
                    Column {
                        Text(value, style = headlineStyle(22), color = scheme.onSurface, maxLines = 1)
                        MonoLabel(label, scheme.onSurfaceVariant, maxLines = 1)
                    }
                }
            }
            leadArtist?.let { artist ->
                Spacer(Modifier.height(6.dp))
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(scheme.surfaceContainerHighest).padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    RecapArt(story.artwork.artist(artist.name), artist.name, 56.dp, RoundedCornerShape(4.dp))
                    Column(Modifier.weight(1f)) {
                        MonoLabel("Top artist", scheme.onSurfaceVariant)
                        Text(
                            text = artist.name,
                            style = headlineStyle(24),
                            color = scheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        MonoLabel(RecapFormat.plural(artist.playCount, "play", "plays"), scheme.primary, maxLines = 1)
                    }
                }
            }
            val artists = story.recap.topArtists.filter { it.playCount > 0 }.drop(1).take(4)
            val songs = story.recap.topSongs.filter { it.plays > 0 }.take(5)
            Column(Modifier.padding(horizontal = 4.dp, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(18.dp)) {
                if (artists.isNotEmpty()) RankedList("Also on top", artists.map { it.name to RecapFormat.count(it.playCount) }, startAt = 2)
                if (songs.isNotEmpty()) RankedList("Top songs", songs.map { "${it.title} — ${it.artist}" to RecapFormat.count(it.plays) })
                if (facts.isNotEmpty()) {
                    HorizontalDivider(color = scheme.outlineVariant)
                    facts.chunked(2).forEach { pair ->
                        Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                            pair.forEach { (label, value) ->
                                Column(Modifier.weight(1f)) {
                                    MonoLabel(label, scheme.onSurfaceVariant)
                                    Text(value, style = headlineStyle(22), color = scheme.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                            }
                            if (pair.size == 1) Spacer(Modifier.weight(1f))
                        }
                    }
                }
            }
        }
        Column(Modifier.reveal(actions), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Button(
                onClick = {
                    haptic.quickClick()
                    onSharePoster()
                },
                shapes = ButtonDefaults.shapes(),
                colors = ButtonDefaults.buttonColors(containerColor = tone.accent, contentColor = tone.onAccent),
                contentPadding = ButtonDefaults.contentPaddingFor(ButtonDefaults.MediumContainerHeight),
                modifier = Modifier.fillMaxWidth().heightIn(min = ButtonDefaults.MediumContainerHeight),
            ) {
                Icon(Icons.Rounded.Share, contentDescription = null, modifier = Modifier.size(ButtonDefaults.MediumIconSize))
                Spacer(Modifier.width(ButtonDefaults.MediumIconSpacing))
                Text("Share a poster", style = ButtonDefaults.textStyleFor(ButtonDefaults.MediumContainerHeight))
            }
            FilledTonalButton(
                onClick = onReplay,
                shapes = ButtonDefaults.shapes(),
                colors = ButtonDefaults.filledTonalButtonColors(
                    containerColor = tone.scheme.secondaryContainer,
                    contentColor = tone.scheme.onSecondaryContainer,
                ),
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
            ) {
                Icon(Icons.Rounded.Replay, contentDescription = null, modifier = Modifier.size(ButtonDefaults.IconSize))
                Spacer(Modifier.width(ButtonDefaults.IconSpacing))
                Text("Watch again")
            }
            if (ready.years.size > 1) {
                Spacer(Modifier.size(4.dp))
                MonoLabel("Years", tone.inkMuted)
                YearGroup(ready, onSelectYear)
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun YearGroup(ready: RecapUiState.Ready, onSelectYear: (Int) -> Unit) {
    val tone = LocalChapter.current.tone
    val haptic = LocalHapticController.current
    val current = ready.loadingYear ?: ready.deck.story.year
    val years = ready.years
    Row(
        Modifier.horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween),
    ) {
        years.forEachIndexed { index, year ->
            val selected = year == current
            ToggleButton(
                checked = selected,
                onCheckedChange = {
                    haptic.quickClick()
                    onSelectYear(year)
                },
                shapes = when {
                    years.size == 1 -> ButtonGroupDefaults.connectedMiddleButtonShapes()
                    index == 0 -> ButtonGroupDefaults.connectedLeadingButtonShapes()
                    index == years.lastIndex -> ButtonGroupDefaults.connectedTrailingButtonShapes()
                    else -> ButtonGroupDefaults.connectedMiddleButtonShapes()
                },
                colors = ToggleButtonDefaults.colors(
                    containerColor = tone.scheme.surfaceContainerHigh,
                    contentColor = tone.ink,
                    checkedContainerColor = tone.accent,
                    checkedContentColor = tone.onAccent,
                ),
                modifier = Modifier.widthIn(min = 84.dp).heightIn(min = 48.dp),
            ) {
                if (ready.loadingYear == year) {
                    LoadingIndicator(Modifier.size(24.dp), color = tone.onAccent)
                } else {
                    Text(year.toString(), style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold))
                }
            }
        }
    }
}

@Composable
private fun RankedList(title: String, rows: List<Pair<String, String>>, startAt: Int = 1) {
    val scheme = LocalChapter.current.tone.scheme
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        MonoLabel(title, scheme.onSurfaceVariant)
        rows.forEachIndexed { index, (name, value) ->
            val first = index == 0 && startAt == 1
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.width(32.dp)) { MonoLabel("%02d".format(index + startAt), if (first) scheme.primary else scheme.onSurfaceVariant) }
                Text(
                    text = name,
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = if (first) FontWeight.Bold else FontWeight.Normal),
                    color = scheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Spacer(Modifier.width(12.dp))
                MonoLabel(value, scheme.onSurfaceVariant)
            }
        }
    }
}
