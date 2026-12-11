package com.tanos.inami.feature.widget.glance

import android.appwidget.AppWidgetManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.media.MediaRouter2
import android.net.Uri
import android.os.Build
import android.util.Log
import androidx.glance.GlanceId
import androidx.glance.action.ActionParameters
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.action.ActionCallback
import androidx.glance.appwidget.state.updateAppWidgetState
import com.tanos.inami.feature.widget.di.widgetEntryPoint
import com.tanos.inami.feature.widget.model.ColorSource
import com.tanos.inami.feature.widget.model.WidgetBackground
import com.tanos.inami.feature.widget.sync.WidgetCommand
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal object WidgetActionKeys {
    val Command = ActionParameters.Key<String>("command")
    val QueueIndex = ActionParameters.Key<Int>("queue_index")
    val Panel = ActionParameters.Key<Int>("panel")
    val Toggle = ActionParameters.Key<String>("toggle")
}

internal enum class WidgetActionKind { COMMAND, PANEL, TOGGLE, OUTPUT }

class WidgetActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val data = intent.data ?: return
        val kind = WidgetActionKind.entries.firstOrNull { it.name == data.host } ?: return
        val segments = data.pathSegments
        val appWidgetId = segments.getOrNull(0)?.toIntOrNull() ?: AppWidgetManager.INVALID_APPWIDGET_ID
        val argument = segments.getOrNull(1).orEmpty()
        val index = segments.getOrNull(2)?.toIntOrNull() ?: -1
        val pending = goAsync()
        actionScope.launch {
            try {
                WidgetActionHandler.handle(context.applicationContext, kind, appWidgetId, argument, index)
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                Log.w(TAG, "Widget action $kind failed", error)
            } finally {
                pending.finish()
            }
        }
    }

    internal companion object {
        private const val TAG = "InamiWidgets"
        private const val SCHEME = "inami-widget"
        private val actionScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

        fun intent(context: Context, kind: WidgetActionKind, appWidgetId: Int, argument: String = "", index: Int = -1): Intent =
            Intent(context, WidgetActionReceiver::class.java).setData(
                Uri.Builder()
                    .scheme(SCHEME)
                    .authority(kind.name)
                    .appendPath(appWidgetId.toString())
                    .appendPath(argument)
                    .appendPath(index.toString())
                    .build(),
            )
    }
}

internal object WidgetActionHandler {
    const val TOGGLE_BACKGROUND = "background"
    const val TOGGLE_TINT = "tint"

    suspend fun handle(context: Context, kind: WidgetActionKind, appWidgetId: Int, argument: String, index: Int) {
        when (kind) {
            WidgetActionKind.COMMAND -> {
                val command = WidgetCommand.entries.firstOrNull { it.name == argument } ?: return
                context.widgetEntryPoint().commands().run(command, index)
            }
            WidgetActionKind.PANEL -> togglePanel(context, appWidgetId, index)
            WidgetActionKind.TOGGLE -> quickToggle(context, appWidgetId, argument)
            WidgetActionKind.OUTPUT -> showOutputSwitcher(context)
        }
    }

    suspend fun togglePanel(context: Context, appWidgetId: Int, target: Int) {
        val glanceId = runCatching { GlanceAppWidgetManager(context).getGlanceIdBy(appWidgetId) }.getOrNull() ?: return
        updateAppWidgetState(context, glanceId) { prefs ->
            val current = prefs[WidgetStateKeys.Panel] ?: WidgetPanel.NONE.ordinal
            prefs[WidgetStateKeys.Panel] = if (current == target) WidgetPanel.NONE.ordinal else target
        }
        context.widgetEntryPoint().engine().redraw(appWidgetId)
    }

    suspend fun quickToggle(context: Context, appWidgetId: Int, toggle: String) {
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

    suspend fun showOutputSwitcher(context: Context) = withContext(Dispatchers.Main.immediate) {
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

    private const val SYSTEM_OUTPUT_DIALOG = "com.android.systemui.action.LAUNCH_MEDIA_OUTPUT_DIALOG"
    private const val SYSTEM_UI_PACKAGE = "com.android.systemui"
    private const val EXTRA_PACKAGE_NAME = "package_name"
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
        val appWidgetId = GlanceAppWidgetManager(context).getAppWidgetId(glanceId)
        WidgetActionHandler.togglePanel(context, appWidgetId, parameters[WidgetActionKeys.Panel] ?: WidgetPanel.NONE.ordinal)
    }
}

class OutputSwitcherAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        WidgetActionHandler.showOutputSwitcher(context)
    }
}

class QuickToggleAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        val toggle = parameters[WidgetActionKeys.Toggle] ?: return
        WidgetActionHandler.quickToggle(context, GlanceAppWidgetManager(context).getAppWidgetId(glanceId), toggle)
    }
}
