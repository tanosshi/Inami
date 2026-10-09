package com.tanos.inami.feature.library.home

import android.text.format.DateFormat
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.PlaylistPlay
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.designsystem.component.ArtworkImage
import com.tanos.inami.designsystem.component.InamiArtworkShapes
import com.tanos.inami.designsystem.component.pressScale
import com.tanos.inami.model.Song
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale

/** The memory as one tappable card: a fanned stack of covers, the date, and which years it reaches back to. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun OnThisDayCard(
    memory: OnThisDayUi,
    onOpen: () -> Unit,
    onPlay: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val haptic = LocalHapticController.current
    val interaction = remember { MutableInteractionSource() }
    val colors = MaterialTheme.colorScheme
    val summary = remember(memory) { onThisDaySummary(memory) }
    Surface(
        onClick = {
            haptic.quickClick()
            onOpen()
        },
        modifier = modifier
            .padding(horizontal = HomeEdgePadding)
            .pressScale(interaction, pressedScale = 0.98f)
            .semantics { contentDescription = "On this day, ${memory.date.format(DayMonth)}. $summary" },
        shape = MaterialTheme.shapes.extraLarge,
        color = colors.tertiaryContainer,
        contentColor = colors.onTertiaryContainer,
        interactionSource = interaction,
    ) {
        Row(
            modifier = Modifier.padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            MemoryCollage(memory.songs.take(COLLAGE_SIZE))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    if (memory.widened) "Around this day" else "On this day",
                    style = MaterialTheme.typography.labelLarge,
                    color = colors.onTertiaryContainer.copy(alpha = 0.78f),
                )
                Text(memory.date.format(DayMonth), style = MaterialTheme.typography.titleLargeEmphasized)
                Text(summary, style = MaterialTheme.typography.bodyMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
            FilledIconButton(
                onClick = {
                    haptic.successPulse()
                    onPlay()
                },
                shapes = IconButtonDefaults.shapes(),
                colors = IconButtonDefaults.filledIconButtonColors(
                    containerColor = colors.tertiary,
                    contentColor = colors.onTertiary,
                ),
                modifier = Modifier.size(52.dp),
            ) {
                Icon(Icons.Rounded.PlayArrow, contentDescription = "Play songs from this day")
            }
        }
    }
}

/** Up to three covers fanned out; the front one wears an expressive shape so the stack reads as a keepsake. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun MemoryCollage(songs: List<Song>) {
    val front = MaterialShapes.Cookie9Sided.toShape()
    Box(Modifier.size(CollageSize), contentAlignment = Alignment.Center) {
        songs.drop(1).reversed().forEachIndexed { index, song ->
            val rotation = if (index % 2 == 0) 9f else -8f
            ArtworkImage(
                song.artworkUri,
                null,
                Modifier
                    .size(CollageSize * 0.72f)
                    .graphicsLayer {
                        rotationZ = rotation
                        translationX = (if (index % 2 == 0) 10f else -10f) * density
                        alpha = 0.9f
                    },
                InamiArtworkShapes.tile,
            )
        }
        ArtworkImage(songs.firstOrNull()?.artworkUri, null, Modifier.size(CollageSize * 0.82f), front)
    }
}

/** Old favourites; tap plays the row as a mix from that song, long press offers "Not interested". */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun RediscoverRow(
    items: List<RediscoverItem>,
    onPlayFrom: (Long) -> Unit,
    onHide: (RediscoverItem) -> Unit,
) {
    val nowSec = remember(items) { System.currentTimeMillis() / 1_000L }
    LazyRow(
        contentPadding = PaddingValues(horizontal = HomeEdgePadding),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        items(items, key = { it.song.id }) { item ->
            RediscoverTile(
                item = item,
                caption = rediscoverCaption(item, nowSec),
                onPlay = { onPlayFrom(item.song.id) },
                onHide = { onHide(item) },
                modifier = Modifier.animateItem(),
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun RediscoverTile(
    item: RediscoverItem,
    caption: String,
    onPlay: () -> Unit,
    onHide: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val haptic = LocalHapticController.current
    val interaction = remember { MutableInteractionSource() }
    var menuOpen by remember { mutableStateOf(false) }
    Box(modifier) {
        Column(
            modifier = Modifier
                .width(TileWidth)
                .semantics(mergeDescendants = true) {
                    contentDescription = "${item.song.title} by ${item.song.artist}, $caption"
                    customActions = listOf(CustomAccessibilityAction("Not interested") { onHide(); true })
                }
                .combinedClickable(
                    interactionSource = interaction,
                    indication = null,
                    role = Role.Button,
                    onLongClickLabel = "More options",
                    onLongClick = {
                        haptic.sectionOpen()
                        menuOpen = true
                    },
                ) {
                    haptic.quickClick()
                    onPlay()
                },
        ) {
            Box(Modifier.pressScale(interaction).fillMaxWidth().aspectRatio(1f)) {
                ArtworkImage(item.song.artworkUri, null, Modifier.fillMaxSize(), InamiArtworkShapes.tile)
                if (item.fromLastFm) {
                    Text(
                        "Last.fm",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .padding(8.dp)
                            .clip(MaterialTheme.shapes.small)
                            .background(MaterialTheme.colorScheme.secondaryContainer)
                            .padding(horizontal = 6.dp, vertical = 2.dp),
                    )
                }
            }
            Column(Modifier.padding(top = 8.dp)) {
                Text(item.song.title, style = MaterialTheme.typography.titleSmallEmphasized, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    caption,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
            DropdownMenuItem(
                text = { Text("Play from here") },
                leadingIcon = { Icon(Icons.AutoMirrored.Rounded.PlaylistPlay, null) },
                onClick = {
                    menuOpen = false
                    onPlay()
                },
            )
            DropdownMenuItem(
                text = { Text("Not interested") },
                leadingIcon = { Icon(Icons.Rounded.VisibilityOff, null) },
                onClick = {
                    menuOpen = false
                    haptic.quickClick()
                    onHide()
                },
            )
        }
    }
}

internal fun onThisDaySummary(memory: OnThisDayUi): String {
    val years = memory.years.map(OnThisDayYear::year)
    val yearText = when {
        years.size <= 3 -> years.joinToString(" · ")
        else -> "${years.first()} – ${years.last()}"
    }
    val count = memory.songs.size
    return "$yearText · ${if (count == 1) "1 song" else "$count songs"}"
}

internal fun rediscoverCaption(item: RediscoverItem, nowSec: Long): String {
    val zone = ZoneId.systemDefault()
    val last = Instant.ofEpochSecond(item.lastPlayedEpochSec).atZone(zone).toLocalDate()
    val today = Instant.ofEpochSecond(nowSec).atZone(zone).toLocalDate()
    val months = ChronoUnit.MONTHS.between(last, today)
    val since = when {
        months >= 24 -> "${months / 12} years ago"
        months >= 12 -> "a year ago"
        months >= 2 -> "$months months ago"
        else -> "a few months ago"
    }
    val plays = if (item.plays == 1L) "1 play" else "${item.plays} plays"
    return "Last played $since · $plays"
}

internal fun yearLabel(year: Int, today: LocalDate): String {
    val back = today.year - year
    return when (back) {
        1 -> "$year · last year"
        else -> "$year · $back years ago"
    }
}

internal val DayMonth: DateTimeFormatter =
    DateTimeFormatter.ofPattern(DateFormat.getBestDateTimePattern(Locale.getDefault(), "MMMMd"), Locale.getDefault())
private val CollageSize = 88.dp
private val TileWidth = 136.dp
private const val COLLAGE_SIZE = 3
