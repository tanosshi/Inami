package com.tanos.inami.feature.widget.glance.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.max
import androidx.compose.ui.unit.min
import androidx.glance.GlanceModifier
import androidx.glance.appwidget.lazy.LazyColumn
import androidx.glance.appwidget.lazy.items
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxHeight
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import com.tanos.inami.feature.widget.R
import com.tanos.inami.feature.widget.model.ArtShape
import com.tanos.inami.feature.widget.model.ArtSide
import com.tanos.inami.feature.widget.model.ControlsAlignment
import com.tanos.inami.feature.widget.model.ControlsPosition
import com.tanos.inami.feature.widget.model.ButtonShape
import com.tanos.inami.feature.widget.model.WidgetElement.ALBUM
import com.tanos.inami.feature.widget.model.WidgetElement.APP_BADGE
import com.tanos.inami.feature.widget.model.WidgetElement.ARTIST
import com.tanos.inami.feature.widget.model.WidgetElement.ARTWORK
import com.tanos.inami.feature.widget.model.WidgetElement.NEXT
import com.tanos.inami.feature.widget.model.WidgetElement.PREVIOUS
import com.tanos.inami.feature.widget.model.WidgetElement.TIMES
import com.tanos.inami.feature.widget.model.QueueEntry
import com.tanos.inami.feature.widget.sync.WidgetCommand

@Composable
internal fun WidgetScope.StripLayout() = Frame {
    val button = min(innerHeight, 64.dp)
    val buttons = 1 + listOf(PREVIOUS, NEXT).count(::shows)
    val gap = 10.dp
    val artWidth = innerWidth - (button + gap) * buttons
    Row(GlanceModifier.fillMaxSize().padding(pad), verticalAlignment = Alignment.CenterVertically) {
        if (shows(ARTWORK) && artWidth > 48.dp) {
            Art(artWidth, innerHeight)
        } else {
            Spacer(GlanceModifier.defaultWeight())
        }
        if (shows(PREVIOUS)) {
            Gap(gap)
            Control(R.drawable.ic_widget_previous, command(WidgetCommand.PREVIOUS), button, "Previous")
        }
        Gap(gap)
        PlayControl(button, primary = false)
        if (shows(NEXT)) {
            Gap(gap)
            Control(R.drawable.ic_widget_next, command(WidgetCommand.NEXT), button, "Next")
        }
    }
}

@Composable
internal fun WidgetScope.BarLayout() = Frame {
    val inset = 6.dp
    val inner = size.width - inset * 2
    val corner = (style.cornerRadiusDp.dp - inset).coerceAtLeast(4.dp)
    Box(GlanceModifier.fillMaxSize().padding(inset)) {
        Box(GlanceModifier.fillMaxSize().fill(this@BarLayout, Fill.Corner(corner), { it.tonal })) {}
        val filled = inner * snapshot.progress()
        if (filled > 1.dp) {
            Box(GlanceModifier.width(max(filled, corner * 2)).fillMaxHeight().fill(this@BarLayout, Fill.Corner(corner), { it.accentSoft })) {}
        }
        Row(GlanceModifier.fillMaxSize().padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            if (shows(APP_BADGE) && size.width >= 220.dp) {
                AppBadge(26.dp, tone = OnContainer)
                Gap(12.dp)
            }
            Column(GlanceModifier.defaultWeight()) {
                WText(title, TextRole.TITLE, GlanceModifier.fillMaxWidth(), maxLines = 1, center = false)
                val secondary = listOfNotNull(
                    snapshot.artist.takeIf { shows(ARTIST) && it.isNotBlank() },
                    snapshot.album.takeIf { shows(ALBUM) && it.isNotBlank() },
                ).joinToString(" • ")
                if (secondary.isNotEmpty()) WText(secondary, TextRole.CAPTION, GlanceModifier.fillMaxWidth(), center = false)
            }
            if (shows(TIMES)) {
                Gap(8.dp)
                TimeText(TimeKind.ELAPSED_OF_TOTAL, tone = OnContainer, sizeSp = style.bodySizeSp)
            }
        }
    }
}

@Composable
internal fun WidgetScope.CompactLayout() = Frame { MediaRow(titleLines = style.titleMaxLines, maxButton = 64.dp) }

@Composable
internal fun WidgetScope.PillLayout() = Frame { MediaRow(titleLines = 1, maxButton = innerHeight, title = size.width > 180.dp) }

/**
 * Cover, song and controls. Beside keeps one row; below/above stacks the song over the controls when
 * the widget is tall enough and quietly falls back to one row when it is not.
 */
