package com.tanos.inami.feature.library.home.styles

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.CornerSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.coerceAtLeast
import androidx.compose.ui.unit.coerceIn
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.tanos.inami.common.countOf
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.designsystem.component.ArtworkImage
import com.tanos.inami.designsystem.component.pressScale
import com.tanos.inami.designsystem.component.tabularFigures
import com.tanos.inami.designsystem.theme.cardCorner
import com.tanos.inami.designsystem.util.fontScaledHeight
import com.tanos.inami.feature.library.R
import com.tanos.inami.feature.library.home.ChartEntry
import com.tanos.inami.feature.library.home.HomeChart
import com.tanos.inami.feature.library.home.homeSongClickable
import com.tanos.inami.feature.library.insight.InsightFormat

/** Your own top list. The colour behind a song shows how often it was played, measured against the second place. */
@Composable
internal fun ChartTop(top: HomeTop, modifier: Modifier = Modifier) {
    val chart = top.data.state.chart
    val rest = chart.entries.drop(1)
    BoxWithConstraints(modifier) {
        if (maxWidth >= SideBySideWidth && rest.isNotEmpty()) {
            Row(horizontalArrangement = Arrangement.spacedBy(24.dp)) {
                Box(Modifier.weight(1f)) { ChartHero(top, chart) }
                ChartRows(top, chart, rest, Modifier.weight(1f))
            }
        } else {
            Column(Modifier.widthIn(max = MaxSingleWidth), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                ChartHero(top, chart)
                ChartRows(top, chart, rest, Modifier)
            }
        }
    }
}

@Composable
private fun ChartRows(top: HomeTop, chart: HomeChart, rest: List<ChartEntry>, modifier: Modifier) {
    val most = rest.firstOrNull()?.plays?.coerceAtLeast(1) ?: return
    Column(modifier, verticalArrangement = Arrangement.spacedBy(BlockGap)) {
        rest.forEachIndexed { index, entry ->
            key(entry.song.id) {
                ChartRow(entry, place = index + 2, share = entry.plays / most.toFloat(), Modifier.fillMaxWidth()) {
                    top.data.actions.onPlaySongs(chart.entries.map(ChartEntry::song), entry.song.id)
                }
            }
        }
    }
}

