package com.tanos.inami.feature.widget.studio

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.tanos.inami.feature.widget.data.WidgetJson
import com.tanos.inami.feature.widget.di.widgetEntryPoint
import com.tanos.inami.feature.widget.model.WidgetStyle
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class WidgetPinReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val appWidgetId = intent.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID)
        val style = intent.getStringExtra(EXTRA_STYLE)?.let {
            runCatching { WidgetJson.decodeFromString(WidgetStyle.serializer(), it) }.getOrNull()
        }
        if (appWidgetId == AppWidgetManager.INVALID_APPWIDGET_ID || style == null) return
        val pending = goAsync()
        val entryPoint = context.widgetEntryPoint()
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                entryPoint.repository().setInstanceStyle(appWidgetId, style)
                entryPoint.engine().onWidgetsChanged()
                entryPoint.engine().requestPush()
            } finally {
                pending.finish()
            }
        }
    }

    companion object {
        private const val EXTRA_STYLE = "com.tanos.inami.widget.STYLE"

        fun callback(context: Context, style: WidgetStyle): PendingIntent {
            val intent = Intent(context, WidgetPinReceiver::class.java)
                .putExtra(EXTRA_STYLE, WidgetJson.encodeToString(WidgetStyle.serializer(), style))
            return PendingIntent.getBroadcast(
                context,
                style.id.hashCode(),
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE,
            )
        }
    }
}
