package com.tanos.inami.feature.shell

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.LifecycleResumeEffect

/** Android's permission to see the music on this phone. */
@Stable
internal class AudioAccess(val allowed: Boolean, val declined: Boolean, val ask: () -> Unit)

/** After a "no" Android may not show its question again, so [AudioAccess.ask] then opens its settings page. */
@Composable
internal fun rememberAudioAccess(onAllowed: () -> Unit): AudioAccess {
    val context = LocalContext.current
    val permission = remember { requiredAudioPermission() }
    val currentOnAllowed by rememberUpdatedState(onAllowed)
    var allowed by remember { mutableStateOf(context.hasPermission(permission)) }
    var declined by rememberSaveable { mutableStateOf(false) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted && !allowed) currentOnAllowed()
        allowed = granted
        declined = !granted
    }
    LifecycleResumeEffect(permission) {
        val granted = context.hasPermission(permission)
        if (granted && !allowed) currentOnAllowed()
        allowed = granted
        if (granted) declined = false
        onPauseOrDispose { }
    }
    return remember(allowed, declined, launcher) {
        AudioAccess(allowed, declined) {
            if (declined) {
                context.startActivity(
                    Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null)),
                )
            } else {
                launcher.launch(permission)
            }
        }
    }
}
