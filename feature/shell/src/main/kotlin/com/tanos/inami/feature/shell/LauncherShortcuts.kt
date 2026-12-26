package com.tanos.inami.feature.shell

import android.app.Activity
import android.content.Context
import android.content.Intent
import androidx.core.content.pm.ShortcutInfoCompat
import androidx.core.content.pm.ShortcutManagerCompat
import androidx.core.graphics.drawable.IconCompat

/**
 * Search and shuffle on a long press of the app icon, ahead of the Ambience sounds. They are published from code
 * because an icon variant has its own launcher entry, and a new one starts without shortcuts.
 */
object LauncherShortcuts {
    const val ACTION_SEARCH = "com.tanos.inami.action.SEARCH"
    const val ACTION_SHUFFLE_ALL = "com.tanos.inami.action.SHUFFLE_ALL"

    fun publish(context: Context, activity: Class<out Activity>) {
        val shortcuts = listOf(
            shortcut(context, activity, 0, ACTION_SEARCH, R.string.shortcut_search, R.drawable.ic_shortcut_search),
            shortcut(context, activity, 1, ACTION_SHUFFLE_ALL, R.string.shortcut_shuffle_all, R.drawable.ic_shortcut_shuffle),
        )
        ShortcutManagerCompat.addDynamicShortcuts(context, shortcuts)
    }

    private fun shortcut(context: Context, activity: Class<out Activity>, rank: Int, action: String, label: Int, icon: Int) =
        ShortcutInfoCompat.Builder(context, action)
            .setShortLabel(context.getString(label))
            .setIcon(IconCompat.createWithResource(context, icon))
            .setIntent(Intent(action).setClass(context, activity).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP))
            .setRank(rank)
            .build()
}
