package com.tanos.inami.feature.widget.glance

import android.appwidget.AppWidgetManager
import android.content.Context
import android.os.Build
import android.os.Bundle
import android.util.SizeF
import android.widget.RemoteViews
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.glance.appwidget.ExperimentalGlanceRemoteViewsApi
import androidx.glance.appwidget.GlanceRemoteViews
import androidx.core.os.BundleCompat
import kotlinx.coroutines.withTimeoutOrNull
import androidx.annotation.VisibleForTesting

/**
 * Builds widget views in one composition pass. A Glance session paces recompositions with a 5 Hz
 * frame clock and needs three of them per render, which held every tap ~0.4 s per widget.
 * Mirrors SizeMode.Exact: one layout per size the launcher reports.
 */
@OptIn(ExperimentalGlanceRemoteViewsApi::class)
internal object DirectWidgetRenderer {
    private val glance = GlanceRemoteViews()

    /** Tests render every widget at once and need longer. */
    @VisibleForTesting
    var renderTimeoutMs = 3_000L

    suspend fun render(context: Context, options: Bundle, content: @Composable () -> Unit): RemoteViews? {
        val sizes = sizesOf(options).ifEmpty { return null }
        suspend fun at(size: DpSize) = guarded { glance.compose(context, size, appWidgetOptions = options, content = content).remoteViews }
        return when {
            sizes.size == 1 -> at(sizes.single())
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.S ->
                RemoteViews(sizes.associate { size -> SizeF(size.width.value, size.height.value) to at(size) })
            else -> RemoteViews(at(sizes[0]), at(sizes[1]))
        }
    }

    suspend fun renderAt(context: Context, size: DpSize, content: @Composable () -> Unit): RemoteViews =
        guarded { glance.compose(context, size, content = content).remoteViews }

    /**
     * A render waiting on a frame would hold the engine's lock forever and freeze every widget, so a
     * stuck one fails instead and the widget keeps its last frame.
     */
    private suspend fun guarded(block: suspend () -> RemoteViews): RemoteViews =
        withTimeoutOrNull(renderTimeoutMs) { block() } ?: throw IllegalStateException("Widget render took over $renderTimeoutMs ms")

    private fun sizesOf(options: Bundle): List<DpSize> {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val reported = BundleCompat.getParcelableArrayList(options, AppWidgetManager.OPTION_APPWIDGET_SIZES, SizeF::class.java)
                ?.filter { it.width > 0f && it.height > 0f }
                ?.map { DpSize(it.width.dp, it.height.dp) }
                ?.distinct()
            if (!reported.isNullOrEmpty()) return reported
        }
        val minWidth = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH)
        val maxWidth = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH)
        val minHeight = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT)
        val maxHeight = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT)
        if (minWidth <= 0 || maxWidth <= 0 || minHeight <= 0 || maxHeight <= 0) return emptyList()
        return listOf(DpSize(maxWidth.dp, minHeight.dp), DpSize(minWidth.dp, maxHeight.dp)).distinct()
    }
}
