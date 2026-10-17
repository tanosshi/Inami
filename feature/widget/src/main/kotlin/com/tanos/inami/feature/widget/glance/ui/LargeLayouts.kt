package com.tanos.inami.feature.widget.glance.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.min
import androidx.core.graphics.ColorUtils
import androidx.glance.ColorFilter
import androidx.glance.GlanceModifier
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.background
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
import com.tanos.inami.feature.widget.glance.WidgetPanel
import com.tanos.inami.feature.widget.model.ButtonEmphasis
import com.tanos.inami.feature.widget.model.ButtonShape
import com.tanos.inami.feature.widget.model.NowPlayingSnapshot
import com.tanos.inami.feature.widget.model.WidgetElement.APP_BADGE
import com.tanos.inami.feature.widget.model.WidgetElement.ARTIST
import com.tanos.inami.feature.widget.model.WidgetElement.ARTWORK
import com.tanos.inami.feature.widget.model.WidgetElement.HISTORY
import com.tanos.inami.feature.widget.model.WidgetElement.LABEL
import com.tanos.inami.feature.widget.model.WidgetElement.NEXT
import com.tanos.inami.feature.widget.model.WidgetElement.OUTPUT
import com.tanos.inami.feature.widget.model.WidgetElement.PREVIOUS
import com.tanos.inami.feature.widget.model.WidgetElement.PROGRESS
import com.tanos.inami.feature.widget.model.WidgetElement.REPEAT
import com.tanos.inami.feature.widget.model.WidgetElement.SHUFFLE
import com.tanos.inami.feature.widget.model.WidgetElement.TIMES
import com.tanos.inami.feature.widget.sync.WidgetCommand

private val OnAccent: Tone = { it.onAccent }
private val Tonal: Tone = { it.tonal }
private val SoftAccent: Tone = { ColorUtils.setAlphaComponent(it.accent, 0xC8) }

private const val TIME_WIDTH = 40f

@Composable
internal fun WidgetScope.PixelLayout() = Frame {
    val play = (innerHeight * 0.36f).coerceIn(44.dp, 72.dp)
    Column(GlanceModifier.fillMaxSize().padding(pad)) {
        Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            if (shows(APP_BADGE)) AppBadge(28.dp, tone = OnContainer)
            Spacer(GlanceModifier.defaultWeight())
            if (shows(OUTPUT)) OutputChip(tone = OnAccent, backgroundTone = AccentTone)
        }
        Spacer(GlanceModifier.defaultWeight())
        Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            TitleBlock(GlanceModifier.defaultWeight(), available = innerHeight - 30.dp - 36.dp - 8.dp)
            Gap(12.dp)
            PlayControl(play)
        }
        Spacer(GlanceModifier.defaultWeight())
        TransportRow()
    }
}

@Composable
private fun WidgetScope.TransportRow() {
    val button = 36.dp
    val buttons = listOf(PREVIOUS, NEXT, SHUFFLE, REPEAT).count(::shows)
    val times = if (shows(TIMES)) (TIME_WIDTH * 2 + 12).dp else 0.dp
    val bar = innerWidth - button * buttons - times - 8.dp
    Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        if (shows(PREVIOUS)) Control(R.drawable.ic_widget_previous, command(WidgetCommand.PREVIOUS), button, "Previous", plain = true)
        if (shows(TIMES)) TimeText(TimeKind.ELAPSED, GlanceModifier.padding(horizontal = 6.dp))
        if (shows(PROGRESS) && bar > 24.dp) ProgressLine(bar) else Spacer(GlanceModifier.defaultWeight())
        if (shows(TIMES)) TimeText(TimeKind.TOTAL, GlanceModifier.padding(horizontal = 6.dp))
        if (shows(NEXT)) Control(R.drawable.ic_widget_next, command(WidgetCommand.NEXT), button, "Next", plain = true)
        if (shows(SHUFFLE)) {
            Control(R.drawable.ic_widget_shuffle, command(WidgetCommand.SHUFFLE), button, "Shuffle", plain = true, active = snapshot.shuffle)
        }
        if (shows(REPEAT)) {
            val icon = if (snapshot.repeatMode == NowPlayingSnapshot.REPEAT_ONE) R.drawable.ic_widget_repeat_one else R.drawable.ic_widget_repeat
            Control(icon, command(WidgetCommand.REPEAT), button, "Repeat", plain = true, active = snapshot.repeatMode != NowPlayingSnapshot.REPEAT_OFF)
        }
    }
}

