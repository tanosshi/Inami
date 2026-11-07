package com.tanos.inami.feature.widget.glance

import android.content.Context
import android.content.Intent
import android.media.MediaRouter2
import android.os.Build
import androidx.glance.GlanceId
import androidx.glance.action.ActionParameters
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.action.ActionCallback
import androidx.glance.appwidget.state.updateAppWidgetState
import com.tanos.inami.feature.widget.di.widgetEntryPoint
import com.tanos.inami.feature.widget.model.ColorSource
import com.tanos.inami.feature.widget.model.WidgetBackground
import com.tanos.inami.feature.widget.sync.WidgetCommand
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal object WidgetActionKeys {
    val Command = ActionParameters.Key<String>("command")
    val QueueIndex = ActionParameters.Key<Int>("queue_index")
    val Panel = ActionParameters.Key<Int>("panel")
    val Toggle = ActionParameters.Key<String>("toggle")
}

class PlayerCommandAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        val command = parameters[WidgetActionKeys.Command]
            ?.let { name -> WidgetCommand.entries.firstOrNull { it.name == name } }
            ?: return
        context.widgetEntryPoint().commands().run(command, parameters[WidgetActionKeys.QueueIndex] ?: -1)
    }
}

class PanelAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        val target = parameters[WidgetActionKeys.Panel] ?: WidgetPanel.NONE.ordinal
        updateAppWidgetState(context, glanceId) { prefs ->
            val current = prefs[WidgetStateKeys.Panel] ?: WidgetPanel.NONE.ordinal
            prefs[WidgetStateKeys.Panel] = if (current == target) WidgetPanel.NONE.ordinal else target
        }
        context.widgetEntryPoint().engine().redraw(GlanceAppWidgetManager(context).getAppWidgetId(glanceId))
    }
}

class OutputSwitcherAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        withContext(Dispatchers.Main.immediate) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE &&
                MediaRouter2.getInstance(context).showSystemOutputSwitcher()
            ) {
                return@withContext
            }
            context.sendBroadcast(
                Intent(SYSTEM_OUTPUT_DIALOG)
                    .setPackage(SYSTEM_UI_PACKAGE)
                    .putExtra(EXTRA_PACKAGE_NAME, context.packageName),
            )
        }
    }

    private companion object {
        const val SYSTEM_OUTPUT_DIALOG = "com.android.systemui.action.LAUNCH_MEDIA_OUTPUT_DIALOG"
        const val SYSTEM_UI_PACKAGE = "com.android.systemui"
        const val EXTRA_PACKAGE_NAME = "package_name"
    }
}

class QuickToggleAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        val toggle = parameters[WidgetActionKeys.Toggle] ?: return
        val appWidgetId = GlanceAppWidgetManager(context).getAppWidgetId(glanceId)
        val entryPoint = context.widgetEntryPoint()
        entryPoint.repository().updateInstance(appWidgetId) { style ->
            when (toggle) {
                TOGGLE_BACKGROUND -> style.copy(
                    background = if (style.background == WidgetBackground.SOLID) WidgetBackground.ARTWORK_BLUR else WidgetBackground.SOLID,
                )
                TOGGLE_TINT -> style.copy(
                    colors = style.colors.copy(
                        source = if (style.colors.source == ColorSource.ARTWORK) ColorSource.SYSTEM else ColorSource.ARTWORK,
                    ),
                )
                else -> style
            }
        }
        entryPoint.engine().requestPush()
    }

    companion object {
        const val TOGGLE_BACKGROUND = "background"
        const val TOGGLE_TINT = "tint"
    }
}
