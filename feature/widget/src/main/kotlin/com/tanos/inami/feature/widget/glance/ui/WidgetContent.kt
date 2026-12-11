package com.tanos.inami.feature.widget.glance.ui

import android.graphics.Bitmap
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import android.appwidget.AppWidgetManager
import androidx.glance.LocalContext
import androidx.glance.LocalSize
import com.tanos.inami.feature.widget.glance.WidgetPanel
import com.tanos.inami.feature.widget.model.LyricWindow
import com.tanos.inami.feature.widget.model.NowPlayingSnapshot
import com.tanos.inami.feature.widget.model.QueueEntry
import com.tanos.inami.feature.widget.model.WidgetLayout
import com.tanos.inami.feature.widget.model.WidgetStyle
import com.tanos.inami.feature.widget.render.WidgetArtwork
import com.tanos.inami.feature.widget.render.WidgetPalette

@Composable
internal fun WidgetContent(
    style: WidgetStyle,
    snapshot: NowPlayingSnapshot,
    panel: WidgetPanel,
    artwork: WidgetArtwork,
    interactive: Boolean,
    lean: Boolean = false,
    appWidgetId: Int = AppWidgetManager.INVALID_APPWIDGET_ID,
    loadArtwork: Boolean = false,
) {
    val context = LocalContext.current
    val uri = snapshot.artworkUri
    var loaded by remember(uri) { mutableStateOf<Bitmap?>(null) }
    val cached = artwork.peek(uri) ?: loaded
    // and an effect there would wait for a frame that never comes.
    if (loadArtwork && cached == null && !artwork.isMissing(uri)) {
        LaunchedEffect(uri) { loaded = artwork.load(uri) }
    }
    val colors = remember(style.colors, snapshot.artSeed) { WidgetPalette.resolve(context, style.colors, snapshot.artSeed) }
    val scope = WidgetScope(
        context = context,
        style = style,
        snapshot = snapshot,
        colors = colors,
        artwork = artwork,
        art = cached ?: artwork.sample,
        artKey = if (cached != null) uri.orEmpty() else SAMPLE_KEY,
        size = LocalSize.current,
        panel = panel,
        interactive = interactive,
        lean = lean,
        appWidgetId = appWidgetId,
    )
    scope.Layout()
}

@Composable
private fun WidgetScope.Layout() = when (style.layout) {
    WidgetLayout.PIXEL -> PixelLayout()
    WidgetLayout.EXPRESSIVE -> ExpressiveLayout()
    WidgetLayout.NOW_PLAYING -> NowPlayingLayout()
    WidgetLayout.GLASS -> GlassLayout()
    WidgetLayout.HISTORY -> HistoryLayout()
    WidgetLayout.TILT -> TiltLayout()
    WidgetLayout.LYRICS -> LyricsLayout()
    WidgetLayout.DISC -> DiscLayout()
    WidgetLayout.CARD -> CardLayout()
    WidgetLayout.SQUARE -> SquareLayout()
    WidgetLayout.MINI -> MiniLayout()
    WidgetLayout.VINYL -> VinylLayout()
    WidgetLayout.POSTER -> PosterLayout()
    WidgetLayout.STRIP -> StripLayout()
    WidgetLayout.BAR -> BarLayout()
    WidgetLayout.COMPACT -> CompactLayout()
    WidgetLayout.BUBBLE -> BubbleLayout()
    WidgetLayout.SPLIT -> SplitLayout()
    WidgetLayout.PILL -> PillLayout()
    WidgetLayout.QUEUE -> QueueLayout()
}

private const val SAMPLE_KEY = "sample"

internal val SampleSnapshot = NowPlayingSnapshot(
    title = "Midnight City",
    artist = "M83",
    album = "Hurry Up, We're Dreaming",
    isPlaying = true,
    positionMs = 92_000L,
    durationMs = 243_000L,
    history = listOf(
        QueueEntry(0, "Wait", "M83"),
        QueueEntry(1, "Outro", "M83"),
    ),
    upNext = listOf(
        QueueEntry(3, "Reunion", "M83"),
        QueueEntry(4, "Steve McQueen", "M83"),
        QueueEntry(5, "Splendor", "M83"),
    ),
    lyrics = LyricWindow(
        previous = "Waiting in a car",
        current = "Waiting for a ride in the dark",
        next = "The night city grows",
    ),
    artSeed = 0xFF7E57C2,
    sessionActive = true,
)