@Composable
private fun WidgetScope.MediaRow(titleLines: Int, maxButton: Dp, title: Boolean = true) {
    val art = if (shows(ARTWORK)) min(innerHeight, innerWidth * 0.34f) else 0.dp
    val artGap = if (art > 0.dp) 12.dp else 0.dp
    val column = innerWidth - art - artGap
    val titleLine = lineHeight(titleSizeFor(column))
    val stackedButton = min(innerHeight - titleLine - STACK_GAP, 48.dp)
    val stacked = style.controls() != ControlsPosition.BESIDE && title && stackedButton >= MIN_STACKED_BUTTON
    val artEnd = style.art() == ArtSide.END
    Row(GlanceModifier.fillMaxSize().padding(pad), verticalAlignment = Alignment.CenterVertically) {
        if (art > 0.dp && !artEnd) {
            Art(art)
            Gap(artGap)
        }
        if (stacked) {
            StackedSongAndControls(GlanceModifier.defaultWeight(), stackedButton, column, titleLines)
        } else {
            InlineSongAndControls(GlanceModifier.defaultWeight(), min(innerHeight, maxButton), column, titleLines, title)
        }
        if (art > 0.dp && artEnd) {
            Gap(artGap)
            Art(art)
        }
    }
}

@Composable
private fun WidgetScope.InlineSongAndControls(modifier: GlanceModifier, button: Dp, column: Dp, titleLines: Int, title: Boolean) {
    val side = button * 0.62f
    val roomWith = { previous: Boolean -> column - 8.dp - transportWidth(button, side, 6.dp, previous = previous) }
    // The previous button goes first when the song would otherwise shrink to a sliver.
    val previous = shows(PREVIOUS) && (!title || roomWith(true) >= MIN_TITLE_WIDTH)
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        if (title) {
            TitleBlock(GlanceModifier.defaultWeight(), titleLines = titleLines, available = innerHeight, width = roomWith(previous))
            Gap(8.dp)
        } else {
            Spacer(GlanceModifier.defaultWeight())
        }
        TransportControls(
            button,
            GlanceModifier,
            sideWidth = side,
            gap = 6.dp,
            nextPrimary = true,
            previous = previous,
            alignment = ControlsAlignment.END,
        )
    }
}

@Composable
private fun WidgetScope.StackedSongAndControls(modifier: GlanceModifier, button: Dp, column: Dp, titleLines: Int) {
    val side = button * 0.86f
    val fits = transportWidth(button, side, 8.dp) <= column
    val songHeight = innerHeight - button - STACK_GAP
    val top = style.controls() == ControlsPosition.TOP
    Column(modifier.fillMaxHeight(), verticalAlignment = Alignment.CenterVertically) {
        if (top) {
            TransportControls(button, side = side, previous = shows(PREVIOUS) && fits)
            Gap(STACK_GAP)
        }
        TitleBlock(GlanceModifier.fillMaxWidth(), titleLines = titleLines, available = songHeight, width = column)
        if (!top) {
            Gap(STACK_GAP)
            TransportControls(button, side = side, previous = shows(PREVIOUS) && fits)
        }
    }
}

