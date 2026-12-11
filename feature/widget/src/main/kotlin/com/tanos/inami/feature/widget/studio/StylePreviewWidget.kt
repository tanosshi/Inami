package com.tanos.inami.feature.widget.studio

import android.content.Context
import android.widget.RemoteViews
import androidx.compose.ui.unit.DpSize
import androidx.glance.GlanceId
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.SizeMode
import com.tanos.inami.feature.widget.glance.DirectWidgetRenderer
import androidx.glance.appwidget.provideContent
import androidx.glance.state.GlanceStateDefinition
import com.tanos.inami.feature.widget.glance.WidgetPanel
import com.tanos.inami.feature.widget.glance.ui.WidgetContent
import com.tanos.inami.feature.widget.model.NowPlayingSnapshot
import com.tanos.inami.feature.widget.model.WidgetStyle
import com.tanos.inami.feature.widget.render.WidgetArtwork

internal class StylePreviewWidget(
    private val style: WidgetStyle,
    private val snapshot: NowPlayingSnapshot,
    private val artwork: WidgetArtwork,
    private val panel: WidgetPanel = WidgetPanel.NONE,
) : GlanceAppWidget() {
    override val sizeMode: SizeMode = SizeMode.Exact

    override val stateDefinition: GlanceStateDefinition<*>? = null

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        provideContent { WidgetContent(style, snapshot, panel, artwork, interactive = false) }
    }

    override suspend fun providePreview(context: Context, widgetCategory: Int) {
        provideContent { WidgetContent(style, snapshot, panel, artwork, interactive = false) }
    }

    suspend fun render(context: Context, size: DpSize): RemoteViews {
        artwork.load(snapshot.artworkUri)
        return DirectWidgetRenderer.renderAt(context, size) { WidgetContent(style, snapshot, panel, artwork, interactive = false) }
    }
}
