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
import com.tanos.inami.feature.widget.model.WidgetElement.LIKE
import com.tanos.inami.feature.widget.model.WidgetElement.NEXT
import com.tanos.inami.feature.widget.model.WidgetElement.PREVIOUS
import com.tanos.inami.feature.widget.model.WidgetElement.TIMES
import com.tanos.inami.feature.widget.model.QueueEntry
import com.tanos.inami.feature.widget.sync.WidgetCommand

@Composable
internal fun WidgetScope.StripLayout() = Frame {
    val gap = 10.dp
    val transport = 1 + listOf(PREVIOUS, NEXT).count(::shows)
    // The heart is the first to go when four buttons would be too small to press.
    val like = shows(LIKE) && innerWidth >= (48.dp + gap) * (transport + 1)
    val buttons = transport + if (like) 1 else 0
    val button = minOf(innerHeight, 64.dp, (innerWidth - gap * buttons) / buttons)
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
        if (like) {
            Gap(gap)
            LikeControl(button, plain = false)
        }
    }
}

@Composable
internal fun WidgetScope.BarLayout() = Frame {
    val inset = 6.dp
    val inner = size.width - inset * 2
    val corner = (style.cornerRadiusDp.dp - inset).coerceAtLeast(4.dp)
    val badge = shows(APP_BADGE) && size.width >= 220.dp
    val timesWidth = ((formatTime(snapshot.durationMs.coerceAtLeast(0L)).length * 2 + 1) * style.bodySizeSp * fontScale * GLYPH_WIDTH).dp + 8.dp
    val times = shows(TIMES) && inner - 32.dp - (if (badge) 38.dp else 0.dp) - timesWidth >= MIN_TITLE_WIDTH
    val secondaryFits = size.height - inset * 2 >= lineHeight(style.titleSizeSp) + lineHeight((style.bodySizeSp - 2).coerceAtLeast(9))
    Box(GlanceModifier.fillMaxSize().padding(inset)) {
        Box(GlanceModifier.fillMaxSize().fill(this@BarLayout, Fill.Corner(corner), { it.tonal })) {}
        val filled = inner * snapshot.progress()
        if (filled > 1.dp) {
            Box(GlanceModifier.width(max(filled, corner * 2)).fillMaxHeight().fill(this@BarLayout, Fill.Corner(corner), { it.accentSoft })) {}
        }
        Row(GlanceModifier.fillMaxSize().padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            if (badge) {
                AppBadge(26.dp, tone = OnContainer)
                Gap(12.dp)
            }
            Column(GlanceModifier.defaultWeight()) {
                WText(title, TextRole.TITLE, GlanceModifier.fillMaxWidth(), maxLines = 1, center = false)
                val secondary = listOfNotNull(
                    snapshot.artist.takeIf { shows(ARTIST) && it.isNotBlank() },
                    snapshot.album.takeIf { shows(ALBUM) && it.isNotBlank() },
                ).joinToString(" • ")
                if (secondary.isNotEmpty() && secondaryFits) WText(secondary, TextRole.CAPTION, GlanceModifier.fillMaxWidth(), center = false)
            }
            if (times) {
                Gap(8.dp)
                TimeText(TimeKind.ELAPSED_OF_TOTAL, tone = OnContainer, sizeSp = style.bodySizeSp)
            }
        }
    }
}

@Composable
internal fun WidgetScope.CompactLayout() = Frame { MediaRow(titleLines = style.titleMaxLines, maxButton = 64.dp) }

@Composable
internal fun WidgetScope.PillLayout() = Frame { MediaRow(titleLines = 1, maxButton = innerHeight, titleOptional = true) }

/**
 * Cover, song and controls. Beside keeps one row; below/above stacks the song over the controls when
 * the widget is tall enough. When one row can't keep [MIN_TITLE_WIDTH] for the song, the row stacks if
 * it is tall enough, else the buttons shrink to 40dp and then the cover gives way. A pill only drops
 * its title instead, since the cover and play button are the whole point.
 */
@Composable
private fun WidgetScope.MediaRow(titleLines: Int, maxButton: Dp, titleOptional: Boolean = false) {
    var art = if (shows(ARTWORK)) min(innerHeight, innerWidth * 0.34f) else 0.dp
    fun column() = innerWidth - art - if (art > 0.dp) ART_GAP else 0.dp
    val stackedButton = min(innerHeight - lineHeight(titleSizeFor(column())) - STACK_GAP, 48.dp)
    val canStack = stackedButton >= MIN_STACKED_BUTTON
    var button = min(innerHeight, maxButton)
    fun inlineRoom() = column() - 8.dp - transportWidth(button, inlineSide(button), 6.dp, previous = false)
    var title = true
    var stacked = style.controls() != ControlsPosition.BESIDE && canStack
    if (!stacked && inlineRoom() < MIN_TITLE_WIDTH) {
        when {
            titleOptional -> title = false
            canStack -> stacked = true
            else -> {
                button = min(button, COMPACT_BUTTON)
                if (inlineRoom() < MIN_TITLE_WIDTH) {
                    art = (art - (MIN_TITLE_WIDTH - inlineRoom())).takeIf { it >= MIN_ART } ?: 0.dp
                }
            }
        }
    }
    val artEnd = style.art() == ArtSide.END
    Row(GlanceModifier.fillMaxSize().padding(pad), verticalAlignment = Alignment.CenterVertically) {
        if (art > 0.dp && !artEnd) {
            Art(art)
            Gap(ART_GAP)
        }
        if (stacked) {
            StackedSongAndControls(GlanceModifier.defaultWeight(), stackedButton, column(), titleLines)
        } else {
            InlineSongAndControls(GlanceModifier.defaultWeight(), button, column(), titleLines, title)
        }
        if (art > 0.dp && artEnd) {
            Gap(ART_GAP)
            Art(art)
        }
    }
}

