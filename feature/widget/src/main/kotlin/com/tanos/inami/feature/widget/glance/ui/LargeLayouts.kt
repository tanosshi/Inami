package com.tanos.inami.feature.widget.glance.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.max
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
import androidx.glance.semantics.contentDescription
import androidx.glance.semantics.semantics
import com.tanos.inami.feature.widget.R
import com.tanos.inami.feature.widget.glance.WidgetPanel
import com.tanos.inami.feature.widget.model.ArtSide
import com.tanos.inami.feature.widget.model.ButtonEmphasis
import com.tanos.inami.feature.widget.model.ButtonShape
import com.tanos.inami.feature.widget.model.ControlsPosition
import com.tanos.inami.feature.widget.model.NowPlayingSnapshot
import com.tanos.inami.feature.widget.model.WidgetElement.APP_BADGE
import com.tanos.inami.feature.widget.model.WidgetElement.ARTIST
import com.tanos.inami.feature.widget.model.WidgetElement.ARTWORK
import com.tanos.inami.feature.widget.model.WidgetElement.HISTORY
import com.tanos.inami.feature.widget.model.WidgetElement.LABEL
import com.tanos.inami.feature.widget.model.WidgetElement.LIKE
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

private val TIME_WIDTH = 46.dp
private val HEADER_HEIGHT = 30.dp
private val TRANSPORT_BUTTON = 36.dp

private val WidgetScope.captionLine: Dp get() = lineHeight((style.bodySizeSp - 2).coerceAtLeast(9))

@Composable
internal fun WidgetScope.PixelLayout() = Frame {
    val preferredPlay = (innerHeight * 0.36f).coerceIn(40.dp, 72.dp)
    val titleLine = lineHeight(style.titleSizeSp)
    val header = if ((shows(APP_BADGE) || shows(OUTPUT)) && innerHeight >= preferredPlay + TRANSPORT_BUTTON + HEADER_HEIGHT + 8.dp) HEADER_HEIGHT else 0.dp
    val transport = innerHeight - header >= max(preferredPlay, titleLine) + TRANSPORT_BUTTON
    val play = min(preferredPlay, innerHeight - header - if (transport) TRANSPORT_BUTTON else 0.dp).coerceAtLeast(32.dp)
    val songHeight = innerHeight - header - (if (transport) TRANSPORT_BUTTON else 0.dp) - 4.dp
    val top = style.controls() == ControlsPosition.TOP
    Column(GlanceModifier.fillMaxSize().padding(pad)) {
        if (header > 0.dp) {
            Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                if (shows(APP_BADGE)) AppBadge(28.dp, tone = OnContainer)
                Spacer(GlanceModifier.defaultWeight())
                if (shows(OUTPUT)) OutputChip(tone = OnAccent, backgroundTone = AccentTone, maxWidth = innerWidth - 40.dp)
            }
        }
        if (top && transport) TransportRow()
        Spacer(GlanceModifier.defaultWeight())
        Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            TitleBlock(GlanceModifier.defaultWeight(), available = songHeight, width = innerWidth - play - 12.dp)
            Gap(12.dp)
            PlayControl(play)
        }
        Spacer(GlanceModifier.defaultWeight())
        if (!top && transport) TransportRow()
    }
}

@Composable
private fun WidgetScope.TransportRow() {
    val button = TRANSPORT_BUTTON
    val skips = listOf(PREVIOUS, NEXT).count(::shows)
    var times = shows(TIMES)
    var shuffle = shows(SHUFFLE)
    var repeat = shows(REPEAT)
    var like = shows(LIKE)
    fun bar(): Dp = innerWidth - button * (skips + (if (like) 1 else 0) + (if (shuffle) 1 else 0) + (if (repeat) 1 else 0)) - (if (times) TIME_WIDTH * 2 else 0.dp) - 8.dp
    val wantsBar = shows(PROGRESS)
    if (wantsBar && bar() < MIN_BAR) times = false
    if (bar() < 0.dp || wantsBar && bar() < MIN_BAR) repeat = false
    if (bar() < 0.dp || wantsBar && bar() < MIN_BAR) shuffle = false
    if (bar() < 0.dp || wantsBar && bar() < MIN_BAR) like = false
    Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        if (shows(PREVIOUS)) Control(R.drawable.ic_widget_previous, command(WidgetCommand.PREVIOUS), button, "Previous", plain = true)
        if (times) TimeText(TimeKind.ELAPSED, GlanceModifier.padding(horizontal = 6.dp))
        if (wantsBar && bar() >= MIN_BAR) ProgressLine(bar()) else Spacer(GlanceModifier.defaultWeight())
        if (times) TimeText(TimeKind.TOTAL, GlanceModifier.padding(horizontal = 6.dp))
        if (shows(NEXT)) Control(R.drawable.ic_widget_next, command(WidgetCommand.NEXT), button, "Next", plain = true)
        if (shuffle) {
            Control(R.drawable.ic_widget_shuffle, command(WidgetCommand.SHUFFLE), button, "Shuffle", plain = true, active = snapshot.shuffle)
        }
        if (repeat) {
            val icon = if (snapshot.repeatMode == NowPlayingSnapshot.REPEAT_ONE) R.drawable.ic_widget_repeat_one else R.drawable.ic_widget_repeat
            Control(icon, command(WidgetCommand.REPEAT), button, "Repeat", plain = true, active = snapshot.repeatMode != NowPlayingSnapshot.REPEAT_OFF)
        }
        if (like) LikeControl(button)
    }
}

