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
    val side = min(size.width, size.height)
    val disc = side * 0.86f
    Box(GlanceModifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Art(disc)
    }
    Box(GlanceModifier.fillMaxSize().padding(side * 0.02f), contentAlignment = Alignment.BottomStart) {
        PlayControl(side * 0.36f, primary = true)
    }
    if (shows(NEXT)) {
        Box(GlanceModifier.fillMaxSize().padding(side * 0.02f), contentAlignment = Alignment.TopEnd) {
            Control(R.drawable.ic_widget_next, command(WidgetCommand.NEXT), side * 0.28f, "Next", shape = ButtonShape.CIRCLE)
        }
    }
}

@Composable
internal fun WidgetScope.CardLayout() = Frame {
    val art = min(innerWidth, innerHeight) * 0.46f
    val footer = if (shows(ARTIST) || shows(TIMES)) 30.dp else 0.dp
    Column(GlanceModifier.fillMaxSize().padding(pad)) {
        Row(GlanceModifier.fillMaxWidth()) {
            if (shows(ARTWORK)) {
                Box(GlanceModifier.size(art + 6.dp), contentAlignment = Alignment.BottomEnd) {
                    Box(GlanceModifier.fillMaxSize(), contentAlignment = Alignment.TopStart) { Art(art) }
                    if (shows(APP_BADGE)) {
                        Box(GlanceModifier.size(24.dp).fill(this@CardLayout, Fill.Corner(12.dp), { it.container }), contentAlignment = Alignment.Center) {
                            AppBadge(20.dp, tone = OnContainer)
                        }
                    }
                }
                Gap(10.dp)
            }
            val titleWidth = innerWidth - if (shows(ARTWORK)) art + 16.dp else 0.dp
            val titleSp = titleSizeFor(titleWidth)
            WText(title, TextRole.TITLE, GlanceModifier.defaultWeight(), maxLines = fitLines(innerHeight - footer, titleSp, style.titleMaxLines), sizeSp = titleSp)
        }
        Spacer(GlanceModifier.defaultWeight())
        Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            if (shows(ARTIST)) {
                WText(artist, TextRole.BODY, GlanceModifier.defaultWeight(), tone = OnContainer, bold = true, center = false)
            } else {
                Spacer(GlanceModifier.defaultWeight())
            }
            if (shows(TIMES) && innerWidth >= 120.dp) TimeChip()
        }
    }
}

/**
 * Vertical room of a stacked square layout. Small or large-font widgets drop the badge, then the
 * progress line, then shrink the play button, so the song always keeps a line and nothing clips.
 */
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
        play = (innerHeight * 0.3f).coerceIn(MIN_PLAY, 64.dp),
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
    val header = if ((shows(APP_BADGE) || shows(TIMES)) && innerHeight >= play + 34.dp + lineHeight(style.titleSizeSp)) 34.dp else 0.dp
    Column(GlanceModifier.fillMaxSize().padding(pad)) {
        if (header > 0.dp) {
            Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                if (shows(APP_BADGE)) AppBadge(28.dp, tone = OnContainer)
                Spacer(GlanceModifier.defaultWeight())
                if (shows(TIMES)) TimeChip()
            }
        }
        when (style.controls()) {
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
    val side = min(size.width, size.height)
    val disc = side * 0.9f
    Box(GlanceModifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        SpinningImage(artwork.vinyl(art, artKey, px(disc)), disc, disc, GlanceModifier, tap(style.artTapAction), spin = style.spin)
    }
    Box(GlanceModifier.fillMaxSize(), contentAlignment = Alignment.BottomEnd) {
        PlayControl(side * 0.32f, shape = style.buttonShape)
    }
    if (shows(NEXT)) {
        Box(GlanceModifier.fillMaxSize(), contentAlignment = Alignment.TopEnd) {
            Control(R.drawable.ic_widget_next, command(WidgetCommand.NEXT), side * 0.24f, "Next", shape = ButtonShape.CIRCLE)
        }
    }
}

@Composable
internal fun WidgetScope.PosterLayout() = Frame {
    val budget = StackBudget(
        this,
        play = (innerHeight * 0.28f).coerceIn(MIN_PLAY, 44.dp),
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

/** Skip buttons shrink toward [MIN_SIDE] before the previous button is dropped. */
private fun WidgetScope.sideFor(play: Dp): Dp = minOf(36.dp, play, (innerWidth - play - 16.dp) / 2)

private val MIN_SIDE = 24.dp
private val MIN_PLAY = 36.dp
private val CONTROLS_GAP = 8.dp
