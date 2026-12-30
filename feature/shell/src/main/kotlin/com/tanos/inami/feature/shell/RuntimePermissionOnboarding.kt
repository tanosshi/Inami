package com.tanos.inami.feature.shell

import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.Icons
import com.tanos.inami.designsystem.component.InamiConfirmDialog
import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import com.tanos.inami.designsystem.LocalHapticController

@Composable
internal fun RuntimePermissionOnboarding(
    playbackActive: Boolean,
    onAudioPermissionGranted: () -> Unit,
    onChooseMusicFolder: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val markHandled: (String) -> Unit = remember(context, scope) { { key -> scope.markPromptHandled(context, key) } }
    val audioPermission = remember { requiredAudioPermission() }

    var audioGranted by remember {
        mutableStateOf(context.hasPermission(audioPermission))
    }
    var showAudioExplanation by rememberSaveable { mutableStateOf(false) }
    var showAudioDenied by rememberSaveable { mutableStateOf(false) }
    var showNotificationExplanation by rememberSaveable { mutableStateOf(false) }

    val audioPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { granted ->
        audioGranted = granted
        markHandled(KEY_AUDIO_PROMPT_HANDLED)
        if (granted) {
            onAudioPermissionGranted()
        } else {
            showAudioDenied = true
        }
    }

    val appSettingsLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult(),
    ) {
        val granted = context.hasPermission(audioPermission)
        if (granted && !audioGranted) onAudioPermissionGranted()
        audioGranted = granted
        showAudioDenied = !granted
    }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) {
        markHandled(KEY_NOTIFICATION_PROMPT_HANDLED)
    }

    LaunchedEffect(audioGranted) {
        if (audioGranted || context.isPromptHandled(KEY_AUDIO_PROMPT_HANDLED)) return@LaunchedEffect
        withFrameNanos { }
        showAudioExplanation = true
    }

    LaunchedEffect(playbackActive) {
        if (
            playbackActive &&
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            !context.hasPermission(Manifest.permission.POST_NOTIFICATIONS) &&
            !context.isPromptHandled(KEY_NOTIFICATION_PROMPT_HANDLED)
        ) {
            showNotificationExplanation = true
        }
    }

    if (showAudioExplanation) {
        InamiConfirmDialog(
            title = "Allow access to your music?",
            text = "Inami uses audio access to find music already stored on this device. " +
            "Your files stay on your device unless you choose an online feature. " +
            "You can instead select individual music folders.",
            confirmLabel = "Allow music access",
            onConfirm = {
                showAudioExplanation = false
                audioPermissionLauncher.launch(audioPermission)
            },
            onDismiss = {
                showAudioExplanation = false
                markHandled(KEY_AUDIO_PROMPT_HANDLED)
            },
            icon = Icons.Rounded.LibraryMusic,
            dismissLabel = "Choose folders",
            onDecline = {
                showAudioExplanation = false
                markHandled(KEY_AUDIO_PROMPT_HANDLED)
                onChooseMusicFolder()
            },
        )
    }

    if (showAudioDenied) {
        InamiConfirmDialog(
            title = "Music access wasn't granted",
            text = "You can select music folders without granting access to all audio, or " +
            "enable music access later in Android's app settings.",
            confirmLabel = "Choose folders",
            onConfirm = {
                showAudioDenied = false
                onChooseMusicFolder()
            },
            onDismiss = { showAudioDenied = false },
            icon = Icons.Rounded.LibraryMusic,
            dismissLabel = "App settings",
            onDecline = {
                showAudioDenied = false
                appSettingsLauncher.launch(context.applicationSettingsIntent())
            },
        )
    }

    if (showNotificationExplanation) {
        InamiConfirmDialog(
            title = "Show playback controls?",
            text = "Allow notifications to control playback from the lock screen and notification " +
            "shade, and to see progress for downloads and other long jobs.",
            confirmLabel = "Allow notifications",
            onConfirm = {
                showNotificationExplanation = false
                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            },
            onDismiss = {
                showNotificationExplanation = false
                markHandled(KEY_NOTIFICATION_PROMPT_HANDLED)
            },
            icon = Icons.Rounded.Notifications,
            dismissLabel = "Not now",
        )
    }
}

internal fun requiredAudioPermission(): String =
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        Manifest.permission.READ_MEDIA_AUDIO
    } else {
        Manifest.permission.READ_EXTERNAL_STORAGE
    }

internal fun Context.hasPermission(permission: String): Boolean =
    checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED

private fun Context.onboardingPreferences() = getSharedPreferences(PREFERENCES_NAME, Context.MODE_PRIVATE)

private suspend fun Context.isPromptHandled(key: String): Boolean =
    withContext(Dispatchers.IO) { onboardingPreferences().getBoolean(key, false) }

private fun CoroutineScope.markPromptHandled(context: Context, key: String) {
    launch(Dispatchers.IO) { context.onboardingPreferences().edit().putBoolean(key, true).apply() }
}

/** Blocking preference write; call off the main thread. */
internal fun markPermissionPromptsHandled(context: Context) {
    context.onboardingPreferences().edit()
        .putBoolean(KEY_AUDIO_PROMPT_HANDLED, true)
        .putBoolean(KEY_NOTIFICATION_PROMPT_HANDLED, true)
        .commit()
}

private fun Context.applicationSettingsIntent(): Intent =
    Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
        data = Uri.fromParts("package", packageName, null)
    }

private const val PREFERENCES_NAME = "runtime_permission_onboarding"
private const val KEY_AUDIO_PROMPT_HANDLED = "audio_prompt_handled"
private const val KEY_NOTIFICATION_PROMPT_HANDLED = "notification_prompt_handled"