@Composable
internal fun WidgetScope.ExpressiveLayout() = Frame {
    val groupButton = 44.dp
    val groupCount = 1 + listOf(PREVIOUS, NEXT).count(::shows)
    val groupWidth = groupButton * groupCount + (3 * (groupCount - 1)).dp + if (groupCount == 1) 12.dp else 0.dp
    val bar = innerWidth - groupWidth - 12.dp
    Column(GlanceModifier.fillMaxSize().padding(pad)) {
        Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            if (shows(APP_BADGE)) {
                AppBadge(24.dp)
                Gap(8.dp)
                WText("Inami", TextRole.BODY, tone = AccentTone, bold = true, center = false)
            }
            Spacer(GlanceModifier.defaultWeight())
            if (shows(OUTPUT)) OutputChip(tone = AccentTone, backgroundTone = Tonal)
        }
        Row(GlanceModifier.fillMaxWidth().defaultWeight(), verticalAlignment = Alignment.CenterVertically) {
            TitleBlock(
                GlanceModifier.defaultWeight(),
                titleTone = AccentTone,
                artistTone = SoftAccent,
                available = innerHeight - 30.dp - groupButton - (if (shows(TIMES)) 22.dp else 0.dp) - 8.dp,
            )
            if (shows(ARTWORK)) {
                Gap(12.dp)
                Art(min((innerHeight - 84.dp).coerceAtLeast(48.dp), innerWidth * 0.4f))
            }
        }
        if (shows(TIMES)) {
            Row(GlanceModifier.width(bar).padding(horizontal = 4.dp)) {
                TimeText(TimeKind.ELAPSED, tone = AccentTone)
                Spacer(GlanceModifier.defaultWeight())
                TimeText(TimeKind.TOTAL, tone = AccentTone)
            }
            Gap(4.dp)
        }
        Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            if (shows(PROGRESS) && bar > 24.dp) ProgressLine(bar, trackTone = Tonal) else Spacer(GlanceModifier.defaultWeight())
            Spacer(GlanceModifier.defaultWeight())
            ButtonGroup(groupButton)
        }
    }
}

@Composable
private fun WidgetScope.ButtonGroup(height: Dp) {
    val outer = height / 2
    val inner = 8.dp
    val hasPrevious = shows(PREVIOUS)
    val hasNext = shows(NEXT)
    Row(verticalAlignment = Alignment.CenterVertically) {
        if (hasPrevious) {
            Control(R.drawable.ic_widget_previous, command(WidgetCommand.PREVIOUS), height, "Previous", primary = true, fill = Fill.Segment(outer, inner, height, height))
            Gap(3.dp)
        }
        val playWidth = if (!hasPrevious && !hasNext) height + 12.dp else height
        PlayControl(height, width = playWidth, fill = Fill.Segment(if (hasPrevious) inner else outer, if (hasNext) inner else outer, playWidth, height))
        if (hasNext) {
            Gap(3.dp)
            Control(R.drawable.ic_widget_next, command(WidgetCommand.NEXT), height, "Next", primary = true, fill = Fill.Segment(inner, outer, height, height))
        }
    }
}

