package com.tanos.inami.provider.soulseek.presence

import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.ServiceCompat
import com.tanos.inami.common.ApplicationScope
import com.tanos.inami.common.countOf
import com.tanos.inami.provider.soulseek.chat.SoulseekNotifications
import com.tanos.inami.provider.soulseek.network.soulseek.SoulseekNetworkState
import com.tanos.inami.provider.soulseek.network.soulseek.UploadPhase
import com.tanos.inami.provider.soulseek.share.SoulseekShareIndex
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import javax.inject.Inject

@AndroidEntryPoint
class SoulseekShareService : Service() {
    @Inject internal lateinit var notifications: SoulseekNotifications
    @Inject internal lateinit var index: SoulseekShareIndex
    @Inject internal lateinit var networkState: SoulseekNetworkState
    @Inject @ApplicationScope lateinit var scope: CoroutineScope

    private var updates: Job? = null

    override fun onCreate() {
        super.onCreate()
        running = true
        ServiceCompat.startForeground(
            this,
            SoulseekNotifications.SHARING_NOTIFICATION_ID,
            notification(index.state.value.files, 0),
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE else 0,
        )
        updates = scope.launch {
            combine(index.state, networkState.uploads) { share, uploads ->
                share.files to uploads.count { it.phase == UploadPhase.SENDING }
            }.distinctUntilChanged().collect { (files, active) ->
                runCatching {
                    getSystemService(android.app.NotificationManager::class.java)
                        ?.notify(SoulseekNotifications.SHARING_NOTIFICATION_ID, notification(files, active))
                }
            }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int = START_NOT_STICKY

    override fun onDestroy() {
        updates?.cancel()
        running = false
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun notification(files: Int, uploads: Int) = notifications.sharingBuilder()
        .setContentTitle("Sharing on Soulseek")
        .setContentText(
            buildString {
                append(countOf(files, "file"))
                if (uploads > 0) append(" · $uploads ${if (uploads == 1) "upload" else "uploads"}")
            },
        )
        .build()

    companion object {
        @Volatile
        var running: Boolean = false
            private set
    }
}
