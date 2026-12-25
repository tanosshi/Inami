package com.tanos.inami.feature.shell.settings

import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.widget.Toast
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AddLink
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.tanos.inami.feature.shell.R

/**
 * Android 12+ only sends unverified web links to an app the user allowed under "Open by default", and Inami can't
 * verify youtube.com. This row goes straight to that page so YouTube links can start playback in Inami.
 */
@Composable
internal fun OpenYouTubeLinksRow() {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return
    val context = LocalContext.current
    SettingsNavigationRow(
        icon = Icons.Rounded.AddLink,
        title = stringResource(R.string.settings_open_youtube_links_in_inami),
        subtitle = stringResource(R.string.settings_under_open_by_default_add_the_youtube),
        onClick = {
            val page = Intent(Settings.ACTION_APP_OPEN_BY_DEFAULT_SETTINGS, Uri.parse("package:${context.packageName}"))
            try {
                context.startActivity(page)
            } catch (_: ActivityNotFoundException) {
                context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${context.packageName}")))
            } catch (_: SecurityException) {
                Toast.makeText(context, "Open Inami's app info, then Open by default", Toast.LENGTH_LONG).show()
            }
        },
    )
}
