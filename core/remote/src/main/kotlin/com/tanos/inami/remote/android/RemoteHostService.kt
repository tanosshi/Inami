package com.tanos.inami.remote.android

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.os.IBinder
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject

/** Optional foreground lifetime for the LAN listener; never creates a playback session or player. */
@AndroidEntryPoint
class RemoteHostService : Service() {
    @Inject lateinit var controller: RemoteHostController

    override fun onCreate() {
        super.onCreate()
        val manager = getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(NotificationChannel(CHANNEL, "Remote access", NotificationManager.IMPORTANCE_LOW))
        val launch = packageManager.getLaunchIntentForPackage(packageName)?.let {
            PendingIntent.getActivity(this, 0, it, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        }
        startForeground(ID, Notification.Builder(this, CHANNEL)
            .setSmallIcon(android.R.drawable.ic_media_play)
            .setContentTitle("Inami Remote access")
            .setContentText("Available to your paired devices on this network")
            .setContentIntent(launch).setOngoing(true).build())
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (!com.tanos.inami.remote.RemoteFeatures.ENABLED || !controller.enabled || !controller.settingsStore.settings.value.keepAvailableInBackground) stopSelf()
        return START_NOT_STICKY
    }
    override fun onBind(intent: Intent?): IBinder? = null

    companion object { private const val CHANNEL = "inami_remote_host"; private const val ID = 4701 }
}
