package com.tanos.inami.ambience

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import com.tanos.inami.model.AmbienceSound

object AmbienceIntents {
    const val ACTION_OPEN_AMBIENCE = "com.tanos.inami.action.OPEN_AMBIENCE"
    const val ACTION_QUICK_PANEL = "com.tanos.inami.action.AMBIENCE_QUICK"
    const val EXTRA_START_PLAYING = "com.tanos.inami.extra.AMBIENCE_START_PLAYING"
    const val EXTRA_SOUND = "com.tanos.inami.extra.AMBIENCE_SOUND"

    fun openAmbienceIntent(context: Context): Intent =
        (context.packageManager.getLaunchIntentForPackage(context.packageName) ?: Intent())
            .setPackage(context.packageName)
            .setAction(ACTION_OPEN_AMBIENCE)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)

    fun quickPanelIntent(context: Context, startPlaying: Boolean = false): Intent = Intent(ACTION_QUICK_PANEL)
        .setPackage(context.packageName)
        .putExtra(EXTRA_START_PLAYING, startPlaying)
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

    fun playSoundIntent(context: Context, sound: AmbienceSound): Intent =
        quickPanelIntent(context, startPlaying = true).putExtra(EXTRA_SOUND, sound.name)

    fun soundOf(intent: Intent): AmbienceSound? =
        intent.getStringExtra(EXTRA_SOUND)?.let { name -> AmbienceSound.entries.firstOrNull { it.name == name } }

    fun quickPanel(context: Context, startPlaying: Boolean = false): PendingIntent = PendingIntent.getActivity(
        context,
        if (startPlaying) REQUEST_QUICK_PLAY else REQUEST_QUICK,
        quickPanelIntent(context, startPlaying),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    private const val REQUEST_QUICK = 0x414E
    private const val REQUEST_QUICK_PLAY = 0x414F
}
