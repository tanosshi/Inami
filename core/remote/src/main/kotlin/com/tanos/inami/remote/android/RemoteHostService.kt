package com.tanos.inami.remote.android

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.os.IBinder
import com.tanos.inami.common.ApplicationScope
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import javax.inject.Inject

/** Optional foreground lifetime for the LAN listener; never creates a playback session or player. */
@AndroidEntryPoint
class RemoteHostService : Service() {
    @Inject lateinit var controller: RemoteHostController
    @Inject @ApplicationScope lateinit var scope: CoroutineScope

    override fun onCreate() {
        super.onCreate()
        val manager = getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(NotificationChannel(CHANNEL, "Remote access", NotificationManager.IMPORTANCE_LOW))
        val flags = PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        val open = packageManager.getLaunchIntentForPackage(packageName)?.setAction(ACTION_OPEN_REMOTE)
            ?.let { PendingIntent.getActivity(this, ID, it, flags) }
        val turnOff = PendingIntent.getService(
            this,
            ID,
            Intent(this, RemoteHostService::class.java).setAction(ACTION_TURN_OFF),
            flags,
        )
        startForeground(ID, Notification.Builder(this, CHANNEL)
            .setSmallIcon(com.tanos.inami.common.R.drawable.ic_notification_app)
            .setContentTitle("Remote access is on")
            .setContentText("Available to your paired devices on this network")
            .setContentIntent(open)
            .addAction(Notification.Action.Builder(null, "Turn off", turnOff).build())
            .setOngoing(true)
            .build())
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        // The controller outlives this service, which it stops itself as part of turning off.
        if (intent?.action == ACTION_TURN_OFF) scope.launch { controller.stop() }
        if (!controller.enabled || !controller.settingsStore.settings.value.keepAvailableInBackground) stopSelf()
        return START_NOT_STICKY
    }
    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        const val ACTION_OPEN_REMOTE = "com.tanos.inami.action.OPEN_REMOTE"
        private const val ACTION_TURN_OFF = "com.tanos.inami.action.REMOTE_TURN_OFF"
        private const val CHANNEL = "inami_remote_host"
        private const val ID = 4701
    }
}