@Composable
private fun ChartHero(top: HomeTop, chart: HomeChart) {
    val colors = MaterialTheme.colorScheme
    val first = chart.entries.firstOrNull()
    if (first == null) {
        ChartEmpty(top, chart.loaded)
        return
    }
    val play = { top.data.actions.onPlaySongs(chart.entries.map(ChartEntry::song), first.song.id) }
    val cover = remember(first) {
        BlockCover("chart-first", first.song.title, first.song.artist, first.song.artworkUri, play, song = first.song)
    }
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Column(Modifier.padding(horizontal = 8.dp).semantics(mergeDescendants = true) { heading() }) {
            Text(chart.range.label, style = MaterialTheme.typography.titleMediumEmphasized, color = colors.onSurfaceVariant)
            val style = MaterialTheme.typography.displayMediumEmphasized
            Text(
                first.song.title,
                style = style.copy(lineHeight = 1.08.em),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                autoSize = TextAutoSize.StepBased(minFontSize = 20.sp, maxFontSize = style.fontSize),
            )
            Text(
                if (first.plays > 0) stringResource(R.string.home_chart_artist_plays, first.song.artist, countOf(first.plays, "play")) else first.song.artist,
                style = MaterialTheme.typography.bodyLarge,
                color = colors.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
        BlockGrid(columns = 3, rows = 1, squareRows = 2) {
            Box(BlockCell(0, 0), contentAlignment = Alignment.Center) {
                val giant = MaterialTheme.typography.displayLargeEmphasized
                Text(
                    "1",
                    Modifier.clearAndSetSemantics {},
                    style = giant.copy(fontWeight = FontWeight.Black, lineHeight = 1.em),
                    color = colors.primary,
                    maxLines = 1,
                    softWrap = false,
                    autoSize = TextAutoSize.StepBased(minFontSize = 48.sp, maxFontSize = 320.sp, stepSize = 4.sp),
                )
            }
            Box(BlockCell(1, 0, 2)) {
                CoverTile(
                    cover,
                    RoundedCornerShape(CornerSize(cardCorner(48.dp)), CornerSize(cardCorner(48.dp)), CornerSize(50), CornerSize(cardCorner(12.dp))),
                    Modifier.fillMaxSize(),
                    large = true,
                )
                BlockButton(
                    BlockAction(stringResource(R.string.home_chart_play), Icons.Rounded.PlayArrow, onClick = play),
                    colors.primary, colors.onPrimary,
                    Modifier.align(Alignment.BottomEnd).padding(12.dp).size(72.dp),
                    corner = 28.dp,
                    iconSize = 36.dp,
                )
            }
        }
    }
}

/** Nothing was played yet, or the plays are still being counted. */
@Composable
private fun ChartEmpty(top: HomeTop, loaded: Boolean) {
    if (!loaded) {
        val label = stringResource(R.string.home_loading)
        Box(Modifier.fillMaxWidth().height(280.dp).semantics { contentDescription = label }, contentAlignment = Alignment.Center) { LoadingIndicator() }
        return
    }
    val colors = MaterialTheme.colorScheme
    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Column(Modifier.padding(horizontal = 8.dp).semantics(mergeDescendants = true) { heading() }, verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(stringResource(R.string.home_chart_empty), style = MaterialTheme.typography.displayMediumEmphasized)
            Text(stringResource(R.string.home_chart_empty_hint), style = MaterialTheme.typography.bodyLarge, color = colors.onSurfaceVariant)
        }
        val label = stringResource(R.string.home_big_button_title)
        BlockButton(
            BlockAction(label, Icons.Rounded.PlayArrow) { top.playMix() },
            colors.primary, colors.onPrimary,
            Modifier.fillMaxWidth().height(fontScaledHeight(72.dp, 28.sp)),
            corner = 36.dp,
            text = label,
        )
    }
}

@Composable
private fun ChartRow(entry: ChartEntry, place: Int, share: Float, modifier: Modifier, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val interaction = remember { MutableInteractionSource() }
    val length = animateFloatAsState(share, InamiMotion.current.slowSpatial(), label = "chartBar")
    val bar = if (place == 2) colors.primaryContainer else colors.secondaryContainer
    val description = if (entry.plays > 0) {
        stringResource(R.string.home_chart_row_plays, place, entry.song.title, entry.song.artist, countOf(entry.plays, "play"))
    } else {
        stringResource(R.string.home_chart_row, place, entry.song.title, entry.song.artist)
    }
    Row(
        modifier
            .pressScale(interaction, pressedScale = 0.98f)
            .clip(CircleShape)
            .drawBehind {
                // The bar never gets shorter than the cover and the number it carries.
                val width = maxOf(size.width * length.value.coerceIn(0f, 1f), size.height * 1.7f)
                val left = if (layoutDirection == LayoutDirection.Rtl) size.width - width else 0f
                drawRoundRect(bar, Offset(left, 0f), Size(width, size.height), CornerRadius(size.height / 2))
            }
            .semantics(mergeDescendants = true) { contentDescription = description }
            .homeSongClickable(entry.song, onClick, interaction, LocalIndication.current)
            .padding(8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        // Very large text needs the room for the names.
        if (LocalDensity.current.fontScale <= 1.5f) {
            ArtworkImage(entry.song.artworkUri, null, Modifier.size(56.dp), CircleShape)
        } else {
            Spacer(Modifier.width(8.dp))
        }
        Text(place.toString(), style = MaterialTheme.typography.headlineSmallEmphasized.tabularFigures(), color = colors.onSurface)
        Column(Modifier.weight(1f)) {
            Text(entry.song.title, style = MaterialTheme.typography.titleMediumEmphasized, color = colors.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(entry.song.artist, style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (entry.plays > 0) {
            Text(
                InsightFormat.count(entry.plays),
                Modifier.padding(end = 12.dp),
                style = MaterialTheme.typography.titleMediumEmphasized.tabularFigures(),
                color = colors.onSurface,
            )
        }
    }
}
