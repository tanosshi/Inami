package com.tanos.inami.feature.widget.glance.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.max
import androidx.compose.ui.unit.min
import androidx.glance.GlanceModifier
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.ContentScale
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.size
import com.tanos.inami.feature.widget.R
import com.tanos.inami.feature.widget.model.ButtonShape
import com.tanos.inami.feature.widget.model.ControlsPosition
import com.tanos.inami.feature.widget.model.WidgetElement.APP_BADGE
import com.tanos.inami.feature.widget.model.WidgetElement.ARTIST
import com.tanos.inami.feature.widget.model.WidgetElement.ARTWORK
import com.tanos.inami.feature.widget.model.WidgetElement.NEXT
import com.tanos.inami.feature.widget.model.WidgetElement.PREVIOUS
import com.tanos.inami.feature.widget.model.WidgetElement.PROGRESS
import com.tanos.inami.feature.widget.model.WidgetElement.TIMES
import com.tanos.inami.feature.widget.sync.WidgetCommand

@Composable
internal fun WidgetScope.DiscLayout() = Frame {
    DiscCluster { side ->
        val disc = side * 0.86f
        Box(GlanceModifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Art(disc)
        }
        Box(GlanceModifier.fillMaxSize().padding(pad), contentAlignment = Alignment.BottomStart) {
            PlayControl(max(side * 0.36f, MIN_PLAY), primary = true)
        }
        if (shows(NEXT)) {
            Box(GlanceModifier.fillMaxSize().padding(pad), contentAlignment = Alignment.TopEnd) {
                Control(R.drawable.ic_widget_next, command(WidgetCommand.NEXT), max(side * 0.28f, MIN_SKIP), "Next", shape = ButtonShape.CIRCLE)
            }
        }
    }
}

@Composable
private fun WidgetScope.DiscCluster(content: @Composable (side: Dp) -> Unit) {
    val side = min(size.width, size.height)
    Box(GlanceModifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Box(GlanceModifier.size(side)) { content(side) }
    }
}

@Composable
internal fun WidgetScope.CardLayout() = Frame {
    val art = min(innerWidth, innerHeight) * 0.46f
    val footer = if (shows(ARTIST) || shows(TIMES)) 30.dp else 0.dp
    val beside = !shows(ARTWORK) || innerWidth - art - 16.dp >= MIN_TITLE_WIDTH
    Column(GlanceModifier.fillMaxSize().padding(pad)) {
        Row(GlanceModifier.fillMaxWidth()) {
            if (shows(ARTWORK)) {
                Box(GlanceModifier.size(art + 6.dp), contentAlignment = Alignment.BottomEnd) {
                    Box(GlanceModifier.fillMaxSize(), contentAlignment = Alignment.TopStart) { Art(art) }
                    if (shows(APP_BADGE)) {
                        Box(GlanceModifier.size(24.dp).fill(this@CardLayout, Fill.Corner(12.dp), { it.container }), contentAlignment = Alignment.Center) {
                            AppBadge(20.dp, tone = OnContainer, clickable = false)
                        }
                    }
                }
                if (beside) Gap(10.dp)
            }
            if (beside) {
                val titleWidth = innerWidth - if (shows(ARTWORK)) art + 16.dp else 0.dp
                val titleSp = titleSizeFor(titleWidth)
                WText(title, TextRole.TITLE, GlanceModifier.defaultWeight(), maxLines = fitLines(innerHeight - footer, titleSp, style.titleMaxLines), sizeSp = titleSp)
            }
        }
        if (!beside) {
            val titleSp = titleSizeFor(innerWidth)
            Gap(8.dp)
            WText(title, TextRole.TITLE, GlanceModifier.fillMaxWidth(), maxLines = fitLines(innerHeight - footer - art - 14.dp, titleSp, style.titleMaxLines), sizeSp = titleSp)
        }
        Spacer(GlanceModifier.defaultWeight())
        Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            if (shows(ARTIST)) {
                WText(artist, TextRole.BODY, GlanceModifier.defaultWeight(), tone = OnContainer, bold = true, center = false)
            } else {
                Spacer(GlanceModifier.defaultWeight())
            }
            if (shows(TIMES) && innerWidth >= timeChipWidth() + 48.dp) TimeChip()
        }
    }
}