@Composable
internal fun WidgetScope.ExpressiveLayout() = Frame {
    val groupButton = 44.dp
    val groupCount = 1 + listOf(PREVIOUS, NEXT).count(::shows)
    val groupWidth = groupButton * groupCount + (3 * (groupCount - 1)).dp + if (groupCount == 1) 12.dp else 0.dp
    val like = shows(LIKE) && innerWidth - groupWidth - 12.dp - groupButton >= if (shows(PROGRESS)) MIN_BAR else 0.dp
    val bar = innerWidth - groupWidth - 12.dp - if (like) groupButton else 0.dp
    val timesHeight = captionLine + 4.dp
    val titleLine = lineHeight(style.titleSizeSp)
    var header = if (shows(APP_BADGE) || shows(OUTPUT)) HEADER_HEIGHT else 0.dp
    var times = shows(TIMES) && shows(PROGRESS) && bar >= MIN_BAR && bar - 8.dp >= timeWidth() * 2 + 8.dp
    fun middle(): Dp = innerHeight - header - groupButton - (if (times) timesHeight else 0.dp) - 8.dp
    fun artRoom(): Dp = min(middle(), innerWidth * 0.4f)
    if (shows(ARTWORK) && artRoom() < 40.dp) times = false
    if (shows(ARTWORK) && artRoom() < 40.dp) header = 0.dp
    if (middle() < titleLine) times = false
    if (middle() < titleLine) header = 0.dp
    val art = if (shows(ARTWORK)) artRoom().takeIf { it >= 40.dp } ?: 0.dp else 0.dp
    val artEnd = style.art() == ArtSide.END
    val top = style.controls() == ControlsPosition.TOP
    Column(GlanceModifier.fillMaxSize().padding(pad)) {
        if (header > 0.dp) {
            Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                if (shows(APP_BADGE)) {
                    AppBadge(24.dp)
                    Gap(8.dp)
                    WText("Inami", TextRole.BODY, tone = AccentTone, bold = true, center = false)
                }
                Spacer(GlanceModifier.defaultWeight())
                if (shows(OUTPUT)) OutputChip(tone = AccentTone, backgroundTone = Tonal, maxWidth = innerWidth - 110.dp)
            }
        }
        if (top) {
            ExpressiveControls(groupButton, bar, times, like)
            Gap(4.dp)
        }
        Row(GlanceModifier.fillMaxWidth().defaultWeight(), verticalAlignment = Alignment.CenterVertically) {
            if (art > 0.dp && !artEnd) {
                Art(art)
                Gap(12.dp)
            }
            TitleBlock(
                GlanceModifier.defaultWeight(),
                titleTone = AccentTone,
                artistTone = SoftAccent,
                available = middle(),
                width = innerWidth - art - if (art > 0.dp) 12.dp else 0.dp,
            )
            if (art > 0.dp && artEnd) {
                Gap(12.dp)
                Art(art)
            }
        }
        if (!top) ExpressiveControls(groupButton, bar, times, like)
    }
}