@Composable
internal fun WidgetScope.BubbleLayout() {
    val art = size.height
    Row(GlanceModifier.fillMaxSize().onTap(tap(style.tapAction)), verticalAlignment = Alignment.CenterVertically) {
        Art(art, shape = if (style.artShape == ArtShape.ROUNDED) ArtShape.CIRCLE else style.artShape)
        Gap(4.dp)
        Box(GlanceModifier.size(10.dp).fill(this@BubbleLayout, Fill.Corner(5.dp), { it.container }, style.backgroundOpacity / 100f)) {}
        Gap(4.dp)
        Column(
            GlanceModifier.defaultWeight().fill(this@BubbleLayout, Fill.Corner(min(28.dp, art / 2)), { it.container }, style.backgroundOpacity / 100f)
                .padding(horizontal = 18.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            WText(title, TextRole.TITLE, maxLines = 1)
            if (shows(ARTIST)) WText(artist, TextRole.BODY)
        }
    }
}

@Composable
internal fun WidgetScope.SplitLayout() {
    val height = minOf(size.height, 64.dp, size.width * 0.2f)
    Row(GlanceModifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
        PlayControl(height, primary = false)
        if (shows(ARTWORK) && size.width >= 260.dp) {
            Gap(6.dp)
            Art(min(height * 1.6f, size.width * 0.26f), height)
        }
        Gap(6.dp)
        Row(
            GlanceModifier.defaultWeight().height(height)
                .fill(this@SplitLayout, Fill.Corner(height / 2), { it.container }, style.backgroundOpacity / 100f)
                .padding(horizontal = 18.dp)
                .onTap(tap(style.tapAction)),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val text = if (shows(ARTIST) && snapshot.artist.isNotBlank()) "$title • ${snapshot.artist}" else title
            WText(text, TextRole.TITLE, GlanceModifier.fillMaxWidth(), maxLines = 1, center = true)
        }
        if (shows(NEXT)) {
            Gap(6.dp)
            Control(R.drawable.ic_widget_next, command(WidgetCommand.NEXT), height, "Next", primary = true, shape = ButtonShape.CIRCLE)
        }
    }
}

@Composable
internal fun WidgetScope.QueueLayout() = Frame {
    val art = if (shows(ARTWORK)) 56.dp else 0.dp
    val artGap = if (art > 0.dp) 12.dp else 0.dp
    val inlineControls = transportWidth(44.dp, 40.dp, 0.dp)
    val inlineRoom = innerWidth - art - artGap - inlineControls
    // A narrow widget stacks the controls under the song instead of crushing the title.
    val position = if (style.controls() == ControlsPosition.BESIDE && inlineRoom < MIN_TITLE_WIDTH) ControlsPosition.BOTTOM else style.controls()
    val artEnd = style.art() == ArtSide.END
    Column(GlanceModifier.fillMaxSize().padding(pad)) {
        if (position == ControlsPosition.TOP) {
            QueueControls()
            Gap(8.dp)
        }
        Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            if (art > 0.dp && !artEnd) {
                Art(art)
                Gap(artGap)
            }
            TitleBlock(GlanceModifier.defaultWeight(), titleLines = 1, width = if (position == ControlsPosition.BESIDE) inlineRoom else innerWidth - art - artGap)
            if (position == ControlsPosition.BESIDE) {
                TransportControls(44.dp, GlanceModifier, side = 40.dp, gap = 0.dp, sidePlain = true, alignment = ControlsAlignment.END)
            }
            if (art > 0.dp && artEnd) {
                Gap(artGap)
                Art(art)
            }
        }
        if (position == ControlsPosition.BOTTOM) {
            Gap(8.dp)
            QueueControls()
        }
        Gap(10.dp)
        WText("Up next", TextRole.LABEL, center = false)
        Gap(4.dp)
        if (snapshot.upNext.isEmpty()) {
            Box(GlanceModifier.fillMaxWidth().defaultWeight(), contentAlignment = Alignment.Center) {
                WText(if (snapshot.hasMedia) "The queue ends after this song" else "Start a song to see what's next", TextRole.CAPTION, center = true)
            }
        } else if (interactive) {
            LazyColumn(GlanceModifier.fillMaxWidth().defaultWeight()) {
                items(snapshot.upNext, itemId = { it.index.toLong() }) { entry -> QueueRow(entry) }
            }
        } else {
            // Collection views only fill inside a launcher's widget host, so previews lay out the rows that fit.
            val labelLine = lineHeight((style.bodySizeSp - 3).coerceAtLeast(9))
            val controlsRow = if (position == ControlsPosition.BESIDE) 0.dp else 48.dp
            val header = 70.dp + labelLine + controlsRow
            val row = 22.dp + lineHeight(style.bodySizeSp) + labelLine
            val fitting = ((innerHeight - header).value / row.value).toInt().coerceIn(1, MAX_PREVIEW_QUEUE_ROWS)
            Column(GlanceModifier.fillMaxWidth().defaultWeight()) {
                snapshot.upNext.take(fitting).forEach { entry -> QueueRow(entry) }
            }
        }
    }
}

@Composable
private fun WidgetScope.QueueControls() {
    TransportControls(40.dp, side = 36.dp, gap = 12.dp)
}

@Composable
private fun WidgetScope.QueueRow(entry: QueueEntry) {
    Box(GlanceModifier.fillMaxWidth().padding(vertical = 3.dp)) {
        Row(
            GlanceModifier.fillMaxWidth().fill(this@QueueRow, Fill.Corner(14.dp), { it.tonal })
                .padding(horizontal = 12.dp, vertical = 8.dp)
                .onTap(command(WidgetCommand.JUMP, entry.index)),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(GlanceModifier.defaultWeight()) {
                WText(entry.title.ifBlank { "Unknown song" }, TextRole.BODY, tone = { it.onTonal }, maxLines = 1, center = false)
                if (entry.artist.isNotBlank()) WText(entry.artist, TextRole.LABEL, maxLines = 1, center = false)
            }
            Glyph(R.drawable.ic_widget_play, 18.dp, { it.onTonal }, alpha = 0.7f)
        }
    }
}

/** Glance containers hold at most ten children. */
private const val MAX_PREVIEW_QUEUE_ROWS = 8

private val STACK_GAP = 6.dp
private val MIN_STACKED_BUTTON = 24.dp
internal val MIN_TITLE_WIDTH = 72.dp