private class StackBudget(scope: WidgetScope, play: Dp, badge: Dp, progress: Dp) {
    val play: Dp
    val badge: Dp
    val progress: Dp
    val song: Dp

    init {
        val titleLine = scope.lineHeight(scope.style.titleSizeSp)
        var fittedPlay = play
        var fittedBadge = badge
        var fittedProgress = progress
        fun room() = scope.innerHeight - fittedPlay - fittedBadge - fittedProgress - CONTROLS_GAP
        if (room() < titleLine) fittedBadge = 0.dp
        if (room() < titleLine) fittedProgress = 0.dp
        if (room() < titleLine) fittedPlay = max(MIN_PLAY, fittedPlay - (titleLine - room()))
        this.play = fittedPlay
        this.badge = fittedBadge
        this.progress = fittedProgress
        song = room()
    }
}

@Composable
internal fun WidgetScope.SquareLayout() = Frame {
    val budget = StackBudget(
        this,
        play = fittedPlay((innerHeight * 0.3f).coerceIn(MIN_PLAY, 64.dp)),
        badge = if (shows(APP_BADGE)) 30.dp else 0.dp,
        progress = if (shows(PROGRESS)) progressHeight() + 8.dp else 0.dp,
    )
    val pairSide = sideFor(budget.play)
    val previous = shows(PREVIOUS) && pairSide >= MIN_SIDE
    val side = if (previous) pairSide else minOf(36.dp, budget.play, innerWidth - budget.play - 8.dp)
    val top = style.controls() == ControlsPosition.TOP
    Column(GlanceModifier.fillMaxSize().padding(pad)) {
        if (budget.badge > 0.dp) AppBadge(26.dp, tone = OnContainer)
        if (top) {
            if (budget.badge > 0.dp) Gap(4.dp)
            TransportControls(budget.play, side = side, sidePlain = true, previous = previous)
        }
        Spacer(GlanceModifier.defaultWeight())
        TitleBlock(GlanceModifier.fillMaxWidth(), titleLines = 2, available = budget.song, width = innerWidth)
        if (budget.progress > 0.dp) {
            Gap(8.dp)
            ProgressLine(innerWidth, fillTone = OnContainer)
        }
        if (!top) {
            Gap(CONTROLS_GAP)
            TransportControls(budget.play, side = side, sidePlain = true, previous = previous)
        }
    }
}

@Composable
internal fun WidgetScope.MiniLayout() = Frame {
    val play = (innerHeight * 0.36f).coerceIn(MIN_PLAY, 56.dp)
    val chip = shows(TIMES) && innerWidth >= timeChipWidth() + if (shows(APP_BADGE)) 36.dp else 0.dp
    val header = if ((shows(APP_BADGE) || chip) && innerHeight >= play + 34.dp + lineHeight(style.titleSizeSp)) 34.dp else 0.dp
    // A narrow tile can't fit the song beside the button, so it stacks them instead.
    val controls = style.controls().takeUnless { it == ControlsPosition.BESIDE && innerWidth - play - 8.dp < MIN_TITLE_WIDTH } ?: ControlsPosition.BOTTOM
    Column(GlanceModifier.fillMaxSize().padding(pad)) {
        if (header > 0.dp) {
            Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                if (shows(APP_BADGE)) AppBadge(28.dp, tone = OnContainer)
                Spacer(GlanceModifier.defaultWeight())
                if (chip) TimeChip()
            }
        }
        when (controls) {
            ControlsPosition.BESIDE -> {
                Spacer(GlanceModifier.defaultWeight())
                Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.Bottom) {
                    TitleBlock(GlanceModifier.defaultWeight(), available = innerHeight - header, width = innerWidth - play - 8.dp)
                    Gap(8.dp)
                    PlayControl(play)
                }
            }
            ControlsPosition.TOP -> {
                if (header > 0.dp) Gap(4.dp)
                TransportControls(play)
                Spacer(GlanceModifier.defaultWeight())
                TitleBlock(GlanceModifier.fillMaxWidth(), available = innerHeight - header - play - CONTROLS_GAP, width = innerWidth)
            }
            ControlsPosition.BOTTOM -> {
                Spacer(GlanceModifier.defaultWeight())
                TitleBlock(GlanceModifier.fillMaxWidth(), available = innerHeight - header - play - CONTROLS_GAP, width = innerWidth)
                Gap(CONTROLS_GAP)
                TransportControls(play)
            }
        }
    }
}