/** Skip buttons beside play stay at least 32dp so they remain tappable on a one-row widget. */
private fun inlineSide(button: Dp): Dp = max(button * 0.62f, min(button, 32.dp))

@Composable
private fun WidgetScope.InlineSongAndControls(modifier: GlanceModifier, button: Dp, column: Dp, titleLines: Int, title: Boolean) {
    val side = inlineSide(button)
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
    val art = min(size.height, size.width * 0.4f)
    val titleLine = lineHeight(style.titleSizeSp)
    val vertical = min(10.dp, ((size.height - titleLine) / 2).coerceAtLeast(2.dp))
    val showArtist = shows(ARTIST) && size.height - vertical * 2 >= titleLine + lineHeight(style.bodySizeSp)
    Row(GlanceModifier.fillMaxSize().onTap(tap(style.tapAction)), verticalAlignment = Alignment.CenterVertically) {
        Art(art, shape = if (style.artShape == ArtShape.ROUNDED) ArtShape.CIRCLE else style.artShape)
        Gap(4.dp)
        Box(GlanceModifier.size(10.dp).fill(this@BubbleLayout, Fill.Corner(5.dp), { it.container }, style.backgroundOpacity / 100f)) {}
        Gap(4.dp)
        Column(
            GlanceModifier.defaultWeight().fill(this@BubbleLayout, Fill.Corner(min(28.dp, art / 2)), { it.container }, style.backgroundOpacity / 100f)
                .padding(horizontal = 18.dp, vertical = vertical),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            WText(title, TextRole.TITLE, maxLines = 1)
            if (showArtist) WText(artist, TextRole.BODY)
        }
    }
}

@Composable
internal fun WidgetScope.SplitLayout() {
    val height = minOf(size.height, 56.dp, size.width * 0.2f)
    val art = shows(ARTWORK) && size.width >= 260.dp
    val next = shows(NEXT)
    val pieces = 1 + (if (art) 1 else 0) + (if (next) 1 else 0)
    val panel = size.width - height * pieces - 6.dp * pieces
    val text = if (shows(ARTIST) && snapshot.artist.isNotBlank()) "$title • ${snapshot.artist}" else title
    Row(GlanceModifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
        PlayControl(height, primary = false)
        if (art) {
            Gap(6.dp)
            Art(height)
        }
        Gap(6.dp)
        Row(
            GlanceModifier.defaultWeight().height(height)
                .fill(this@SplitLayout, Fill.Corner(height / 2), { it.container }, style.backgroundOpacity / 100f)
                .padding(horizontal = 14.dp)
                .onTap(tap(style.tapAction)),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            WText(
                text, TextRole.TITLE, GlanceModifier.fillMaxWidth(), maxLines = 1, center = true,
                sizeSp = titleSizeForLine(panel - 28.dp, text),
            )
        }
        if (next) {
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
    val labelLine = lineHeight((style.bodySizeSp - 3).coerceAtLeast(9))
    val song = max(art, lineHeight(style.titleSizeSp) + if (shows(ARTIST)) lineHeight(style.bodySizeSp) + 2.dp else 0.dp)
    val controlsRow = if (position == ControlsPosition.BESIDE) 0.dp else 48.dp
    val queueRow = 22.dp + lineHeight(style.bodySizeSp) + labelLine
    // A short widget keeps the song and controls centred instead of squeezing the queue to a sliver.
    val queueRows = ((innerHeight - song - controlsRow - 14.dp - labelLine).value / queueRow.value).toInt()
    val withQueue = queueRows >= 1
    Column(
        GlanceModifier.fillMaxSize().padding(pad),
        verticalAlignment = if (withQueue) Alignment.Top else Alignment.CenterVertically,
    ) {
        if (position == ControlsPosition.TOP) {
            QueueControls()
            Gap(8.dp)
        }
        Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            if (art > 0.dp && !artEnd) {
                Art(art)
                Gap(artGap)
            }
            TitleBlock(
                GlanceModifier.defaultWeight(), titleLines = 1,
                width = if (position == ControlsPosition.BESIDE) inlineRoom else innerWidth - art - artGap,
                oneLine = true,
            )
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
        if (!withQueue) return@Column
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
            Column(GlanceModifier.fillMaxWidth().defaultWeight()) {
                snapshot.upNext.take(queueRows.coerceAtMost(MAX_PREVIEW_QUEUE_ROWS)).forEach { entry -> QueueRow(entry) }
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
private val ART_GAP = 12.dp
private val MIN_ART = 32.dp
private val COMPACT_BUTTON = 40.dp
private val MIN_STACKED_BUTTON = 32.dp
internal val MIN_TITLE_WIDTH = 72.dp