@Composable
private fun WidgetScope.ExpressiveControls(groupButton: Dp, bar: Dp, times: Boolean, like: Boolean) {
    if (times) {
        Row(GlanceModifier.width(bar).padding(horizontal = 4.dp)) {
            TimeText(TimeKind.ELAPSED, tone = AccentTone)
            Spacer(GlanceModifier.defaultWeight())
            TimeText(TimeKind.TOTAL, tone = AccentTone)
        }
        Gap(4.dp)
    }
    Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        if (shows(PROGRESS) && bar >= MIN_BAR) ProgressLine(bar, trackTone = Tonal)
        Spacer(GlanceModifier.defaultWeight())
        if (like) LikeControl(groupButton)
        ButtonGroup(groupButton)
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
    val pill = 40.dp
    val wide = size.width > size.height * 1.45f
    if (wide) {
        val art = if (shows(ARTWORK)) min(innerHeight, innerWidth * 0.4f) else 0.dp
        val column = innerWidth - art - if (art > 0.dp) 16.dp else 0.dp
        var header = if (shows(LABEL) || shows(APP_BADGE)) 26.dp else 0.dp
        var progress = if (shows(PROGRESS)) progressHeight() + 6.dp else 0.dp
        fun songRoom() = innerHeight - header - progress - pill - 8.dp
        if (songRoom() < lineHeight(style.titleSizeSp)) header = 0.dp
        if (songRoom() < lineHeight(style.titleSizeSp)) progress = 0.dp
        Row(GlanceModifier.fillMaxSize().padding(pad), verticalAlignment = Alignment.CenterVertically) {
            if (art > 0.dp) {
                Art(art)
                Gap(16.dp)
            }
            Column(GlanceModifier.defaultWeight().fillMaxHeight()) {
                if (header > 0.dp) {
                    Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        if (shows(LABEL)) {
                            WText(style.label.trim() + " •", TextRole.LABEL, GlanceModifier.defaultWeight(), tone = OnContainerVariant, center = false)
                        } else {
                            Spacer(GlanceModifier.defaultWeight())
                        }
                        if (shows(APP_BADGE)) AppBadge(24.dp, tone = OnContainerVariant)
                    }
                }
                TitleBlock(GlanceModifier.fillMaxWidth(), titleLines = 2, available = songRoom(), width = column)
                if (progress > 0.dp) {
                    Gap(6.dp)
                    ProgressLine(column, fillTone = OnContainer)
                }
                Spacer(GlanceModifier.defaultWeight())
                PillAndOutput()
            }
        }
    } else {
        val song = lineHeight(style.titleSizeSp) + if (shows(ARTIST)) lineHeight(style.bodySizeSp) else 0.dp
        val art = if (shows(ARTWORK)) minOf(innerHeight * 0.48f, innerWidth * 0.56f, innerHeight - song - pill - 8.dp) else 0.dp
        Column(GlanceModifier.fillMaxSize().padding(pad)) {
            Row(GlanceModifier.fillMaxWidth()) {
                if (art >= 32.dp) Art(art)
                Spacer(GlanceModifier.defaultWeight())
                if (shows(APP_BADGE)) AppBadge(26.dp, tone = OnContainerVariant)
            }
            Spacer(GlanceModifier.defaultWeight())
            TitleBlock(GlanceModifier.fillMaxWidth(), titleLines = 1, width = innerWidth)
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

/** A labelled pill can't take an expressive polygon without stretching it, so those fall back to a full pill. */
@Composable
private fun WidgetScope.PillButton() {
    val height = 40.dp
    val filled = style.buttonEmphasis == ButtonEmphasis.FILLED
    val plain = style.buttonEmphasis == ButtonEmphasis.PLAIN
    val background = if (filled) AccentTone else OnContainer
    val foreground = if (filled) OnAccent else OnContainer
    val shape = style.buttonShape.takeUnless { it.isPolygon } ?: ButtonShape.CIRCLE
    val base = GlanceModifier.height(height)
    val shaped = if (plain) base else base.fill(this, buttonFill(shape, 110.dp, height), background, if (filled) 1f else 0.16f)
    Row(
        modifier = shaped.padding(horizontal = if (plain) 4.dp else 16.dp).onTap(toggle()),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Glyph(playIcon, 18.dp, foreground)
        Gap(6.dp)
        WText(playLabel, TextRole.BODY, tone = foreground, bold = true, center = false)
    }
}

@Composable
internal fun WidgetScope.GlassLayout() = Frame {
    val art = if (shows(ARTWORK)) minOf(innerHeight, innerWidth * 0.42f, innerWidth - 14.dp - GLASS_MIN_COLUMN).takeIf { it >= 40.dp } ?: 0.dp else 0.dp
    val artGap = if (art > 0.dp) 14.dp else 0.dp
    val column = innerWidth - art - artGap
    val output = if (shows(OUTPUT)) (if (column >= 160.dp) 40.dp else 32.dp) else 0.dp
    val titleRow = max(lineHeight(titleSizeFor(column - output)), output)
    val progress = if (shows(PROGRESS)) progressHeight() else 0.dp
    val timesHeight = captionLine + 6.dp
    val times = shows(TIMES) && innerHeight >= titleRow + progress + timesHeight + 40.dp
    val controlsRoom = innerHeight - titleRow - progress - (if (times) timesHeight else 0.dp) - 8.dp
    val play = minOf(52.dp, column * 0.3f, controlsRoom).coerceAtLeast(36.dp)
    val side = max(play * 0.85f, 32.dp)
    val gap = ((column - play - side * 2) / 4).coerceIn(4.dp, 16.dp)
    val previous = shows(PREVIOUS) && transportWidth(play, side, gap) <= column
    val artEnd = style.art() == ArtSide.END
    val top = style.controls() == ControlsPosition.TOP
    val controls: @Composable () -> Unit = {
        TransportControls(
            play,
            side = side,
            gap = gap,
            sidePlain = true,
            playPlain = true,
            previousIcon = R.drawable.ic_widget_rewind,
            nextIcon = R.drawable.ic_widget_forward,
            sideIconScale = 0.64f,
            playIconScale = 0.72f,
            previous = previous,
        )
    }
    Row(GlanceModifier.fillMaxSize().padding(pad), verticalAlignment = Alignment.CenterVertically) {
        if (art > 0.dp && !artEnd) {
            Art(art)
            Gap(artGap)
        }
        Column(GlanceModifier.defaultWeight().fillMaxHeight()) {
            if (top) {
                controls()
                Spacer(GlanceModifier.defaultWeight())
            }
            Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                TitleBlock(GlanceModifier.defaultWeight(), titleLines = 1, available = innerHeight - play - progress - 8.dp, width = column - output)
                if (output > 0.dp) {
                    Box(
                        GlanceModifier.size(output).fill(this@GlassLayout, Fill.Corner(output / 2), OnContainer, 0.14f).onTap(outputSwitcher()),
                        contentAlignment = Alignment.Center,
                    ) { Glyph(R.drawable.ic_widget_cast, output * 0.55f, OnContainer, description = "Choose output") }
                }
            }
            if (!top) {
                Spacer(GlanceModifier.defaultWeight())
                controls()
            }
            Spacer(GlanceModifier.defaultWeight())
            if (progress > 0.dp) ProgressLine(column, fillTone = OnContainer)
            if (times) {
                Gap(6.dp)
                Row(GlanceModifier.fillMaxWidth()) {
                    TimeText(TimeKind.ELAPSED)
                    Spacer(GlanceModifier.defaultWeight())
                    TimeText(TimeKind.REMAINING)
                }
            }
        }
        if (art > 0.dp && artEnd) {
            Gap(artGap)
            Art(art)
        }
    }
}

@Composable
internal fun WidgetScope.HistoryLayout() = Frame {
    val pill = min(52.dp, innerHeight - 44.dp).coerceAtLeast(36.dp)
    val button = min(36.dp, pill - 8.dp)
    val transportWidth = button * (1 + listOf(PREVIOUS, NEXT).count(::shows)) + 20.dp
    val progressWidth = innerWidth - transportWidth - 10.dp
    val progressPill = (shows(PROGRESS) || shows(TIMES)) && progressWidth >= 96.dp
    val times = shows(TIMES) && pill >= 48.dp
    Column(GlanceModifier.fillMaxSize().padding(pad)) {
        Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            TitleBlock(GlanceModifier.defaultWeight(), titleLines = 1, available = innerHeight - pill, width = innerWidth - 40.dp)
            if (shows(HISTORY)) Control(R.drawable.ic_widget_history, panelAction(WidgetPanel.HISTORY), 40.dp, "History", shape = ButtonShape.CIRCLE)
        }
        Spacer(GlanceModifier.defaultWeight())
        Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            if (progressPill) {
                Column(
                    GlanceModifier.width(progressWidth).height(pill).fill(this@HistoryLayout, Fill.Corner(pill / 2), OnContainer, 0.14f)
                        .padding(horizontal = 16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (shows(PROGRESS)) ProgressLine(progressWidth - 32.dp, fillTone = OnContainer)
                    if (times) {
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
                if (shows(PREVIOUS)) Control(R.drawable.ic_widget_rewind, command(WidgetCommand.PREVIOUS), button, "Previous", plain = true, iconScale = 0.6f)
                PlayControl(button, plain = true, iconScale = 0.62f)
                if (shows(NEXT)) Control(R.drawable.ic_widget_forward, command(WidgetCommand.NEXT), button, "Next", plain = true, iconScale = 0.6f)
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
            GlanceModifier.width(max(size.width * 0.52f, min(size.width - 12.dp, 170.dp))).fillMaxHeight()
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
    val cluster = minOf(size.height, size.width * 0.5f, size.width - 8.dp - pad * 2 - TILT_MIN_CARD).coerceAtLeast(TILT_MIN_CLUSTER)
    Row(GlanceModifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
        Column(
            GlanceModifier.defaultWeight().fillMaxHeight()
                .fill(this@TiltLayout, Fill.Corner(style.cornerRadiusDp.dp), { it.container }, style.backgroundOpacity / 100f)
                .padding(pad)
                .onTap(tap(style.tapAction)),
        ) {
            if (shows(APP_BADGE)) AppBadge(28.dp)
            Spacer(GlanceModifier.defaultWeight())
            TitleBlock(
                GlanceModifier.fillMaxWidth(),
                available = innerHeight - if (shows(APP_BADGE)) 36.dp else 0.dp,
                width = size.width - cluster - 8.dp - pad * 2,
            )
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
            .semantics { contentDescription = if (topLeft) "Previous" else "Next" }
            .onTap(command(if (topLeft) WidgetCommand.PREVIOUS else WidgetCommand.NEXT)),
        contentAlignment = if (topLeft) Alignment.TopStart else Alignment.BottomEnd,
    ) {
        Glyph(
            if (topLeft) R.drawable.ic_widget_previous else R.drawable.ic_widget_next,
            max(size * 0.32f, 16.dp),
            OnContainer,
            if (topLeft) GlanceModifier.padding(start = inset, top = inset) else GlanceModifier.padding(end = inset, bottom = inset),
        )
    }
}

@Composable
internal fun WidgetScope.LyricsLayout() = Frame {
    val header = if (shows(ARTWORK) || shows(ARTIST)) 32.dp else 0.dp
    val body = innerHeight - header
    val neighbour = lineHeight(style.bodySizeSp) + 6.dp
    val titleSp = titleSizeFor(innerWidth, snapshot.lyrics?.current.orEmpty())
    val neighbours = body >= lineHeight(titleSp) + neighbour * 2
    val currentLines = fitLines(body - if (neighbours) neighbour * 2 else 0.dp, titleSp, 3)
    Column(GlanceModifier.fillMaxSize().padding(pad), horizontalAlignment = Alignment.CenterHorizontally) {
        if (header > 0.dp) {
            Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                if (shows(ARTWORK)) {
                    Art(28.dp)
                    Gap(8.dp)
                }
                val line = if (shows(ARTIST) && snapshot.artist.isNotBlank()) "$title · ${snapshot.artist}" else title
                WText(line, TextRole.CAPTION, GlanceModifier.defaultWeight(), center = false)
                Glyph(R.drawable.ic_widget_lyrics, 18.dp, OnContainerVariant)
            }
        }
        Spacer(GlanceModifier.defaultWeight())
        val lyric = snapshot.lyrics
        when {
            !snapshot.hasMedia -> WText("Play something to see its lyrics", TextRole.BODY, center = true, maxLines = 2)
            lyric == null -> WText("No lyrics for this song", TextRole.BODY, center = true)
            else -> {
                if (neighbours) {
                    lyric.previous?.let {
                        WText(it, TextRole.BODY, maxLines = 1, center = true)
                        Gap(6.dp)
                    }
                }
                WText(lyric.current, TextRole.TITLE, maxLines = currentLines, center = true, bold = true, sizeSp = titleSp)
                if (neighbours) {
                    lyric.next?.let {
                        Gap(6.dp)
                        WText(it, TextRole.BODY, maxLines = 1, center = true)
                    }
                }
            }
        }
        Spacer(GlanceModifier.defaultWeight())
    }
}

private val MIN_BAR = 24.dp
private val GLASS_MIN_COLUMN = 140.dp
private val TILT_MIN_CARD = 80.dp
private val TILT_MIN_CLUSTER = 72.dp

private fun WidgetScope.timeWidth(): Dp {
    val chars = formatTime(snapshot.durationMs.coerceAtLeast(0L)).length.coerceAtLeast(5)
    return (chars * (style.bodySizeSp - 2).coerceAtLeast(9) * fontScale * GLYPH_WIDTH).dp
}