@Composable
internal fun WidgetScope.VinylLayout() = Frame {
    DiscCluster { side ->
        val disc = side * 0.9f
        Box(GlanceModifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            SpinningImage(artwork.vinyl(art, artKey, px(disc)), disc, disc, GlanceModifier, tap(style.artTapAction), spin = style.spin)
        }
        Box(GlanceModifier.fillMaxSize().padding(pad), contentAlignment = Alignment.BottomEnd) {
            PlayControl(max(side * 0.32f, MIN_PLAY), shape = style.buttonShape)
        }
        if (shows(NEXT)) {
            Box(GlanceModifier.fillMaxSize().padding(pad), contentAlignment = Alignment.TopEnd) {
                Control(R.drawable.ic_widget_next, command(WidgetCommand.NEXT), max(side * 0.28f, MIN_SKIP), "Next", shape = ButtonShape.CIRCLE)
            }
        }
    }
}

@Composable
internal fun WidgetScope.PosterLayout() = Frame {
    val budget = StackBudget(
        this,
        play = fittedPlay((innerHeight * 0.28f).coerceIn(MIN_PLAY, 44.dp)),
        badge = 0.dp,
        progress = if (shows(PROGRESS)) progressHeight() + 8.dp else 0.dp,
    )
    val pairSide = sideFor(budget.play)
    val previous = shows(PREVIOUS) && pairSide >= MIN_SIDE
    val side = if (previous) pairSide else minOf(36.dp, budget.play, innerWidth - budget.play - 8.dp)
    val top = style.controls() == ControlsPosition.TOP
    Box(GlanceModifier.fillMaxSize(), contentAlignment = Alignment.BottomStart) {
        Image(
            ImageProvider(artwork.fade(tones.container)),
            contentDescription = null,
            modifier = GlanceModifier.fillMaxWidth().height(size.height * 0.7f),
            contentScale = ContentScale.FillBounds,
        )
    }
    Column(GlanceModifier.fillMaxSize().padding(pad)) {
        if (top) TransportControls(budget.play, side = side, previous = previous)
        Spacer(GlanceModifier.defaultWeight())
        TitleBlock(GlanceModifier.fillMaxWidth(), titleLines = 2, available = budget.song, width = innerWidth)
        if (budget.progress > 0.dp) {
            Gap(8.dp)
            ProgressLine(innerWidth, fillTone = OnContainer)
        }
        if (!top) {
            Gap(CONTROLS_GAP)
            TransportControls(budget.play, side = side, previous = previous)
        }
    }
}

private fun WidgetScope.sideFor(play: Dp): Dp = minOf(36.dp, play, (innerWidth - play - 16.dp) / 2)

private fun WidgetScope.fittedPlay(play: Dp): Dp =
    if (shows(NEXT)) min(play, max(MIN_PLAY, innerWidth - CONTROLS_GAP - MIN_SKIP)) else play

private val MIN_SIDE = 32.dp
private val MIN_SKIP = 32.dp
private val MIN_PLAY = 36.dp
private val CONTROLS_GAP = 8.dp
