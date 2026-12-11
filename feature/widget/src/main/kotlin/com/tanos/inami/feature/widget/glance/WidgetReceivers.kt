package com.tanos.inami.feature.widget.glance

import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.os.Bundle
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import com.tanos.inami.feature.widget.di.widgetEntryPoint
import com.tanos.inami.feature.widget.model.WidgetFamily

abstract class InamiWidgetReceiver(private val family: WidgetFamily) : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = InamiMusicWidget(family)

    /*
     * Glance's own update and resize start a session that reads the widget's state once and keeps it,
     * so a resize redrew whatever look the widget had when that session began. Every frame comes from
     * the sync engine instead, which reads the stored style each time.
     */
    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        val engine = context.widgetEntryPoint().engine()
        engine.onWidgetsChanged()
        engine.requestPush()
    }

    override fun onAppWidgetOptionsChanged(context: Context, appWidgetManager: AppWidgetManager, appWidgetId: Int, newOptions: Bundle) {
        val engine = context.widgetEntryPoint().engine().also { it.start() }
        val pending = goAsync()
        redrawScope.launch {
            try {
                engine.redraw(appWidgetId)
            } finally {
                pending.finish()
            }
        }
    }

    override fun onDeleted(context: Context, appWidgetIds: IntArray) {
        super.onDeleted(context, appWidgetIds)
        context.widgetEntryPoint().engine().onWidgetsRemoved(appWidgetIds.toList())
    }

    override fun onEnabled(context: Context) {
        super.onEnabled(context)
        context.widgetEntryPoint().engine().onWidgetsChanged()
    }

    override fun onDisabled(context: Context) {
        super.onDisabled(context)
        context.widgetEntryPoint().engine().onWidgetsChanged()
    }
}

private val redrawScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

class SquareWidgetReceiver : InamiWidgetReceiver(WidgetFamily.SQUARE)

class WideWidgetReceiver : InamiWidgetReceiver(WidgetFamily.WIDE)

class LargeWidgetReceiver : InamiWidgetReceiver(WidgetFamily.LARGE)

class QueueWidgetReceiver : InamiWidgetReceiver(WidgetFamily.TALL)

object WidgetReceivers {
    val byFamily: Map<WidgetFamily, Class<out InamiWidgetReceiver>> = mapOf(
        WidgetFamily.SQUARE to SquareWidgetReceiver::class.java,
        WidgetFamily.WIDE to WideWidgetReceiver::class.java,
        WidgetFamily.LARGE to LargeWidgetReceiver::class.java,
        WidgetFamily.TALL to QueueWidgetReceiver::class.java,
    )

    fun installed(context: Context): Map<Int, WidgetFamily> {
        val manager = AppWidgetManager.getInstance(context) ?: return emptyMap()
        return buildMap {
            byFamily.forEach { (family, receiver) ->
                manager.getAppWidgetIds(ComponentName(context, receiver)).forEach { put(it, family) }
            }
        }
    }

    fun familyOf(context: Context, appWidgetId: Int): WidgetFamily {
        val provider = AppWidgetManager.getInstance(context)?.getAppWidgetInfo(appWidgetId)?.provider?.className
        return byFamily.entries.firstOrNull { it.value.name == provider }?.key ?: WidgetFamily.LARGE
    }
}
