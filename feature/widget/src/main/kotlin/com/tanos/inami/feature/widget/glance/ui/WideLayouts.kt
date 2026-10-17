package com.tanos.inami.feature.widget.glance.ui

import androidx.compose.runtime.Composable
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
            if (shows(APP_BADGE)) {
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
internal fun WidgetScope.CompactLayout() = Frame {
    val button = min(innerHeight, 64.dp)
    Row(GlanceModifier.fillMaxSize().padding(pad), verticalAlignment = Alignment.CenterVertically) {
        if (shows(ARTWORK)) {
            Art(innerHeight)
            Gap(14.dp)
        }
        TitleBlock(GlanceModifier.defaultWeight(), available = innerHeight)
        Gap(8.dp)
        if (shows(PREVIOUS)) {
            Control(R.drawable.ic_widget_previous, command(WidgetCommand.PREVIOUS), button, "Previous", width = button * 0.62f)
            Gap(6.dp)
        }
        PlayControl(button)
        if (shows(NEXT)) {
            Gap(6.dp)
            Control(R.drawable.ic_widget_next, command(WidgetCommand.NEXT), button, "Next", width = button * 0.62f, primary = true)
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
    val height = min(size.height, 64.dp)
    Row(GlanceModifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
        PlayControl(height, primary = false)
        if (shows(ARTWORK)) {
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
internal fun WidgetScope.PillLayout() = Frame {
    Row(GlanceModifier.fillMaxSize().padding(pad), verticalAlignment = Alignment.CenterVertically) {
        if (shows(ARTWORK)) Art(innerHeight)
        if (size.width > 180.dp) {
            Gap(12.dp)
            TitleBlock(GlanceModifier.defaultWeight(), titleLines = 1)
        } else {
            Spacer(GlanceModifier.defaultWeight())
        }
        PlayControl(innerHeight)
    }
}

@Composable
internal fun WidgetScope.QueueLayout() = Frame {
    Column(GlanceModifier.fillMaxSize().padding(pad)) {
        Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            if (shows(ARTWORK)) {
                Art(56.dp)
                Gap(12.dp)
            }
            TitleBlock(GlanceModifier.defaultWeight(), titleLines = 1)
            if (shows(PREVIOUS)) Control(R.drawable.ic_widget_previous, command(WidgetCommand.PREVIOUS), 40.dp, "Previous", plain = true)
            PlayControl(44.dp)
            if (shows(NEXT)) Control(R.drawable.ic_widget_next, command(WidgetCommand.NEXT), 40.dp, "Next", plain = true)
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
            val header = 70.dp + labelLine
            val row = 22.dp + lineHeight(style.bodySizeSp) + labelLine
            val fitting = ((innerHeight - header).value / row.value).toInt().coerceIn(1, MAX_PREVIEW_QUEUE_ROWS)
            Column(GlanceModifier.fillMaxWidth().defaultWeight()) {
                snapshot.upNext.take(fitting).forEach { entry -> QueueRow(entry) }
            }
        }
    }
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