@Composable
internal fun WidgetScope.NowPlayingLayout() = Frame {
    val wide = size.width > size.height * 1.45f
    if (wide) {
        Row(GlanceModifier.fillMaxSize().padding(pad), verticalAlignment = Alignment.CenterVertically) {
            val art = innerHeight
            if (shows(ARTWORK)) {
                Art(art)
                Gap(16.dp)
            }
            Column(GlanceModifier.defaultWeight().fillMaxHeight()) {
                Row(GlanceModifier.fillMaxWidth()) {
                    Spacer(GlanceModifier.defaultWeight())
                    if (shows(APP_BADGE)) AppBadge(26.dp, tone = OnContainerVariant)
                }
                if (shows(LABEL)) WText(style.label.trim() + " •", TextRole.LABEL, tone = OnContainerVariant, center = false)
                WText(title, TextRole.TITLE, maxLines = 2, center = false)
                if (shows(ARTIST)) WText(artist, TextRole.BODY, center = false)
                if (shows(PROGRESS)) {
                    Gap(6.dp)
                    ProgressLine(innerWidth - (if (shows(ARTWORK)) art + 16.dp else 0.dp), fillTone = OnContainer)
                }
                Spacer(GlanceModifier.defaultWeight())
                PillAndOutput()
            }
        }
    } else {
        Column(GlanceModifier.fillMaxSize().padding(pad)) {
            Row(GlanceModifier.fillMaxWidth()) {
                if (shows(ARTWORK)) Art(min(innerHeight * 0.48f, innerWidth * 0.56f))
                Spacer(GlanceModifier.defaultWeight())
                if (shows(APP_BADGE)) AppBadge(26.dp, tone = OnContainerVariant)
            }
            Spacer(GlanceModifier.defaultWeight())
            WText(title, TextRole.TITLE, maxLines = 1, center = false)
            if (shows(ARTIST)) WText(artist, TextRole.BODY, center = false)
            Gap(8.dp)
            PillAndOutput()
        }
    }
}

@Composable
private fun WidgetScope.PillAndOutput() {
    Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        PillButton()
        Spacer(GlanceModifier.defaultWeight())
        if (shows(OUTPUT)) Glyph(outputIcon, 30.dp, OnContainerVariant, GlanceModifier.onTap(outputAction(allowToggle = true)), snapshot.output.name)
    }
}

@Composable
private fun WidgetScope.PillButton() {
    val height = 40.dp
    val filled = style.buttonEmphasis == ButtonEmphasis.FILLED
    val background = if (filled) AccentTone else OnContainer
    val foreground = if (filled) OnAccent else OnContainer
    Row(
        modifier = GlanceModifier.height(height)
            .fill(this, buttonFill(style.buttonShape.takeIf { it.isPolygon } ?: ButtonShape.CIRCLE, 110.dp, height), background, if (filled) 1f else 0.16f)
            .padding(horizontal = 16.dp)
            .onTap(toggle()),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Glyph(playIcon, 18.dp, foreground)
        Gap(6.dp)
        WText(playLabel, TextRole.BODY, tone = foreground, bold = true, center = false)
    }
}

@Composable
internal fun WidgetScope.GlassLayout() = Frame {
    val art = innerHeight
    val column = innerWidth - if (shows(ARTWORK)) art + 14.dp else 0.dp
    Row(GlanceModifier.fillMaxSize().padding(pad), verticalAlignment = Alignment.CenterVertically) {
        if (shows(ARTWORK)) {
            Art(art)
            Gap(14.dp)
        }
        Column(GlanceModifier.defaultWeight().fillMaxHeight()) {
            Row(GlanceModifier.fillMaxWidth()) {
                TitleBlock(GlanceModifier.defaultWeight(), titleLines = 1)
                if (shows(OUTPUT)) {
                    Box(
                        GlanceModifier.size(40.dp).fill(this@GlassLayout, Fill.Corner(20.dp), OnContainer, 0.14f).onTap(outputSwitcher()),
                        contentAlignment = Alignment.Center,
                    ) { Glyph(R.drawable.ic_widget_cast, 22.dp, OnContainer, description = "Choose output") }
                }
            }
            Spacer(GlanceModifier.defaultWeight())
            Row(GlanceModifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, verticalAlignment = Alignment.CenterVertically) {
                if (shows(PREVIOUS)) Control(R.drawable.ic_widget_rewind, command(WidgetCommand.PREVIOUS), 44.dp, "Previous", plain = true, iconScale = 0.64f)
                Gap(16.dp)
                PlayControl(52.dp, plain = true, iconScale = 0.72f)
                Gap(16.dp)
                if (shows(NEXT)) Control(R.drawable.ic_widget_forward, command(WidgetCommand.NEXT), 44.dp, "Next", plain = true, iconScale = 0.64f)
            }
            Spacer(GlanceModifier.defaultWeight())
            if (shows(PROGRESS)) ProgressLine(column, fillTone = OnContainer)
            if (shows(TIMES)) {
                Gap(6.dp)
                Row(GlanceModifier.fillMaxWidth()) {
                    TimeText(TimeKind.ELAPSED)
                    Spacer(GlanceModifier.defaultWeight())
                    TimeText(TimeKind.REMAINING)
                }
            }
        }
    }
}

