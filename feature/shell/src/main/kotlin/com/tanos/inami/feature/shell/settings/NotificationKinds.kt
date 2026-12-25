package com.tanos.inami.feature.shell.settings

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.provider.Settings
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Backup
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Devices
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Forum
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Lyrics
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.PlayCircle
import androidx.compose.material.icons.rounded.Waves
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.tanos.inami.feature.shell.R
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal const val ALL_NOTIFICATIONS_TITLE = "All notifications"

internal enum class NotificationLoudness(val label: String) {
    SOUND("On, with sound"),
    SILENT("On, without sound"),
    OFF("Off"),
}

/** One kind of notification, which Android lets people silence without touching the others. */
internal data class NotificationKind(val id: String, val name: String, val loudness: NotificationLoudness)

/**
 * Every kind Inami has used on this phone, each opening its own page in Android's settings. Android only knows a kind
 * after its first notification, so nothing is listed that couldn't be changed yet.
 */
@Composable
internal fun NotificationKindRows() {
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current
    var kinds by remember { mutableStateOf<List<NotificationKind>?>(null) }
    // Read again on every return, because the change is made in another app.
    LaunchedEffect(context, lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            kinds = withContext(Dispatchers.IO) { notificationKinds(context) }
        }
    }
    SettingsSubheader(stringResource(R.string.settings_what_inami_tells_you_about))
    kinds.orEmpty().forEach { kind ->
        key(kind.id) {
            SettingsNavigationRow(
                icon = notificationKindIcon(kind.id),
                title = kind.name,
                subtitle = kind.loudness.label,
                onClick = { context.openNotificationSettings(kind.id) },
            )
        }
    }
    SettingsNavigationRow(
        icon = Icons.Rounded.NotificationsActive,
        title = ALL_NOTIFICATIONS_TITLE,
        subtitle = if (kinds?.isEmpty() == true) {
            stringResource(R.string.settings_each_kind_shows_up_here_after_its)
        } else {
            stringResource(R.string.settings_turn_everything_on_or_off_in_androids)
        },
        onClick = { context.openNotificationSettings(null) },
    )
}

private fun notificationKinds(context: Context): List<NotificationKind> =
    context.getSystemService(NotificationManager::class.java)
        ?.notificationChannels.orEmpty()
        .map(NotificationChannel::toKind)
        .sortedBy { it.name.lowercase() }

private fun NotificationChannel.toKind() = NotificationKind(
    id = id,
    name = name.toString(),
    loudness = when {
        importance == NotificationManager.IMPORTANCE_NONE -> NotificationLoudness.OFF
        importance >= NotificationManager.IMPORTANCE_DEFAULT && sound != null -> NotificationLoudness.SOUND
        else -> NotificationLoudness.SILENT
    },
)

/** Channel ids are spread over several modules, so the icon goes by what the id talks about. */
internal fun notificationKindIcon(id: String): ImageVector {
    val name = id.lowercase()
    return NotificationIcons.firstOrNull { (words, _) -> words.any { it in name } }?.second ?: Icons.Rounded.Notifications
}

private val NotificationIcons: List<Pair<List<String>, ImageVector>> = listOf(
    listOf("soulseek") to Icons.Rounded.Forum,
    listOf("download") to Icons.Rounded.Download,
    listOf("enrich", "metadata", "song_info") to Icons.Rounded.AutoAwesome,
    listOf("lyrics", "translat") to Icons.Rounded.Lyrics,
    listOf("backup") to Icons.Rounded.Backup,
    listOf("recycl") to Icons.Rounded.Delete,
    listOf("remote", "pairing") to Icons.Rounded.Devices,
    listOf("ambience") to Icons.Rounded.Waves,
    listOf("lastfm") to Icons.Rounded.History,
    listOf("audio_index") to Icons.Rounded.GraphicEq,
    listOf("playback", "player", "media", "now_playing") to Icons.Rounded.PlayCircle,
)

private fun Context.openNotificationSettings(channelId: String?) {
    val action = if (channelId == null) Settings.ACTION_APP_NOTIFICATION_SETTINGS else Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS
    val intent = Intent(action)
        .putExtra(Settings.EXTRA_APP_PACKAGE, packageName)
        .apply { channelId?.let { putExtra(Settings.EXTRA_CHANNEL_ID, it) } }
    try {
        startActivity(intent)
    } catch (_: ActivityNotFoundException) {
        // Some phones have no page per kind; the app's own page exists on all of them.
        if (channelId != null) openNotificationSettings(null)
    }
}
