package com.tanos.inami.provider.soulseek.chat

import android.annotation.SuppressLint
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.tanos.inami.provider.soulseek.R
import com.tanos.inami.provider.ui.ACTION_OPEN_ROUTE_PREFIX
import dagger.hilt.android.qualifiers.ApplicationContext
import java.net.URLEncoder
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
internal class SoulseekNotifications @Inject constructor(@ApplicationContext private val context: Context) {
    private val manager = NotificationManagerCompat.from(context)
    private val lastAlert = ConcurrentHashMap<String, Long>()

    init {
        context.getSystemService(NotificationManager::class.java)?.apply {
            createNotificationChannel(
                NotificationChannel(CHANNEL_MESSAGES, "Soulseek messages", NotificationManager.IMPORTANCE_DEFAULT).apply {
                    description = "Private messages from other Soulseek users"
                },
            )
            createNotificationChannel(
                NotificationChannel(CHANNEL_CHECKS, "Soulseek checks", NotificationManager.IMPORTANCE_HIGH).apply {
                    description = "Uploaders asking for a reply before they share a file"
                },
            )
            createNotificationChannel(
                NotificationChannel(CHANNEL_SHARING, "Soulseek sharing", NotificationManager.IMPORTANCE_LOW).apply {
                    description = "Shown while Inami stays online to share in the background"
                    setShowBadge(false)
                },
            )
        }
    }

    fun message(peer: String, text: String, unread: Int) {
        val key = peer.lowercase()
        val now = System.currentTimeMillis()
        val quiet = now - (lastAlert[key] ?: 0L) < ALERT_GAP_MS
        lastAlert[key] = now
        post(
            id = key.hashCode(),
            notification = NotificationCompat.Builder(context, CHANNEL_MESSAGES)
                .setSmallIcon(R.drawable.ic_soulseek_message)
                .setContentTitle(peer)
                .setContentText(text)
                .setStyle(NotificationCompat.BigTextStyle().bigText(text))
                .setNumber(unread)
                .setOnlyAlertOnce(quiet)
                .setAutoCancel(true)
                .setCategory(NotificationCompat.CATEGORY_MESSAGE)
                .setGroup(GROUP)
                .setContentIntent(open("peerThread:${encode(peer)}", key.hashCode()))
                .build(),
        )
    }

    fun check(peer: String, word: String) {
        val key = peer.lowercase()
        lastAlert[key] = System.currentTimeMillis()
        post(
            id = key.hashCode(),
            notification = NotificationCompat.Builder(context, CHANNEL_CHECKS)
                .setSmallIcon(R.drawable.ic_soulseek_message)
                .setContentTitle("$peer needs a check")
                .setContentText("They asked you to reply with $word. Open to send it.")
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setAutoCancel(true)
                .setCategory(NotificationCompat.CATEGORY_MESSAGE)
                .setGroup(GROUP)
                .setContentIntent(open("peerThread:${encode(peer)}", key.hashCode()))
                .build(),
        )
    }

    fun cancel(peer: String) = manager.cancel(peer.lowercase().hashCode())

    fun sharingBuilder(): NotificationCompat.Builder = NotificationCompat.Builder(context, CHANNEL_SHARING)
        .setSmallIcon(R.drawable.ic_soulseek_sharing)
        .setOngoing(true)
        .setSilent(true)
        .setContentIntent(open("peerSharing", SHARING_REQUEST))

    @SuppressLint("MissingPermission")
    private fun post(id: Int, notification: android.app.Notification) {
        if (!manager.areNotificationsEnabled()) return
        runCatching { manager.notify(id, notification) }
    }

    private fun open(routeId: String, requestCode: Int): PendingIntent? {
        val intent = context.packageManager.getLaunchIntentForPackage(context.packageName) ?: return null
        intent.action = ACTION_OPEN_ROUTE_PREFIX + routeId
        intent.flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
        return PendingIntent.getActivity(
            context,
            requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    private fun encode(value: String) = URLEncoder.encode(value, Charsets.UTF_8.name())

    companion object {
        const val CHANNEL_MESSAGES = "inami_soulseek_messages"
        const val CHANNEL_CHECKS = "inami_soulseek_checks"
        const val CHANNEL_SHARING = "inami_soulseek"
        const val SHARING_NOTIFICATION_ID = 0x51_5E
        private const val SHARING_REQUEST = 0x51_5F
        private const val GROUP = "soulseek_messages"
        private const val ALERT_GAP_MS = 60_000L
    }
}
