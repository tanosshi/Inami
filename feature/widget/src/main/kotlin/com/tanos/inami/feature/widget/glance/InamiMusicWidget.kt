package com.tanos.inami.feature.widget.glance

import android.content.Context
import androidx.compose.runtime.remember
import androidx.datastore.preferences.core.Preferences
import androidx.glance.GlanceId
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.provideContent
import androidx.glance.currentState
import androidx.glance.state.GlanceStateDefinition
import androidx.glance.state.PreferencesGlanceStateDefinition
import com.tanos.inami.feature.widget.data.defaultLayout
import com.tanos.inami.feature.widget.di.widgetEntryPoint
import com.tanos.inami.feature.widget.glance.ui.SampleSnapshot
import com.tanos.inami.feature.widget.glance.ui.WidgetContent
import com.tanos.inami.feature.widget.model.WidgetFamily
import com.tanos.inami.feature.widget.model.WidgetPresets

class InamiMusicWidget(private val family: WidgetFamily) : GlanceAppWidget() {

    override val sizeMode: SizeMode = SizeMode.Exact

    override val stateDefinition: GlanceStateDefinition<*> = PreferencesGlanceStateDefinition

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val entryPoint = context.widgetEntryPoint()
        val engine = entryPoint.engine().also { it.start() }
        val artwork = entryPoint.artwork()
        val appWidgetId = GlanceAppWidgetManager(context).getAppWidgetId(id)
        val initialStyle = entryPoint.repository().styleFor(appWidgetId, family)
        val initialSnapshot = engine.currentSnapshot()
        artwork.load(initialSnapshot.artworkUri)
        provideContent {
            val prefs = currentState<Preferences>()
            val styleJson = prefs[WidgetStateKeys.Style]
            val snapshotJson = prefs[WidgetStateKeys.Snapshot]
            val style = remember(styleJson) { decodeStyle(styleJson) } ?: initialStyle
            val snapshot = remember(snapshotJson) { decodeSnapshot(snapshotJson) } ?: initialSnapshot
            WidgetContent(style, snapshot, prefs.panel(), artwork, interactive = true)
        }
    }

    override suspend fun providePreview(context: Context, widgetCategory: Int) {
        val artwork = context.widgetEntryPoint().artwork()
        val style = WidgetPresets.defaultFor(family.defaultLayout())
        provideContent {
            WidgetContent(style, SampleSnapshot, WidgetPanel.NONE, artwork, interactive = false)
        }
    }

    companion object {
        fun forGlanceId(context: Context, glanceId: GlanceId): InamiMusicWidget {
            val appWidgetId = GlanceAppWidgetManager(context).getAppWidgetId(glanceId)
            return InamiMusicWidget(WidgetReceivers.familyOf(context, appWidgetId))
        }
    }
}