@Composable
internal fun WidgetScope.HistoryLayout() = Frame {
    val pill = 52.dp
    val transportWidth = 36.dp * (1 + listOf(PREVIOUS, NEXT).count(::shows)) + 20.dp
    val progressWidth = innerWidth - transportWidth - 10.dp
    Column(GlanceModifier.fillMaxSize().padding(pad)) {
        Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            TitleBlock(GlanceModifier.defaultWeight(), titleLines = 1)
            if (shows(HISTORY)) Control(R.drawable.ic_widget_history, panelAction(WidgetPanel.HISTORY), 40.dp, "History", shape = ButtonShape.CIRCLE)
        }
        Spacer(GlanceModifier.defaultWeight())
        Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            if (shows(PROGRESS) || shows(TIMES)) {
                Column(
                    GlanceModifier.width(progressWidth).height(pill).fill(this@HistoryLayout, Fill.Corner(pill / 2), OnContainer, 0.14f)
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (shows(PROGRESS)) ProgressLine(progressWidth - 32.dp, fillTone = OnContainer)
                    if (shows(TIMES)) {
                        Gap(4.dp)
                        Row(GlanceModifier.fillMaxWidth()) {
                            TimeText(TimeKind.ELAPSED, sizeSp = 10)
                            Spacer(GlanceModifier.defaultWeight())
                            TimeText(TimeKind.TOTAL, sizeSp = 10)
                        }
                    }
                }
            }
            Spacer(GlanceModifier.defaultWeight())
            Row(
                GlanceModifier.height(pill).fill(this@HistoryLayout, Fill.Corner(pill / 2), OnContainer, 0.14f).padding(horizontal = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (shows(PREVIOUS)) Control(R.drawable.ic_widget_rewind, command(WidgetCommand.PREVIOUS), 36.dp, "Previous", plain = true, iconScale = 0.6f)
                PlayControl(36.dp, plain = true, iconScale = 0.62f)
                if (shows(NEXT)) Control(R.drawable.ic_widget_forward, command(WidgetCommand.NEXT), 36.dp, "Next", plain = true, iconScale = 0.6f)
            }
        }
    }
    if (panel != WidgetPanel.NONE) QueuePanel()
}

@Composable
private fun WidgetScope.QueuePanel() {
    val showingHistory = panel == WidgetPanel.HISTORY
    val entries = if (showingHistory) snapshot.history else snapshot.upNext
    val rows = ((size.height.value - 64f) / 46f).toInt().coerceIn(1, 4)
    Box(GlanceModifier.fillMaxSize().padding(6.dp), contentAlignment = Alignment.CenterEnd) {
        Column(
            GlanceModifier.width(size.width * 0.52f).fillMaxHeight()
                .fill(this@QueuePanel, Fill.Corner((style.cornerRadiusDp - 6).coerceAtLeast(8).dp), { it.container })
                .padding(10.dp),
        ) {
            Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                WText(if (showingHistory) "History" else "Up next", TextRole.BODY, GlanceModifier.defaultWeight(), tone = OnContainer, bold = true, center = false)
                Control(
                    if (showingHistory) R.drawable.ic_widget_queue else R.drawable.ic_widget_history,
                    panelAction(if (showingHistory) WidgetPanel.UP_NEXT else WidgetPanel.HISTORY),
                    28.dp, if (showingHistory) "Show up next" else "Show history", plain = true,
                )
                Control(R.drawable.ic_widget_close, panelAction(panel), 28.dp, "Close", plain = true)
            }
            Gap(6.dp)
            if (entries.isEmpty()) {
                WText(if (showingHistory) "Nothing played yet" else "Queue ends here", TextRole.CAPTION, center = false)
            }
            entries.take(rows).forEach { entry ->
                Box(GlanceModifier.fillMaxWidth().padding(bottom = 6.dp)) {
                    Column(
                        GlanceModifier.fillMaxWidth().fill(this@QueuePanel, Fill.Corner(16.dp), OnContainer, 0.16f)
                            .padding(horizontal = 12.dp, vertical = 6.dp)
                            .onTap(command(WidgetCommand.JUMP, entry.index)),
                    ) {
                        WText(entry.title.ifBlank { "Unknown song" }, TextRole.CAPTION, tone = OnContainer, maxLines = 1, center = false)
                        WText(entry.artist, TextRole.LABEL, maxLines = 1, center = false)
                    }
                }
            }
        }
    }
}

