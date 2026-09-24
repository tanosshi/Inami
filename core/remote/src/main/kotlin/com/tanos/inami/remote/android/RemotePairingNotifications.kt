package com.tanos.inami.remote.android

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import com.tanos.inami.model.RemoteAccessLevel
import com.tanos.inami.model.RemotePermission
import com.tanos.inami.remote.auth.RemotePairingPrompt
import com.tanos.inami.remote.host.RemoteAccessPolicy
import dagger.hilt.android.AndroidEntryPoint
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.*

/** Notification contains the verification code, never a client secret or a bearer token. */
@Singleton
class RemotePairingNotifications @Inject constructor(@ApplicationContext private val context: Context) {
    private val manager get() = context.getSystemService(NotificationManager::class.java)

    fun show(prompt: RemotePairingPrompt) {
        if (!canNotify()) return // The in-app prompt remains available.
        manager.createNotificationChannel(NotificationChannel(CHANNEL, "Device pairing", NotificationManager.IMPORTANCE_HIGH))
        val client = prompt.client.name.filterNot(Char::isISOControl)
        val text = client + " (" + prompt.client.platform.name.lowercase().replaceFirstChar(Char::uppercase) + ")\n" +
            "Access: " + pairingAccessDescription(prompt) + "\nCode: " + prompt.challenge.code.chunked(3).joinToString(" ")
        val open = context.packageManager.getLaunchIntentForPackage(context.packageName)?.let {
            PendingIntent.getActivity(context, ID, it.addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        }
        fun action(label: String, allow: Boolean): Notification.Action {
            val intent = Intent(context, RemotePairingActionReceiver::class.java)
                .setAction(if (allow) ACTION_ALLOW else ACTION_DENY)
                .putExtra(EXTRA_REQUEST, prompt.challenge.requestId).putExtra(EXTRA_CODE, prompt.challenge.code)
            // Unique identity prevents an older visible action from approving a replacement prompt.
            intent.data = android.net.Uri.Builder().scheme("inami-pairing")
                .authority(if (allow) "allow" else "deny").appendPath(prompt.challenge.requestId).build()
            val pending = PendingIntent.getBroadcast(context, ID, intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
            val builder = Notification.Action.Builder(null, label, pending)
            if (Build.VERSION.SDK_INT >= 31 && allow) builder.setAuthenticationRequired(true)
            return builder.build()
        }
        val notification = Notification.Builder(context, CHANNEL)
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle("Allow this device to connect to Inami?")
            .setContentText(text).setStyle(Notification.BigTextStyle().bigText(text))
            .setCategory(Notification.CATEGORY_EVENT).setVisibility(Notification.VISIBILITY_PRIVATE)
            .setContentIntent(open).setAutoCancel(false)
            .setTimeoutAfter((prompt.challenge.expiresAtEpochMs - System.currentTimeMillis()).coerceAtLeast(1))
            .addAction(action("Deny", false)).addAction(action("Allow", true)).build()
        try { manager.notify(ID, notification) } catch (_: SecurityException) { /* Permission changed. */ }
    }

    fun cancel() { manager.cancel(ID) }

    fun canNotify(): Boolean = (Build.VERSION.SDK_INT < 33 ||
        context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED) &&
        manager.areNotificationsEnabled()

    companion object {
        private const val CHANNEL = "inami_remote_pairing"
        private const val ID = 4702
        const val ACTION_ALLOW = "com.tanos.inami.remote.PAIR_ALLOW"
        const val ACTION_DENY = "com.tanos.inami.remote.PAIR_DENY"
        const val EXTRA_REQUEST = "request"
        const val EXTRA_CODE = "code"
    }
}

/** App-private immutable notification actions are validated against the currently visible request. */
@AndroidEntryPoint
class RemotePairingActionReceiver : BroadcastReceiver() {
    @Inject lateinit var controller: RemoteHostController

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != RemotePairingNotifications.ACTION_ALLOW && intent.action != RemotePairingNotifications.ACTION_DENY) return
        val id = intent.getStringExtra(RemotePairingNotifications.EXTRA_REQUEST) ?: return
        val code = intent.getStringExtra(RemotePairingNotifications.EXTRA_CODE) ?: return
        if (!controller.enabled || controller.pendingPairing.value?.challenge?.requestId != id) return
        val pending = goAsync()
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                if (intent.action == RemotePairingNotifications.ACTION_ALLOW) controller.approveRequested(id, code)
                else controller.deny(id)
            } catch (cancelled: CancellationException) { throw cancelled }
            catch (_: Exception) {
                // Storage failure leaves the request pending for an in-app retry.
            } finally { pending.finish(); cancel() }
        }
    }
}

internal val SAFE_PAIRING_PERMISSIONS = setOf(
    RemotePermission.PLAYBACK_CONTROL, RemotePermission.QUEUE_EDIT, RemotePermission.LIBRARY_BROWSE,
    RemotePermission.PLAYLIST_EDIT, RemotePermission.FAVOURITES_EDIT, RemotePermission.LISTENING_HISTORY,
)

fun pairingAccessDescription(prompt: RemotePairingPrompt): String {
    val permissions = RemoteAccessPolicy.permissionsFor(prompt.requestedAccess, prompt.requestedPermissions) intersect SAFE_PAIRING_PERMISSIONS
    val names = permissions.map {
        when (it) {
            RemotePermission.PLAYBACK_CONTROL -> "Playback"
            RemotePermission.QUEUE_EDIT -> "Queue"
            RemotePermission.LIBRARY_BROWSE -> "Library"
            RemotePermission.PLAYLIST_EDIT -> "Playlists"
            RemotePermission.FAVOURITES_EDIT -> "Favourites"
            RemotePermission.LISTENING_HISTORY -> "Listening history"
            else -> ""
        }
    }
    return names.filter(String::isNotBlank).joinToString(", ").ifBlank { "No control access" }
}
