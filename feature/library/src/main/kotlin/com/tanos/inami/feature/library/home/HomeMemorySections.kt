package com.tanos.inami.feature.library.home

import android.text.format.DateFormat
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.PlayArrow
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
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.designsystem.component.ArtworkImage
import com.tanos.inami.designsystem.component.InamiArtworkShapes
import com.tanos.inami.designsystem.component.InamiTooltip
import com.tanos.inami.designsystem.component.pressScale
import com.tanos.inami.designsystem.theme.cardShapes
import com.tanos.inami.model.Song
import java.time.LocalDate
import java.time.format.DateTimeFormatter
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
    val arrange = LocalArrangeSection.current
    Surface(
        modifier = modifier
            .padding(horizontal = HomeEdgePadding)
            .pressScale(interaction, pressedScale = 0.98f)
            .clip(cardShapes.extraLarge)
            .combinedClickable(
                interactionSource = interaction,
                indication = LocalIndication.current,
                role = Role.Button,
                onLongClickLabel = ARRANGE_LABEL.takeIf { arrange != null },
                onLongClick = arrange,
            ) {
                haptic.quickClick()
                onOpen()
            }
            .semantics { contentDescription = "On this day, ${memory.date.format(DayMonth)}. $summary" },
        shape = cardShapes.extraLarge,
        color = colors.tertiaryContainer,
        contentColor = colors.onTertiaryContainer,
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
            InamiTooltip("Play songs from this day") {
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

internal fun onThisDaySummary(memory: OnThisDayUi): String {
    val years = memory.years.map(OnThisDayYear::year)
    val yearText = when {
        years.size <= 3 -> years.joinToString(" · ")
        else -> "${years.first()} – ${years.last()}"
    }
    val count = memory.songs.size
    return "$yearText · ${if (count == 1) "1 song" else "$count songs"}"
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
private const val COLLAGE_SIZE = 3