@Composable
internal fun WidgetScope.TiltLayout() {
    val cluster = min(size.height, size.width * 0.5f)
    Row(GlanceModifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
        Column(
            GlanceModifier.defaultWeight().fillMaxHeight()
                .fill(this@TiltLayout, Fill.Corner(style.cornerRadiusDp.dp), { it.container }, style.backgroundOpacity / 100f)
                .padding(pad)
                .onTap(tap(style.tapAction)),
        ) {
            if (shows(APP_BADGE)) AppBadge(28.dp)
            Spacer(GlanceModifier.defaultWeight())
            TitleBlock(GlanceModifier.fillMaxWidth(), available = innerHeight - if (shows(APP_BADGE)) 36.dp else 0.dp)
        }
        Gap(8.dp)
        Box(GlanceModifier.size(cluster)) {
            val triangle = cluster * 0.5f - 4.dp
            Box(GlanceModifier.fillMaxSize(), contentAlignment = Alignment.TopStart) {
                CornerButton(triangle, topLeft = true)
            }
            Box(GlanceModifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Image(
                    ImageProvider(artwork.tilted(art, artKey, px(cluster), style.artCornerDp * density)),
                    contentDescription = "Album art",
                    modifier = GlanceModifier.size(cluster).onTap(tap(style.artTapAction)),
                )
            }
            Box(GlanceModifier.fillMaxSize(), contentAlignment = Alignment.BottomEnd) {
                CornerButton(triangle, topLeft = false)
            }
        }
    }
}

@Composable
private fun WidgetScope.CornerButton(size: Dp, topLeft: Boolean) {
    val inset = size * 0.18f
    Box(
        GlanceModifier.size(size)
            .background(ImageProvider(artwork.cornerTriangle(px(size), topLeft)), colorFilter = ColorFilter.tint(colors.provider { it.accentSoft }))
            .onTap(command(if (topLeft) WidgetCommand.PREVIOUS else WidgetCommand.NEXT)),
        contentAlignment = if (topLeft) Alignment.TopStart else Alignment.BottomEnd,
    ) {
        Glyph(
            if (topLeft) R.drawable.ic_widget_previous else R.drawable.ic_widget_next,
            size * 0.3f,
            OnContainer,
            if (topLeft) GlanceModifier.padding(start = inset, top = inset) else GlanceModifier.padding(end = inset, bottom = inset),
            if (topLeft) "Previous" else "Next",
        )
    }
}

@Composable
internal fun WidgetScope.LyricsLayout() = Frame {
    Column(GlanceModifier.fillMaxSize().padding(pad), horizontalAlignment = Alignment.CenterHorizontally) {
        if (shows(ARTWORK) || shows(ARTIST)) {
            Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                if (shows(ARTWORK)) {
                    Art(28.dp)
                    Gap(8.dp)
                }
                val header = if (shows(ARTIST) && snapshot.artist.isNotBlank()) "$title · ${snapshot.artist}" else title
                WText(header, TextRole.CAPTION, GlanceModifier.defaultWeight(), center = false)
                Glyph(R.drawable.ic_widget_lyrics, 18.dp, OnContainerVariant)
            }
        }
        Spacer(GlanceModifier.defaultWeight())
        val lyric = snapshot.lyrics
        when {
            !snapshot.hasMedia -> WText("Play something to see its lyrics", TextRole.BODY, center = true, maxLines = 2)
            lyric == null -> WText("No lyrics for this song", TextRole.BODY, center = true)
            else -> {
                lyric.previous?.let {
                    WText(it, TextRole.BODY, maxLines = 1, center = true)
                    Gap(6.dp)
                }
                WText(lyric.current, TextRole.TITLE, maxLines = 3, center = true, bold = true)
                lyric.next?.let {
                    Gap(6.dp)
                    WText(it, TextRole.BODY, maxLines = 1, center = true)
                }
            }
        }
        Spacer(GlanceModifier.defaultWeight())
    }
}
