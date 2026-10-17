package com.tanos.inami.feature.widget

import android.appwidget.AppWidgetManager
import android.content.Context
import android.content.Intent
import com.tanos.inami.feature.widget.studio.WidgetStudioActivity

object WidgetIntents {
    const val ACTION_OPEN_PLAYER = "com.tanos.inami.widget.OPEN_PLAYER"

    fun openApp(context: Context): Intent =
        (context.packageManager.getLaunchIntentForPackage(context.packageName) ?: Intent().setPackage(context.packageName))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)

    fun openPlayer(context: Context): Intent =
        openApp(context)
            .setAction(ACTION_OPEN_PLAYER)
            .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP)

    fun studio(context: Context): Intent = Intent(context, WidgetStudioActivity::class.java)

    fun editWidget(context: Context, appWidgetId: Int): Intent =
        studio(context)
            .setAction(AppWidgetManager.ACTION_APPWIDGET_CONFIGURE)
            .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, appWidgetId)
}
