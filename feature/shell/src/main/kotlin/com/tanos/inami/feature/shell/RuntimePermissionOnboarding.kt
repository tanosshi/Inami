package com.tanos.inami.feature.shell

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.platform.LocalContext

@Composable
internal fun RuntimePermissionOnboarding(
    playbackActive: Boolean,
    onAudioPermissionGranted: () -> Unit,
    onChooseMusicFolder: () -> Unit,
) {
    val context = LocalContext.current
    val preferences = remember(context) {
        context.getSharedPreferences(PREFERENCES_NAME, Context.MODE_PRIVATE)
    }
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
        preferences.edit().putBoolean(KEY_AUDIO_PROMPT_HANDLED, true).apply()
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
        preferences.edit().putBoolean(KEY_NOTIFICATION_PROMPT_HANDLED, true).apply()
    }

    LaunchedEffect(audioGranted) {
        if (audioGranted || preferences.getBoolean(KEY_AUDIO_PROMPT_HANDLED, false)) return@LaunchedEffect
        withFrameNanos { }
        showAudioExplanation = true
    }

    LaunchedEffect(playbackActive) {
        if (
            playbackActive &&
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            !context.hasPermission(Manifest.permission.POST_NOTIFICATIONS) &&
            !preferences.getBoolean(KEY_NOTIFICATION_PROMPT_HANDLED, false)
        ) {
            showNotificationExplanation = true
        }
    }

    if (showAudioExplanation) {
        AlertDialog(
            onDismissRequest = {
                showAudioExplanation = false
                preferences.edit().putBoolean(KEY_AUDIO_PROMPT_HANDLED, true).apply()
            },
            title = { Text("Allow access to your music?") },
            text = {
                Text(
                    "Inami uses audio access to find music already stored on this device. " +
                        "Your files stay on your device unless you choose an online feature. " +
                        "You can instead select individual music folders.",
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    showAudioExplanation = false
                    audioPermissionLauncher.launch(audioPermission)
                },
                    shapes = ButtonDefaults.shapes(),) { Text("Allow music access") }
            },
            dismissButton = {
                TextButton(onClick = {
                    showAudioExplanation = false
                    preferences.edit().putBoolean(KEY_AUDIO_PROMPT_HANDLED, true).apply()
                    onChooseMusicFolder()
                },
                    shapes = ButtonDefaults.shapes(),) { Text("Choose folders") }
            },
        )
    }

    if (showAudioDenied) {
        AlertDialog(
            onDismissRequest = { showAudioDenied = false },
            title = { Text("Music access wasn't granted") },
            text = {
                Text(
                    "You can select music folders without granting access to all audio, or " +
                        "enable music access later in Android's app settings.",
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    showAudioDenied = false
                    onChooseMusicFolder()
                },
                    shapes = ButtonDefaults.shapes(),) { Text("Choose folders") }
            },
            dismissButton = {
                TextButton(onClick = {
                    showAudioDenied = false
                    appSettingsLauncher.launch(context.applicationSettingsIntent())
                },
                    shapes = ButtonDefaults.shapes(),) { Text("App settings") }
            },
        )
    }

    if (showNotificationExplanation) {
        AlertDialog(
            onDismissRequest = {
                showNotificationExplanation = false
                preferences.edit().putBoolean(KEY_NOTIFICATION_PROMPT_HANDLED, true).apply()
            },
            title = { Text("Show playback controls?") },
            text = {
                Text(
                    "Allow notifications to control playback from the lock screen and notification " +
                        "shade, and to see progress for downloads or long metadata jobs.",
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    showNotificationExplanation = false
                    notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                },
                    shapes = ButtonDefaults.shapes(),) { Text("Allow notifications") }
            },
            dismissButton = {
                TextButton(onClick = {
                    showNotificationExplanation = false
                    preferences.edit().putBoolean(KEY_NOTIFICATION_PROMPT_HANDLED, true).apply()
                },
                    shapes = ButtonDefaults.shapes(),) { Text("Not now") }
            },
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

private fun Context.applicationSettingsIntent(): Intent =
    Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
        data = Uri.fromParts("package", packageName, null)
    }

private const val PREFERENCES_NAME = "runtime_permission_onboarding"
private const val KEY_AUDIO_PROMPT_HANDLED = "audio_prompt_handled"
private const val KEY_NOTIFICATION_PROMPT_HANDLED = "notification_prompt_handled"
