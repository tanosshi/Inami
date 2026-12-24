package com.tanos.inami.data.work

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import androidx.work.ForegroundInfo
import com.tanos.inami.data.ACTION_OPEN_DOWNLOADS
import java.util.UUID

internal fun downloadForegroundInfo(
    context: Context,
    workId: UUID,
    title: String,
    progress: Float?,
): ForegroundInfo {
    val manager = context.getSystemService(NotificationManager::class.java)
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
        manager.createNotificationChannel(
            NotificationChannel(DOWNLOAD_CHANNEL_ID, "Downloads", NotificationManager.IMPORTANCE_LOW),
        )
    }
    val openDownloadsIntent = context.packageManager
        .getLaunchIntentForPackage(context.packageName)
        ?.apply { action = ACTION_OPEN_DOWNLOADS }
        ?: Intent()
    val contentIntent = PendingIntent.getActivity(
        context,
        OPEN_DOWNLOADS_REQUEST_CODE,
        openDownloadsIntent,
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )
    val percent = progress?.let { (it.coerceIn(0f, 1f) * 100).toInt() }
    val label = title.takeIf(String::isNotBlank)
    val notification: Notification = Notification.Builder(context, DOWNLOAD_CHANNEL_ID)
        .setContentTitle("Downloads are in progress")
        .setContentText(
            when {
                label != null && percent != null -> "$label · $percent%"
                label != null -> label
                else -> percent?.let { "$it%" }.orEmpty()
            },
        )
        .setProgress(100, percent ?: 0, percent == null)
        .setSmallIcon(com.tanos.inami.common.R.drawable.ic_notification_app)
        .setContentIntent(contentIntent)
        .setOnlyAlertOnce(true)
        .setOngoing(true)
        .build()
    val notificationId = NOTIFICATION_ID_BASE + (workId.hashCode() and 0x0fff)
    return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
        ForegroundInfo(notificationId, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
    } else {
        ForegroundInfo(notificationId, notification)
    }
}

internal const val DOWNLOAD_CHANNEL_ID = "inami_downloads"
private const val NOTIFICATION_ID_BASE = 4201
private const val OPEN_DOWNLOADS_REQUEST_CODE = 4
