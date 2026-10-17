package com.tanos.inami.feature.widget.glance.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp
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
            WText(title, TextRole.TITLE, GlanceModifier.defaultWeight(), maxLines = style.titleMaxLines, sizeSp = titleSizeFor(titleWidth))
        }
        Spacer(GlanceModifier.defaultWeight())
        Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            if (shows(ARTIST)) WText(artist, TextRole.BODY, GlanceModifier.defaultWeight(), tone = OnContainer, bold = true, center = false)
            else Spacer(GlanceModifier.defaultWeight())
            if (shows(TIMES)) TimeChip()
        }
    }
}

@Composable
internal fun WidgetScope.SquareLayout() = Frame {
    val play = (innerHeight * 0.3f).coerceIn(44.dp, 64.dp)
    Column(GlanceModifier.fillMaxSize().padding(pad)) {
        if (shows(APP_BADGE)) AppBadge(26.dp, tone = OnContainer)
        Spacer(GlanceModifier.defaultWeight())
        WText(title, TextRole.TITLE, maxLines = 2, center = false)
        if (shows(ARTIST)) WText(artist, TextRole.BODY, center = false)
        if (shows(PROGRESS)) {
            Gap(8.dp)
            ProgressLine(innerWidth, fillTone = OnContainer)
        }
        Gap(8.dp)
        Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            if (shows(PREVIOUS)) Control(R.drawable.ic_widget_previous, command(WidgetCommand.PREVIOUS), 36.dp, "Previous", plain = true)
            Spacer(GlanceModifier.defaultWeight())
            PlayControl(play)
            Spacer(GlanceModifier.defaultWeight())
            if (shows(NEXT)) Control(R.drawable.ic_widget_next, command(WidgetCommand.NEXT), 36.dp, "Next", plain = true)
        }
    }
}

@Composable
internal fun WidgetScope.MiniLayout() = Frame {
    Column(GlanceModifier.fillMaxSize().padding(pad)) {
        Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            if (shows(APP_BADGE)) AppBadge(28.dp, tone = OnContainer)
            Spacer(GlanceModifier.defaultWeight())
            if (shows(TIMES)) TimeChip()
        }
        Spacer(GlanceModifier.defaultWeight())
        val play = (innerHeight * 0.36f).coerceIn(40.dp, 56.dp)
        Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.Bottom) {
            TitleBlock(GlanceModifier.defaultWeight(), available = innerHeight - 38.dp, width = innerWidth - play - 8.dp)
            Gap(8.dp)
            PlayControl(play)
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
    Box(GlanceModifier.fillMaxSize(), contentAlignment = Alignment.BottomStart) {
        Image(
            ImageProvider(artwork.fade(tones.container)),
            contentDescription = null,
            modifier = GlanceModifier.fillMaxWidth().height(size.height * 0.7f),
            contentScale = ContentScale.FillBounds,
        )
    }
    Column(GlanceModifier.fillMaxSize().padding(pad)) {
        Spacer(GlanceModifier.defaultWeight())
        WText(title, TextRole.TITLE, maxLines = 2, center = false)
        if (shows(ARTIST)) WText(artist, TextRole.BODY, center = false)
        if (shows(PROGRESS)) {
            Gap(8.dp)
            ProgressLine(innerWidth, fillTone = OnContainer)
        }
        Gap(6.dp)
        Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            if (shows(PREVIOUS)) Control(R.drawable.ic_widget_previous, command(WidgetCommand.PREVIOUS), 36.dp, "Previous")
            Spacer(GlanceModifier.defaultWeight())
            PlayControl(44.dp)
            Spacer(GlanceModifier.defaultWeight())
            if (shows(NEXT)) Control(R.drawable.ic_widget_next, command(WidgetCommand.NEXT), 36.dp, "Next")
        }
    }
}
